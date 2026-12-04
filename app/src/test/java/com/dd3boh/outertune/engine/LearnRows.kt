/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.recs.learn.LaneBelief
import com.dd3boh.outertune.recs.learn.LaneMix
import com.dd3boh.outertune.recs.learn.LanePrior
import kotlin.random.Random

/*
 * The 0.14 engine's track C (experiments/features/recs-engine-014/STEP-LEARN.md): per-listener learning of the row's lanes,
 * judged on the crowd. Test code only: nothing here is in the app, whose rows stay as they are.
 */

/** Dice that count their throws, so a row's assembly can start again from the very throw it started at. */
internal class CountingRandom(seed: Long) : Random() {
    private val inner = Random(seed)
    var draws = 0L
        private set

    override fun nextBits(bitCount: Int): Int { draws++; return inner.nextBits(bitCount) }
}

/**
 * A row built once, with what its lanes held before the assembly and where its dice stood then, so that rows with other
 * quotas are assembled from the same lanes and the same dice, exactly as a build with those quotas gives them
 * ([assemble]). Only the parameters that set the quotas may differ from the build's: the count of new cards (mixNewMin,
 * mixNewMax, mixNudge) and the lanes' shares (relatedShare, artistShare, exploreBase, exploreSpan). The lanes do not
 * depend on those, save the explore lane, which a build tops up with songs by artists already heard when its quota is more
 * than half its songs by new artists: where the kept lane cannot say what a build would hold, and where the row would
 * give way to Auto's, it is built.
 */
internal class LaneSnapshot private constructor(
    val row: BuiltRow,
    private val input: EngineInput,
    /** The parameters the row was built with. */
    private val basis: EngineParams,
    private val lean: Lean,
    private val weights: Weights,
    private val lanes: Map<Lane, List<Candidate>>?,
    private val seed: Long,
    private val draws: Long,
) {
    /** A row's cards as the trial reads them: song and lane, in order. */
    class Placed(val songId: String, val lane: Lane)

    /** The cards a build of the same input under [p] places, and whether they were assembled again (true) or built. */
    fun assemble(p: EngineParams): Pair<List<Placed>, Boolean> =
        reassemble(p)?.let { it to true } ?: (built(p).cards.map { Placed(it.songId, it.lane) } to false)

    /** The row a build under [p] gives, built. */
    fun built(p: EngineParams): BuiltRow = EngineRow.build(input, weights, p = p, random = Random(seed), stored = lean)

    private val groups by lazy { VersionGroups(input.songs.values, input.versionLinks) }

    /**
     * The listener's share of new songs as a build under [p] reads it (MixShare): the build's own where [p] reads it the
     * same way, worked out again where its window or prior differ (an arm that reads the last listens only, SIGNALS.md's
     * third).
     */
    fun share(p: EngineParams): Double? {
        val own = row.mixShare ?: return null
        val b = basis
        return if (p.mixWindowListens == b.mixWindowListens && p.mixPrior == b.mixPrior && p.mixPriorListens == b.mixPriorListens &&
            p.impressionWindowDays == b.impressionWindowDays && p.justPlayedEngagement == b.justPlayedEngagement) own
        else MixShare.of(input, groups, p)
    }

    /** The cards a build under [p] places, assembled from the kept lanes; null where only a build can tell. */
    fun reassemble(p: EngineParams): List<Placed>? {
        val kept = lanes ?: return null
        if (row.gaveWay != null || row.lean != lean) return null
        val share = share(p) ?: return null
        val shape = EngineRow.shape(p, 0.5, false, input.chip, lean, MixShare.newCards(share, p))
        if (shape.lead != Lane.AGAIN) return null
        val q = shape.quotas
        val traced = kept[Lane.EXPLORE].orEmpty()
        val newArtists = traced.filter { it.x[Features.NOVEL] >= 1.0 }
        val toppedUp = newArtists.size < 2 * (row.quotas[Lane.EXPLORE] ?: 0)
        val needs = newArtists.size < 2 * (q[Lane.EXPLORE] ?: 0)
        val explore = when {
            needs == toppedUp -> traced
            !needs -> newArtists
            else -> return null
        }
        val dice = Random(seed)
        var n = 0L
        while (n < draws) { dice.nextInt(); n++ }
        val placed = Assembly(kept + (Lane.EXPLORE to explore), q, weights, p, dice, null, shape.lead, p.maxPerArtist).run()
        if (placed.size < p.minCards) return null
        return placed.map { Placed(it.first.songId, it.first.lane) }
    }

    companion object {
        /** Builds [input]'s row under [p] and [lean] from the dice [seed] gives, keeping what [assemble] needs. */
        fun build(input: EngineInput, p: EngineParams, lean: Lean, seed: Long, weights: Weights = Weights.PRIORS): LaneSnapshot {
            val dice = CountingRandom(seed)
            var lanes: Map<Lane, List<Candidate>>? = null
            var at = -1L
            val row = EngineRow.build(input, weights, p = p, random = dice, stored = lean, trace = EngineRow.LaneTrace { _, l ->
                if (lanes == null) { lanes = l; at = dice.draws }
            })
            return LaneSnapshot(row, input, p, lean, weights, lanes, seed, at)
        }
    }
}

