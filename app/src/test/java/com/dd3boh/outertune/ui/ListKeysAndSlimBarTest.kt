/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Two fixes of 27 Oct 2026. #53: a list given the same item twice crashed the app ("Key ... was
 * already used"), and YouTube can list a song twice on an artist's page. dvd: the slim bar's icons
 * sat high, because each tab still handed Material an empty label, which keeps its room.
 */
class ListKeysAndSlimBarTest {
    private fun read(path: String) = File("src/main/java/com/dd3boh/outertune/$path").readText()

    @Test
    fun `the artist's lists never key two rows the same`() {
        for (path in listOf("ui/screens/artist/ArtistItemsScreen.kt", "ui/screens/artist/ArtistScreen.kt")) {
            assertFalse("$path still keys by hashCode", read(path).contains("key = { _, item -> item.hashCode() }"))
        }
        val items = read("ui/screens/artist/ArtistItemsScreen.kt")
        assertEquals(2, Regex("""key = \{ index, item -> "\$\{item\.id\}#\${'$'}index" \}""").findAll(items).count())
        val artist = read("ui/screens/artist/ArtistScreen.kt")
        assertTrue(artist.contains("key = { index, item -> \"song:\${item.id}#\$index\" }"))
        // The songs' list and the row of cards (a scrolling row since #86, each card under key(item.id)).
        assertEquals(2, Regex("""section\.items\.distinctBy \{ it\.id \}""").findAll(artist).count())
        assertTrue(artist.contains("libraryAlbums.distinctBy { it.id }"))
        assertEquals(2, Regex("""key\((album|item)\.id\) \{""").findAll(artist).count())
        // Its song shelves are one list: a song in two shelves keys by its shelf (UI scan, 5 Nov 2026).
        assertTrue(artist.contains("artistPage?.sections?.fastForEachIndexed { sectionIndex, section ->"))
        assertTrue(artist.contains("key = { \"\$sectionIndex:\${it.id}\" }"))
        assertFalse("a song shelf keys by the song alone", artist.contains("key = { it.id }"))
    }

    @Test
    fun `a shelf's More page and the account's lists show an item YouTube lists twice once`() {
        // #382 (6 Dec 2026): a grid keyed by the item's id got the same album twice from YouTube and closed the app
        // ("Key MPREb_... was already used"). The copy is left out where the list is made, as on the artist's page.
        fun viewModel(name: String) = File("src/main/java/com/dd3boh/outertune/viewmodels/$name").readText()
        assertTrue(viewModel("BrowseViewModel.kt").contains("result.items.flatMap { it.items }.distinctBy { it.id }"))
        val account = viewModel("AccountViewModel.kt")
        for (kind in listOf("PlaylistItem", "AlbumItem", "ArtistItem")) {
            assertTrue("$kind", account.contains("it.items.filterIsInstance<$kind>().distinctBy { it.id }"))
        }
        // The grids still key by the id alone, which is why the lists must not repeat one.
        assertTrue(read("ui/screens/BrowseScreen.kt").contains("key = { it.id }"))
        assertEquals(3, Regex("""key = \{ it\.id \}""").findAll(read("ui/screens/AccountScreen.kt")).count())
    }

    @Test
    fun `a song in two days of the remote history does not key two rows the same`() {
        val history = read("ui/screens/HistoryScreen.kt")
        assertTrue(history.contains("historyPage?.sections?.forEachIndexed { sectionIndex, section ->"))
        // Nor does one listed twice in a day: its place in the day is in the key as well.
        assertTrue(history.contains("key = { index, song -> \"\$sectionIndex:\$index:\${song.id}\" }"))
        assertFalse(history.contains("key = { _, song -> song.id }"))
    }

    @Test
    fun `the words and the results under the search bar never share a key`() {
        // One list holds the search history, YouTube's suggestions and a few results. A video's id searched before was the
        // key of its line in the history and of its own row further down.
        val search = read("ui/screens/search/OnlineSearchScreen.kt")
        for (key in listOf(
            "key = { _, history -> \"history/\${history.query}\" }",
            "key = { _, query -> \"suggestion/\$query\" }",
            "key = { _, item -> \"result/\${item.id}\" }",
        )) assertTrue(key, search.contains(key))
        assertTrue(read("viewmodels/OnlineSearchSuggestionViewModel.kt").contains("result?.queries?.distinct()"))
    }

    @Test
    fun `a slim bar's tabs have no label, so the icon sits in the middle`() {
        val main = read("MainActivity.kt")
        assertEquals(2, Regex("""label = if \(slimNav\) null else \(\{ TabLabel\(""").findAll(main).count())
        assertFalse(main.contains("if (!slimNav) TabLabel("))
    }
}
