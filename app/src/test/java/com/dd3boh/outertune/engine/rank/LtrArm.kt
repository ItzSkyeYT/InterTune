/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine.rank

import com.dd3boh.outertune.engine.BuiltRow
import com.dd3boh.outertune.engine.Card
import com.dd3boh.outertune.engine.EngineInput
import com.dd3boh.outertune.engine.EngineParams
import com.dd3boh.outertune.engine.Features
import com.dd3boh.outertune.engine.Lane
import com.dd3boh.outertune.engine.Lean
import com.dd3boh.outertune.engine.MixShare
import com.dd3boh.outertune.engine.NewAuto
import com.dd3boh.outertune.engine.PoolSources
import com.dd3boh.outertune.engine.Provenance
import com.dd3boh.outertune.engine.Signals
import com.dd3boh.outertune.engine.VersionGroups
import com.dd3boh.outertune.engine.currentSessionId
import com.dd3boh.outertune.recs.CandidatePool
import com.dd3boh.outertune.recs.Origin
import com.dd3boh.outertune.recs.rank.Played
import com.dd3boh.outertune.recs.rank.RankFeatures
import com.dd3boh.outertune.recs.rank.RankInput
import com.dd3boh.outertune.recs.rank.RankPrefilter
import com.dd3boh.outertune.recs.rank.RankRow
import com.dd3boh.outertune.recs.rank.Ranked
import com.dd3boh.outertune.recs.rank.TreeEnsemble
import java.io.File
import kotlin.random.Random

/**
 * Track B of the 0.14 engine (STEP-LTR.md): the learned ranker's row as a trial arm, built from the same [EngineInput] the
 * judges give every arm. Nothing of it is in the app.
 *
 * The row: the pool ([PoolSources.pool]), behind the build's own rules as [com.dd3boh.outertune.engine.EngineRow] keeps them
 * under Familiar first (nothing of the session under way, nothing heard well in the last [EngineParams.engineFreshHours]);
 * familiar songs are those heard well, new ones those whose version was never heard well, as x_novel counts them; every one
 * gets [RankFeatures], the [RankPrefilter] picks the few hundred the trees score, and [RankRow] lays the row out with the
 * new Auto's number of new cards ([MixShare], the slider in the middle) and its cap of three cards an artist.
 *
 * The arm's name: LTR, then any of +sample (the sampled half, as the engine's assembly draws it), +apart (step 7's new and
 * familiar cards counted apart), +seedcap (the engine's three new cards a seed, a card's seed the latest song heard naming it),
 * +model=<name> (another model file, default [DEFAULT_MODEL]), +serve=<f1.f2.f3.f4.f5/n1.n2.n3.n4>
 * (other prefilter counts: five for familiar songs, four for new ones), +fold (the model of the listener's own fold, see
 * [modelFor]). No commas, so arms stay a comma-separated list.
 */
object LtrArm {
    const val PREFIX = "LTR"
    const val DEFAULT_MODEL = "ltr"

    fun handles(name: String): Boolean = name == PREFIX || name.startsWith("$PREFIX+")

    /** The parameters the row's number of new cards is worked out with: the new Auto's, the slider in the middle. */
    val params: EngineParams = NewAuto.params(EngineParams.DEFAULT, Lean.AUTO, on = true, adventurousness = 50)

    /** Where the exported models are: ENGINE_LTR_MODELS, or the :recs test resources the parity test reads. */
    private val modelDir: File = System.getenv("ENGINE_LTR_MODELS")?.takeIf { it.isNotBlank() }?.let(::File) ?: File("../recs/src/test/resources/rank")
    private val models = HashMap<String, TreeEnsemble>()

    fun model(name: String): TreeEnsemble = synchronized(models) {
        models.getOrPut(name) {
            val m = TreeEnsemble.parse(File(modelDir, "$name.trees").readText())
            check(m.featureNames == RankFeatures.NAMES) { "model $name names other features than RankFeatures" }
            m
        }
    }

    /** One build's candidates: every song of the pool the row may hold, its features, and its kind. */
    class Candidates(val ids: List<String>, val rows: List<DoubleArray>, val isNew: BooleanArray, val artist: List<String?>, val group: List<String>,
                     val pool: CandidatePool, val newCards: Int, val seed: List<String?>)

    /** What the ranker reads of [input]: the listens heard well and to learn from, oldest first. */
    fun rankInput(input: EngineInput, pool: CandidatePool, p: EngineParams = params): RankInput {
        val played = input.listens
            .filter { it.learn && it.startedAt < input.now && Signals.engagement(it, input.songs[it.songId]?.likedAt, p) >= p.justPlayedEngagement }
            .sortedWith(compareBy({ it.startedAt }, { it.endedAt }))
            .map { Played(it.songId, it.startedAt, it.endedAt, it.sessionId, it.tzOffsetMin) }
        return RankInput(input.now, input.tzOffsetMin, played, { input.songs[it]?.artistId }, pool)
    }

