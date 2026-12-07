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
 * Everything tags kept whole at "&" and "," change hangs on Unreleased.TAGS_KEEP_AMPERSAND, held in the debug app:
 * without it the scanners cut as before (ArtistCredit.fromTag), a rescan links as before, the two rows of Local
 * media are not there and their settings are never read. Read from the source, as ReleasedFlagsTest does, since a
 * flag is a constant of the build.
 */
class TagsKeepAmpersandFlagTest {

    private val sources = File("src/main/java/com/dd3boh/outertune")

    /** The text without its comments, so a sentence that names the flag is not taken for a read of it. */
    private fun code(text: String) = text
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.substringBefore("//") }

    private fun codeAt(path: String) = code(File(sources, path).readText())

    private val kotlinFiles = sources.walkTopDown().filter { it.extension == "kt" }.toList()

    private fun assertWritten(path: String, written: String) =
        assertTrue("$path no longer has `$written` as it was", written in codeAt(path).lines().map { it.trim() })

    private val scanner = codeAt("utils/scanners/LocalMediaScanner.kt")

    /** The body of [function] in LocalMediaScanner, up to the next function. */
    private fun body(function: String): String {
        val start = scanner.indexOf("fun $function(")
        assertTrue("LocalMediaScanner has no $function", start >= 0)
        val next = Regex("""\n\s*(?:private\s+)?(?:suspend\s+)?fun\s""").find(scanner, start + 1)
        return scanner.substring(start, next?.range?.first ?: scanner.length)
    }

    @Test
    fun `the flag is held in the debug app and shipped nowhere`() {
        val value = Regex("""^\s*val TAGS_KEEP_AMPERSAND = (.+?)\s*$""", RegexOption.MULTILINE)
            .find(codeAt("constants/Unreleased.kt"))?.groupValues?.get(1)
        assertEquals("BuildConfig.DEBUG && BuildConfig.BUILD_TYPE == \"debug\"", value)
        val released = File("src/test/java/com/dd3boh/outertune/constants/ReleasedFlagsTest.kt").readText()
        assertFalse("TAGS_KEEP_AMPERSAND is among the flags of every build", "\"TAGS_KEEP_AMPERSAND\"" in released)
    }

    @Test
    fun `it is read by the scan, the Local media page and the search of Settings only`() {
        val readers = kotlinFiles
            .filter { it.name != "Unreleased.kt" && Regex("""Unreleased\.TAGS_KEEP_AMPERSAND\b""").containsMatchIn(code(it.readText())) }
            .map { it.relativeTo(sources).path }
            .toSet()
        assertEquals(
            setOf("utils/scanners/LocalMediaScanner.kt", "ui/screens/settings/LocalPlayerSettings.kt", "ui/screens/settings/SettingsIndex.kt"),
            readers,
        )
    }

    @Test
    fun `each sync reads the settings behind the flag and hands the rules on`() {
        val line = "val tagRules = if (Unreleased.TAGS_KEEP_AMPERSAND) TagNames.rules(context) else null"
        for (sync in listOf("quickSync", "fullSync", "fullMediaStoreSync")) {
            val code = body(sync)
            assertTrue("$sync does not read the rules behind the flag", line in code.lines().map { it.trim() })
            assertTrue("$sync does not hand the rules to syncDB", "tagRules = tagRules" in code)
        }
        // Read nowhere else: without the flag the two settings are never looked at.
        val reads = kotlinFiles.flatMap { file -> Regex("""TagNames\.rules\(""").findAll(code(file.readText())).map { file.name }.toList() }
        assertEquals(List(3) { "LocalMediaScanner.kt" }, reads)
        // Every file read gets them: the two readers' calls, and advancedScan to the extractor.
        val calls = scanner.lines().filter { "advancedScan(" in it && "fun advancedScan(" !in it }
        assertEquals(5, calls.size)
        calls.forEach { assertTrue(it.trim(), it.trim().endsWith(", tagRules)") || it.trim().endsWith(", tagRules))")) }
        assertWritten("utils/scanners/LocalMediaScanner.kt", "advancedScannerImpl.getAllMetadataFromFile(file, tagRules)")
    }

    @Test
    fun `the readers cut as before without the rules and through TagNames with them`() {
        for (name in listOf("TagLibScanner.kt", "FFmpegScanner.kt", "LocalMediaScanner.kt")) {
            val code = codeAt("utils/scanners/$name")
            assertTrue("$name: no ArtistCredit.fromTag", "ArtistCredit.fromTag(" in code)
            assertTrue("$name: no TagNames.artists", "TagNames.artists(" in code)
            assertTrue("$name: no TagNames.genres", "TagNames.genres(" in code)
        }
        assertTrue(codeAt("utils/scanners/TagLibScanner.kt").contains("if (rules != null) {"))
        assertTrue(codeAt("utils/scanners/FFmpegScanner.kt").contains("if (rules != null) {"))
        assertTrue(body("fullMediaStoreSync").contains("if (tagRules != null) {"))
        // A rescan links by the very same name only with the rules, by a name's part as before without them.
        val sync = body("syncDB")
        assertEquals(2, Regex("""if \(tagRules != null\) TagNames\.sameName\(""").findAll(sync).count())
        assertTrue("closestMatch(it.name, dbQuery)" in sync)
        assertTrue("genreByNameFuzzy(it.title).firstOrNull()" in sync)
    }

    @Test
    fun `the two rows are drawn behind the flag only, and the scanner card does not read it`() {
        assertWritten("ui/screens/settings/LocalPlayerSettings.kt", "if (Unreleased.TAGS_KEEP_AMPERSAND) TagNamesFrag(onSaved = { rescanAsked++ })")
        val drawers = kotlinFiles.filter { it.name != "TagNamesFrag.kt" && "TagNamesFrag(" in code(it.readText()) }.map { it.name }
        assertEquals(listOf("LocalPlayerSettings.kt"), drawers)
        val card = codeAt("ui/screens/settings/fragments/LocalMediaSettingsFrag.kt")
        assertFalse("TAGS_KEEP_AMPERSAND" in card)
        assertTrue("the card no longer rescans when asked", "launchNow(true)" in card)
        // Setup's scanner card asks for no rescan.
        assertTrue("LocalScannerFrag()" in codeAt("ui/screens/SetupWizard.kt"))
        // The search of Settings finds the rows only where they are drawn.
        val entries = File(sources, "ui/screens/settings/SettingsIndex.kt").readLines().filter { "R.string.tag_names_" in it }
        assertEquals(2, entries.size)
        entries.forEach { assertTrue(it.trim(), "there = Unreleased.TAGS_KEEP_AMPERSAND" in it) }
    }

    private val english = File("src/main/res/values/strings-ot.xml").readText()
    private val french = File("src/main/res/values-fr/strings-ot.xml").readText()

    /** Every text of the feature in [xml], by name, with its attributes and its words. */
    private fun texts(xml: String): Map<String, Pair<String, String>> =
        Regex("""<string name="(tag_names_[a-z_]+|search_words_tag_names)"([^>]*)>(.*?)</string>""")
            .findAll(xml)
            .associate { it.groupValues[1] to (it.groupValues[2] to it.groupValues[3]) }

    @Test
    fun `its texts are held from translators, each with its French`() {
        val en = texts(english)
        assertEquals("the texts could not all be found", 9, en.size)
        assertEquals(en.keys, texts(french).keys)
        for ((language, xml) in listOf("English" to english, "French" to french)) {
            for ((name, text) in texts(xml)) {
                assertTrue("$language $name is open to translators", "translatable=\"false\"" in text.first)
            }
        }
    }

    @Test
    fun `its texts are short and plain, in both languages`() {
        for ((language, xml) in listOf("English" to english, "French" to french)) {
            for ((name, text) in texts(xml)) {
                val words = text.second
                assertFalse("$language $name has a long dash", '—' in words || '–' in words)
                assertFalse("$language $name has an exclamation mark", '!' in words)
                assertTrue("$language $name runs to more than two sentences", Regex("""[.?](?=\s|$)""").findAll(words).count() <= 2)
                assertTrue("$language $name runs to ${words.length} characters", words.length <= 120)
            }
        }
    }
}
