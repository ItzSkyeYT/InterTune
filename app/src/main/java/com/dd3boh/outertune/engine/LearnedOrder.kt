/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.recs.CandidatePool
import com.dd3boh.outertune.recs.Origin
import com.dd3boh.outertune.recs.Pooled
import com.dd3boh.outertune.recs.rank.Played
import com.dd3boh.outertune.recs.rank.RankFeatures
import com.dd3boh.outertune.recs.rank.RankInput
import com.dd3boh.outertune.recs.rank.RankPrefilter
import com.dd3boh.outertune.recs.rank.RankRow
import com.dd3boh.outertune.recs.rank.Ranked
import com.dd3boh.outertune.recs.rank.TreeEnsemble
import kotlin.math.exp
import kotlin.random.Random

/**
 * The new Auto's order since 4 Dec 2026 (track B, experiments/features/recs-engine-014/STEP-LTR.md): a learned ranker in
 * place of the hand-tuned weights, behind Unreleased.NEW_ENGINE (NewAuto sets [EngineParams.learnedOrder]) and only for
 * Auto with no chip. The row keeps the new Auto's shape (the share of new cards MixShare learns, the first column
 * familiar, three cards an artist, an artist's new and familiar cards counted apart); only the order inside each kind is
 * the trees'.
 *
 * The build: the candidate pool ([PoolSources.pool]) behind this build's own rules (nothing of the session under way,
 * nothing heard well in the last [EngineParams.engineFreshHours]); familiar songs are those heard well, new ones those
 * whose version was never heard well (x_novel's rule); each gets the 66 [RankFeatures], the [RankPrefilter] keeps the few
 * hundred the trees score, and [RankRow] lays them out best first. Two things the crowd it was trained on cannot know sit
 * on top of the trees' score as fixed terms, weighed as the engine's learning loop weighs them ([Weights]): a card shown
 * and passed over drops by w_imp times x_imp, and a liked song rises by w_like times x_like, both exactly as [Features]
 * works them out. Every card then carries the engine's 13 features, its reasons, its seed and its sources as
 * [EngineRow]'s do, so the impression log, the learning loop, Why these? and the captions read it as any other card.
 *
 * On the crowd, every one of the 140 test listeners never seen in training: hit@20 0.231 against the earlier new Auto's
 * 0.164 with the order learned on 257 listeners; cross-fitted over all 467, 0.231 against 0.172, 49 new songs found
 * against 29. The shipped model (the app's assets, engine/ltr.trees) is the same configuration trained on all 467.
 */
object LearnedOrder {
    /** The shipped model's file in the app's assets. */
    const val ASSET = "engine/ltr.trees"

    /** The judges' variants; the defaults are the shipped row's. */
    class Options(
        val prefilter: RankPrefilter = RankPrefilter.DUMP,
        /** The engine's sampled half: off in the app, a third of the gain given back on the crowd. */
        val sample: Boolean = false,
        /** At most this many new cards a seed (the latest song heard naming the card); null, none. */
        val maxPerSeed: Int? = null,
        /** Whether the passed-over and like terms are added; only the judges turn them off, to compare. */
        val terms: Boolean = true,
        /** Whether the run's mood lifts what it points to (MoodRun); the judges may turn it off, to compare. */
        val mood: Boolean = true,
    )

    /**
     * One build's candidates: every song of the pool the row may hold, its features and kind, and the row's share of new
     * cards. Made for a prefilter ([candidates]), only the songs it keeps ([kept]) have all their features and their latest
     * song heard; the others have what the prefilter reads.
     */
    class Candidates(
        val ids: List<String>, val rows: List<DoubleArray>, val isNew: BooleanArray, val artist: List<String?>, val group: List<String>,
        val pool: CandidatePool, val newCards: Int, val share: Double,
        /** The latest song heard whose related list names each, or null. */
        val latest: List<String?>,
        /** The songs the prefilter they were made for keeps; null when made for none. */
        val kept: BooleanArray? = null,
    )

