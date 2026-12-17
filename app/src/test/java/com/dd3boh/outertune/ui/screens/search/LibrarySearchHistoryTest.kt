/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The library search's own search history (17 Dec 2026, Mel: "the lack of search history when you search in your library
 * is sickening"). A list of its own (LibrarySearchHistory, schema 30), apart from YouTube Music's, shown as that one is:
 * with nothing typed, newest first, in the same rows (SuggestionItem); a tap searches again, the cross lets one go, the
 * arrow puts the words back in the bar. Kept once a search is done, never as it is typed: the bar's search key, a result
 * played or opened, a search of the history tapped. Pause search history pauses both, Clear search history clears both
 * (LibrarySearchHistorySqlTest). Where the code decides, the source is read, as LocalFilesSearchTest does.
 */
class LibrarySearchHistoryTest {

    private val sources = File("src/main/java/com/dd3boh/outertune")

    /** The text without its comments, so a sentence that names a call is not taken for one. */
    private fun code(text: String) = text
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.substringBefore("//") }

    private fun codeAt(path: String) = code(File(sources, path).readText())

    /** Every run of spaces and line ends as one space, so a call reads the same however it is wrapped. */
    private fun flat(text: String) = text.replace(Regex("\\s+"), " ")

    private val screen = codeAt("ui/screens/search/LocalSearchScreen.kt")
    private val bar = codeAt("ui/screens/search/SearchScreen.kt")
    private val model = codeAt("viewmodels/LocalSearchViewModel.kt")

    @Test
    fun `the words kept are the words searched, without the spaces around them`() {
        assertEquals("daft punk", libraryHistoryWords("  daft punk "))
        assertEquals("c", libraryHistoryWords("c"))
        assertNull(libraryHistoryWords(""))
        assertNull(libraryHistoryWords("   "))
    }

    @Test
    fun `a library search is kept where it is done, and nowhere else`() {
        val shown = flat(screen)
        // A song played, an album, an artist or a playlist opened: the words that found it, before the page goes.
        assertTrue(shown, "onPlay = { keepSearch(result.query)" in shown)
        for (page in listOf("\"album/\${item.id}\"", "\"artist/\${item.id}\"", "item.navigationRoute")) {
            assertTrue(page, ".clickable { keepSearch(result.query) onDismiss() navController.navigate($page) }" in shown)
        }
        // A search of the history tapped again.
        val row = shown.substringAfter("SuggestionItem(").substringBefore("onDelete =")
        assertTrue(row, "keepSearch(kept.query)" in row)
        assertEquals("those five in the screen", 5, Regex("""keepSearch\(""").findAll(screen).count())
        assertTrue(shown, "val keepSearch: (String) -> Unit = { words -> saveLibrarySearch(context, database, words) }" in shown)

        // The bar's search key, on the library's side.
        val local = flat(bar).substringAfter("} else if (searchSource == SearchSource.LOCAL &&").substringBefore("} else {")
        assertTrue(local, "focusManager.clearFocus(true) saveLibrarySearch(context, database, it)" in local)

        // Nowhere else in the app, and never from the words as they are typed.
        val callers = sources.walkTopDown()
            .filter { it.extension == "kt" }
            .associate { it.relativeTo(sources).path to Regex("""(?<!fun )saveLibrarySearch\(""").findAll(code(it.readText())).count() }
            .filterValues { it > 0 }
        assertEquals(mapOf("ui/screens/search/LocalSearchScreen.kt" to 1, "ui/screens/search/SearchScreen.kt" to 1), callers)
        val typed = screen.substringAfter("LaunchedEffect(query) {").substringBefore("\n    }\n")
        assertTrue(typed, "viewModel.query.value = query" in typed)
        assertFalse(typed, "keepSearch" in typed || "saveLibrarySearch" in typed)
    }

    @Test
    fun `paused, nothing is kept, as YouTube Music's searches are not`() {
        val save = screen.substringAfter("internal fun saveLibrarySearch(").substringBefore("\n}\n")
        val paused = save.indexOf("if (context.dataStore[PauseSearchHistoryKey] == true) return")
        assertTrue(save, paused >= 0 && paused < save.indexOf("keepLibrarySearch(kept)"))
        assertTrue(save, "val kept = libraryHistoryWords(words) ?: return" in save)
    }

    @Test
    fun `the history shows with nothing typed, in the rows of YouTube Music's`() {
        // Only with nothing typed: while typing, the results come in as the words do.
        assertTrue(model, "val history: StateFlow<List<LibrarySearchHistory>> = query" in model)
        assertTrue(model, ".flatMapLatest { empty -> if (empty) database.librarySearchHistory() else flowOf(emptyList()) }" in flat(model))

        // The same row as YouTube Music's history: its picture, the cross and the arrow.
        val list = flat(screen).substringAfter("itemsInColumns( items = history,").substringBefore("result.map.forEach")
        assertTrue(list, "SuggestionItem( query = kept.query, online = false," in list)
        assertTrue(list, "onDelete = { database.query { delete(kept) } }" in list)
        assertTrue(list, "onFillTextField = { onQueryChange(TextFieldValue(text = kept.query, selection = TextRange(kept.query.length))) }" in list)
        val item = codeAt("ui/screens/search/OnlineSearchScreen.kt").substringAfter("fun SuggestionItem(")
        assertTrue(item, "if (online) Icons.Rounded.Search else Icons.Rounded.History," in item)
        assertTrue(item, "if (!online) {" in item)

        // A tap searches again at once, the keyboard put away so what it finds shows.
        val tap = list.substringAfter("onClick = {").substringBefore("onDelete =")
        for (step in listOf(
            "onQueryChange(TextFieldValue(text = kept.query, selection = TextRange(kept.query.length)))",
            "viewModel.query.value = kept.query",
            "focusManager.clearFocus()",
            "keepSearch(kept.query)",
        )) assertTrue(step, step in tap)

        // Above the results, and the bar hands the screen its words.
        assertTrue(screen.indexOf("items = history,") in 0 until screen.indexOf("result.map.forEach"))
        assertTrue("LocalSearchScreen( query = query.text, onQueryChange = onQueryChange," in flat(bar))
    }

    @Test
    fun `between the history and the results the list starts at its top`() {
        // Kept by its first row, a list that changes from one to the other opened it as far down as the other had been.
        val shown = flat(screen)
        assertTrue(shown, "val showsHistory = history.isNotEmpty()" in shown)
        val side = shown.substringAfter("SideEffect {").substringBefore("LaunchedEffect(")
        assertTrue(side, "if (showedHistory[0] != showsHistory) { showedHistory[0] = showsHistory lazyListState.requestScrollToItem(0) }" in side)
    }
}
