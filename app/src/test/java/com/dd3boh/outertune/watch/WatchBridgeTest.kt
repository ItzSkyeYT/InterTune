/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.watch

import com.dd3boh.outertune.constants.PlayOrigin
import dev.skye.intertune.wearlink.ControlAction
import dev.skye.intertune.wearlink.Item
import dev.skye.intertune.wearlink.Origin
import dev.skye.intertune.wearlink.PAGE_SIZE
import dev.skye.intertune.wearlink.Play
import dev.skye.intertune.wearlink.Ref
import dev.skye.intertune.wearlink.Section
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The rules of the phone's answers to a watch (WatchRules), which WatchBridge follows. */
class WatchBridgeTest {

    private fun song(n: Int) = Item(Ref(Ref.Kind.SONG, "s$n"), "Song $n")
    private fun list(n: Int) = Item(Ref(Ref.Kind.PLAYLIST, "p$n"), "List $n")
    private fun artist(n: Int) = Item(Ref(Ref.Kind.ARTIST, "UC$n"), "Artist $n")

    @Test
    fun `a page is 25 rows from where the watch asks, never past the end`() {
        assertEquals(0 until PAGE_SIZE, WatchRules.page(80, 0))
        assertEquals(25 until 50, WatchRules.page(80, 25))
        assertEquals(75 until 80, WatchRules.page(80, 75))
        assertTrue(WatchRules.page(80, 80).isEmpty())
        assertTrue(WatchRules.page(0, 0).isEmpty())
        assertEquals(0 until 3, WatchRules.page(3, -5))
    }

    @Test
    fun `Home is Quick picks, playlists and radios, in that order, and a watch's worth of each`() {
        val home = WatchRules.home(
            requestId = 4,
            quickPicks = (1..12).map(::song),
            likedSongs = Item(Ref(Ref.Kind.LIKED_SONGS), "Liked songs", songCount = 212),
            playlists = (1..9).map(::list),
            radios = listOf(song(1)) + (1..5).map(::artist),
        )
        assertEquals(4, home.requestId)
        assertEquals(listOf(Section.Kind.QUICK_PICKS, Section.Kind.PLAYLISTS, Section.Kind.RADIOS), home.sections.map { it.kind })
        assertEquals((1..3).map(::song), home.sections[0].items)
        assertEquals(Ref.Kind.LIKED_SONGS, home.sections[1].items.first().ref.kind)
        assertEquals(1 + WatchRules.PLAYLISTS, home.sections[1].items.size)
        assertEquals(listOf(song(1), artist(1), artist(2)), home.sections[2].items)
        // With its headers and All playlists, at most the 15 rows the watch draws.
        val rows = home.sections.sumOf { it.items.size + 1 } + 1
        assertTrue("$rows rows", rows <= 15)
    }

    @Test
    fun `an empty part of Home is left out, and nothing comes twice`() {
        val home = WatchRules.home(1, quickPicks = listOf(song(1), song(1), song(2)), likedSongs = null, playlists = emptyList(), radios = emptyList())
        assertEquals(listOf(Section.Kind.QUICK_PICKS), home.sections.map { it.kind })
        assertEquals(listOf(song(1), song(2)), home.sections.single().items)
    }

    @Test
    fun `search results are songs, then albums and playlists, then artists, each cut short`() {
        val results = WatchRules.searchResults((1..20).map(::song), (1..9).map(::list), (1..9).map(::artist))
        assertEquals(WatchRules.SEARCH_SONGS + WatchRules.SEARCH_LISTS + WatchRules.SEARCH_ARTISTS, results.size)
        assertEquals((1..8).map(::song), results.take(8))
        assertEquals((1..4).map(::list), results.subList(8, 12))
        assertEquals((1..3).map(::artist), results.takeLast(3))
    }