    /** Every song of [pool] the row may hold, with its features; [pool] is [PoolSources.pool] of [input] when not given. */
    fun candidates(input: EngineInput, pool: CandidatePool = PoolSources.pool(input, params), p: EngineParams = params): Candidates {
        val groups = VersionGroups(input.songs.values, input.versionLinks)
        val ri = rankInput(input, pool, p)
        val heardWell = ri.played.mapTo(HashSet()) { it.songId }
        val heardWellGroups = heardWell.mapTo(HashSet()) { groups.groupOf(it) }
        // The build's own rules under Familiar first: the session under way and what was heard well in the last hours.
        val excluded = HashSet<String>()
        val justPlayedCut = input.now - p.engineFreshHours * 3_600_000.0
        val session = currentSessionId(input.listens)
        for (l in input.listens) {
            if (l.sessionId == session && input.now - l.endedAt <= p.sessionGapMs) { excluded += groups.groupOf(l.songId); continue }
            if (l.startedAt >= justPlayedCut && Signals.engagement(l, input.songs[l.songId]?.likedAt, p) >= p.justPlayedEngagement) excluded += groups.groupOf(l.songId)
        }
        val features = RankFeatures(ri)
        // The song heard most lately whose related list names a song: its seed, as the engine's cap of three counts it.
        val since = HashMap<String, Int>()
        for ((d, l) in ri.played.asReversed().withIndex()) if (l.songId !in since) since[l.songId] = d
        val ids = ArrayList<String>(); val rows = ArrayList<DoubleArray>(); val isNew = ArrayList<Boolean>(); val artist = ArrayList<String?>(); val group = ArrayList<String>()
        val seed = ArrayList<String?>()
        for (e in pool.all) {
            val g = groups.groupOf(e.songId)
            if (g in excluded) continue
            val new = g !in heardWellGroups
            if (!new && e.songId !in heardWell) continue   // another version of a song heard: neither kind
            ids += e.songId; rows += features.of(e, new); isNew += new; artist += input.songs[e.songId]?.artistId; group += g
            seed += e.places.filter { it.origin in RELATED && it.via != null && it.via in since }.minByOrNull { since.getValue(it.via!!) }?.via
        }
        val newCards = MixShare.newCards(MixShare.of(input, groups, p), p)
        return Candidates(ids, rows, isNew.toBooleanArray(), artist, group, pool, newCards, seed)
    }

    /** The prefilter an arm scores with: +serve=f1.f2.f3.f4.f5/n1.n2.n3.n4, or the trainer's dump's. */
    fun prefilter(name: String): RankPrefilter = name.split('+').firstOrNull { it.startsWith("serve=") }?.removePrefix("serve=")?.split('/')?.let { (f, n) ->
        RankPrefilter.of(f.split('.').map(String::toInt).toIntArray(), n.split('.').map(String::toInt).toIntArray())
    } ?: RankPrefilter.DUMP

    /**
     * The model for a listener under +fold: ENGINE_LTR_FOLDS names a file of listener, fold lines (the trainer's
     * folds.tsv), and the model of fold k is "<model>-fold<k>", trained without that fold's listeners.
     */
    private val folds: Map<String, Int> by lazy {
        System.getenv("ENGINE_LTR_FOLDS")?.takeIf { it.isNotBlank() }?.let(::File)?.readLines()?.filter { it.isNotBlank() }
            ?.associate { l -> l.split('\t').let { it[0] to it[1].toInt() } }.orEmpty()
    }

    fun modelFor(name: String, listener: String?): TreeEnsemble {
        val base = name.split('+').firstOrNull { it.startsWith("model=") }?.removePrefix("model=") ?: DEFAULT_MODEL
        if ("fold" !in name.split('+')) return model(base)
        val fold = folds[listener] ?: error("listener $listener in no fold of ENGINE_LTR_FOLDS")
        return model("$base-fold$fold")
    }

    /** What the learned rows cost, summed over every build since the run began: see [report]. */
    private class Cost { var builds = 0L; var songs = 0L; var scored = 0L; var poolNs = 0L; var featureNs = 0L; var treeNs = 0L; var rowNs = 0L }
    private val costs = LinkedHashMap<String, Cost>()

    /**
     * The judges build every arm of a start from one input and one pool, one arm after another: the candidates and their
     * features are worked out once for them all (they do not depend on the arm), and their cost counted once, under
     * [FEATURES].
     */
    private var lastInput: EngineInput? = null
    private var lastPool: CandidatePool? = null
    private var lastCandidates: Candidates? = null
    private const val FEATURES = "(features, once a start)"