    /** Whether this build's row is the learned one: the new Auto's parameters, Familiar first applied, Auto's chip, not Discover. */
    fun applies(input: EngineInput, p: EngineParams, applied: Lean, neverPlayed: Boolean): Boolean =
        p.learnedOrder && p.mixLearned && applied == Lean.FAMILIAR && input.chip == ContextChip.AUTO && !neverPlayed

    /** A model read from its text; null for one that names other features than [RankFeatures] or cannot be read. */
    fun read(text: String): TreeEnsemble? = runCatching { TreeEnsemble.parse(text) }.getOrNull()?.takeIf { it.featureNames == RankFeatures.NAMES }

    private val RELATED = listOf(Origin.YOUTUBE_RELATED, Origin.LASTFM_SIMILAR, Origin.LISTENBRAINZ_SIMILAR, Origin.PLAYED_TOGETHER)

    /** What the ranker reads of [input]: the listens heard well and to learn from, oldest first. */
    fun rankInput(input: EngineInput, pool: CandidatePool, p: EngineParams): RankInput {
        val played = input.listens
            .filter { it.learn && it.startedAt < input.now && Signals.engagement(it, input.songs[it.songId]?.likedAt, p) >= p.justPlayedEngagement }
            .sortedWith(compareBy({ it.startedAt }, { it.endedAt }))
            .map { Played(it.songId, it.startedAt, it.endedAt, it.sessionId, it.tzOffsetMin) }
        return RankInput(input.now, input.tzOffsetMin, played, { input.songs[it]?.artistId }, pool)
    }

    /**
     * Every song of [pool] the row may hold, with its features. With a [prefilter] whose criteria are known
     * (RankPrefilter.reads), only the songs it keeps get all their features and their latest song heard: the others get
     * what its criteria read and no more (RankFeatures.prefilterRow), which it keeps the very same songs by (12 Dec 2026,
     * his "make it FASTER"; LearnedOrderTest). Without one, every song gets everything, as the judges read them.
     */
    fun candidates(
        input: EngineInput,
        pool: CandidatePool,
        p: EngineParams,
        groups: VersionGroups = VersionGroups(input.songs.values, input.versionLinks),
        prefilter: RankPrefilter? = null,
    ): Candidates {
        val reads = prefilter?.reads
        val sparse = reads != null && RankFeatures.PREFILTERED.first.containsAll(reads.first) && RankFeatures.PREFILTERED.second.containsAll(reads.second)
        val ri = rankInput(input, pool, p)
        val heardWell = ri.played.mapTo(HashSet()) { it.songId }
        val heardWellGroups = heardWell.mapTo(HashSet()) { groups.groupOf(it) }
        // The build's own rules under Familiar first, as EngineRow keeps them: the session under way, and what was heard
        // well in the last hours. Seeds may be cards under Familiar first, so they are not set aside.
        val excluded = HashSet<String>()
        val justPlayedCut = input.now - p.engineFreshHours * 3_600_000.0
        val session = currentSessionId(input.listens)
        for (l in input.listens) {
            if (l.sessionId == session && input.now - l.endedAt <= p.sessionGapMs) { excluded += groups.groupOf(l.songId); continue }
            if (l.startedAt >= justPlayedCut && Signals.engagement(l, input.songs[l.songId]?.likedAt, p) >= p.justPlayedEngagement) excluded += groups.groupOf(l.songId)
        }
        // What the listener knows in any way, which is never new to them (EngineRow.heardOf, Discover's own rule).
        val known = EngineRow.heardOf(input)
        // Passed over on three visits since it was last played: it sits this build out, so the row moves on (Rotation).
        val sittingOut = Rotation.sittingOut(input.seen, input.listens.map { it.songId to it.startedAt }, groups::groupOf, input.now)
        val features = RankFeatures(ri)
        val since = HashMap<String, Int>()
        for ((d, l) in ri.played.asReversed().withIndex()) if (l.songId !in since) since[l.songId] = d
        val ids = ArrayList<String>(); val rows = ArrayList<DoubleArray>(); val isNew = ArrayList<Boolean>()
        val artist = ArrayList<String?>(); val group = ArrayList<String>(); val latest = ArrayList<String?>()
        val entries = ArrayList<Pooled>()
        fun latestOf(e: Pooled): String? = e.places.filter { it.origin in RELATED && it.via != null && it.via in since }.minByOrNull { since.getValue(it.via!!) }?.via
        for (e in pool.all) {
            val g = groups.groupOf(e.songId)
            if (g in excluded || g in sittingOut) continue
            val new = g !in heardWellGroups
            if (!new && e.songId !in heardWell) continue   // another version of a song heard: neither kind
            // New means unknown to the listener (PLAN.md step 5): a song played at any length (a skip too), liked, saved,
            // downloaded or one of their own files is never offered as new; heard well, it is familiar, else it sits out.
            if (new) {
                val s = input.songs[e.songId]
                if (known.knows(e.songId, s?.title, s?.artistName)) continue
            }
            ids += e.songId; rows += if (sparse) features.prefilterRow(e, new) else features.of(e, new); isNew += new
            artist += input.songs[e.songId]?.artistId; group += g
            latest += if (sparse) null else latestOf(e)
            if (sparse) entries += e
        }
        val kinds = isNew.toBooleanArray()
        val kept = if (sparse) prefilter!!.keep(rows, kinds) else null
        if (kept != null) for (i in ids.indices) if (kept[i]) {
            rows[i] = features.of(entries[i], kinds[i])
            latest[i] = latestOf(entries[i])
        }
        val share = MixShare.of(input, groups, p)
        return Candidates(ids, rows, kinds, artist, group, pool, MixShare.newCards(share, p), share, latest, kept)
    }

