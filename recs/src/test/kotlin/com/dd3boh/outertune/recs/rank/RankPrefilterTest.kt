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
}
