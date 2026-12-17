/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics.translate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Translate lyrics from the lyrics' three-dot menu (his ask of 17 Dec 2026: "that button should only appear when you
 * toggle it in the lyrics three dot menu", then "Build it like that" on the mock, experiments/features/
 * lyrics-translate-menu/mock-sheet.png). The Translate button is on the lyrics only once Translate button is switched on
 * in that menu, off by default, and without it nothing is translated or asked. The menu has that switch and Settings'
 * own Translate to and AI provider rows under its entries, only while Translate lyrics is on in Settings. Read in the
 * source, as LyricsTranslateRulesTest reads it.
 */
class LyricsTranslateMenuTest {

    private val sources = File("src/main/java/com/dd3boh/outertune")

    /** The text without its comments, so a sentence that names something is not taken for code. */
    private fun code(text: String) = text
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.substringBefore("//") }

    private fun codeAt(path: String) = code(File(sources, path).readText())

    private fun lines(path: String) = codeAt(path).lines().map { it.trim() }

    /** The body of the declaration starting with [start] in [text], up to its closing brace at the start of a line. */
    private fun body(text: String, start: String): String {
        val from = text.indexOf(start)
        assertTrue("`$start` is gone", from >= 0)
        return text.substring(from, text.indexOf("\n}", from))
    }

    @Test
    fun `the Translate button is on the lyrics only with the menu's switch on, and the switch is off by default`() {
        val view = lines("ui/component/LyricsTranslateView.kt")
        assertTrue("val button by rememberPreference(LyricsTranslateButtonKey, false)" in view)
        // Without it there is no translation for the lyrics: no button, no note, no Translate again, no line under them.
        assertTrue("if (!on || !button || !keySet || (lyrics != null && isNoLyrics(lyrics))) return null" in view)
        // And nothing is asked: the provider gets the lyrics only while the button is there.
        assertTrue("val ready = on && button && keySet && setup.usable" in view)
        // The lyrics draw the button from that translation alone.
        assertTrue("if (translation != null) LyricsTranslateButton(translation, textColor)" in lines("ui/component/Lyrics.kt"))
        // The menu keeps the Translate again it was opened with: switched off there, the button takes it away too.
        assertTrue("if (Unreleased.LYRICS_TRANSLATE && onTranslateAgain != null && translateButton) GridMenuItem(" in lines("ui/menu/LyricsMenu.kt"))
        // Every read of the switch says off when it was never set.
        val defaults = sources.walkTopDown().filter { it.extension == "kt" }
            .flatMap { Regex("""rememberPreference\(LyricsTranslateButtonKey, (?:defaultValue = )?(\w+)\)""").findAll(code(it.readText())) }
            .map { it.groupValues[1] }.toList()
        assertTrue("the switch is read somewhere", defaults.isNotEmpty())
        assertEquals(setOf("false"), defaults.toSet())
        assertTrue("val LyricsTranslateButtonKey = booleanPreferencesKey(\"lyricsTranslateButton\")" in lines("constants/PreferenceKeys.kt"))
    }

    @Test
    fun `Translate lyrics turned on in Settings no longer lights the button, which is switched on in the menu`() {
        // The mock's last picture: the button comes back with the switch, and a tap on it shows the translation.
        val rows = codeAt("ui/screens/settings/fragments/LyricsTranslateRows.kt")
        assertEquals("onOnChange(true)", rows.substringAfter("fun turnOn() {").substringBefore("}").trim())
        assertFalse("LyricsTranslateShownKey" in rows)
    }

    @Test
    fun `the menu has its rows only while Translate lyrics is on in Settings, under its entries`() {
        val menu = lines("ui/menu/LyricsMenu.kt")
        assertTrue("val translateOn by rememberPreference(LyricsTranslateOnKey, defaultValue = false)" in menu)
        assertTrue("footer = if (Unreleased.LYRICS_TRANSLATE && translateOn) {" in menu)
        assertTrue("{ LyricsTranslateMenuRows(onProvider = { showTranslateProvider = true }) }" in menu)
        // The grid lays a footer out under its entries and under the line that counts the hidden ones, the full width,
        // and never while the menu is being edited.
        val grid = codeAt("ui/menu/GridMenu.kt")
        assertTrue("if (!editing) footerRow(footer)" in grid.lines().map { it.trim() })
        assertTrue("content = { content(); footerRow(footer) }," in grid.lines().map { it.trim() })
        val footer = body(grid, "private fun LazyGridScope.footerRow(")
        assertTrue("span = { GridItemSpan(maxLineSpan) }" in footer)
    }

    @Test
    fun `the menu's rows are Settings' own, written once, the switch first, then Translate to, then AI provider`() {
        val rows = codeAt("ui/screens/settings/fragments/LyricsTranslateRows.kt")
        // Each row is written once, and both Settings and the menu call it.
        for (title in listOf("lyrics_translate_to", "lyrics_translate_provider", "lyrics_translate_button")) {
            assertEquals(title, 1, Regex("""title = \{ Text\(stringResource\(R\.string\.$title\)\) \}""").findAll(rows).count())
        }
        val settings = body(rows, "fun ColumnScope.LyricsTranslateRows() {")
        val menu = body(rows, "fun LyricsTranslateMenuRows(")
        for (call in listOf("LyricsTranslateProviderRow(", "LyricsTranslateLanguageRow(")) {
            assertTrue("Settings: $call", call in settings)
            assertTrue("the menu: $call", call in menu)
        }
        // Settings' rows keep the marks its search and tours find them by (SettingsIndexTest); the menu's have none.
        assertTrue("LyricsTranslateLanguageRow(inSettings = true)" in settings)
        assertTrue("LyricsTranslateLanguageRow(inSettings = false)" in menu)
        assertTrue("inSettings = true," in settings && "LyricsTranslateProviderRow(inSettings = false, onClick = onProvider)" in menu)
        val marks = rows.lines().map { it.trim() }
        assertTrue("modifier = if (inSettings) Modifier.settingRow(R.string.lyrics_translate_to) else Modifier," in marks)
        assertTrue("modifier = if (inSettings) Modifier.settingRow(R.string.lyrics_translate_provider) else Modifier," in marks)
        assertFalse("settingRow" in menu)
        // In the menu the switch comes first, then the language, the one changed between songs, then the provider.
        val order = listOf("R.string.lyrics_translate_button", "LyricsTranslateLanguageRow(", "LyricsTranslateProviderRow(").map { menu.indexOf(it) }
        assertTrue("$order", order.all { it >= 0 } && order == order.sorted())
        // Under a thin line, as the menu's own Hidden heading has one.
        assertTrue("HorizontalDivider(" in menu)
        // AI provider in the menu is the dialog Settings opens.
        assertTrue("if (showTranslateProvider) LyricsTranslateProviderDialog(onDismiss = { showTranslateProvider = false })" in lines("ui/menu/LyricsMenu.kt"))
        assertEquals(1, Regex("""fun LyricsTranslateProviderDialog\(""").findAll(rows).count())
    }

    @Test
    fun `its one new text is short and plain, in English and French, held from translators`() {
        val english = File("src/main/res/values/strings-ot.xml").readText()
        val french = File("src/main/res/values-fr/strings-ot.xml").readText()
        assertTrue("<string name=\"lyrics_translate_button\" translatable=\"false\">Translate button</string>" in english)
        assertTrue("<string name=\"lyrics_translate_button\" translatable=\"false\">Bouton de traduction</string>" in french)
    }
}
