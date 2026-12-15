/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.ZoneId
import java.time.ZonedDateTime

/** Wake up to music (#435): when the music comes back, and when it stays quiet. */
class WakeUpRulesTest {
    private val paris = ZoneId.of("Europe/Paris")
    private val seven = 7 * 60
    private fun at(month: Int, day: Int, hour: Int, minute: Int = 0) = ZonedDateTime.of(2026, month, day, hour, minute, 0, 0, paris)
    private fun ms(t: ZonedDateTime) = t.toInstant().toEpochMilli()
    private val minute = 60_000L

    @Test
    fun `stopped at night, the music comes back at the wake time the next morning`() {
        assertEquals(at(12, 14, 7), WakeUp.nextWake(at(12, 13, 23, 31), seven))
        // Stopped after midnight: the same morning.
        assertEquals(at(12, 14, 7), WakeUp.nextWake(at(12, 14, 1, 10), seven))
        // Stopped a moment before: still that morning, a minute later.
        assertEquals(at(12, 14, 7), WakeUp.nextWake(at(12, 14, 6, 59), seven))
        // Stopped at the wake time itself or after: the next day.
        assertEquals(at(12, 15, 7), WakeUp.nextWake(at(12, 14, 7, 0), seven))
        assertEquals(at(12, 15, 7), WakeUp.nextWake(at(12, 14, 15, 0), seven))
    }

    @Test
    fun `on the nights the clocks change it is the wake time on the clock face`() {
        // Clocks go forward on 29 Mar 2026 at 02:00: the night is an hour shorter, the music still comes at 07:00.
        val spring = WakeUp.nextWake(at(3, 28, 23, 30), seven)
        assertEquals(at(3, 29, 7), spring)
        assertEquals(Duration.ofHours(6).plusMinutes(30), Duration.between(at(3, 28, 23, 30), spring))
        // Back on 25 Oct 2026 at 03:00: an hour longer.
        val autumn = WakeUp.nextWake(at(10, 24, 23, 30), seven)
        assertEquals(at(10, 25, 7), autumn)
        assertEquals(Duration.ofHours(8).plusMinutes(30), Duration.between(at(10, 24, 23, 30), autumn))
    }

    @Test
    fun `a stored time is kept to a time of day, and nothing stored means seven`() {
        assertEquals(seven, WakeUp.timeOf(null))
        assertEquals(6 * 60 + 30, WakeUp.timeOf(6 * 60 + 30))
        assertEquals(30, WakeUp.timeOf(24 * 60 + 30))
        assertEquals(23 * 60, WakeUp.timeOf(-60))
    }

    @Test
    fun `an alarm on time plays, and only the wake-up armed`() {
        val armed = ms(at(12, 14, 7))
        assertEquals(WakeUp.Verdict.PLAY, WakeUp.onAlarm(armed, armed, armed, switchOn = true))
        assertEquals(WakeUp.Verdict.PLAY, WakeUp.onAlarm(armed, armed, armed + 14 * minute, switchOn = true))
        // The switch turned off since: nothing.
        assertEquals(WakeUp.Verdict.OFF, WakeUp.onAlarm(armed, armed, armed, switchOn = false))
        // Disarmed by music put on in the night, or armed again for another time since: nothing.
        assertEquals(WakeUp.Verdict.NOT_ARMED, WakeUp.onAlarm(WakeUp.NONE, armed, armed, switchOn = true))
        assertEquals(WakeUp.Verdict.NOT_ARMED, WakeUp.onAlarm(armed + 24 * 60 * minute, armed, armed, switchOn = true))
    }

    @Test
    fun `music never starts long after its time, and an alarm far too early is set again`() {
        val armed = ms(at(12, 14, 7))
        // The phone was off at 07:00 and comes back at noon: no music at noon.
        assertEquals(WakeUp.Verdict.LATE, WakeUp.onAlarm(armed, armed, ms(at(12, 14, 12)), switchOn = true))
        assertEquals(WakeUp.Verdict.LATE, WakeUp.onAlarm(armed, armed, armed + 16 * minute, switchOn = true))
        // The clock was put forward in the night and the alarm went off at 05:00: armed again for 07:00.
        assertEquals(WakeUp.Verdict.EARLY, WakeUp.onAlarm(armed, armed, ms(at(12, 14, 5)), switchOn = true))
        assertEquals(WakeUp.Verdict.PLAY, WakeUp.onAlarm(armed, armed, armed - 30_000L, switchOn = true))
    }

    @Test
    fun `music put on by hand in the night disarms it, and nothing armed is nothing to disarm`() {
        val armed = ms(at(12, 14, 7))
        assertTrue(WakeUp.disarmedBy(armed, ms(at(12, 14, 3))))
        // Music at the wake time or after it is a morning like any other.
        assertFalse(WakeUp.disarmedBy(armed, armed))
        assertFalse(WakeUp.disarmedBy(armed, armed + minute))
        // The wake-up's own start: the alarm has cleared what was armed by then.
        assertFalse(WakeUp.disarmedBy(WakeUp.NONE, ms(at(12, 14, 3))))
    }

    @Test
    fun `with no internet a song on the phone plays, the one it stopped in first`() {
        val none = List(5) { false }
        fun on(vararg places: Int) = List(5) { it in places }
        // The song it stopped in is whole on the phone: it goes on there, whatever else is.
        assertEquals(2, WakeUp.offlineStart(on(0, 2, 4), at = 2))
        // Else the next one that is, in the order the queue plays, not the nearest behind.
        assertEquals(4, WakeUp.offlineStart(on(1, 4), at = 2))
        // Nothing further on: one already heard, from the queue's beginning.
        assertEquals(0, WakeUp.offlineStart(on(0, 1), at = 2))
        assertEquals(null, WakeUp.offlineStart(none, at = 2))
        // An empty queue, or a place the player does not know: never a crash at seven in the morning.
        assertEquals(null, WakeUp.offlineStart(emptyList(), at = -1))
        assertEquals(3, WakeUp.offlineStart(on(3), at = -1))
        assertEquals(3, WakeUp.offlineStart(on(3), at = 9))
    }

    @Test
    fun `the music comes up from silence to its own volume in a minute`() {
        assertEquals(0f, WakeUp.fadeIn(0L), 0f)
        assertEquals(0.5f, WakeUp.fadeIn(30_000L), 0.001f)
        assertEquals(1f, WakeUp.fadeIn(WakeUp.FADE_IN_MS), 0f)
        // A clock that jumps never leaves the music silent or louder than it is set.
        assertEquals(0f, WakeUp.fadeIn(-5L), 0f)
        assertEquals(1f, WakeUp.fadeIn(10 * minute), 0f)
    }

    @Test
    fun `after a restart the wake-up is set again, unless its time has long gone`() {
        val armed = ms(at(12, 14, 7))
        assertTrue(WakeUp.atBoot(armed, ms(at(12, 14, 2)), switchOn = true))
        // Restarted just after the wake time: still played, a few minutes late.
        assertTrue(WakeUp.atBoot(armed, armed + 5 * minute, switchOn = true))
        assertFalse(WakeUp.atBoot(armed, ms(at(12, 14, 9)), switchOn = true))
        assertFalse(WakeUp.atBoot(armed, ms(at(12, 14, 2)), switchOn = false))
        assertFalse(WakeUp.atBoot(WakeUp.NONE, ms(at(12, 14, 2)), switchOn = true))
    }
}
