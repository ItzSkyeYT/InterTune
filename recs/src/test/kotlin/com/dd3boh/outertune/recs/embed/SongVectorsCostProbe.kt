/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recs.embed

import org.junit.Assume.assumeTrue
import org.junit.Test
import kotlin.random.Random

/**
 * What learning a phone's vectors costs (STEP-EMB.md), on graphs shaped like a phone's: a listening history of
 * `SONG_VECTORS_COST=<plays>` plays in sessions of about a dozen over a library, and a related list of 20 for every song
 * heard (most of whose songs are heard nowhere else), as the phone holds them. Gated, so the ordinary run skips it;
 * prints, per size, the graph, the time of each step and the memory the step holds.
 */
class SongVectorsCostProbe {
    @Test
    fun cost() {
        val plays = System.getenv("SONG_VECTORS_COST")?.toIntOrNull()
        assumeTrue("SONG_VECTORS_COST not set", plays != null)
        for (n in listOf(plays!! / 8, plays / 2, plays)) {
            val random = Random(n.toLong())
            val library = maxOf(100, n / 8)
            // Heavy-tailed: a few songs played a lot, many a few times.
            fun song() = "h${(library * random.nextDouble() * random.nextDouble()).toInt()}"
            val b = CoListening.Builder()
            var left = n
            while (left > 0) {
                val len = minOf(left, 4 + random.nextInt(16))
                b.session(List(len) { song() })
                left -= len
            }
            val heard = (0 until library).map { "h$it" }
            for (s in heard) b.list(s, List(20) { if (random.nextDouble() < 0.3) song() else "r${random.nextInt(library * 2)}" })
            val t0 = System.nanoTime()
            val g = b.build()
            val t1 = System.nanoTime()
            val runtime = Runtime.getRuntime()
            System.gc()
            val before = runtime.totalMemory() - runtime.freeMemory()
            val v = SongVectors.learn(g)
            val t2 = System.nanoTime()
            val after = runtime.totalMemory() - runtime.freeMemory()
            val ctx = v.context(heard.take(5).mapIndexed { i, id -> id to 1.0 / (1 + i) })!!
            val t3 = System.nanoTime()
            var s = 0.0
            for (id in g.ids) s += ctx.of(id) ?: 0.0
            val t4 = System.nanoTime()
            // What learning holds at once: the two songs x 48 bases of doubles, the links both ways (column, weight, PMI),
            // the vectors as floats.
            val working = (16.0 * 48 * g.size + 40.0 * g.pairs + 4.0 * 32 * g.size) / 1e6
            println(String.format(java.util.Locale.ROOT,
                "%d plays: %d songs, %d links; graph %.0f ms, vectors %.0f ms (%d directions), closeness of every song %.1f ms; working memory about %.0f MB (heap grew %.0f MB), vectors kept %.1f MB (%.3f)",
                n, g.size, g.pairs, (t1 - t0) / 1e6, (t2 - t1) / 1e6, v.dim, (t4 - t3) / 1e6, working, (after - before) / 1e6, 4.0 * v.dim * g.size / 1e6, s))
        }
    }
}