/** The lanes a learner tells apart, in its belief's order: the familiar lane, then the new songs' three. */
internal val LEARN_LANES = listOf(Lane.AGAIN, Lane.RELATED, Lane.ARTIST, Lane.EXPLORE)

/**
 * The new songs' lanes' shares of the new cards under [p] (related, artist, explore), as [quotas] splits them under
 * Familiar first with the mix learned at the slider's middle.
 */
internal fun baseShares(p: EngineParams): DoubleArray {
    val e = p.exploreBase + p.exploreSpan * 0.5
    val rest = 1 - e
    return doubleArrayOf(rest * p.relatedShare, rest * p.artistShare, e).let { s -> val t = s.sum(); DoubleArray(3) { s[it] / t } }
}

/** [base] with exactly [newCards] new cards, split among related, artist and explore by [shares]. */
internal fun mixParams(base: EngineParams, newCards: Int, shares: DoubleArray): EngineParams {
    val e = shares[2].coerceIn(0.0, 0.95)
    val rest = 1 - e
    return base.copy(mixNewMin = newCards, mixNewMax = newCards, mixNudge = 0, exploreBase = e, exploreSpan = 0.0,
        relatedShare = shares[0] / rest, artistShare = shares[1] / rest)
}

/**
 * One arm of the learning trial, for one listener: how this start's row shares its places, from the new Auto's own row
 * ([base], its parameters, and [baseRow], its build at this start), and what it learns from each row's cards a day later.
 * [fresh] gives the same arm with nothing learned, for the next listener.
 */
internal abstract class LearnArm(val name: String) {
    /** [share] gives the listener's share of new songs as MixShare reads it under other parameters (LaneSnapshot.share). */
    abstract fun params(base: EngineParams, baseRow: BuiltRow, random: Random, share: ((EngineParams) -> Double?)? = null): EngineParams
    /** The cards of a row shown on [day], each with its lane and whether it was played within a day of the row. */
    open fun learn(day: Long, cards: List<Pair<Lane, Boolean>>) {}
    abstract fun fresh(): LearnArm
    /** A line on what the arm believes now, for the report; empty for an arm that learns nothing. */
    open fun state(): String = ""

