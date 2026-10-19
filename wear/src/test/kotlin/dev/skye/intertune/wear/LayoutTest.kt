/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear

import androidx.compose.ui.unit.dp
import dev.skye.intertune.wear.ui.clockGapHalf
import dev.skye.intertune.wear.ui.roundEdgeRoom
import dev.skye.intertune.wear.ui.sideMargin
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The numbers the design's pictures were drawn with (experiments/features/wear-os/pictures,
 * render-log.txt), so the code and the pictures cannot drift apart unnoticed.
 */
class LayoutTest {

    @Test
    fun `a list's first row starts where the pictures put it`() {
        // The 41 mm watch: 192 dp, 10 dp margins, a full-width 52 dp row starts 38 dp down.
        assertEquals(10.dp, sideMargin(192.dp))
        assertEquals(38.dp, roundEdgeRoom(192.dp, 172.dp, 52.dp))
        // The 45 mm watch, at 228 dp in the pictures: 12 dp margins, 48 dp down.
        assertEquals(12.dp, sideMargin(228.dp))
        assertEquals(48.dp, roundEdgeRoom(228.dp, 204.dp, 52.dp))
    }

    @Test
    fun `the ring leaves the clock its room, as in the pictures`() {
        // The pictures measured the clock row at 50 degrees on the 41 mm watch and 41 on the 45 mm.
        assertEquals(32f, clockGapHalf(192.dp, 1f), 0.5f)
        assertEquals(27.5f, clockGapHalf(228.dp, 1f), 0.5f)
        // Large text: the clock is capped at 70 degrees, so the gap stops growing.
        assertEquals(42f, clockGapHalf(192.dp, 2f), 0.01f)
    }
}
