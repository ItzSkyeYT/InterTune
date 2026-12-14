/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Show me (Unreleased.UPDATE_FIRST), for a report kept about anything else: back to the screen it happened on when that
 * needs no id, only named when it does (an album, an artist, a playlist), and a bar asks "Still happening?".
 */
class ShowMeTest {
    private fun report(steps: List<String>, header: String = ReportTrail.HEADER_NOW) =
        "InterTune 0.13.5 (106, core release)\nGoogle Pixel 5, Android 15 (API 35)\nInstalled from: GitHub\n\n" +
            (listOf(header) + steps).joinToString("\n") + "\n\nThe last fault and what led up to it:\n\n" +
            "14:02:10.811 I/MusicService: PLAYING: song id = iX_TFkut1PM\n>>> here\n14:02:11.345 E/MusicService: it broke"

    private fun kept(text: String, kind: UpdateFirst.Kind = UpdateFirst.Kind.OTHER, songId: String? = null) = WaitingReport(
        text = text, versionName = "0.13.5", versionCode = 106, at = 1_765_000_000_000L, kind = kind, signature = "",
        newerName = "0.14", songId = songId,
    )

    @Test
    fun `the screen is the last one opened before the fault`() {
        val text = report(
            listOf("-2:10 opened home", "-1:02 opened album", "-0:20 seeked to 1:12", "0:00 >>> here", "+0:10 opened settings", "+0:15 opened settings/about"),
            ReportTrail.HEADER_FAULT,
        )
        assertEquals("album", UpdateFirst.problemScreen(text))
    }

    @Test
    fun `with no fault, the way to Report a problem is left out`() {
        val settings = listOf("-1:30 opened settings/player", "-0:40 opened settings", "-0:10 opened settings/about", "0:00 >>> now")
        assertEquals("settings/player", UpdateFirst.problemScreen(report(settings)))
        val home = listOf("(3 steps left out)", "-3:00 opened home", "-0:30 opened settings", "-0:05 opened settings/about", "0:00 >>> now")
        assertEquals("home", UpdateFirst.problemScreen(report(home)))
        // Only the way there: no screen to go back to.
        assertNull(UpdateFirst.problemScreen(report(listOf("-0:30 opened settings", "-0:05 opened settings/about", "0:00 >>> now"))))
    }

    @Test
    fun `a report without steps, an earlier run's, has no screen`() {
        val text = "InterTune 0.13.5\n\nThe last fault and what led up to it:\n\n14:02:11.345 E/MusicService: it broke"
        assertNull(UpdateFirst.problemScreen(text))
        // The log's own mark is not the steps': a step-like line in the log is not read.
        assertNull(UpdateFirst.problemScreen("$text\n-0:05 opened album\n>>> here"))
    }

    @Test
    fun `a screen with no id is gone back to, by its route`() {
        for (screen in listOf("home", "library", "songs", "albums", "search", "history", "settings", "settings/player", "settings/storage")) {
            assertEquals(screen, UpdateFirst.Where.Screen(screen), UpdateFirst.showMe(screen))
        }
    }

    @Test
    fun `an album, artist or playlist page is only named, its id was never kept`() {
        assertEquals(UpdateFirst.Where.Named(UpdateFirst.Page.ALBUM), UpdateFirst.showMe("album"))
        assertEquals(UpdateFirst.Where.Named(UpdateFirst.Page.ARTIST), UpdateFirst.showMe("artist"))
        assertEquals(UpdateFirst.Where.Named(UpdateFirst.Page.ARTIST), UpdateFirst.showMe("artist/songs"))
        assertEquals(UpdateFirst.Where.Named(UpdateFirst.Page.PLAYLIST), UpdateFirst.showMe("online_playlist"))
        assertEquals(UpdateFirst.Where.Named(UpdateFirst.Page.PLAYLIST), UpdateFirst.showMe("local_playlist"))
        assertEquals(UpdateFirst.Where.Named(UpdateFirst.Page.PLAYLIST), UpdateFirst.showMe("auto_playlist"))
        // Anything else, a wizard or a sign-in among them: no Show me.
        for (screen in listOf("browse", "podcast", "login", "setup_wizard", "settings_tour", "recognition", null)) {
            assertNull(screen, UpdateFirst.showMe(screen))
        }
    }

