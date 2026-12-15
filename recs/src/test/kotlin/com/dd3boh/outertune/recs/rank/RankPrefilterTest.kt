/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recs.rank

import org.junit.Assert.assertEquals
import org.junit.Test

class RankPrefilterTest {
    private fun row(vararg kv: Pair<String, Double>) = DoubleArray(RankFeatures.NAMES.size).also { x -> for ((k, v) in kv) x[RankFeatures.NAMES.indexOf(k)] = v }

    @Test
    fun `each kind keeps the union of its best few by each criterion, ties in the pool's order`() {
        val f = RankPrefilter.of(intArrayOf(1, 1, 0, 0, 0), intArrayOf(2, 0, 0, 0))
        val rows = listOf(
            row("s_act05" to 3.0, "s_since" to 5.0),      // 0 familiar, the most active
            row("s_act05" to 1.0, "s_since" to 0.0),      // 1 familiar, heard last
            row("s_act05" to 2.0, "s_since" to 2.0),      // 2 familiar, neither
            row("r_vote" to 0.5),                         // 3 new
            row("r_vote" to 0.5),                         // 4 new, tied with 3: the pool's order keeps 3 first
            row("r_vote" to 0.5),                         // 5 new, tied too, beyond the two
            row("r_vote" to 0.9),                         // 6 new, the best
        )
        val isNew = booleanArrayOf(false, false, false, true, true, true, true)
        assertEquals(listOf(0, 1, 3, 6), f.keep(rows, isNew).withIndex().filter { it.value }.map { it.index })
    }

    /** The keep as it was written before the heap: each criterion's songs sorted whole, the first few taken. */
    private fun keptBySorting(f: RankPrefilter, rows: List<DoubleArray>, isNew: BooleanArray, criteria: List<Pair<Boolean, RankPrefilter.Criterion>>): BooleanArray {
        val out = BooleanArray(rows.size)
        for ((kind, c) in criteria) {
            val idx = rows.indices.filter { isNew[it] == kind }
            val v = DoubleArray(rows.size)
            for (i in idx) v[i] = c.value(rows[i])
            idx.sortedWith(compareByDescending<Int> { v[it] }.thenBy { it }).take(c.take).forEach { out[it] = true }
        }
        return out
    }

    @Test
    fun `the heap keeps the very songs sorting them all kept, ties, equal values and odd numbers included`() {
        // 12 Dec 2026, his "make it FASTER": the few hundred best by each criterion are found without sorting the pool.
        val random = kotlin.random.Random(41)
        for (round in 0 until 300) {
            val n = random.nextInt(0, 400)
            val take = random.nextInt(0, 60)
            // Few distinct values, so ties are everywhere; some rounds with signed zeros, infinities and NaN.
            val values = if (round % 3 == 0) doubleArrayOf(0.0, -0.0, 1.0, Double.NaN, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, 0.5)
                else DoubleArray(random.nextInt(1, 8)) { random.nextDouble(-2.0, 2.0) }
            val v = DoubleArray(n) { values[random.nextInt(values.size)] }
            val idx = (0 until n).filter { random.nextInt(4) != 0 }.toIntArray()
            val sorted = idx.sortedWith(compareByDescending<Int> { v[it] }.thenBy { it }).take(take).toSet()
            assertEquals("round $round, $n songs, take $take", sorted, RankPrefilter.best(idx, v, take).toSet())
        }
        // The whole keep: the app's prefilter on random rows, the same songs kept as before.
        val f = RankPrefilter.DUMP
        val criteria = listOf("r_vote", "r_fam_vote", "r_place_vote", "a_plays").zip(intArrayOf(300, 100, 100, 50).toList()).map { (name, take) ->
            true to RankPrefilter.Criterion(name, take) { it[RankFeatures.NAMES.indexOf(name)] }
        } + listOf(
            false to RankPrefilter.Criterion("s_act05", 300) { it[RankFeatures.NAMES.indexOf("s_act05")] },
            false to RankPrefilter.Criterion("recency", 100) { -it[RankFeatures.NAMES.indexOf("s_since")] },
            false to RankPrefilter.Criterion("s_opens_dec", 50) { it[RankFeatures.NAMES.indexOf("s_opens_dec")] },
            false to RankPrefilter.Criterion("what comes next", 50) { x -> listOf("s_next", "s_after_sess", "s_next_sess", "s_open_after_open").sumOf { x[RankFeatures.NAMES.indexOf(it)] } },
            false to RankPrefilter.Criterion("s_plays", 50) { it[RankFeatures.NAMES.indexOf("s_plays")] },
        )
        for (round in 0 until 5) {
            val rows = List(3_000) { DoubleArray(RankFeatures.NAMES.size) { if (random.nextInt(3) == 0) 0.0 else random.nextInt(0, 20) / 4.0 } }
            val isNew = BooleanArray(rows.size) { random.nextInt(4) != 0 }
            assertEquals("round $round", keptBySorting(f, rows, isNew, criteria).toList(), f.keep(rows, isNew).toList())
        }
    }
}
