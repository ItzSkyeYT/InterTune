/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import com.zionhuang.innertube.models.Artist
import com.zionhuang.innertube.models.PlaylistItem
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.models.WatchEndpoint
import com.zionhuang.innertube.models.YouTubeLocale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The last answer of an artist's page or a search, kept for the app's run so the page opened again shows at once and is
 * brought up to date after (PageMemory, Unreleased.PAGES_KEPT; 4 Dec 2026: a page was 0.9 to 1.1 s from its link to its
 * content, nearly all of it YouTube's one answer, every visit).
 */
class PageMemoryTest {
    private val en = YouTubeLocale(gl = "GB", hl = "en")
    private val fr = YouTubeLocale(gl = "FR", hl = "fr")

    @Test
    fun `a page comes back as it was kept, under its own key`() {
        val shelf = PageMemory.Shelf<String>(3)
        shelf.put("a", "page a")
        shelf.put("b", "page b")
        assertEquals("page a", shelf.get("a"))
        assertEquals("page b", shelf.get("b"))
        assertNull(shelf.get("c"))
        // Kept again, the newer answer replaces the older.
        shelf.put("a", "page a, newer")
        assertEquals("page a, newer", shelf.get("a"))
    }

    @Test
    fun `only the pages opened last are kept, the longest unopened goes first`() {
        val shelf = PageMemory.Shelf<String>(2)
        shelf.put("a", "A")
        shelf.put("b", "B")
        shelf.get("a") // opened again: now the newest
        shelf.put("c", "C")
        assertEquals("A", shelf.get("a"))
        assertNull("b, unopened longest, made room", shelf.get("b"))
        assertEquals("C", shelf.get("c"))
        assertEquals(2, shelf.size())
    }

    @Test
    fun `another language, another country or another account is another page`() {
        val signedOut = PageMemory.key("UCartist", en, account = 0)
        assertNotEquals(signedOut, PageMemory.key("UCartist", fr, account = 0))
        assertNotEquals(signedOut, PageMemory.key("UCartist", en.copy(gl = "US"), account = 0))
        assertNotEquals(signedOut, PageMemory.key("UCartist", en, account = 117))
        assertNotEquals(PageMemory.key("UCartist", en, account = 117), PageMemory.key("UCartist", en, account = 118))
        assertEquals(signedOut, PageMemory.key("UCartist", en, account = 0))
        // A search's words and its chip are part of what it is.
        assertNotEquals(PageMemory.key("daft punk", en, 0), PageMemory.key("daft punk|songs", en, 0))
    }

    private fun song(n: Int) = SongItem(id = "v$n", title = "Song $n", artists = listOf(Artist("Artist", "UCa")), thumbnail = "t$n")
    private fun list(title: String) = PlaylistItem(
        id = "PLx", title = title, author = null, songCountText = null, thumbnail = "cover",
        playEndpoint = WatchEndpoint(playlistId = "PLx"), shuffleEndpoint = WatchEndpoint(playlistId = "PLx"), radioEndpoint = null,
    )

    @Test
    fun `a playlist opened again keeps the songs it had loaded when its first page comes back the same`() {
        // Its first page and two more loaded by scrolling, kept with the token to go on from.
        val kept = PageMemory.KeptPlaylist(list("Mix"), (1..300).map(::song), continuation = "after300", firstPage = 100)
        // The update brings the first page again, the same songs: the loaded ones stay, the header and the first
        // page as they came now.
        val same = PageMemory.updated(kept, list("Mix, renamed"), (1..100).map(::song), continuation = "after100")
        assertEquals(300, same.songs.size)
        assertEquals("after300", same.continuation)
        assertEquals("Mix, renamed", same.playlist.title)
        assertEquals(100, same.firstPage)
        // A first page that changed is a playlist that changed: the new first page, and on from it.
        val changed = PageMemory.updated(kept, list("Mix"), (2..101).map(::song), continuation = "after101")
        assertEquals((2..101).map { "v$it" }, changed.songs.map { it.id })
        assertEquals("after101", changed.continuation)
        // Nothing kept yet: the first page as it came.
        val first = PageMemory.updated(null, list("Mix"), (1..100).map(::song), continuation = "after100")
        assertEquals(100, first.songs.size)
        assertEquals(100, first.firstPage)
    }

    @Test
    fun `the shelves hold a bounded number of pages, in memory only`() {
        assertTrue(PageMemory.ARTISTS in 10..50)
        assertTrue(PageMemory.SEARCHES in 10..100)
        // Nothing of it reaches the disk: a page is the app's run's, and an account's pages go with it.
        val text = File("src/main/java/com/dd3boh/outertune/utils/PageMemory.kt").readText()
        assertFalse(text.contains("java.io.File") || text.contains("filesDir") || text.contains("dataStore"))
    }
}

/** Where the artist page, the search and Home's pull hold to it, read from their sources as written. */
class PagesKeptSourceTest {
    private fun code(path: String) = File("src/main/java/com/dd3boh/outertune/$path").readText()
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.substringBefore("//").trim() }

    @Test
    fun `an artist's page opened again shows its kept answer before the request, which brings it up to date`() {
        val vm = code("viewmodels/ArtistViewModel.kt")
        val fetch = vm.substringAfter("fun fetchArtistsFromYTM()")
        assertTrue(fetch.contains("val kept = if (Unreleased.PAGES_KEPT && artistPage == null) PageMemory.artists.get(key) else null"))
        // Shown before the request is made, and the answer kept for the next visit.
        assertTrue(fetch.indexOf("artistPage = ContentFilter.current.artist(kept)") in 0 until fetch.indexOf("YouTube.artist(artistId)"))
        assertTrue(fetch.contains("if (Unreleased.PAGES_KEPT) PageMemory.artists.put(key, it)"))
    }

    @Test
    fun `a search made again shows its kept answer, asks anyway, and a failed ask leaves the kept answer up`() {
        val vm = code("viewmodels/OnlineSearchViewModel.kt")
        assertTrue(vm.contains("if (summaryPage == null || summaryKept) {"))
        assertTrue(vm.contains("if (Unreleased.PAGES_KEPT) PageMemory.searches.put(keyOf(SUMMARY), it)"))
        assertTrue(vm.contains("if (!summaryKept) {"))
        assertTrue(vm.contains("if (viewStateMap[filter.value] == null || filter.value in itemsKept) {"))
    }

    @Test
    fun `a YouTube playlist opened again shows its kept copy at once, keeps what was scrolled in, and survives a failed update`() {
        val vm = code("viewmodels/OnlinePlaylistViewModel.kt")
        // Looked up on the main thread as the page opens, before the request goes out, so the page's first frame has it.
        val load = vm.substringAfter("private fun load() {")
        assertTrue(load.contains("val kept = if (Unreleased.PAGES_KEPT && playlist.value == null) PageMemory.playlists.get(keptKey()) else null"))
        assertTrue(load.indexOf("songsAsSent.value = kept.songs") in 0 until load.indexOf("viewModelScope.launch(Dispatchers.IO)"))
        assertTrue(load.contains("val now = PageMemory.updated(keptNow, playlistPage.playlist, playlistPage.songs, playlistPage.songsContinuation)"))
        assertTrue(load.contains("if (kept == null) failedKind.value = WhyStopped.kindOf(it)"))
        // Each page scrolled or loaded in is kept with the token to go on from.
        assertEquals(2, Regex("""keepNow\(\)""").findAll(vm.substringAfter("fun loadMoreSongs()")).count())
        // The database's own playlists are not touched.
        assertFalse(code("viewmodels/LocalPlaylistViewModel.kt").contains("PageMemory"))
    }

    @Test
    fun `a pull shows its row from the feed and asks for the related songs after, for the next pull`() {
        val vm = code("viewmodels/HomeViewModel.kt")
        assertTrue(vm.contains("val relatedAfter = Unreleased.PULL_ROW_FIRST && moreOnNextLoad"))
        assertTrue(vm.contains("if (moreOnNextLoad && !relatedAfter && !Throttle.isBlocked) runCatching { fetchRelatedToShelf() }.onFailure { reportException(it) }"))
        val settled = vm.indexOf("quickPicksLoading.value = false\nLoadTiming.mark(\"home quick picks settled")
        val after = vm.indexOf("if (relatedAfter && foundQuickPicksThisLoad && !Throttle.isBlocked) runCatching { fetchRelatedToShelf() }.onFailure { reportException(it) }")
        assertTrue("the related songs are asked for after the row settles", settled in 0 until after)
    }
}
