/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import com.dd3boh.outertune.utils.LoudnessPacing.Turn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pace of the loudness repair's extra clients, on a clock the test moves. */
class LoudnessPacingTest {

    private val gap = LoudnessPacing.GAP_MS
    private val minute = LoudnessPacing.MINUTE_MS

    /** Asks for a turn at [at] and, told to wait, asks again when told, as LoudnessRepair does; returns when it went, or null for Stop. */
    private fun LoudnessPacing.goAt(at: Long, extra: Boolean = true, refused: Boolean = false): Long? {
        var now = at
        while (true) {
            when (val turn = turn(now, extra, refused)) {
                Turn.Go -> return now
                Turn.Stop -> return null
                is Turn.Wait -> {
                    assertTrue(turn.ms > 0)
                    now += turn.ms
                }
            }
        }
    }

    @Test
    fun `a song's first request always goes at once`() {
        val pacing = LoudnessPacing(perRun = 0)
        // VISIONOS answering every song: a batch keeps the repair's own pace, nothing held.
        for (song in 0 until 500) {
            val at = song * 350L
            assertEquals(at, pacing.goAt(at, extra = false))
        }
        // Even with the network refused and the run's extra requests spent: whether it goes is the repair's to say.
        assertEquals(Turn.Go, pacing.turn(1_000_000L, extra = false, refused = true))
    }

    @Test
    fun `an extra client waits a second after the request before it`() {
        val pacing = LoudnessPacing()
        pacing.goAt(0L, extra = false)
        // VISIONOS refused in 300 ms: the next client goes a second after VISIONOS did, not at once.
        assertEquals(Turn.Wait(gap - 300L), pacing.turn(300L, extra = true, refused = false))
        assertEquals(gap, pacing.goAt(300L))
        // And the one after it a second later again.
        assertEquals(2 * gap, pacing.goAt(gap + 50L))
        // A slow answer has already waited long enough.
        assertEquals(10 * gap, pacing.goAt(10 * gap))
    }

    @Test
    fun `no more extra requests in any minute than the cap, however many songs need them`() {
        val pacing = LoudnessPacing()
        val sent = mutableListOf<Long>()
        var now = 0L
        // Every song turned away by VISIONOS: three extra clients each, for twenty minutes of songs.
        while (now < 20 * minute) {
            now = pacing.goAt(now, extra = false)!! + 300L
            repeat(3) {
                val at = pacing.goAt(now) ?: return@repeat
                sent += at
                now = at + 300L
            }
            now += 350L
        }
        assertTrue(sent.size > LoudnessPacing.PER_MINUTE)
        for (start in sent) {
            val inMinute = sent.count { it >= start && it < start + minute }
            assertTrue("$inMinute extra requests in the minute from $start", inMinute <= LoudnessPacing.PER_MINUTE)
        }
        // And each a second or more after the one before.
        assertTrue(sent.zipWithNext().all { (a, b) -> b - a >= gap })
    }

    @Test
    fun `a run asks at most so many extra clients, and the next run starts again`() {
        val pacing = LoudnessPacing(gapMs = 0L, perMinute = 1_000, perRun = 5)
        var now = 0L
        repeat(5) { assertEquals(now, pacing.goAt(now)); now += 10L }
        assertEquals(Turn.Stop, pacing.turn(now, extra = true, refused = false))
        assertEquals(5, pacing.extrasThisRun)
        // VISIONOS is still asked for the rest of the run, and is no extra request.
        assertEquals(Turn.Go, pacing.turn(now, extra = false, refused = false))
        assertEquals(5, pacing.extrasThisRun)
        pacing.newRun()
        assertEquals(0, pacing.extrasThisRun)
        assertEquals(Turn.Go, pacing.turn(now + 10L, extra = true, refused = false))
        assertEquals(1, pacing.extrasThisRun)
    }

    @Test
    fun `no extra client while YouTube refuses the network`() {
        val pacing = LoudnessPacing()
        pacing.goAt(0L, extra = false, refused = true)
        assertEquals(Turn.Stop, pacing.turn(5 * gap, extra = true, refused = true))
        // Once it answers again, they are asked.
        assertEquals(Turn.Go, pacing.turn(6 * gap, extra = true, refused = false))
    }

    @Test
    fun `the cap is a minute whether or not a new run began`() {
        val pacing = LoudnessPacing(gapMs = 0L, perMinute = 2, perRun = 100)
        assertEquals(0L, pacing.goAt(0L))
        assertEquals(1L, pacing.goAt(1L))
        pacing.newRun()
        // Stopped and started again at once: the third extra request still waits for the first to be a minute old.
        assertEquals(Turn.Wait(minute - 2L), pacing.turn(2L, extra = true, refused = false))
        assertEquals(minute, pacing.goAt(2L))
    }
}
