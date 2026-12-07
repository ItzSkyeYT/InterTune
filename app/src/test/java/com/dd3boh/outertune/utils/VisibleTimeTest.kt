/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import org.junit.Assert.assertEquals
import org.junit.Test

/** How long each card of a row stays on screen (0.13.5's recorder, impression.visibleMs). */
class VisibleTimeTest {
    @Test
    fun `a card's time runs from when it settles in view to when it leaves`() {
        val t = VisibleTime()
        assertEquals(emptyList<TimeShown>(), t.update(7, setOf(0, 1, 2, 3), 1_000))
        // Scrolled on: 0 and 1 leave, 4 and 5 come.
        assertEquals(setOf(TimeShown(7, 0, 4_000), TimeShown(7, 1, 4_000)), t.update(7, setOf(2, 3, 4, 5), 5_000).toSet())
        // Home goes out of sight: every card in view is done.
        assertEquals(
            setOf(TimeShown(7, 2, 9_000), TimeShown(7, 3, 9_000), TimeShown(7, 4, 5_000), TimeShown(7, 5, 5_000)),
            t.close(10_000).toSet(),
        )
        assertEquals(emptyList<TimeShown>(), t.close(11_000))
    }

    @Test
    fun `a card that comes back starts again, and its times add up where they are kept`() {
        val t = VisibleTime()
        t.update(3, setOf(0), 0)
        val first = t.update(3, emptySet(), 2_000)
        t.update(3, setOf(0), 10_000)
        val second = t.close(13_000)
        assertEquals(listOf(TimeShown(3, 0, 2_000)), first)
        assertEquals(listOf(TimeShown(3, 0, 3_000)), second)
    }

    @Test
    fun `a new build ends every card of the one before, whatever slot it shares`() {
        val t = VisibleTime()
        t.update(1, setOf(0, 1), 0)
        // The row rebuilt: slot 0 shows another song of another build.
        assertEquals(setOf(TimeShown(1, 0, 6_000), TimeShown(1, 1, 6_000)), t.update(2, setOf(0), 6_000).toSet())
        assertEquals(listOf(TimeShown(2, 0, 1_000)), t.close(7_000))
    }

    @Test
    fun `no build, or no time, is nothing to keep`() {
        val t = VisibleTime()
        t.update(0, setOf(0, 1), 0)                      // history paused: no build recorded
        assertEquals(emptyList<TimeShown>(), t.close(5_000))
        t.update(4, setOf(0), 5_000)
        assertEquals(emptyList<TimeShown>(), t.update(4, emptySet(), 5_000))
        // A clock that steps back never gives a card less than nothing.
        t.update(4, setOf(1), 9_000)
        assertEquals(emptyList<TimeShown>(), t.close(8_000))
    }
}
