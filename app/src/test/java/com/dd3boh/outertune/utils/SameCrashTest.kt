/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Update first (Unreleased.UPDATE_FIRST), a crash checked by itself: a crash after the update is put beside the crash
 * kept on Update, and only the same crash says so on the crash page, with both in one report.
 */
class SameCrashTest {
    private fun crash(version: String, code: Int, line: String, screen: String = "album", frame: String = "a.b.c(SourceFile:3)") =
        "InterTune $version ($code, core release)\nAndroid 15 (API 35), Google Pixel 5\nInstalled from: GitHub\nThread: main\n\n" +
            "$line\n\tat $frame\n\nSteps before the crash (no song, search or name):\n-0:40 opened home\n-0:05 opened $screen"

    private fun kept(text: String, kind: UpdateFirst.Kind = UpdateFirst.Kind.CRASH, code: Int = 106) = WaitingReport(
        text = text,
        versionName = "0.13.5",
        versionCode = code,
        at = 1_765_000_000_000L,
        kind = kind,
        signature = UpdateFirst.signature(kind, text),
        newerName = "0.14",
    )

    private val before = crash("0.13.5", 106, "java.lang.IllegalStateException: Song 4f3a9c2b1d not in queue at 12")
    private val running = 110

    @Test
    fun `the same crash after the update is found, whatever the numbers and ids`() {
        val after = crash("0.14", 110, "java.lang.IllegalStateException: Song 9e8d7c6b5a not in queue at 3", frame = "x.y.z(SourceFile:9)")
        assertTrue(UpdateFirst.sameCrash(kept(before), after, running))
    }

    @Test
    fun `another crash is not the same, and the page stays as it was`() {
        // Another message, another exception, another screen.
        assertFalse(UpdateFirst.sameCrash(kept(before), crash("0.14", 110, "java.lang.IllegalStateException: Queue is empty"), running))
        assertFalse(UpdateFirst.sameCrash(kept(before), crash("0.14", 110, "java.lang.NullPointerException: Song 1 not in queue at 3"), running))
        assertFalse(
            UpdateFirst.sameCrash(kept(before), crash("0.14", 110, "java.lang.IllegalStateException: Song 1 not in queue at 3", screen = "search"), running),
        )
    }

    @Test
    fun `only a crash kept before the update, by an older version, is put beside it`() {
        val after = crash("0.14", 110, "java.lang.IllegalStateException: Song 1 not in queue at 3")
        // Kept by the version running: no update came in between.
        assertFalse(UpdateFirst.sameCrash(kept(before, code = 110), after, running))
        assertFalse(UpdateFirst.sameCrash(kept(before, code = 112), after, running))
        // A report about something else is asked about on Home, never matched with a crash.
        assertFalse(UpdateFirst.sameCrash(kept(before, kind = UpdateFirst.Kind.OTHER), after, running))
        assertFalse(UpdateFirst.sameCrash(kept(before, kind = UpdateFirst.Kind.PLAYBACK), after, running))
        assertFalse(UpdateFirst.sameCrash(null, after, running))
        assertFalse(UpdateFirst.sameCrash(kept(before), null, running))
    }

    @Test
    fun `a song's id in the crash is taken out, as numbers are`() {
        val a = crash("0.13.5", 106, "java.lang.IllegalArgumentException: No stream for iX_TFkut1PM")
        val b = crash("0.14", 110, "java.lang.IllegalArgumentException: No stream for dQw4w9WgXcQ")
        assertTrue(UpdateFirst.sameCrash(kept(a), b, running))
        assertEquals("CRASH|java.lang.IllegalArgumentException|No stream for #|album", UpdateFirst.signature(UpdateFirst.Kind.CRASH, b))
        // Words stay, a long one too: only what mixes letters and digits is an id.
        assertEquals(
            "CRASH|java.lang.IllegalStateException|Unavailable PlaybackService|album",
            UpdateFirst.signature(UpdateFirst.Kind.CRASH, crash("0.14", 110, "java.lang.IllegalStateException: Unavailable PlaybackService")),
        )
    }

    @Test
    fun `R8's names for the app's own classes differ in every release, and the crash is still the same`() {
        val a = crash("0.13.5", 106, "b3.k: Cannot seek in an empty queue")
        val b = crash("0.14", 110, "q7.f: Cannot seek in an empty queue")
        assertTrue(UpdateFirst.sameCrash(kept(a), b, running))
    }

    @Test
    fun `both signatures are taken now, so a rule changed between two versions still finds the same crash`() {
        // Kept by a version whose rule wrote another signature: the texts decide, not the stored line.
        val stale = kept(before).copy(signature = "CRASH|an older rule's line")
        assertTrue(UpdateFirst.sameCrash(stale, crash("0.14", 110, "java.lang.IllegalStateException: Song 77 not in queue at 1"), running))
    }

    @Test
    fun `the crash page asks the rule, and says it crashed the same way with both crashes in its report`() {
        val page = File("src/main/java/com/dd3boh/outertune/ui/component/CrashReportDialog.kt").readText()
        assertTrue(page.contains("WaitingReports.read(context)?.takeIf { UpdateFirst.sameCrash(it, report, BuildConfig.VERSION_CODE) }"))
        assertTrue(page.contains("waiting != null -> UpdateFirst.afterUpdate(baseText, waiting.text, waiting.versionName, BuildConfig.VERSION_NAME)"))
        assertTrue(page.contains("stringResource(R.string.update_first_same_crash, BuildConfig.VERSION_NAME, waiting.versionName)"))
    }
}
