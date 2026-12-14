/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.podcasts

import com.dd3boh.outertune.db.entities.EpisodeEntity
import com.dd3boh.outertune.podcasts.EpisodeProgress.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every rule of an episode's place (Unreleased.PODCASTS): where it carries on, when it is played, what its row says. */
class EpisodeProgressTest {

    private val min = 60_000L

    private fun place(at: Long, length: Long = 40 * min, playedAt: Long? = null) =
        EpisodeEntity(id = "ep", showId = "PLshow", positionMs = at, durationMs = length, playedAt = playedAt, heardAt = 1L)

    @Test
    fun `an episode carries on where it stopped`() {
        assertEquals(12 * min, EpisodeProgress.resumeAt(place(12 * min), playerAtMs = 0L))
        // The player a second in, as it is when a queue starts: still carried on.
        assertEquals(12 * min, EpisodeProgress.resumeAt(place(12 * min), playerAtMs = 1_000L))
    }

    @Test
    fun `nowhere to carry on from with no place, once played, after a glance, or near the end`() {
        assertNull(EpisodeProgress.resumeAt(null, 0L))
        assertNull(EpisodeProgress.resumeAt(place(12 * min, playedAt = 5L), 0L))
        assertNull(EpisodeProgress.resumeAt(place(4_999L), 0L))
        assertEquals(5_000L, EpisodeProgress.resumeAt(place(5_000L), 0L))
        assertNull(EpisodeProgress.resumeAt(place(40 * min - 30_000L), 0L))
        assertEquals(40 * min - 30_001L, EpisodeProgress.resumeAt(place(40 * min - 30_001L), 0L))
        // A length not known yet: only the start is checked.
        assertEquals(12 * min, EpisodeProgress.resumeAt(place(12 * min, length = 0L), 0L))
    }

    @Test
    fun `a queue put back at its own place is left there`() {
        assertNull(EpisodeProgress.resumeAt(place(12 * min), playerAtMs = 2_001L))
        assertEquals(12 * min, EpisodeProgress.resumeAt(place(12 * min), playerAtMs = 2_000L))
    }

    @Test
    fun `played at its end or with 30 seconds or less left`() {
        assertTrue(EpisodeProgress.isPlayed(0L, 40 * min, ended = true))
        assertTrue(EpisodeProgress.isPlayed(40 * min - 30_000L, 40 * min, ended = false))
        assertFalse(EpisodeProgress.isPlayed(40 * min - 30_001L, 40 * min, ended = false))
        // Not known how long it is: only its end says.
        assertFalse(EpisodeProgress.isPlayed(40 * min, 0L, ended = false))
    }

    @Test
    fun `a play writes its place, and played goes back to the top`() {
        val heard = EpisodeProgress.heard("ep", null, "PLshow", 12 * min, 40 * min, ended = false, now = 100L)
        assertEquals(EpisodeEntity("ep", "PLshow", 12 * min, 40 * min, null, 100L), heard)
        val done = EpisodeProgress.heard("ep", heard, null, 39 * min + 40_000L, 40 * min, ended = false, now = 200L)
        assertEquals(EpisodeEntity("ep", "PLshow", 0L, 40 * min, 200L, 200L), done)
        // Heard again, it is in progress again.
        val again = EpisodeProgress.heard("ep", done, null, 2 * min, 0L, ended = false, now = 300L)
        assertEquals(EpisodeEntity("ep", "PLshow", 2 * min, 40 * min, null, 300L), again)
        // Run to its end, as the player says, whatever the position read.
        assertEquals(400L, EpisodeProgress.heard("ep", again, null, 0L, 40 * min, ended = true, now = 400L).playedAt)
    }

    @Test
    fun `a mark makes it played or unplayed, from the top either way`() {
        val started = place(12 * min)
        assertEquals(EpisodeEntity("ep", "PLshow", 0L, 40 * min, 50L, 50L), EpisodeProgress.marked("ep", started, null, played = true, now = 50L))
        assertEquals(EpisodeEntity("ep", "PLshow", 0L, 40 * min, null, 60L), EpisodeProgress.marked("ep", place(0L, playedAt = 5L), null, played = false, now = 60L))
        // Never played here: a mark makes its row.
        assertEquals(EpisodeEntity("new", "PLother", 0L, 0L, 70L, 70L), EpisodeProgress.marked("new", null, "PLother", played = true, now = 70L))
    }

    @Test
    fun `a mark made during a play wins over that play's later writes`() {
        assertTrue(EpisodeProgress.playWrites(playStartedAt = 1_000L, markedAt = null))
        assertFalse(EpisodeProgress.playWrites(playStartedAt = 1_000L, markedAt = 5_000L))
        // A play started after the mark writes as ever.
        assertTrue(EpisodeProgress.playWrites(playStartedAt = 6_000L, markedAt = 5_000L))
    }

    @Test
    fun `the time left is rounded up to the minute`() {
        // 12 min 1 s left.
        assertEquals(13, EpisodeProgress.minutesLeft(27 * min + 59_000L, 40 * min))
        assertEquals(14, EpisodeProgress.minutesLeft(27 * min - 1_000L, 40 * min))
        assertEquals(13, EpisodeProgress.minutesLeft(27 * min, 40 * min))
        assertEquals(1, EpisodeProgress.minutesLeft(40 * min - 10_000L, 40 * min))
        assertEquals(1, EpisodeProgress.minutesLeft(40 * min, 40 * min))
        assertEquals(1 to 16, EpisodeProgress.hoursAndMinutes(76))
        assertEquals(0 to 24, EpisodeProgress.hoursAndMinutes(24))
    }

    @Test
    fun `a row is new, started with its time left and bar, or played`() {
        assertEquals(State.New, EpisodeProgress.state(null))
        assertEquals(State.New, EpisodeProgress.state(place(3_000L)))
        assertEquals(State.Played, EpisodeProgress.state(place(0L, playedAt = 9L)))
        assertEquals(State.Started(30, 0.25f), EpisodeProgress.state(place(10 * min)))
        assertEquals(State.Started(null, null), EpisodeProgress.state(place(10 * min, length = 0L)))
    }
}
