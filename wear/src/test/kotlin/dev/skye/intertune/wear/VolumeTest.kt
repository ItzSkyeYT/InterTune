/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear

import dev.skye.intertune.wear.ui.volumeRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The phone's volume as the watch sets it. A NowPlaying without volumeMax reads it as 0, and a
 * phone casting to a device that keeps its own volume has no range to give; Material's Stepper
 * throws on a range with fewer than no steps between its ends, so such a range must never reach it.
 */
class VolumeTest {

    /** How Material's Stepper counts the steps between the ends of its range. */
    private fun stepsBetween(range: IntProgression) = (range.last - range.first) / range.step - 1

    @Test
    fun `no range from the phone means no volume control on the watch`() {
        assertNull(volumeRange(0))
        assertNull(volumeRange(-1))
        // What the volume screen was given before: 0..0, with -1 steps, which the Stepper refuses.
        assertEquals(-1, stepsBetween(0..0))
    }

    @Test
    fun `every range the watch uses has steps the stepper accepts`() {
        assertEquals(0..15, volumeRange(15))
        for (top in 1..100) assertTrue("0..$top", stepsBetween(volumeRange(top)!!) >= 0)
    }
}
