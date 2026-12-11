/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.search

import com.dd3boh.outertune.utils.WhyStopped
import com.dd3boh.outertune.viewmodels.LocalFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Local files in the search, Chauuyyy's ask (his yes of 10 Dec 2026, for 0.14), behind Unreleased.LOCAL_FILES_SEARCH for
 * testers first: On this phone at the end of the library search's chips, and Search library on a search on YouTube Music
 * that failed for want of a connection. The decisions are plain functions (LocalFilesSearch, WhyStopped.noConnection);
 * where a flag or a layout decides, the source is read, as ReleasedFlagsTest does. The queries are PhoneSearchSqlTest's.
 */
class LocalFilesSearchTest {

    private val sources = File("src/main/java/com/dd3boh/outertune")

    /** The text without its comments, so a sentence that names the flag is not taken for a read of it. */
    private fun code(text: String) = text
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.substringBefore("//") }

    private fun codeAt(path: String) = code(File(sources, path).readText())

    private fun assertWritten(path: String, written: String) =
        assertTrue("$path no longer has `$written` as it was", written in codeAt(path).lines().map { it.trim() })

    private val read = Regex("""Unreleased\.LOCAL_FILES_SEARCH\b""")

    @Test
    fun `the flag is the testers' and ships nowhere yet`() {
        val value = Regex("""^\s*val LOCAL_FILES_SEARCH = (.+?)\s*$""", RegexOption.MULTILINE)
            .find(codeAt("constants/Unreleased.kt"))?.groupValues?.get(1)
        assertEquals("BuildConfig.PREVIEW_FEATURES", value)
        val released = File("src/test/java/com/dd3boh/outertune/constants/ReleasedFlagsTest.kt").readText()
        assertFalse("LOCAL_FILES_SEARCH is among the flags of every build", "\"LOCAL_FILES_SEARCH\"" in released)
    }

    @Test
    fun `it is read by the two searches only, once where each thing is decided`() {
        val readers = sources.walkTopDown()
            .filter { it.extension == "kt" && it.name != "Unreleased.kt" }
            .associate { it.relativeTo(sources).path to read.findAll(code(it.readText())).count() }
            .filterValues { it > 0 }
        assertEquals(
            mapOf(
                // What the chip is offered from, and whether the search keeps to the phone.
                "viewmodels/LocalSearchViewModel.kt" to 2,
                // The chip.
                "ui/screens/search/LocalSearchScreen.kt" to 1,
                // The button, on a failed search.
                "ui/screens/search/OnlineSearchResult.kt" to 1,
                // The bar that answers it.
                "ui/screens/search/SearchScreen.kt" to 1,
            ),
            readers,
        )
    }

    @Test
    fun `each read is written as it was, with nothing added to it`() {
        // Without the flag: nothing is looked up for the chip, the search asks what it always asked, no chip, no button,
        // and the bar listens for nothing.
        assertWritten(
            "viewmodels/LocalSearchViewModel.kt",
            "val phoneFiles: StateFlow<Boolean> = (if (Unreleased.LOCAL_FILES_SEARCH) database.hasPhoneSongs() else flowOf(false))",
        )
        assertWritten(
            "viewmodels/LocalSearchViewModel.kt",
            "Triple(query, filter, LocalFilesSearch.phoneOnly(Unreleased.LOCAL_FILES_SEARCH, lit, files))",
        )
        assertWritten(
            "ui/screens/search/LocalSearchScreen.kt",
            "trailing = if (LocalFilesSearch.chipOffered(Unreleased.LOCAL_FILES_SEARCH, phoneFiles)) (@Composable {",
        )
        assertWritten(
            "ui/screens/search/OnlineSearchResult.kt",
            "onSearchLibrary = if (Unreleased.LOCAL_FILES_SEARCH) viewModel::searchLibrary else null,",
        )
        assertWritten("ui/screens/search/SearchScreen.kt", "if (Unreleased.LOCAL_FILES_SEARCH) {")
    }

    @Test
    fun `the chip is offered once the library has a file, and keeps the search to the phone while it is there and lit`() {
        assertTrue(LocalFilesSearch.chipOffered(flag = true, phoneFiles = true))
        assertFalse("a library of YouTube Music alone", LocalFilesSearch.chipOffered(flag = true, phoneFiles = false))
        assertFalse("without the flag", LocalFilesSearch.chipOffered(flag = false, phoneFiles = true))
        assertTrue(LocalFilesSearch.phoneOnly(flag = true, lit = true, phoneFiles = true))
        assertFalse(LocalFilesSearch.phoneOnly(flag = true, lit = false, phoneFiles = true))
        // Lit before the last file left the library: gone from the row, it keeps the search to nothing.
        assertFalse(LocalFilesSearch.phoneOnly(flag = true, lit = true, phoneFiles = false))
        assertFalse(LocalFilesSearch.phoneOnly(flag = false, lit = true, phoneFiles = true))
    }

    @Test
    fun `the library is offered where the search failed for want of a connection, and only there`() {
        // No network: "No network connection" (LoadFailed), whatever the failure came to.
        for (kind in listOf(null, WhyStopped.Kind.NO_ANSWER, WhyStopped.Kind.OTHER, WhyStopped.Kind.SIGN_IN_REFUSED)) {
            assertTrue("$kind", WhyStopped.noConnection(kind, online = false))
        }
        // A network that doesn't get through to YouTube: "YouTube can't be reached".
        assertTrue(WhyStopped.noConnection(WhyStopped.Kind.NO_ANSWER, online = true))
        // YouTube answered: a sign-in it refused, or another error, is not the connection's doing.
        assertFalse(WhyStopped.noConnection(WhyStopped.Kind.SIGN_IN_REFUSED, online = true))
        assertFalse(WhyStopped.noConnection(WhyStopped.Kind.OTHER, online = true))
    }

    @Test
    fun `Not in your library is not said under On this phone, where a song of the library may just be no file`() {
        assertTrue(saysNotInLibrary(LocalFilter.ALL, onPhone = false))
        assertTrue(saysNotInLibrary(LocalFilter.SONG, onPhone = false))
        for (filter in LocalFilter.entries) assertFalse(filter.name, saysNotInLibrary(filter, onPhone = true))
        // The result's own, so the line goes with what was found and not with the chip as it is now.
        assertTrue("if (saysNotInLibrary(result.filter, result.onPhone)) {" in codeAt("ui/screens/search/LocalSearchScreen.kt"))
    }

    @Test
    fun `under the chip the search asks the phone's five searches, each with the words and the limit it is handed`() {
        val model = codeAt("viewmodels/LocalSearchViewModel.kt")
        assertTrue("val searches = if (phoneOnly) onThePhone else inLibrary" in model)
        val phone = model.substringAfter("private val onThePhone = Searches(").substringBefore("\n    )")
        val library = model.substringAfter("private val inLibrary = Searches(").substringBefore("\n    )")
        for ((kind, function) in listOf(
            "songs" to "Songs", "albums" to "Albums", "artists" to "Artists", "artistSongs" to "ArtistSongs", "playlists" to "Playlists",
        )) {
            assertTrue(phone, "$kind = { term, n -> database.searchPhone$function(term, n) }," in phone)
            // The library's as they were.
            assertTrue(library, "$kind = { term, n -> database.search$function(term, n) }," in library)
        }
        // What was found says it was found under the chip, for the line under an empty search.
        assertTrue("onPhone = phoneOnly," in model)
        assertTrue("flowOf(LocalSearchResult(\"\", filter, emptyMap(), phoneOnly))" in model)
    }

    @Test
    fun `the database runs LibrarySql's own queries, the ones PhoneSearchSqlTest runs`() {
        val daos = listOf("db/daos/SongsDao.kt", "db/daos/AlbumsDao.kt", "db/daos/ArtistsDao.kt", "db/daos/PlaylistsDao.kt")
            .joinToString("\n") { codeAt(it) }
        for ((query, function) in listOf(
            "SEARCH_PHONE_SONGS" to "fun searchPhoneSongs(query: String, previewSize: Int = Int.MAX_VALUE): Flow<List<Song>>",
            "SEARCH_PHONE_ALBUMS" to "fun searchPhoneAlbums(query: String, previewSize: Int = Int.MAX_VALUE): Flow<List<Album>>",
            "SEARCH_PHONE_ARTISTS" to "fun searchPhoneArtists(query: String, previewSize: Int = Int.MAX_VALUE): Flow<List<Artist>>",
            "SEARCH_PHONE_ARTIST_SONGS" to "fun searchPhoneArtistSongs(query: String, previewSize: Int = Int.MAX_VALUE): Flow<List<Song>>",
            "SEARCH_PHONE_PLAYLISTS" to "fun searchPhonePlaylists(query: String, previewSize: Int = Int.MAX_VALUE): Flow<List<Playlist>>",
            "HAS_PHONE_SONGS" to "fun hasPhoneSongs(): Flow<Boolean>",
        )) {
            val annotation = "@Query(LibrarySql.$query)"
            val at = daos.indexOf(annotation)
            assertTrue("$query is run by no DAO", at >= 0)
            assertTrue("$query is not what $function runs", daos.substring(at + annotation.length).trimStart().startsWith(function))
        }
    }

    @Test
    fun `On this phone sits at the end of the row, drawn as the row's chips are, and the kind lit beside it stays`() {
        val row = codeAt("ui/component/ChipsRow.kt").substringAfter("fun <E> ChipsRow(").substringBefore("@Immutable")
        // After the row's chips, with their spacing. With nothing there, the row is as it always was.
        assertTrue(row, "trailing: (@Composable () -> Unit)? = null," in row)
        assertTrue(row, row.indexOf("chips.forEach") in 0 until row.indexOf("if (trailing != null) {"))
        val screen = codeAt("ui/screens/search/LocalSearchScreen.kt")
        val chips = screen.substringAfter("ChipsRow(").substringBefore("val columns = rememberListColumns()")
        // No chip moves: All first, as ever, and the kinds before it.
        assertTrue(chips, chips.indexOf("LocalFilter.PLAYLIST to stringResource(R.string.filter_playlists)") in 0 until chips.indexOf("trailing ="))
        assertTrue(chips, "onValueUpdate = { viewModel.filter.value = it }," in chips)
        assertTrue(chips, "OnThisPhoneChip(selected = onPhone, onClick = { viewModel.onPhone.value = !onPhone })" in chips)
        val chip = screen.substringAfter("private fun OnThisPhoneChip(")
        assertTrue(chip, "colors = FilterChipDefaults.filterChipColors(containerColor = MaterialTheme.colorScheme.surface)," in chip)
        assertTrue(chip, "label = { Text(stringResource(R.string.on_this_phone)) }," in chip)
        // A place, not a kind: the phone before the words.
        assertTrue(chip, "imageVector = Icons.Rounded.Smartphone," in chip)
    }

    @Test
    fun `a search that failed for want of a connection offers the library beside Retry, in the bar's own words`() {
        val note = codeAt("ui/component/WhyStoppedNote.kt")
        val failed = note.substringAfter("fun FailedNote(").substringBefore("fun KeptAlbumNote(")
        assertTrue(failed, "val library = onSearchLibrary?.takeIf { WhyStopped.noConnection(kind, online) }" in failed)
        assertTrue(failed, "WhyStoppedNote(cause, onSignIn, onRetry, modifier, onProxy, margin, onSearchLibrary = library)" in failed)
        assertTrue(failed, "null -> if (onRetry != null) LoadFailed(onRetry = onRetry, modifier = modifier, onSearchLibrary = library)" in failed)
        // "YouTube can't be reached" has it after its own buttons; the sign-in's card never.
        val card = note.substringAfter("fun WhyStoppedNote(").substringBefore("fun rememberSignedIn(")
        val unreachable = card.substringAfter("Cause.UNREACHABLE -> NoteCard(").substringBefore("Cause.REGION ->")
        val library = "if (onSearchLibrary != null) NoteButton(searchLibraryLabel(stringResource(R.string.search_library)), onSearchLibrary)"
        assertTrue(unreachable, library in unreachable)
        assertTrue(unreachable, unreachable.indexOf("NoteButton(stringResource(R.string.retry), onRetry)") in 0 until unreachable.indexOf(library))
        assertFalse(card.substringAfter("Cause.SIGN_IN -> NoteCard(").substringBefore("Cause.UNREACHABLE ->").contains("onSearchLibrary"))
        // "No network connection": Retry as it was, and the library's search beside it, with its picture, when offered.
        val load = codeAt("ui/component/LoadFailed.kt").substringAfter("fun LoadFailed(")
        assertTrue(load, "if (onSearchLibrary == null) {" in load)
        val offered = load.substringAfter("} else {")
        assertTrue(offered, "FlowRow(horizontalArrangement = Arrangement.Center) {" in offered)
        assertTrue(offered, offered.indexOf("Text(stringResource(R.string.retry))") in 0 until offered.indexOf("TextButton(onClick = onSearchLibrary) {"))
        assertTrue(offered, "imageVector = Icons.Rounded.LibraryMusic," in offered)
        assertTrue(offered, "Text(searchLibraryLabel(stringResource(R.string.search_library)))" in offered)
    }

    @Test
    fun `the button wears the words the bar shows for the library, translated wherever the bar is`() {
        assertEquals("Search library", searchLibraryLabel("Search library…"))
        assertEquals("Rechercher dans votre bibliothèque", searchLibraryLabel("Rechercher dans votre bibliothèque…"))
        assertEquals("Søk gjennom biblioteket", searchLibraryLabel("Søk gjennom biblioteket …"))
        val bar = Regex("""<string name="search_library">([^<]+)</string>""")
        val labels = File("src/main/res").listFiles { f -> f.isDirectory && f.name.startsWith("values") }!!
            .mapNotNull { File(it, "strings.xml").takeIf { f -> f.isFile } }
            .mapNotNull { bar.find(it.readText())?.groupValues?.get(1) }
        assertTrue(labels.size > 40)
        for (label in labels) {
            val button = searchLibraryLabel(label)
            assertTrue(label, button.isNotBlank() && !button.endsWith("…") && !button.endsWith("."))
        }
    }

    @Test
    fun `Search library turns the bar to the library with the page's words, then opens it`() {
        val model = codeAt("viewmodels/OnlineSearchViewModel.kt")
        assertTrue("val libraryAsked = MutableSharedFlow<Unit>(extraBufferCapacity = 1)" in model)
        assertTrue(model.substringAfter("fun searchLibrary() {").substringBefore("}").contains("libraryAsked.tryEmit(Unit)"))
        val bar = codeAt("ui/screens/search/SearchScreen.kt")
        val heard = bar.substringAfter("if (Unreleased.LOCAL_FILES_SEARCH) {").substringBefore("val shouldShowSearchBar")
        // Over a page of results only, through its own model, the one its chips and Retry use.
        assertTrue(heard, "?.takeIf { it.destination.route == SearchFilters.ROUTE }" in heard)
        assertTrue(heard, "?.let { entry -> hiltViewModel<OnlineSearchViewModel>(entry) }" in heard)
        val asked = heard.substringAfter("page.libraryAsked.collect { _ ->")
        // The bar's own switch, kept as a tap on it keeps it; the words of the search that failed; opened last, once the
        // bar is on the library, so YouTube's side never shows first.
        val source = asked.indexOf("searchSource = SearchSource.LOCAL")
        val words = asked.indexOf("onQueryChange(TextFieldValue(page.query, TextRange(page.query.length)))")
        val waits = asked.indexOf("withTimeoutOrNull(1_000) { snapshotFlow { searchSource }.first { it == SearchSource.LOCAL } }")
        val opens = asked.indexOf("openSearch(true)")
        assertTrue(asked, source >= 0 && words > source && waits > words && opens > waits)
        assertTrue(heard, "val openSearch by rememberUpdatedState(onSearchActiveChange)" in heard)
    }

    private val english = File("src/main/res/values/strings-ot.xml").readText()
    private val french = File("src/main/res/values-fr/strings-ot.xml").readText()

    @Test
    fun `its one text is held from translators, with its French, short and plain`() {
        val text = Regex("""<string name="on_this_phone"([^>]*)>(.*?)</string>""")
        val en = text.find(english)
        val fr = text.find(french)
        assertEquals("On this phone", en?.groupValues?.get(2))
        assertEquals("Sur ce téléphone", fr?.groupValues?.get(2))
        for (found in listOf(en!!, fr!!)) {
            assertTrue(found.value, "translatable=\"false\"" in found.groupValues[1])
            // No long dash of either kind.
            assertFalse(found.value, '\u2014' in found.value || '\u2013' in found.value)
        }
    }
}