    @Test
    fun `a list starts at the row that holds the song the watch showed`() {
        val ids = listOf("a", "b", "c", "b", "e")
        assertEquals(2, WatchRules.startIndex(ids, "c", 2))
        // The list changed on the phone: the song moved, and it is found where it is now.
        assertEquals(0, WatchRules.startIndex(listOf("c", "a", "b"), "c", 2))
        // Twice in the list: the one nearest the row tapped.
        assertEquals(3, WatchRules.startIndex(ids, "b", 4))
        assertEquals(1, WatchRules.startIndex(ids, "b", 0))
        // Gone from it: the row tapped, or the top when that is gone too.
        assertEquals(4, WatchRules.startIndex(ids, "z", 4))
        assertEquals(0, WatchRules.startIndex(ids, "z", 9))
        assertEquals(0, WatchRules.startIndex(emptyList(), "a", 3))
    }

    @Test
    fun `a control that would change nothing calls nothing`() {
        assertFalse(WatchRules.likeChanges(liked = true, ControlAction.LIKE))
        assertTrue(WatchRules.likeChanges(liked = false, ControlAction.LIKE))
        assertFalse(WatchRules.likeChanges(liked = false, ControlAction.UNLIKE))
        assertTrue(WatchRules.likeChanges(liked = true, ControlAction.UNLIKE))
        assertFalse(WatchRules.libraryChanges(inLibrary = true, ControlAction.ADD_TO_LIBRARY))
        assertTrue(WatchRules.libraryChanges(inLibrary = true, ControlAction.REMOVE_FROM_LIBRARY))
        assertFalse(WatchRules.likeChanges(liked = false, ControlAction.PLAY))
    }

    @Test
    fun `a start from the watch is counted as the phone's own taps are, and replaces the queue`() {
        val quickPick = WatchRules.start(Play(1, Ref(Ref.Kind.SONG, "s"), origin = Origin.QUICK_PICKS, slot = 2), now = 1_000)
        assertEquals(PlayOrigin.QUICK_PICKS, quickPick.origin)
        assertEquals(2, quickPick.originSlot)
        assertEquals(1_000L, quickPick.tappedAt)
        assertTrue(quickPick.isRadio && quickPick.replace)

        val playlist = WatchRules.start(Play(2, Ref(Ref.Kind.PLAYLIST, "p"), origin = Origin.PLAYLIST, slot = 5), now = 1_000)
        assertEquals(PlayOrigin.PLAYLIST, playlist.origin)
        assertEquals(-1, playlist.originSlot)
        assertNull(playlist.tappedAt)
        assertFalse(playlist.isRadio)
        assertTrue(playlist.replace)

        assertEquals(PlayOrigin.SEARCH, WatchRules.start(Play(3, Ref(Ref.Kind.ARTIST, "UC"), origin = Origin.SEARCH), 0).origin)
        assertEquals(PlayOrigin.RADIO, WatchRules.start(Play(4, Ref(Ref.Kind.SONG, "s"), origin = Origin.RADIO), 0).origin)
    }

    @Test
    fun `the watch's origins are the phone's own codes`() {
        for (origin in Origin.entries) {
            val phone = PlayOrigin.fromCode(origin.wire)
            assertEquals("$origin", origin.wire, phone.code)
            assertEquals("$origin", origin.name, phone.name)
        }
    }

    @Test
    fun `every start in the bridge replaces the queue, as the phone's own screens do`() {
        // MusicService.playQueue keeps the queue unless told otherwise, while every start in the
        // app's screens goes through PlayerConnection, which replaces it.
        val bridge = File("src/main/java/com/dd3boh/outertune/watch/WatchBridge.kt").readText()
        val starts = Regex("""service\.playQueue\(""").findAll(bridge).count()
        assertTrue("no start found in the bridge", starts > 0)
        assertEquals(starts, Regex("""service\.playQueue\([^;]*?replace = true""", RegexOption.DOT_MATCHES_ALL).findAll(bridge).count())
    }
}
