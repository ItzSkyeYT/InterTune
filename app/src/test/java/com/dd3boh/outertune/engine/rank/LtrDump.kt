/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine.rank

import com.dd3boh.outertune.engine.EngineInput
import com.dd3boh.outertune.engine.LearnedOrder
import com.dd3boh.outertune.recs.CandidatePool
import com.dd3boh.outertune.recs.rank.RankFeatures
import com.dd3boh.outertune.recs.rank.RankPrefilter
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.PrintWriter
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The learned ranker's training data (STEP-LTR.md), written by the crowd judge at its own session starts with
 * `ENGINE_CROWD_LTR_DUMP=<dir>` and `ENGINE_CROWD_LTR_SPLIT=<split.tsv>`, so the trainer reads exactly the features the arm
 * computes from exactly the input every arm gets. Run with ENGINE_CROWD_EVALS unset (every start of every listener) and
 * ENGINE_CROWD_ARMS=none.
 *
 * Which starts: every listener's ten the judge scores (eval 1 in starts.tsv) and every ENGINE_CROWD_LTR_EVERY-th start
 * (default 3). The trainer keeps to the split (ENGINE_CROWD_LTR_SPLIT): it trains on train listeners only, chooses on
 * valid ones, and reads a test listener's ten alone, once, at the end; the test listeners' other starts are there only for
 * the cross-fitted models, each trained without its own fold's listeners. At each start, the candidates
 * [RankPrefilter.DUMP] keeps, with:
 *
 * - feats.f32: their [RankFeatures], float32 little endian, row after row (the features are floats already);
 * - labels.u8: bit 0 the session's first song, bit 1 played in that session, bit 2 played within the week from the start;
 * - kinds.u8: 1 for a new song; songs.i32: the crowd's song id;
 * - starts.tsv: one line a start (see [HEADER]): where its rows are, the song played and whether the candidates, the
 *   pool or neither held it, the new cards the row would hold, and the song's place by each prefilter criterion among all
 *   the candidates of its kind (-1 when it is not a candidate), so tighter prefilters can be judged without dumping again.
 */
class LtrDump(dir: File, splitFile: File, private val every: Int) : Closeable {
    private val split: Map<Int, String> = splitFile.readLines().filter { it.isNotBlank() }.associate { l -> l.split('\t').let { it[0].toInt() to it[1] } }
    private val feats = BufferedOutputStream(FileOutputStream(File(dir.apply { mkdirs() }, "feats.f32")), 1 shl 20)
    private val labels = BufferedOutputStream(FileOutputStream(File(dir, "labels.u8")), 1 shl 16)
    private val kinds = BufferedOutputStream(FileOutputStream(File(dir, "kinds.u8")), 1 shl 16)
    private val songs = BufferedOutputStream(FileOutputStream(File(dir, "songs.i32")), 1 shl 18)
    private val starts = PrintWriter(File(dir, "starts.tsv")).apply { println(HEADER) }
    private val buf = ByteBuffer.allocate(RankFeatures.NAMES.size * 4).order(ByteOrder.LITTLE_ENDIAN)
    private val int = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
    private var rows = 0L
    private var index = 0
    var nanos = 0L
        private set
    val dumped: Int get() = index

    init {
        File(dir, "features.txt").writeText(RankFeatures.NAMES.joinToString("\n") + "\n")
    }

    /** Whether start [j] of a listener's [n] is one of the ten the judge scores (ENGINE_CROWD_EVALS=10 picks them so). */
    private fun isEval(j: Int, n: Int): Boolean = n <= 10 || (0 until 10).any { (it.toLong() * n / 10).toInt() == j }

    /** Listeners an earlier dump already holds whole (ENGINE_CROWD_LTR_SKIP, one id a line), to go on where it stopped. */
    private val skip: Set<Int> = System.getenv("ENGINE_CROWD_LTR_SKIP")?.takeIf { it.isNotBlank() }?.let(::File)?.readLines()
        ?.filter { it.isNotBlank() }?.map { it.trim().toInt() }?.toHashSet().orEmpty()

    /** Whether listener [user]'s start [j] of [n] is one this dump writes, so a run that only dumps can skip the others. */
    fun wants(user: Int, j: Int, n: Int): Boolean = user in split && user !in skip && (isEval(j, n) || j % every == 0)

