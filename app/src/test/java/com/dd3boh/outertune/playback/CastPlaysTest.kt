/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import androidx.media3.common.Player
import com.dd3boh.outertune.constants.EndReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A cast play's listen (0.13.5): how it ended, where, how long it was heard, and whether it counts, by the rules a play
 * on the phone is written by.
 */
class CastPlaysTest {
    @Test
    fun `a cast play ends as the change that left it says, as a play on the phone does`() {
        assertEquals(EndReason.ENDED, CastPlays.endReason(Player.MEDIA_ITEM_TRANSITION_REASON_AUTO, failed = false))
        assertEquals(EndReason.ENDED, CastPlays.endReason(Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT, failed = false))
        assertEquals(EndReason.SKIPPED, CastPlays.endReason(Player.MEDIA_ITEM_TRANSITION_REASON_SEEK, failed = false))
        assertEquals(EndReason.REPLACED, CastPlays.endReason(Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED, failed = false))
        // The cast ending under it, or the receiver stopped: a stop.
        assertEquals(EndReason.STOPPED, CastPlays.endReason(null, failed = false))
        // A song the receiver could not play ended in that error, however it was left, unless it ran out.
        assertEquals(EndReason.ERROR, CastPlays.endReason(Player.MEDIA_ITEM_TRANSITION_REASON_SEEK, failed = true))
        assertEquals(EndReason.ERROR, CastPlays.endReason(null, failed = true))
        assertEquals(EndReason.ENDED, CastPlays.endReason(Player.MEDIA_ITEM_TRANSITION_REASON_AUTO, failed = true))
    }

    @Test
    fun `it ended where the change said, else where the receiver is, else where it was last seen`() {
        assertEquals(180_000L, CastPlays.endPosition(leftAtMs = 180_000, positionNowMs = 0, lastSeenMs = 175_000))
        assertEquals(90_000L, CastPlays.endPosition(leftAtMs = null, positionNowMs = 90_000, lastSeenMs = 85_000))
        assertEquals(85_000L, CastPlays.endPosition(leftAtMs = null, positionNowMs = null, lastSeenMs = 85_000))
    }

    @Test
    fun `it counts past Minimum playback duration, held between 1 and 99 percent`() {
        assertTrue(CastPlays.counted(0.30f, 30))
        assertFalse(CastPlays.counted(0.29f, 30))
        assertFalse(CastPlays.counted(-1f, 30))     // a length never learned
        assertTrue(CastPlays.counted(0.99f, 100))   // 100% means 99%, as on the phone
        assertTrue(CastPlays.counted(0.01f, 0))     // and 0% one percent: a play that never sounded is not one
        assertFalse(CastPlays.counted(0.005f, 0))
    }

    @Test
    fun `the time heard is the forward distance the receiver moved, a seek's jump left out`() {
        // As the service counts it: started at 1:00, seen every few seconds, a seek forward from 1:30 to 2:30, left at 2:40.
        var played = 0L
        var last = 60_000L
        fun tick(at: Long) { played = ListenProgress.accumulate(played, last, at); last = at }
        tick(65_000); tick(70_000); tick(90_000)
        played = ListenProgress.creditBeforeSeek(true, played, last, 90_000); last = 150_000
        tick(155_000)
        val end = CastPlays.endPosition(leftAtMs = 160_000, positionNowMs = null, lastSeenMs = last)
        tick(end)
        assertEquals(40_000L, played)
        // And a pause, seen many times at one place, adds nothing.
        repeat(10) { tick(160_000) }
        assertEquals(40_000L, played)
    }

    @Test
    fun `the row learns the time heard once a minute, as a play on the phone's does`() {
        assertEquals(60_000L, CastPlays.TICK_MS * CastPlays.TICKS_A_CHECKPOINT)
    }
}
