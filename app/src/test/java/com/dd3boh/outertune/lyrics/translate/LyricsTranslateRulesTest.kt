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
 * Translate lyrics' rules that a unit test cannot run, read in the source as ReleasedFlagsTest reads it: the flag
 * holds everything back, nothing of it runs anywhere but on the lyrics and Settings, the key is in no setting and in
 * no backup, and no log line names the key, the lines or the answer.
 */
class LyricsTranslateRulesTest {

    private val sources = File("src/main/java/com/dd3boh/outertune")
    private val translate = File(sources, "lyrics/translate")

    /** The text without its comments, so a sentence that names something is not taken for code. */
    private fun code(text: String) = text
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.substringBefore("//") }

    /** The code of the source at [path], under the app's sources. */
    private fun codeAt(path: String) = code(File(sources, path).readText())

    private fun assertWritten(path: String, written: String) =
        assertTrue("$path no longer has `$written` as it was", written in codeAt(path).lines().map { it.trim() })

    private fun kotlinFiles(dir: File) = dir.walkTopDown().filter { it.extension == "kt" }.toList()

    @Test
    fun `the flag is the debug app's alone`() {
        val flag = Regex("""^\s*val LYRICS_TRANSLATE = (.+?)\s*$""", RegexOption.MULTILINE).find(codeAt("constants/Unreleased.kt"))
        assertEquals("BuildConfig.DEV_BUILD && BuildConfig.BUILD_TYPE == \"debug\"", flag?.groupValues?.get(1))
    }

    @Test
    fun `everything new is behind the flag, read first where the lyrics, their menu and Settings meet it`() {
        assertWritten("ui/component/Lyrics.kt", "val translation = if (Unreleased.LYRICS_TRANSLATE) rememberLyricsTranslation(lyricsModel, mediaMetadata) else null")
        assertWritten("ui/screens/settings/fragments/LyricFrag.kt", "if (Unreleased.LYRICS_TRANSLATE) {")
        assertWritten("ui/menu/LyricsMenu.kt", "if (Unreleased.LYRICS_TRANSLATE && onTranslateAgain != null && translateButton) GridMenuItem(")
        // The menu's rows (Translate button, Translate to, AI provider) too: LyricsTranslateMenuTest.
        assertWritten("ui/menu/LyricsMenu.kt", "footer = if (Unreleased.LYRICS_TRANSLATE && translateOn) {")
        val index = codeAt("ui/screens/settings/SettingsIndex.kt").lines().filter { "R.string.lyrics_translate" in it }
        assertEquals(3, index.size)
        for (line in index) assertTrue(line, line.trim().endsWith("there = Unreleased.LYRICS_TRANSLATE),"))
        // The button, the note and the provider's dialog in the lyrics all come from the gated translation.
        val lyrics = codeAt("ui/component/Lyrics.kt")
        assertTrue("if (translation != null) LyricsTranslateButton(translation, textColor)" in lyrics)
        assertTrue("onTranslateAgain = translation?.again," in lyrics)
        // And the rows are only drawn from the gate.
        val frag = codeAt("ui/screens/settings/fragments/LyricFrag.kt")
        assertTrue(frag.indexOf("LyricsTranslateRows()") > frag.indexOf("if (Unreleased.LYRICS_TRANSLATE) {"))
    }

    @Test
    fun `Latin letters as they are said have a flag of their own, the debug app's, read by the lyrics view alone`() {
        val flag = Regex("""^\s*val LYRICS_LATIN_AS_SAID = (.+?)\s*$""", RegexOption.MULTILINE).find(codeAt("constants/Unreleased.kt"))
        assertEquals("BuildConfig.DEV_BUILD && BuildConfig.BUILD_TYPE == \"debug\"", flag?.groupValues?.get(1))
        val readers = kotlinFiles(sources)
            .filter { it.name != "Unreleased.kt" && Regex("""Unreleased\.LYRICS_LATIN_AS_SAID\b""").containsMatchIn(code(it.readText())) }
            .map { it.relativeTo(sources).path }
            .toSet()
        assertEquals(setOf("ui/component/Lyrics.kt"), readers)
    }

    @Test
    fun `the view follows the lyrics on screen in its effect, and the rules of when to ask are TranslateAsking's`() {
        val view = codeAt("ui/component/LyricsTranslateView.kt")
        assertTrue("LaunchedEffect(sung, ready, shown, setup, seen, online, retries) {" in view)
        assertTrue("translating.follow(context, sung, song?.title, song?.artists?.joinToString { it.name }, setup, seen, online, seenSince)" in view)
        // Offline is the app's own reading of the connection, and a Save in AI provider is part of the setup.
        assertTrue("val online = LocalNetworkConnected.current" in view)
        assertTrue("saves = saves," in view)
        // The moment on screen starts again with another setup, so a Save asks with the model it saved.
        assertTrue("val seenSince = remember(sung, seen, setup) { SystemClock.elapsedRealtime() }" in view)
        // A request or a failure is shown over the lyrics it is about, and no others.
        assertTrue("asking = shown && translating.askingFor == these," in view)
        assertTrue("failure = translating.failure.takeIf { mine }," in view)

        val translating = codeAt("lyrics/translate/LyricsTranslating.kt")
        assertTrue("private val rules = TranslateAsking()" in translating)
        assertTrue("rules.next(key, setup, seen, online, busy, SystemClock.elapsedRealtime(), seenSince, again)" in translating)
        // The ViewModel keeps no rule of its own: no stop, no wait.
        for (own in listOf("stoppedAt", "waitUntil", "WAIT_MS")) assertFalse(own, own in translating)
        // A request sent is the ViewModel's own, so a song that changes does not cancel it; only stop() does.
        assertEquals(1, Regex("""viewModelScope\.launch""").findAll(translating).count())
        assertEquals(1, Regex("""sending\?\.cancel\(\)""").findAll(translating).count())
    }

    @Test
    fun `every Save in AI provider lifts the stop of a key or a model turned down`() {
        val rows = codeAt("ui/screens/settings/fragments/LyricsTranslateRows.kt")
        val save = rows.substringAfter("fun save() {").substringBefore("fun remove() {")
        assertTrue("LyricsTranslate.saved()" in save)
        assertTrue(save.indexOf("LyricsTranslate.saved()") < save.indexOf("onSaved()"))
    }

    @Test
    fun `the flag is read nowhere else`() {
        val readers = kotlinFiles(sources)
            .filter { it.name != "Unreleased.kt" && Regex("""Unreleased\.LYRICS_TRANSLATE\b""").containsMatchIn(code(it.readText())) }
            .map { it.relativeTo(sources).path }
            .toSet()
        assertEquals(
            setOf(
                "ui/component/Lyrics.kt", "ui/menu/LyricsMenu.kt",
                "ui/screens/settings/fragments/LyricFrag.kt", "ui/screens/settings/SettingsIndex.kt",
            ),
            readers,
        )
    }

    @Test
    fun `nothing of it runs from a service, a worker or a receiver, only the lyrics and Settings use it`() {
        val users = kotlinFiles(sources)
            .filter { !it.path.contains("/lyrics/translate/") && "lyrics.translate" in code(it.readText()) }
            .map { it.relativeTo(sources).path }
            .toSet()
        assertEquals(
            setOf("ui/component/Lyrics.kt", "ui/component/LyricsTranslateView.kt", "ui/screens/settings/fragments/LyricsTranslateRows.kt"),
            users,
        )
        for (file in kotlinFiles(translate)) {
            val text = code(file.readText())
            for (outside in listOf("Service", "Worker", "BroadcastReceiver", "WorkManager")) {
                assertFalse("${file.name} names $outside", Regex("""\b$outside\b""").containsMatchIn(text))
            }
        }
    }

    @Test
    fun `no interceptor logs a request, and a log line names nothing but the call, the kind and the status`() {
        for (file in kotlinFiles(translate)) {
            val text = code(file.readText())
            assertFalse(file.name, "HttpLoggingInterceptor" in text)
            assertFalse(file.name, "addInterceptor" in text)
            assertFalse(file.name, "println" in text)
            for (call in Regex("""\bLog\.[vdiwe]\(""").findAll(text)) {
                val open = call.range.last
                var depth = 0
                var end = open
                while (end < text.length) {
                    if (text[end] == '(') depth++
                    if (text[end] == ')' && --depth == 0) break
                    end++
                }
                val names = Regex("""[A-Za-z_][A-Za-z0-9_]*""").findAll(text.substring(open + 1, end)).map { it.value }.toSet()
                assertTrue("${file.name}: $names", names.all { it in LOGGED })
            }
        }
        assertTrue("the client logs its failures", "Log.w(TAG, logLine(what, failure, status))" in codeAt("lyrics/translate/TranslateClient.kt"))
    }

    @Test
    fun `the key is in no setting and no backup, and both files are in the no-backup folder`() {
        val keys = Regex("""val (\w+) = \w+PreferencesKey\("(lyricsTranslate\w*)"\)""").findAll(codeAt("constants/PreferenceKeys.kt"))
            .map { it.groupValues[2] }.toSet()
        assertEquals(
            setOf(
                "lyricsTranslate", "lyricsTranslateButton", "lyricsTranslateShown", "lyricsTranslateProvider",
                "lyricsTranslateAddress", "lyricsTranslateModel", "lyricsTranslateLanguage",
            ),
            keys,
        )
        assertFalse("Translate" in codeAt("utils/BackupParts.kt"))
        val parts = codeAt("lyrics/translate/LyricsTranslate.kt")
        assertTrue("File(context.applicationContext.noBackupFilesDir, KEY_FILE)" in parts)
        assertTrue("File(context.applicationContext.noBackupFilesDir, CACHE_FOLDER)" in parts)
        // Sealed by the keystore, never kept in the clear.
        assertTrue("TranslateKey(File(context.applicationContext.noBackupFilesDir, KEY_FILE), KeystoreSeal)" in parts)
    }

    @Test
    fun `the key typed in AI provider lives in the dialog's memory, never in saved state, and is never shown`() {
        val rows = codeAt("ui/screens/settings/fragments/LyricsTranslateRows.kt")
        assertTrue("var typedKey by remember { mutableStateOf(\"\") }" in rows)
        assertFalse(Regex("""rememberSaveable\s*\{\s*mutableStateOf\(typedKey""").containsMatchIn(rows))
        assertTrue("visualTransformation = PasswordVisualTransformation()," in rows)
        // Nothing opens the key for the screen: only Connect, for its request.
        assertEquals(1, Regex("""key\.open\(\)""").findAll(rows).count())
    }

    @Test
    fun `its texts are in English and French, held from translators until he has read them, short and plain`() {
        fun texts(folder: String): Map<String, Pair<String, Boolean>> =
            Regex("""<string name="(lyrics_translat\w*)"([^>]*)>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
                .findAll(File("src/main/res/$folder/strings-ot.xml").readText())
                .associate { it.groupValues[1] to (it.groupValues[3] to ("translatable=\"false\"" in it.groupValues[2])) }
        val english = texts("values")
        val french = texts("values-fr")
        assertEquals(38, english.size)
        assertEquals(english.keys, french.keys)
        for ((name, text) in english + french.mapKeys { "fr:" + it.key }) {
            assertTrue("$name is open to translators", text.second)
            assertFalse("$name has a long dash", '—' in text.first || '–' in text.first)
            assertTrue("$name runs past three sentences", Regex("""[.!?](?=\s|$)""").findAll(text.first).count() <= 3)
        }
    }

    private companion object {
        /** What a log line may be made of. */
        val LOGGED = setOf("TAG", "logLine", "what", "failure", "status")
    }
}
