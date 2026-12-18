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
 * Back to Home from search left the last search's words in the bar over Home (9 Dec 2026: "the search bar doesnt clear
 * when you go back to the home screen"). The bar over a tab holds words only while the search is open over it: the
 * search's own close and a tap on the tab empty it there (SearchSameTabTest, SearchKeptOnTabTest). Back from a page of
 * results, by the gesture or by the bar's arrow, went round both, and the page's words stayed. A tab come back to now
 * shows the bar empty. The words are not lost: searching wrote them in the search history, which the search shows when
 * it is opened again. Going deeper and back inside search keeps them: a page of results, and an album or an artist
 * opened from one, are no tab, and a page of results puts its own words back in the bar. Read from the source.
 */
class SearchBackToHomeTest {
    private val search = File("src/main/java/com/dd3boh/outertune/ui/screens/search/SearchScreen.kt").readText()
    private val effect = search.substringAfter("LaunchedEffect(navBackStackEntry) {").substringBefore("\n    }\n")

    // The bar emptied as a tab comes on screen under it in place of another page.
    private val empties = "if (moved && navigationItems.fastAny { it.route == navBackStackEntry?.destination?.route }) {\n" +
        "            onQueryChange(TextFieldValue())\n" +
        "        }"

    @Test
    fun `a tab come back to from search shows the bar empty`() {
        assertTrue("the page's words were left over Home", empties in effect)
    }

    @Test
    fun `only when the page under the bar changes, so a search open when the app is recreated keeps its words`() {
        // moved: another page than the one the bar was over (SearchOpenAfterRecreateTest). A tab emptied whenever it
        // arrived would wipe the words of a search still open over it after a recreation.
        assertFalse("if (navigationItems.fastAny { it.route == navBackStackEntry?.destination?.route }) {" in effect)
    }

    @Test
    fun `a search left open on the tab still comes back, after the bar is emptied`() {
        val take = "val kept = page.savedStateHandle.remove<String>(KEPT_SEARCH)"
        assertTrue(take in effect)
        val emptied = effect.indexOf(empties)
        assertTrue("emptied first, then the kept words go back in", emptied >= 0 && emptied < effect.indexOf(take))
    }

    @Test
    fun `inside search the words stay for the way back`() {
        // Only a tab empties the bar: the effect's one bare clear is the tab's, and a page of results still puts its own
        // words in the bar when it is back on screen, from an album or an artist opened from it.
        assertEquals(1, effect.split("onQueryChange(TextFieldValue())").size - 1)
        assertTrue("if (navBackStackEntry?.destination?.route == SearchFilters.ROUTE && (moved || !searchActive)) {" in effect)
    }

    @Test
    fun `searching still writes its words in the search history`() {
        // Where the words the bar lets go of are kept: both ways of searching write them, unless the history is paused. In the
        // active profile's history (keepOnlineSearch, Unreleased.PROFILES).
        val flat = search.replace(Regex("\\s+"), " ")
        val write = "if (context.dataStore[PauseSearchHistoryKey] != true) { database.query { keepOnlineSearch(it) } }"
        assertEquals("the bar's search and the search screen's", 2, flat.split(write).size - 1)
    }
}