    /**
     * The learned row for [input] under [p] (the new Auto's parameters), ordered by [model] with the passed-over and like
     * terms at [weights]; null when it comes out shorter than [EngineParams.minCards], for EngineRow to build its own.
     * [pool] and [candidates] let the judges share them between arms; [options] are theirs too.
     */
    fun build(
        input: EngineInput,
        weights: Weights,
        p: EngineParams,
        dial: Double,
        random: Random,
        model: TreeEnsemble,
        pool: CandidatePool? = null,
        candidates: Candidates? = null,
        options: Options = Options(),
    ): BuiltRow? {
        // The library's numbers, the version groups and the edges by seed and by song, made once and shared by the pool,
        // the candidates and the row (each made them again before: a pass over every listen, song or edge each time).
        val stats = LibraryStats(input, p)
        val groups = VersionGroups(input.songs.values, input.versionLinks)
        val edges = EdgeIndex(input.edges)
        val thePool = pool ?: PoolSources.pool(input, p, stats, edges.bySeed)
        val c = candidates ?: candidates(input, thePool, p, groups, options.prefilter)
        // The build's seeds, drawn as EngineRow draws them under Familiar first: what x_seed counts on the cards, their
        // captions' seed, the related lists whose bits a card carries, and the seeds the next build damps.
        val edgesBySeed = edges.bySeed
        val referrersAll = edges.referrers
        val sampler = SeedSampler(input, stats, Features.Context(stats, groups, input, referrersAll, p), p, random, Lean.FAMILIAR)
        val seeds = sampler.sample()
        val referrers = HashMap<String, MutableList<String>>()
        for (seed in seeds) for (e in edgesBySeed[seed].orEmpty()) referrers.getOrPut(e.songId) { ArrayList() }.add(seed)
        val ctx = Features.Context(stats, groups, input, referrers, p)

        // The trees' score, and on top of it the two terms the crowd could not teach, as Features works them out.
        val wImp = if (options.terms) weights[Features.names[Features.IMP]] else 0.0
        val wLike = if (options.terms) weights[Features.names[Features.LIKE]] else 0.0
        // The run's mood, softly (MoodRun): what was chosen in the last hour and a half lifts the songs it points to.
        val run = if (options.mood) MoodRun.of(input, groups, p) else null
        val named = run?.let { MoodRun.named(it, edgesBySeed, groups) }.orEmpty()
        // Kept already when the candidates were made for this very prefilter (their rows then hold its criteria, no more).
        val keep = c.kept?.takeIf { candidates == null } ?: options.prefilter.keep(c.rows, c.isNew)
        val ranked = ArrayList<Ranked>()
        for (i in c.ids.indices) {
            if (!keep[i]) continue
            val id = c.ids[i]
            val mood = if (run == null) 0.0 else MoodRun.lift(c.isNew[i], MoodRun.fit(id, c.group[i], c.artist[i], run, named))
            ranked += Ranked(id, c.artist[i], c.group[i], c.isNew[i], model.score(c.rows[i]) + wImp * passedOver(id, ctx, groups, p) + wLike * liked(id, input) + mood, c.latest[i])
        }
        val rp = RankRow.Params(rowSize = p.rowSize, columns = p.columns, maxPerArtist = p.maxPerArtist, apart = p.newApart,
            sample = options.sample, temperature = p.temperature, sampleBreadth = p.sampleBreadth, maxPerSeed = options.maxPerSeed)
        val picks = RankRow.assemble(ranked, c.newCards, rp, random)
        if (picks.size < p.minCards) return null

        // Each card as EngineRow makes it: its lane by its kind and sources, its 13 features and its reasons at [weights],
        // its seed for the caption, its Provenance bits (a seed of this build with both sources' lists marks it contested).
        val listsOf = edges.lists
        fun sourcesOf(id: String): Int {
            var bits = 0
            for (s in referrers[id].orEmpty()) {
                if (Provenance.both(listsOf[s] ?: 0)) bits = bits or Provenance.CONTESTED
                for (e in edgesBySeed[s].orEmpty()) if (e.songId == id) bits = bits or (e.sources and Provenance.LISTS)
            }
            return bits
        }
        val index = HashMap<String, Int>(c.ids.size * 2)
        for ((i, id) in c.ids.withIndex()) index[id] = i
        fun card(r: Ranked, slot: Int, sampled: Boolean): Card {
            val e = c.pool[r.songId]!!
            val lane = when {
                !r.isNew -> Lane.AGAIN
                RELATED.any { e.from(it) } -> Lane.RELATED
                e.from(Origin.ARTIST_SONGS) -> Lane.ARTIST
                else -> Lane.EXPLORE
            }
            val x = Features.of(r.songId, ctx)
            val seed = if (!r.isNew) null else referrers[r.songId]?.maxByOrNull { stats.seedWeight(it) } ?: c.latest[index.getValue(r.songId)]
            val reasons = if (sampled) listOf("wildcard") + Scorer.reasons(x, weights).take(1) else Scorer.reasons(x, weights)
            return Card(r.songId, lane, r.score, Scorer.p(x, weights, lane, slot, p.columns), x, reasons, seed, sampled,
                if (lane == Lane.RELATED || lane == Lane.EXPLORE) sourcesOf(r.songId) else 0, e.origins)
        }
        val cards = picks.mapIndexed { slot, (r, sampled) -> card(r, slot, sampled) }
        // Survivors, best first, one per version group, for replacements between builds: the forty best the trees scored.
        val taken = picks.mapTo(HashSet()) { it.first.group }
        val pool40 = ranked.sortedWith(compareByDescending<Ranked> { it.score }.thenBy { it.songId }).filter { taken.add(it.group) }.take(40)
            .map { card(it, p.rowSize, false) }
        val shape = EngineRow.shape(p, dial, false, input.chip, Lean.FAMILIAR, c.newCards)
        return BuiltRow(
            cards, seeds, pool40, shape.quotas,
            lean = Lean.FAMILIAR,
            leanPlaced = cards.count { it.lane == Lane.AGAIN },
            leadArtistCap = p.maxPerArtist,
            leadWeight = shape.leadWeight,
            mixShare = c.share,
        )
    }

    /** x_imp of [id], as [Features.of] works it out: the cards of its version shown and passed over lately. */
    fun passedOver(id: String, ctx: Features.Context, groups: VersionGroups, p: EngineParams): Double =
        1 - exp(-(ctx.ignoredByGroup[groups.groupOf(id)] ?: 0) / p.impressionScale)

    /** x_like of [id], as [Features.of] works it out. */
    fun liked(id: String, input: EngineInput): Double = if (input.songs[id]?.liked == true) 1.0 else 0.0
}
