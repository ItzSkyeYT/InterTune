/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.watch

import org.junit.Assert.assertEquals
import org.junit.Test

/** The crown's steps as the phone's own volume, and as a receiver's. */
class WatchVolumeTest {

    @Test
    fun `a step of the crown is a step of the phone's music stream, five at most`() {
        assertEquals(1, WatchVolume.streamSteps(1))
        assertEquals(-3, WatchVolume.streamSteps(-3))
        assertEquals(5, WatchVolume.streamSteps(40))
        assertEquals(-5, WatchVolume.streamSteps(-40))
        assertEquals(0, WatchVolume.streamSteps(0))
    }

    @Test
    fun `a receiver moves five in a hundred a step, as the phone's keys move it, never past its ends`() {
        assertEquals(55, WatchVolume.remoteLevel(50, 1))
        assertEquals(35, WatchVolume.remoteLevel(50, -3))
        assertEquals(100, WatchVolume.remoteLevel(98, 2))
        assertEquals(0, WatchVolume.remoteLevel(4, -1))
        // A crown flung round moves it no more than five steps.
        assertEquals(75, WatchVolume.remoteLevel(50, 30))
    }
}
