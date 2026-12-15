/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** The report kept on Update (Unreleased.UPDATE_FIRST): its life, from Update to sent, fixed, or seven days. */
class WaitingReportTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val day = 24 * 60 * 60 * 1000L
    private val at = 1_765_000_000_000L
    private val report = WaitingReport(
        text = "InterTune 0.13.5 (106)\n\nE/MusicService: \"quoted\" and ünïcode\n\tline",
        versionName = "0.13.5",
        versionCode = 106,
        at = at,
        kind = UpdateFirst.Kind.PLAYBACK,
        signature = "PLAYBACK|Can't play|HTTP #|",
        newerName = "0.14",
    )

    @Test
    fun `the report comes back exactly as it was kept`() {
        val dir = folder.newFolder()
        WaitingReports.save(dir, report)
        assertEquals(report, WaitingReports.read(dir, now = at + day))
    }

    @Test
    fun `it lasts seven days and is deleted after`() {
        val dir = folder.newFolder()
        WaitingReports.save(dir, report)
        assertEquals(report, WaitingReports.read(dir, now = at + 7 * day))
        assertNull(WaitingReports.read(dir, now = at + 7 * day + 1))
        assertFalse(File(dir, WaitingReports.FILE).exists())
    }

    @Test
    fun `a clock set far back does not keep it for ever`() {
        val dir = folder.newFolder()
        WaitingReports.save(dir, report)
        assertNull(WaitingReports.read(dir, now = at - 8 * day))
        assertFalse(File(dir, WaitingReports.FILE).exists())
    }

    @Test
    fun `sent or fixed, it is deleted`() {
        val dir = folder.newFolder()
        WaitingReports.save(dir, report)
        WaitingReports.forget(dir)
        assertNull(WaitingReports.read(dir, now = at))
        assertFalse(File(dir, WaitingReports.FILE).exists())
    }

    @Test
    fun `a file that cannot be read is deleted, and none is no report`() {
        val dir = folder.newFolder()
        assertNull(WaitingReports.read(dir, now = at))
        File(dir, WaitingReports.FILE).writeText("{not json")
        assertNull(WaitingReports.read(dir, now = at))
        assertFalse(File(dir, WaitingReports.FILE).exists())
    }

    @Test
    fun `Android's refusal is noted on the report this version kept, and read back`() {
        val dir = folder.newFolder()
        // Nothing kept: nothing noted, no file made.
        WaitingReports.noteRefused(dir, UpdateFirst.Refusal.BLOCKED, null, runningCode = 106, now = at)
        assertFalse(File(dir, WaitingReports.FILE).exists())
        WaitingReports.save(dir, report)
        // A report another version kept is not this update's.
        WaitingReports.noteRefused(dir, UpdateFirst.Refusal.BLOCKED, null, runningCode = 110, now = at)
        assertNull(WaitingReports.read(dir, now = at)!!.refused)
        WaitingReports.noteRefused(dir, UpdateFirst.Refusal.SIGNATURE, "INSTALL_FAILED_UPDATE_INCOMPATIBLE", runningCode = 106, now = at)
        val noted = WaitingReports.read(dir, now = at)!!
        assertEquals("SIGNATURE", noted.refused)
        assertEquals("INSTALL_FAILED_UPDATE_INCOMPATIBLE", noted.refusedWhy)
        assertEquals(report, noted.copy(refused = null, refusedWhy = null))
    }

    @Test
    fun `the question is asked only from a newer version than the one that kept it`() {
        assertTrue(WaitingReports.askNow(report, runningCode = 110))
        assertFalse(WaitingReports.askNow(report, runningCode = 106))
        assertFalse(WaitingReports.askNow(null, runningCode = 110))
    }

    @Test
    fun `it is kept where no backup and no new phone get it`() {
        val source = File("src/main/java/com/dd3boh/outertune/utils/WaitingReport.kt").readText()
        assertTrue(source.contains("context.noBackupFilesDir"))
        assertFalse(source.contains("context.filesDir"))
    }

    @Test
    fun `Play it again's song and where it failed come back too, and a file without them reads as none`() {
        val dir = folder.newFolder()
        val playing = report.copy(songId = "iX_TFkut1PM", atMs = 83_000L)
        WaitingReports.save(dir, playing)
        assertEquals(playing, WaitingReports.read(dir, now = at + day))
        // As a build before them wrote it.
        File(dir, WaitingReports.FILE).writeText(WaitingReports.encode(report))
        val older = WaitingReports.read(dir, now = at)!!
        assertNull(older.songId)
        assertNull(older.atMs)
    }
}
