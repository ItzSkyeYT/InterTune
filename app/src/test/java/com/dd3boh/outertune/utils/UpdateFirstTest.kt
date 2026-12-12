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
import org.junit.Test

/** Update first (Unreleased.UPDATE_FIRST): when the card shows, and what a report sent without updating says. */
class UpdateFirstTest {
    private val running = 106

    @Test
    fun `only InterTune's own builds as released, and the debug app, ask to update first`() {
        assertTrue(UpdateFirst.ownBuild("release", official = true))
        assertTrue(UpdateFirst.ownBuild("debug", official = true))
        // The Preview and the Tester app run ahead of the newest version: nothing newer to update to.
        assertFalse(UpdateFirst.ownBuild("preview", official = true))
        assertFalse(UpdateFirst.ownBuild("beta", official = true))
        // A fork's updates are not InterTune's.
        assertFalse(UpdateFirst.ownBuild("release", official = false))
    }

    @Test
    fun `the newest known version counts only when it is newer than the one running`() {
        assertNull(UpdateFirst.newer(listOf(null, null), running))
        assertNull(UpdateFirst.newer(listOf(106 to "0.13.5", 100 to "0.13"), running))
        assertNull(UpdateFirst.newer(listOf(-1 to ""), running))
        // A newer code with no name is not shown: the card names it.
        assertNull(UpdateFirst.newer(listOf(110 to " "), running))
        assertEquals(110 to "0.14", UpdateFirst.newer(listOf(107 to "0.13.6", 110 to "0.14", null), running))
        // The site's answer and the stored one: the higher wins, whichever asked.
        assertEquals(110 to "0.14", UpdateFirst.newer(listOf(null, 110 to "0.14"), running))
    }

    @Test
    fun `the card shows with the flag, in an own build, with a newer version, for a problem that is not the update`() {
        val newer = 110 to "0.14"
        assertTrue(UpdateFirst.showCard(flag = true, ownBuild = true, newer = newer, aboutUpdate = false))
        assertFalse(UpdateFirst.showCard(flag = false, ownBuild = true, newer = newer, aboutUpdate = false))
        assertFalse(UpdateFirst.showCard(flag = true, ownBuild = false, newer = newer, aboutUpdate = false))
        assertFalse(UpdateFirst.showCard(flag = true, ownBuild = true, newer = null, aboutUpdate = false))
        assertFalse(UpdateFirst.showCard(flag = true, ownBuild = true, newer = newer, aboutUpdate = true))
    }

    @Test
    fun `a problem with the update itself is told by its fault's tag or a crash through the updater`() {
        assertTrue(UpdateFirst.aboutUpdate("UpdateInstaller", "anything"))
        assertTrue(UpdateFirst.aboutUpdate("UpdateChecker", "anything"))
        assertFalse(UpdateFirst.aboutUpdate("MusicService", "E/MusicService: Source error"))
        assertFalse(UpdateFirst.aboutUpdate(null, "InterTune 0.13.5\n\njava.lang.IllegalStateException: x\n\tat com.dd3boh.outertune.ui.Foo.bar(Foo.kt:3)"))
        assertTrue(UpdateFirst.aboutUpdate(null, "InterTune 0.13.5\n\njava.io.IOException: x\n\tat com.dd3boh.outertune.utils.UpdateInstaller.install(UpdateInstaller.kt:200)"))
    }

    @Test
    fun `a report sent under the card says it was not updated, and F-Droid's says its store may not have the version`() {
        val sent = UpdateFirst.marked("InterTune 0.13.5\nthe log", UpdateFirst.notUpdatedLine("0.14", fromFdroid = false))
        assertEquals("Not updated: 0.14 is out, and this was sent without updating (Send anyway).", sent.lineSequence().first())
        assertTrue(sent.endsWith("InterTune 0.13.5\nthe log"))
        val fdroid = UpdateFirst.notUpdatedLine("0.14", fromFdroid = true)
        assertEquals("Not updated: 0.14 is out, and F-Droid may not have it yet (installed from F-Droid).", fdroid)
        // Marked once, however often the page draws it.
        assertEquals(sent, UpdateFirst.marked(sent, UpdateFirst.notUpdatedLine("0.14", fromFdroid = false)))
    }

    @Test
    fun `a report filed after the update says so first, with the old one under the new`() {
        val filed = UpdateFirst.afterUpdate("new report\n", "old report", from = "0.13.5", to = "0.14")
        assertEquals(
            "Still happens after updating from 0.13.5 to 0.14.\nnew report\n\nThe report from 0.13.5, saved before updating:\nold report",
            filed,
        )
    }

    @Test
    fun `a crash's signature keeps Android's and Java's class names, and leaves out ours, numbers and ids`() {
        val a = "InterTune 0.13.5 (106)\n\njava.lang.IllegalStateException: Song 4f3a9c2b1d not in queue at 12\n\tat a.b.c(SourceFile:3)\n" +
            "Steps before the crash (no song, search or name):\n-0:20 opened home\n-0:05 opened album"
        val b = "InterTune 0.14 (110)\n\njava.lang.IllegalStateException: Song 9e8d7c6b5a not in queue at 3\n\tat x.y.z(SourceFile:9)\n" +
            "Steps before the crash (no song, search or name):\n-0:01 opened album"
        assertEquals(UpdateFirst.signature(UpdateFirst.Kind.CRASH, a), UpdateFirst.signature(UpdateFirst.Kind.CRASH, b))
        assertEquals("CRASH|java.lang.IllegalStateException|Song # not in queue at #|album", UpdateFirst.signature(UpdateFirst.Kind.CRASH, a))
        // Another screen is another crash.
        assertTrue(UpdateFirst.signature(UpdateFirst.Kind.CRASH, a) != UpdateFirst.signature(UpdateFirst.Kind.CRASH, b.replace("opened album", "opened search")))
        // R8 renames the app's own classes in every version: only that it was ours is kept.
        val ours = "InterTune 0.13.5\n\nb3.k: broken 42"
        assertEquals("CRASH|app|broken #|", UpdateFirst.signature(UpdateFirst.Kind.CRASH, ours))
    }

    @Test
    fun `another problem's signature is its first line, without numbers`() {
        assertEquals(
            "PLAYBACK|Can't play|HTTP # from the stream|",
            UpdateFirst.signature(UpdateFirst.Kind.PLAYBACK, "report", "Can't play: HTTP 403 from the stream"),
        )
        assertEquals("OTHER|||", UpdateFirst.signature(UpdateFirst.Kind.OTHER, "report", null))
    }
}