    /**
     * The new Auto's count of new cards at this start, with [d] more (fewer when negative), split by [shares] or the new
     * Auto's; or, with a [window], the new Auto with MixShare reading only that many of the latest listens heard well
     * (SIGNALS.md's third: how new the listening is right now), its count and split otherwise its own.
     */
    class Fixed(name: String, private val d: Int, private val shares: DoubleArray?, private val window: Int? = null) : LearnArm(name) {
        override fun params(base: EngineParams, baseRow: BuiltRow, random: Random, share: ((EngineParams) -> Double?)?): EngineParams {
            if (window != null) return base.copy(mixWindowListens = window)
            val n0 = baseRow.rowNewCards()
            return mixParams(base, (n0 + d).coerceIn(1, 14), shares ?: baseShares(base))
        }

        override fun fresh() = Fixed(name, d, shares, window)
    }

    /**
     * Thompson sampling over the lanes (LaneBelief, LaneMix in :recs): each row's places by each lane's draw against the
     * crowd's [priors] ([thompson]), or by the belief's mean; the count of new cards and the split among the new lanes
     * each learned or left as the new Auto's ([count], [split]); the count between [minNew] and [maxNew].
     */
    class Learner(
        name: String,
        private val priors: List<LanePrior>,
        private val halfLifeDays: Double,
        private val thompson: Boolean,
        private val count: Boolean,
        private val split: Boolean,
        private val minNew: Int,
        private val maxNew: Int,
        private val power: Double,
        private val window: Int? = null,
    ) : LearnArm(name) {
        val belief = LaneBelief(priors, halfLifeDays)

        override fun params(base: EngineParams, baseRow: BuiltRow, random: Random, share: ((EngineParams) -> Double?)?): EngineParams {
            val r = belief.ratios(if (thompson) random else null)
            // The count it starts from: the new Auto's, or with a [window], MixShare's over the latest listens only.
            val n0 = if (window != null && share != null) MixShare.newCards(share(base.copy(mixWindowListens = window)) ?: 0.0, base) else baseRow.rowNewCards()
            val mix = LaneMix.of(n0, baseShares(base), r[0], doubleArrayOf(r[1], r[2], r[3]), base.rowSize, minNew, maxNew, power, count, split)
            return mixParams(base, mix.newCards, mix.shares)
        }

        override fun learn(day: Long, cards: List<Pair<Lane, Boolean>>) {
            for ((lane, played) in cards) {
                val i = LEARN_LANES.indexOf(lane)
                if (i >= 0) belief.add(i, day, played)
            }
        }

        override fun fresh() = Learner(name, priors, halfLifeDays, thompson, count, split, minNew, maxNew, power, window)

        override fun state(): String = LEARN_LANES.indices.joinToString(" ") { "%.4f/%.0f".format(java.util.Locale.ROOT, belief.mean(it), belief.shown(it)) }
    }

    companion object {
        /**
         * An arm by name. FIX:d=<n>:s=<related>/<artist>/<explore> (either part may be left out); LEARN with any of
         * :ts=1|0 (draw or mean), :k=<plays> (each prior's weight; the priors' own when left out), :h=<days> (half-life,
         * 60), :count=1|0, :split=1|0, :min=<n> (4), :max=<n> (10), :pow=<x> (1), :w=<listens> (its count from MixShare
         * over the latest listens only). FIX:w=<listens> is the new Auto with that window alone. [priors] are the crowd's, in
         * [LEARN_LANES]' order.
         */
        fun of(name: String, priors: List<LanePrior>?): LearnArm {
            val parts = name.split(':')
            val opt = parts.drop(1).associate { it.substringBefore('=') to it.substringAfter('=') }
            return when (parts[0]) {
                "FIX" -> Fixed(name, opt["d"]?.toInt() ?: 0, opt["s"]?.split('/')?.map { it.toDouble() }?.toDoubleArray(), opt["w"]?.toInt())
                "LEARN" -> {
                    val crowd = checkNotNull(priors) { "LEARN needs the crowd's priors (ENGINE_LEARN_PRIOR)" }
                    val k = opt["k"]?.toDouble()
                    Learner(name, crowd.map { if (k == null) it else LanePrior(it.rate, k) }, opt["h"]?.toDouble() ?: 60.0,
                        (opt["ts"] ?: "1") == "1", (opt["count"] ?: "1") == "1", (opt["split"] ?: "1") == "1",
                        opt["min"]?.toInt() ?: 4, opt["max"]?.toInt() ?: 10, opt["pow"]?.toDouble() ?: 1.0, opt["w"]?.toInt())
                }
                else -> error("unknown arm $name")
            }
        }

        /** Priors as ENGINE_LEARN_PRIOR writes them: rate/plays for each of [LEARN_LANES], comma separated. */
        fun priors(text: String): List<LanePrior> = text.split(',').map { it.trim().split('/').let { (r, k) -> LanePrior(r.toDouble(), k.toDouble()) } }
    }
}

