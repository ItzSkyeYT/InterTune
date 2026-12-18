/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * media3's play-time counter reporting one play twice, told apart from a play of its own, with the numbers of the room
 * walks of 17 Dec 2026 (experiments/features/room-plays/proof-1217): I Want It That Way, 219 s long, reported twice with
 * the same ratio each time, 0.16081278 (35.2 s) in run 1 and 0.46163014 (101.1 s) in run 3.
 */
class DoubleReportsTest {
    private val iWantItThatWay = "4fndeDfaWCg"

    @Test
    fun `the same time heard a moment later is the same play reported again`() {
        val reports = DoubleReports()
        assertFalse(reports.repeats(iWantItThatWay, 101_097, at = 3_000_000))
        assertTrue(reports.repeats(iWantItThatWay, 101_097, at = 3_000_008))
        // A third session of it would be the same play again too.
        assertTrue(reports.repeats(iWantItThatWay, 101_097, at = 3_000_020))
    }

    @Test
    fun `two sessions stamped by their own events, milliseconds apart, are still one play`() {
        val reports = DoubleReports()
        assertFalse(reports.repeats(iWantItThatWay, 35_218, at = 1_000))
        assertTrue(reports.repeats(iWantItThatWay, 35_218 + 40, at = 1_019))
    }

    @Test
    fun `the song heard again is a play of its own`() {
        // Repeat one, or the song chosen again: its report comes a whole play after the last one's.
        val reports = DoubleReports()
        assertFalse(reports.repeats(iWantItThatWay, 219_000, at = 0))
        assertFalse(reports.repeats(iWantItThatWay, 219_000, at = 219_500))
        assertFalse(reports.repeats(iWantItThatWay, 30_000, at = 250_000))
    }

    @Test
    fun `another time heard is another play`() {
        // A session left open after its song (PlayBook.heardMs) is closed with more time than the play's own: not this.
        val reports = DoubleReports()
        assertFalse(reports.repeats(iWantItThatWay, 101_097, at = 0))
        assertFalse(reports.repeats(iWantItThatWay, 149_000, at = 5))
    }

    @Test
    fun `another song is never the one before`() {
        val reports = DoubleReports()
        assertFalse(reports.repeats(iWantItThatWay, 47_700, at = 0))
        assertFalse(reports.repeats("SlPhMPnQ58k", 47_700, at = 1))
    }

    @Test
    fun `a song's report is found again past another song's`() {
        // Run 1 joined a new room with the song playing: its two reports, and the song only loaded ahead in between.
        val reports = DoubleReports()
        assertFalse(reports.repeats(iWantItThatWay, 35_218, at = 0))
        assertFalse(reports.repeats("kXYiU_JCYtU", 12_000, at = 3))
        assertTrue(reports.repeats(iWantItThatWay, 35_218, at = 6))
    }

    @Test
    fun `reports with no time heard are never one, they close no play that sounded`() {
        val reports = DoubleReports()
        assertFalse(reports.repeats(iWantItThatWay, 0, at = 0))
        assertFalse(reports.repeats(iWantItThatWay, 0, at = 1))
    }

    @Test
    fun `a report is compared with the last of its song for a second only`() {
        val reports = DoubleReports()
        assertFalse(reports.repeats(iWantItThatWay, 1_500, at = 0))
        assertFalse(reports.repeats(iWantItThatWay, 1_500, at = DoubleReports.WINDOW_MS + 1))
    }
}