    @Test
    fun `each kind of report is checked its own way`() {
        val onAlbum = report(listOf("-1:02 opened album", "0:00 >>> now"))
        assertEquals(UpdateFirst.Check.ShowMe(UpdateFirst.Where.Named(UpdateFirst.Page.ALBUM)), UpdateFirst.checkFor(kept(onAlbum)))
        assertEquals(
            UpdateFirst.Check.ShowMe(UpdateFirst.Where.Screen("home")),
            UpdateFirst.checkFor(kept(report(listOf("-1:02 opened home", "-0:20 opened settings", "-0:05 opened settings/about", "0:00 >>> now")))),
        )
        // Nothing to go back to: the question alone.
        assertEquals(UpdateFirst.Check.Ask, UpdateFirst.checkFor(kept("InterTune 0.13.5\n\nNothing that looks like a fault.")))
        // A crash is checked by itself, on the crash page.
        assertEquals(UpdateFirst.Check.Ask, UpdateFirst.checkFor(kept(onAlbum, UpdateFirst.Kind.CRASH)))
        // A playback error: played again when its log names the song, else the player is shown.
        assertEquals(UpdateFirst.Check.PlayAgain, UpdateFirst.checkFor(kept(onAlbum, UpdateFirst.Kind.PLAYBACK, songId = "iX_TFkut1PM")))
        assertEquals(UpdateFirst.Check.ShowMe(UpdateFirst.Where.Player), UpdateFirst.checkFor(kept(onAlbum, UpdateFirst.Kind.PLAYBACK)))
    }

    @Test
    fun `every page gone back to by its route is one the app has`() {
        val graph = File("src/main/java/com/dd3boh/outertune/ui/navigation/AppNavGraph.kt").readText()
        val tabs = File("src/main/java/com/dd3boh/outertune/ui/screens/Screens.kt").readText()
        for (route in UpdateFirst.SHOW_ME_ROUTES) {
            assertTrue(route, "screen(\"$route\")" in graph || "route = \"$route\"" in graph || "\"$route\")" in tabs)
        }
    }

    @Test
    fun `Home's card has Show me, and the activity goes back and draws the bar over every page`() {
        val card = File("src/main/java/com/dd3boh/outertune/ui/component/WaitingReportCard.kt").readText()
        assertTrue("NoteButton(stringResource(R.string.update_first_show_me)) { CheckAgain.state.value = CheckAgain.Asking(report, how.where) }" in card)
        // Yes opens Report a problem with the kept report under the new one; No deletes it and sends nothing.
        val bar = card.substringAfter("StillHappeningBar(\n").substringBefore("\n            )\n")
        assertTrue(bar, "onYes = { reporting = bar.report }," in bar)
        assertTrue(bar, "WaitingReports.forget(context)" in bar && "R.string.update_first_fixed" in bar)
        // Sent from the card's own Yes instead: the bar goes with the report.
        val cardYes = card.substringAfter("if (reporting) ProblemReportDialog(").substringBefore("waiting = report,")
        assertTrue(cardYes, "if (WaitingReports.read(context) == null) {" in cardYes && "CheckAgain.state.value = null" in cardYes)
        val activity = File("src/main/java/com/dd3boh/outertune/MainActivity.kt").readText()
        val host = activity.substringAfter("UpdateFirstHost(\n").substringBefore("\n                            )\n")
        assertTrue(host, "navigateToNavTab(navController, route, navigationItems, navController.currentBackStackEntry)" in host)
        assertTrue(host, "navController.graph.findNode(route) != null" in host)
        assertTrue(host, "playerBottomSheetState.expandSoft()" in host)
        // Where the app's messages stand, and drawn before them, so a message comes over it.
        assertTrue(activity.indexOf("UpdateFirstHost(\n") in 0 until activity.indexOf("SnackbarHost(\n"))
    }
}
