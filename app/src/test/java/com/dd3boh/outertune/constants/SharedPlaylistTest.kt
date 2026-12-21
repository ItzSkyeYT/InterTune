/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.constants

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Share a playlist (Unreleased.SHARE_PLAYLIST, option A of 20 Dec 2026) hangs on its flag, held in the debug app and his
 * Preview: without it the playlist's menu shares what it always did, the playlist's page has no Share, a shared
 * playlist's link opens nothing and there is no page for one. And an update takes nothing away: a playlist on YouTube
 * Music keeps its Share in its place. Read from the source, as ReleasedFlagsTest does, since a flag is a constant of
 * the build.
 */
class SharedPlaylistTest {
    private val sources = File("src/main/java/com/dd3boh/outertune")

    /** The text without its comments, so a sentence that names the flag is not taken for a read of it. */
    private fun code(text: String) = text
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.substringBefore("//") }

    private fun codeAt(path: String) = code(File(sources, path).readText())

    @Test
    fun `the flag is held in the debug app and his Preview, and shipped nowhere`() {
        val value = Regex("""^\s*val SHARE_PLAYLIST = (.+?)\s*$""", RegexOption.MULTILINE)
            .find(codeAt("constants/Unreleased.kt"))?.groupValues?.get(1)
        assertEquals("BuildConfig.BUILD_TYPE == \"debug\" || BuildConfig.BUILD_TYPE == \"preview\"", value)
        val released = File("src/test/java/com/dd3boh/outertune/constants/ReleasedFlagsTest.kt").readText()
        assertFalse("SHARE_PLAYLIST is among the flags of every build", "\"SHARE_PLAYLIST\"" in released)
    }

    @Test
    fun `it is read where Share is offered, where a link is read and where the page is`() {
        val readers = sources.walkTopDown()
            .filter { it.extension == "kt" && it.name != "Unreleased.kt" && Regex("""Unreleased\.SHARE_PLAYLIST\b""").containsMatchIn(code(it.readText())) }
            .map { it.relativeTo(sources).path }
            .toSet()
        assertEquals(setOf("utils/YouTubeLink.kt", "ui/menu/SharePlaylist.kt", "ui/navigation/AppNavGraph.kt"), readers)
        // The link opens a playlist only with the flag: parse's default.
        assertTrue("lists: Boolean = Unreleased.SHARE_PLAYLIST" in codeAt("utils/YouTubeLink.kt"))
        // Share is null without it, and in a fork, which leaves the share page alone.
        assertTrue("if (!Unreleased.SHARE_PLAYLIST || !BuiltInKeys.official) return null" in codeAt("ui/menu/SharePlaylist.kt").lines().map { it.trim() })
    }

    @Test
    fun `a playlist on YouTube Music keeps its Share in its place, and without the flag it sends what it always sent`() {
        val menu = codeAt("ui/menu/PlaylistMenu.kt")
        val inPlace = menu.indexOf("playlist.playlist.shareLink?.let { shareLink ->")
        assertTrue("the Share of a playlist on YouTube Music is gone", inPlace > 0)
        // Between Delete and Export as M3U, where it always was.
        assertTrue(menu.indexOf("title = R.string.delete") in 0 until inPlace)
        assertTrue(menu.indexOf("title = R.string.m3u_export") > inPlace)
        val share = menu.substring(inPlace, menu.indexOf("title = R.string.m3u_export"))
        assertTrue("without the flag: the YouTube Music link, at once", "putExtra(Intent.EXTRA_TEXT, shareLink)" in share)
        // A playlist made here gets its Share last, so no item people know moves.
        val last = menu.lastIndexOf("title = R.string.share")
        assertTrue(last > menu.indexOf("R.string.mix_menu_on"))
        assertTrue("!shareInPlace" in menu.substring(menu.indexOf("R.string.mix_menu_on"), last))
    }

    @Test
    fun `on a playlist's page Share sits beside Search, which stays where it was`() {
        val page = codeAt("ui/screens/playlist/LocalPlaylistScreen.kt")
        val actions = page.substring(page.indexOf("actions = {"), page.indexOf("FloatingFooter("))
        val share = actions.indexOf("Icons.Rounded.Share")
        val search = actions.indexOf("Icons.Rounded.Search")
        assertTrue("Share is not in the top bar", share > 0)
        assertTrue("Search is not last in the pane", search > share)
        assertEquals("one pane of two", 1, Regex("""TopBarActions\s*\{""").findAll(actions).count())
    }
}
