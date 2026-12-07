/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Import from another app is found where somebody looks for more playlists (#340): the Library's
 * Playlists view, beside making a playlist (its menu, the dialog of its plus, and the page with no
 * playlists), and the same dialog from the plus of the whole Library. After setup it was only under
 * Settings > Backup and restore, and two people with a CSV for more playlists never found it there.
 *
 * Each opens the screen Settings opens, under that screen's name, and only in a build that has it.
 * This reads the source, as the tests of setup's way in do: the flag is a constant of the build,
 * and the screens are drawn by Compose.
 */
class ImportFromLibraryTest {

    private val sources = File("src/main/java/com/dd3boh/outertune")

    /** The text without its comments, so a sentence that names a thing is not taken for the thing. */
    private fun code(path: String) = File(sources, path).readText()
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.substringBefore("//") }

    private val playlists = code("ui/screens/library/LibraryPlaylistsScreen.kt")
    private val library = code("ui/screens/library/LibraryScreen.kt")
    private val dialog = code("ui/dialog/CreatePlaylistDialog.kt")

    private fun strings(folder: String): Map<String, String> =
        Regex("<string name=\"([^\"]+)\"[^>]*>(.*?)</string>", RegexOption.DOT_MATCHES_ALL)
            .findAll(File("src/main/res/$folder/strings-ot.xml").readText())
            .associate { it.groupValues[1] to it.groupValues[2].replace("\\'", "'") }

    @Test
    fun `the way in goes to the screen Settings opens, and only in a build that has it`() {
        assertTrue(
            """if (Unreleased.LIBRARY_IMPORT) ({ navController.navigate("settings/backup/import") }) else null""" in playlists
        )
        // Settings' own row goes to the same screen, which the graph has under the same flag:
        // without the flag there is nothing to go to, and a tap would crash.
        assertTrue("""navController.toSettings("settings/backup/import")""" in code("ui/screens/settings/BackupSettings.kt"))
        assertTrue(
            Regex("""if \(Unreleased\.LIBRARY_IMPORT\) \{\s*screen\("settings/backup/import"\) \{\s*LibraryImportScreen\(navController\)""")
                .containsMatchIn(code("ui/navigation/AppNavGraph.kt"))
        )
    }

    @Test
    fun `the Playlists menu has it right after Create playlist`() {
        val menu = playlists.substringAfter("ActionDropdown(").substringBefore("\n                )\n")
        val createAt = menu.indexOf("R.string.create_playlist")
        val importAt = menu.indexOf("R.string.import_library_title")
        val m3uAt = menu.indexOf("R.string.import_playlist")
        assertTrue("Create playlist is not in the menu", createAt >= 0)
        assertTrue("Import from another app does not follow it", importAt > createAt)
        // Before the m3u import, whose name is the one somebody with a CSV would try first.
        assertTrue("not before Import playlist", m3uAt > importAt)
        // Not in a build without the import: an item that is null is left out of the list.
        assertTrue("actions = listOfNotNull(" in playlists)
        assertTrue("importPlaylists?.let { open ->" in menu.substring(createAt, importAt))
        // With the icon of its row in Settings.
        assertTrue("leadingIcon = { Icon(Icons.Rounded.LibraryAdd, null) }" in menu.substring(importAt))
        assertTrue("icon = { Icon(Icons.Rounded.LibraryAdd, null) }" in code("ui/screens/settings/BackupSettings.kt"))
    }

    @Test
    fun `in French its name takes two even lines in the menu, never a last word by itself`() {
        // "Importer depuis une autre appli" is too long for one line of a menu, and was cut before "appli".
        val item = code("ui/menu/Dropdown.kt").substringAfter("DropdownMenuItem(").substringBefore("onClick = {")
        assertTrue("style = LocalTextStyle.current.copy(lineBreak = LineBreak.Heading)" in item)
    }

    @Test
    fun `the plus's dialog has it beside its answers, from the Playlists view and from the whole Library`() {
        // Both pluses of the Library open the dialog with the way in; Add to playlist's does not.
        assertTrue(
            Regex("""CreatePlaylistDialog\(\s*onDismiss = \{ showCreatePlaylistDialog = false \},\s*onImport = importPlaylists,\s*\)""")
                .containsMatchIn(playlists)
        )
        assertTrue("onImport = libraryImport(navController)" in library)
        assertFalse("onImport" in code("ui/dialog/AddToPlaylistDialog.kt"))
        // At the other end of the buttons' row, as ListenBrainz's "Get my token", and the dialog is
        // closed as the import screen opens, or Back from there would find it still up.
        val side = dialog.substringAfter("buttonsStart = onImport?.let { toImport ->").substringBefore("onDone = ")
        assertTrue("no way in at the start of the buttons", "TextButton(" in side)
        assertTrue(Regex("""onDismiss\(\)\s*toImport\(\)""").containsMatchIn(side))
        assertTrue("Text(stringResource(R.string.import_library_title))" in side)
    }

    @Test
    fun `the dialog's way in is drawn upright and on a phone on its side`() {
        val text = code("ui/dialog/Dialog.kt").substringAfter("fun TextFieldDialog(").substringBefore("\n}\n")
        // Upright, in the buttons' row; on its side, where the buttons stand beside the field, under it all.
        assertTrue("buttonsStart = buttonsStart," in text)
        assertTrue("Box(Modifier.align(Alignment.Start)) { buttonsStart() }" in text)
        // Where it does not fit beside Cancel and OK (French, on most phones), it takes a line of its own above them,
        // and OK is never left alone under Cancel.
        assertTrue("answersTogether = true," in text)
        assertTrue("answersTogether = answersTogether," in code("ui/dialog/Dialog.kt").substringAfter("fun DefaultDialog("))
    }

    @Test
    fun `the page with no playlists has it under its words, in list and grid alike`() {
        assertEquals(2, Regex("""text = stringResource\(R\.string\.library_playlist_empty\),""").findAll(playlists).count())
        assertEquals(2, Regex("""action = importPlaylists\?\.let \{ open -> \{ ImportButton\(open\) \} \},""").findAll(playlists).count())
        // Setup's kind of button for the same thing: tonal, beside I have a backup.
        val button = playlists.substringAfter("private fun ImportButton(").substringBefore("\n}\n")
        assertTrue("FilledTonalButton(onClick = onClick" in button)
        assertTrue("Text(stringResource(R.string.import_library_title))" in button)
        val empty = code("ui/component/EmptyPlaceholder.kt")
        assertEquals("both kinds of placeholder draw it", 2, Regex("""action: \(@Composable \(\) -> Unit\)\? = null""").findAll(empty).count())
        assertEquals(2, Regex("""if \(action != null\) \{\s*Spacer\(Modifier\.height\(16\.dp\)\)\s*action\(\)""").findAll(empty).count())
    }

    @Test
    fun `everywhere it has the name of the screen it opens, in English and in French`() {
        for (folder in listOf("values", "values-fr")) {
            val words = strings(folder)
            assertEquals(folder, words["setup_import_playlists"], words["import_library_title"])
        }
        assertEquals("Import from another app", strings("values").getValue("import_library_title"))
        assertEquals("Importer depuis une autre appli", strings("values-fr").getValue("import_library_title"))
        // No words of its own: the menu, the dialog and the empty page all use the screen's title.
        for (source in listOf(playlists, dialog)) assertFalse("R.string.setup_import_playlists" in source)
    }
}
