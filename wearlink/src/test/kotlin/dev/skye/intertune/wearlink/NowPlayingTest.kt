/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wearlink

import org.junit.Assert.assertEquals
import org.junit.Test

/** The watch runs the song's clock itself between the phone's messages. */
class NowPlayingTest {

    private val song = Item(Ref(Ref.Kind.SONG, "s"), "Glass Harbour", "Lumen Coast")

    @Test
    fun `a paused song stays where it is`() {
        val paused = NowPlaying(song, playing = false, positionMs = 102_000, positionAgeMs = 300, durationMs = 238_000)
        assertEquals(102_000, paused.positionAt(5_000))
    }

    @Test
    fun `a playing song moves on from when the phone read it`() {
        val playing = NowPlaying(song, playing = true, positionMs = 102_000, positionAgeMs = 250, durationMs = 238_000)
        assertEquals(102_250, playing.positionAt(0))
        assertEquals(103_250, playing.positionAt(1_000))
    }

    @Test
    fun `at another speed the clock runs at that speed`() {
        val fast = NowPlaying(song, playing = true, positionMs = 10_000, durationMs = 238_000, speed = 1.5f)
        assertEquals(13_000, fast.positionAt(2_000))
    }

    @Test
    fun `the clock never runs outside the song`() {
        val nearEnd = NowPlaying(song, playing = true, positionMs = 237_000, durationMs = 238_000)
        assertEquals(238_000, nearEnd.positionAt(60_000))
        // A clock that went backwards on the watch does not move the song back.
        assertEquals(237_000, nearEnd.positionAt(-5_000))
    }
}
