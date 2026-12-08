/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine.rank

import com.dd3boh.outertune.engine.BuiltRow
import com.dd3boh.outertune.engine.EngineInput
import com.dd3boh.outertune.engine.EngineParams
import com.dd3boh.outertune.engine.EngineRow
import com.dd3boh.outertune.engine.LearnedOrder
import com.dd3boh.outertune.engine.Lean
import com.dd3boh.outertune.engine.NewAuto
import com.dd3boh.outertune.engine.PoolSources
import com.dd3boh.outertune.engine.Weights
import com.dd3boh.outertune.recs.CandidatePool
import com.dd3boh.outertune.recs.rank.RankFeatures
import com.dd3boh.outertune.recs.rank.RankPrefilter
import com.dd3boh.outertune.recs.rank.TreeEnsemble
import java.io.File
import kotlin.random.Random

/**
 * Track B of the 0.14 engine (STEP-LTR.md): the learned ranker's row as a trial arm, built from the same [EngineInput] the
 * judges give every arm, by the app's own [LearnedOrder] (since the wiring of 4 Dec 2026; before it, this file held its
 * own copy, which the crowd judged as runs/ltr-judge1).
 *
 * The arm's name: LTR, then any of +apart (step 7's new and familiar cards counted apart; the new Auto's), +sample (the
 * sampled half, as the engine's assembly draws it), +seedcap (the engine's three new cards a seed, a card's seed the
 * latest song heard naming it), +noterms (without the passed-over and like terms), +model=<name> (another model file,
 * default [DEFAULT_MODEL]), +serve=<f1.f2.f3.f4.f5/n1.n2.n3.n4> (other prefilter counts: five for familiar songs, four for
 * new ones), +fold (the model of the listener's own fold, see [modelFor]). No commas, so arms stay a comma-separated list.
 * A row too short to show is EngineRow's, as in the app.
 */
object LtrArm {
    const val PREFIX = "LTR"
    const val DEFAULT_MODEL = "ltr"

    fun handles(name: String): Boolean = name == PREFIX || name.startsWith("$PREFIX+")

    /** The new Auto's parameters, the slider in the middle: the row's share of new cards, its caps, the learned order. */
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

    /** The shipped model, the app's asset (LearnedOrder.ASSET), read from the app module's sources as the tests run there. */
    val shipped: TreeEnsemble by lazy {
        val f = listOf(File("src/main/assets/${LearnedOrder.ASSET}"), File("app/src/main/assets/${LearnedOrder.ASSET}")).first { it.isFile }
        checkNotNull(LearnedOrder.read(f.readText())) { "the shipped model ${f.path} cannot be read" }
    }

    /** The prefilter an arm scores with: +serve=f1.f2.f3.f4.f5/n1.n2.n3.n4, or the trainer's dump's, which the app keeps. */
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
    private class Cost { var builds = 0L; var songs = 0L; var ns = 0L }
    private val costs = LinkedHashMap<String, Cost>()

    /**
     * The judges build every arm of a start from one input and one pool, one arm after another: the candidates and their
     * features are worked out once for them all (they do not depend on the arm), and their cost counted once, under
     * [FEATURES].
     */
    private var lastInput: EngineInput? = null
    private var lastPool: CandidatePool? = null
    private var lastCandidates: LearnedOrder.Candidates? = null
    private const val FEATURES = "(features, once a start)"

    private fun shared(input: EngineInput, pool: CandidatePool): LearnedOrder.Candidates = synchronized(costs) {
        lastCandidates?.takeIf { lastInput === input && lastPool === pool } ?: run {
            val t0 = System.nanoTime()
            val c = LearnedOrder.candidates(input, pool, params)
            costs.getOrPut(FEATURES) { Cost() }.apply { builds++; songs += c.ids.size; ns += System.nanoTime() - t0 }
            lastInput = input; lastPool = pool; lastCandidates = c
            c
        }
    }

    /**
     * A line per arm for the judge's log: the candidates and their features, worked out once a start for every arm
     * ([FEATURES]), then each arm's own part (its seeds, the prefilter, the trees and the terms, the row, its cards'
     * features). A build of one arm alone costs the features' line plus the arm's.
     */
    fun report(): String? = synchronized(costs) {
        if (costs.isEmpty()) null else costs.entries.joinToString("\n") { (n, c) ->
            val b = maxOf(1L, c.builds).toDouble()
            if (n == FEATURES) "  %s: %d starts, %.0f candidate songs a start, %.1f ms".format(n, c.builds, c.songs / b, c.ns / 1e6 / b)
            else "  %s: %d builds; the rest of a build (seeds, prefilter, trees and terms, row, cards) %.1f ms".format(n, c.builds, c.ns / 1e6 / b)
        }
    }

    /**
     * The learned row for [input], built as [name] says, the listener named [listener] for +fold; [model] and [weights]
     * for the tests (the judges' are the priors, as every other arm's).
     */
    fun build(name: String, input: EngineInput, pool: CandidatePool?, random: Random, listener: String? = null, model: TreeEnsemble? = null,
              weights: Weights = Weights.PRIORS): BuiltRow {
        val parts = name.split('+').toSet()
        val m = model ?: modelFor(name, listener)
        val p = params.copy(newApart = "apart" in parts)
        val thePool = pool ?: PoolSources.pool(input, p)
        val c = shared(input, thePool)
        val t0 = System.nanoTime()
        val options = LearnedOrder.Options(prefilter(name), sample = "sample" in parts, maxPerSeed = if ("seedcap" in parts) params.maxPerSeed else null,
            terms = "noterms" !in parts)
        val row = LearnedOrder.build(input, weights, p, 0.5, random, m, thePool, c, options)
            ?: EngineRow.build(input, weights, p, 0.5, false, random, null, Lean.FAMILIAR)
        synchronized(costs) { costs.getOrPut(name) { Cost() }.apply { builds++; ns += System.nanoTime() - t0 } }
        return row
    }
}