    private fun shared(input: EngineInput, pool: CandidatePool): Candidates = synchronized(costs) {
        lastCandidates?.takeIf { lastInput === input && lastPool === pool } ?: run {
            val t0 = System.nanoTime()
            val c = candidates(input, pool)
            costs.getOrPut(FEATURES) { Cost() }.apply { builds++; songs += c.ids.size; featureNs += System.nanoTime() - t0 }
            lastInput = input; lastPool = pool; lastCandidates = c
            c
        }
    }

    /**
     * A line per arm for the judge's log, a build's time in its parts: the candidates and their features, worked out once
     * a start for every arm ([FEATURES]), then each arm's prefilter and trees and its row. A build of one arm alone costs
     * the features' line plus the arm's.
     */
    fun report(): String? = synchronized(costs) {
        if (costs.isEmpty()) null else costs.entries.joinToString("\n") { (n, c) ->
            val b = maxOf(1L, c.builds).toDouble()
            if (n == FEATURES) "  %s: %d starts, %.0f candidate songs a start, %.1f ms".format(n, c.builds, c.songs / b, c.featureNs / 1e6 / b)
            else "  %s: %d builds; the prefilter and %.0f songs through the trees %.1f ms, the row %.2f ms%s".format(
                n, c.builds, c.scored / b, c.treeNs / 1e6 / b, c.rowNs / 1e6 / b, if (c.poolNs > 0) ", the pool it built %.1f ms".format(c.poolNs / 1e6 / b) else "")
        }
    }

    /** The learned row for [input], built as [name] says, the listener named [listener] for +fold; [model] for the tests. */
    fun build(name: String, input: EngineInput, pool: CandidatePool?, random: Random, listener: String? = null, model: TreeEnsemble? = null): BuiltRow {
        val parts = name.split('+').toSet()
        val model = model ?: modelFor(name, listener)
        val t0 = System.nanoTime()
        val thePool = pool ?: PoolSources.pool(input, params)
        val t1 = System.nanoTime()
        val c = shared(input, thePool)
        val t2 = System.nanoTime()
        val keep = prefilter(name).keep(c.rows, c.isNew)
        val ranked = ArrayList<Ranked>()
        for (i in c.ids.indices) if (keep[i]) ranked += Ranked(c.ids[i], c.artist[i], c.group[i], c.isNew[i], model.score(c.rows[i]), c.seed[i])
        val t3 = System.nanoTime()
        val rp = RankRow.Params(rowSize = params.rowSize, columns = params.columns, maxPerArtist = params.maxPerArtist,
            apart = "apart" in parts, sample = "sample" in parts, temperature = params.temperature, sampleBreadth = params.sampleBreadth,
            maxPerSeed = if ("seedcap" in parts) params.maxPerSeed else null)
        val picks = RankRow.assemble(ranked, c.newCards, rp, random)
        val t4 = System.nanoTime()
        synchronized(costs) {
            costs.getOrPut(name) { Cost() }.apply {
                builds++; songs += c.ids.size; scored += ranked.size; poolNs += t1 - t0; treeNs += t3 - t2; rowNs += t4 - t3
            }
        }
        val cards = picks.map { (r, sampled) ->
            val e = c.pool[r.songId]!!
            val lane = when {
                !r.isNew -> Lane.AGAIN
                RELATED.any { e.from(it) } -> Lane.RELATED
                e.from(Origin.ARTIST_SONGS) -> Lane.ARTIST
                else -> Lane.EXPLORE
            }
            var sources = 0
            for (pl in e.places) sources = sources or when (pl.origin) {
                Origin.YOUTUBE_RELATED -> Provenance.YOUTUBE; Origin.LASTFM_SIMILAR -> Provenance.LASTFM; Origin.LISTENBRAINZ_SIMILAR -> Provenance.LISTENBRAINZ; else -> 0
            }
            Card(r.songId, lane, r.score, 0.0, DoubleArray(Features.COUNT), emptyList(), null, sampled, if (lane == Lane.RELATED) sources else 0, e.origins)
        }
        val quotas = mapOf(Lane.AGAIN to cards.count { it.lane == Lane.AGAIN }, Lane.RELATED to cards.count { it.lane == Lane.RELATED },
            Lane.ARTIST to cards.count { it.lane == Lane.ARTIST }, Lane.EXPLORE to cards.count { it.lane == Lane.EXPLORE }, Lane.REDISCOVER to 0)
        return BuiltRow(cards, emptyList(), emptyList(), quotas, lean = Lean.FAMILIAR)
    }

    private val RELATED = listOf(Origin.YOUTUBE_RELATED, Origin.LASTFM_SIMILAR, Origin.LISTENBRAINZ_SIMILAR)
}