/** The new cards the row was given: every place but the familiar lane's. */
internal fun BuiltRow.rowNewCards(): Int = quotas.values.sum() - (quotas[Lane.AGAIN] ?: 0)

/**
 * A learner over his replay's sessions (EngineReplayTest's quick mode with ENGINE_REPLAY_LEARN; the laptop only, to
 * confirm a crowd winner): one learner a draw, each making its own row from the new Auto's lanes and dice at every scored
 * session, and learning from a row once its day is over, from whether each card's song was heard well within it.
 */
internal class LearnReplay private constructor(private val template: LearnArm, draws: Int) {
    val name: String get() = template.name
    private val arms = (0 until draws).map { template.fresh() }
    private val pending = (0 until draws).map { ArrayDeque<Pair<Long, List<LaneSnapshot.Placed>>>() }
    private var rows = 0L
    private var again = 0L
    private val laneCards = LongArray(LEARN_LANES.size)
    private val lanePlayed = LongArray(LEARN_LANES.size)

    /** Everything draw [draw]'s learner may know at [t]: its rows whose day is over, each card [played] within that day or not. */
    fun catchUp(draw: Int, t: Long, played: (songId: String, from: Long, to: Long) -> Boolean) {
        val q = pending[draw]
        while (q.isNotEmpty() && q.first().first + DAY_MS <= t) {
            val (at, cards) = q.removeFirst()
            arms[draw].learn(Math.floorDiv(at, DAY_MS), cards.map { c ->
                val p = played(c.songId, at, at + DAY_MS)
                LEARN_LANES.indexOf(c.lane).takeIf { it >= 0 }?.let { laneCards[it]++; if (p) lanePlayed[it]++ }
                c.lane to p
            })
        }
    }

    /** Draw [draw]'s row at session [session] (its start [t]), from the new Auto's [snap] built under [base]. */
    fun row(draw: Int, base: EngineParams, snap: LaneSnapshot, t: Long, session: Int): List<String> {
        val p = arms[draw].params(base, snap.row, Random(session * 31L + draw * 7_919L + 1), snap::share)
        val (cards, re) = snap.assemble(p)
        rows++
        if (re) again++
        pending[draw].addLast(t to cards)
        return cards.map { it.songId }
    }

    fun report(): String = "$rows rows ($again assembled again); cards played within a day, by lane: " +
        LEARN_LANES.indices.joinToString(", ") { "%s %d of %d".format(java.util.Locale.ROOT, LEARN_LANES[it].name.lowercase(), lanePlayed[it], laneCards[it]) } +
        "; beliefs (mean/cards) " + arms.joinToString(" | ") { it.state() }

    companion object {
        private const val DAY_MS = 86_400_000L

        /** The learner [spec] names ([LearnArm.of]) with the crowd's [priors], one a draw; null when no learner is asked for. */
        fun of(spec: String?, priors: String?, draws: Int): LearnReplay? =
            spec?.takeIf { it.isNotBlank() }?.let { LearnReplay(LearnArm.of(it, priors?.takeIf { p -> p.isNotBlank() }?.let(LearnArm::priors)), draws) }
    }
}
