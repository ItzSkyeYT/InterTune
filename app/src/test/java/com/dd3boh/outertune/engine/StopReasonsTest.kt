/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class StopReasonsTest {
    private fun best(chosenPos: Int, open: Boolean = false, block: String? = null) = StopReasons.Seen(false, chosenPos, open, false, block)
    private fun drawn(chosenPos: Int, open: Boolean = false, inDraw: Boolean = false, block: String? = null) = StopReasons.Seen(true, chosenPos, open, inDraw, block)

    @Test
    fun `kept out of a best-first pick that would have been its own, it was stopped by that rule`() {
        // Third in its lane: the first two picks took the songs above it; the third, best first, took one below it.
        assertEquals("cap", StopReasons.of(listOf(best(0, open = true), best(1, open = true), best(5, block = "cap")), pos = 2))
        // A pick that took a song above it says nothing against it, even while it was kept out.
        assertEquals("the random half", StopReasons.of(listOf(best(0, block = "column"), drawn(4, open = true, inDraw = true)), pos = 2))
        // A best-first pick with nothing open at all was its own too.
        assertEquals("column", StopReasons.of(listOf(best(0, open = true), best(-1, block = "column")), pos = 1))
    }

    @Test
    fun `open in a draw and not drawn is the random half, kept out of every draw is the rule that kept it out`() {
        assertEquals("the random half", StopReasons.of(listOf(best(0, open = true), drawn(3, open = true, inDraw = true), drawn(2, block = "cap")), pos = 1))
        assertEquals("cap", StopReasons.of(listOf(best(0, open = true), drawn(3, block = "cap"), drawn(4, block = "column")), pos = 1))
        assertEquals("outside the draw", StopReasons.of(listOf(best(0, open = true), drawn(3, open = true, inDraw = false)), pos = 1))
    }

    @Test
    fun `a lane that stopped before its turn, or never picked, says so`() {
        assertEquals("its lane stopped short", StopReasons.of(listOf(best(0, open = true)), pos = 2))
        assertEquals("its lane stopped short", StopReasons.of(emptyList(), pos = 0))
    }
}