    /**
     * One start: listener [user]'s [j]th of [n], at [t], whose first song was [target] ([isNew] when never heard before);
     * [song] and [ts] are the listener's plays, [k] the first at or after [t].
     */
    fun add(user: Int, j: Int, n: Int, t: Long, target: Int, isNew: Boolean, input: EngineInput, pool: CandidatePool, song: IntArray, ts: LongArray, k: Int) {
        if (!wants(user, j, n)) return
        val part = split.getValue(user)
        val eval = isEval(j, n)
        val t0 = System.nanoTime()
        val c = LearnedOrder.candidates(input, pool, LtrArm.params)
        val keep = RankPrefilter.DUMP.keep(c.rows, c.isNew)
        // What the listener went on to play: the week from the start, and this session (plays under half an hour apart).
        val week = HashSet<Int>()
        var i = k
        while (i < song.size && ts[i] < t + WEEK_MS) { week += song[i]; i++ }
        val session = HashSet<Int>()
        i = k
        while (i < song.size && (i == k || ts[i] - ts[i - 1] <= GAP_MS)) { session += song[i]; i++ }
        val targetId = "s$target"
        val first = rows
        var targetRow = -1
        for (r in c.ids.indices) {
            if (!keep[r]) continue
            val id = c.ids[r].substring(1).toInt()
            if (c.ids[r] == targetId) targetRow = (rows - first).toInt()
            buf.clear(); for (v in c.rows[r]) buf.putFloat(v.toFloat()); feats.write(buf.array())
            labels.write((if (id == target) 1 else 0) or (if (id in session) 2 else 0) or (if (id in week) 4 else 0))
            kinds.write(if (c.isNew[r]) 1 else 0)
            int.clear(); int.putInt(id); songs.write(int.array())
            rows++
        }
        // The song's place by each criterion among all the candidates of its kind, before the prefilter.
        val at = c.ids.indexOf(targetId)
        val places = if (at < 0) IntArray(9) { -1 } else {
            val kind = c.isNew[at]
            val idx = c.ids.indices.filter { c.isNew[it] == kind }
            CRITERIA.map { (forNew, f) ->
                if (forNew != kind) -1 else {
                    val v = f(c.rows[at])
                    idx.count { f(c.rows[it]) > v || (f(c.rows[it]) == v && it < at) }
                }
            }.toIntArray()
        }
        starts.println(listOf(index, user, part, j, n, if (eval) 1 else 0, t, target, if (isNew) 1 else 0, if (targetId in pool) 1 else 0,
            if (at >= 0) 1 else 0, targetRow, first, rows - first, c.isNew.count { it }, c.isNew.count { !it }, c.newCards).joinToString("\t") + "\t" + places.joinToString("\t"))
        index++
        nanos += System.nanoTime() - t0
    }

    override fun close() {
        feats.close(); labels.close(); kinds.close(); songs.close(); starts.close()
    }

    companion object {
        const val GAP_MS = 30 * 60_000L
        const val WEEK_MS = 7 * 86_400_000L
        private fun col(name: String) = RankFeatures.NAMES.indexOf(name)
        private val NEXT = listOf("s_next", "s_after_sess", "s_next_sess", "s_open_after_open").map(::col)

        /** The prefilter's criteria as [RankPrefilter.DUMP] has them, for the song's places: (for new songs?, value). */
        val CRITERIA: List<Pair<Boolean, (DoubleArray) -> Double>> = listOf(
            false to { x -> x[col("s_act05")] }, false to { x -> -x[col("s_since")] }, false to { x -> x[col("s_opens_dec")] },
            false to { x -> NEXT.sumOf { x[it] } }, false to { x -> x[col("s_plays")] },
            true to { x -> x[col("r_vote")] }, true to { x -> x[col("r_fam_vote")] }, true to { x -> x[col("r_place_vote")] }, true to { x -> x[col("a_plays")] },
        )

        val HEADER = (listOf("start", "user", "split", "j", "n", "eval", "t", "target", "targetNew", "inPool", "inCands", "targetRow",
            "rowFirst", "rowCount", "candNew", "candFam", "newCards") +
            listOf("p_act", "p_recency", "p_opens", "p_next", "p_plays", "p_vote", "p_famvote", "p_placevote", "p_aplays")).joinToString("\t")
    }
}
