/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Where the visits to Home are recorded and shown (Visits.kt, the 0.14 engine's step 2): every hook behind
 * Unreleased.NEW_ENGINE, so a release records and shows nothing new; nothing that builds a row reads them; Clear listen
 * history takes them with it; and their texts are held from translators, in English and in French.
 */
class VisitsWiringTest {
    private val main = File("src/main/java/com/dd3boh/outertune")
    private fun code(path: String) = KotlinSource.split(File(main, path).readText()).code

    /** The body of the function opening at [start], up to the line that closes it. */
    private fun body(text: String, start: String): String {
        val from = text.indexOf(start)
        assertTrue("no $start", from >= 0)
        val indent = text.lastIndexOf('\n', from).let { from - it - 1 }
        val end = text.indexOf("\n" + " ".repeat(indent) + "}", from)
        return text.substring(from, end)
    }

    @Test
    fun `Home notes the row on screen before any return, and a card seen or tapped only with the history and learning on`() {
        val home = code("viewmodels/HomeViewModel.kt")
        val shown = body(home, "fun quickPicksShown(")
        val note = shown.indexOf("if (Unreleased.NEW_ENGINE) { visitRowIds = ids; visitRowKey = quickPicksRowKey(source) }")
        assertTrue(shown, note > 0 && note < shown.indexOf("return"))
        for (name in listOf("fun quickPickSeen(", "fun quickPickTapped(")) {
            val f = body(home, name)
            val check = f.indexOf("if (context.dataStore.get(PauseListenHistoryKey, false) || !context.dataStore.get(LearnFromListeningKey, true)) return")
            val hook = f.indexOf("if (Unreleased.NEW_ENGINE) visitRowIds.getOrNull(slot)?.let { visits.")
            assertTrue(f, check > 0 && hook > check)
        }
        for (name in listOf("fun homeVisitStarted(", "fun homeVisitEnded(")) {
            assertTrue(name, body(home, name).lines()[1].trim() == "if (!Unreleased.NEW_ENGINE) return")
        }
        val ended = body(home, "fun homeVisitEnded(")
        assertTrue("kept only with the history and learning on, past the main thread", ended.indexOf("if (!visitsKept()) return") in 1 until ended.indexOf("VisitLog.append"))
        assertTrue(ended.contains("viewModelScope.launch(Dispatchers.IO) { VisitLog.append(visitDir, visit, at) }"))
        assertTrue("on the phone, out of every backup", home.contains("java.io.File(context.noBackupFilesDir, VisitLog.DIR)"))
        assertEquals("visits.start, seen, tapped, end: nowhere else", 4, Regex("""\bvisits\.(start|seen|tapped|end)\(""").findAll(home).count())
    }

    @Test
    fun `a visit is Home from RESUMED until it leaves it, under the flag`() {
        val screen = code("ui/screens/HomeScreen.kt")
        val effect = screen.indexOf("if (Unreleased.NEW_ENGINE) LaunchedEffect(lifecycleOwner) {")
        assertTrue(effect > 0)
        val block = screen.substring(effect, screen.indexOf("homeVisitEnded", effect) + 60)
        assertTrue(block, block.contains("lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {"))
        assertTrue(block, block.indexOf("viewModel.homeVisitStarted(System.currentTimeMillis())") < block.indexOf("awaitCancellation()"))
        assertTrue(block, Regex("""finally \{\s*viewModel\.homeVisitEnded\(System\.currentTimeMillis\(\)\)""").containsMatchIn(block))
        assertEquals("one start and one end", 1, Regex("""homeVisitStarted\(""").findAll(screen).count())
    }

    @Test
    fun `How it's doing reads and shows them only under the flag, and Clear listen history deletes them`() {
        val vm = code("viewmodels/RecommendationsViewModel.kt")
        assertTrue(vm.contains("val visitReport: Flow<VisitReport?> = if (!Unreleased.NEW_ENGINE) flowOf(null) else combine("))
        val page = code("ui/screens/settings/RecommendationsDoingSettings.kt")
        assertTrue(page.contains("if (Unreleased.NEW_ENGINE) visitReport?.takeIf { it.rows.isNotEmpty() }?.let { VisitsEntry(it, locale) }"))
        assertTrue("under For developers", page.indexOf("VisitsEntry(it, locale)") > page.indexOf("R.string.recommendations_developers_title"))
        val clear = code("ui/screens/settings/fragments/LibraryFrag.kt")
        val wipe = clear.indexOf("clearListenHistory()")
        assertTrue(clear, wipe > 0 && clear.indexOf("VisitLog.clear(visitDir)") in wipe until wipe + 200)
    }

    @Test
    fun `nothing that builds or orders a row reads the visits`() {
        val readers = KotlinSource.mainFiles().filter { f ->
            val c = KotlinSource.split(f.readText()).code
            Regex("""\b(VisitLog|VisitScore|VisitRecorder|SettledVisit|VisitReport)\b""").containsMatchIn(c)
        }.map { it.name }.toSet()
        assertEquals(setOf("Visits.kt", "HomeViewModel.kt", "RecommendationsViewModel.kt", "RecommendationsDoingSettings.kt", "LibraryFrag.kt"), readers)
    }

    @Test
    fun `its texts are held from translators, in English and in French, short, with no em dash`() {
        val res = File("src/main/res")
        val english = File(res, "values/strings-ot.xml").readText()
        val french = File(res, "values-fr/strings-ot.xml").readText()
        val names = Regex("""<(?:string|plurals) name="(recommendations_visits[a-z_]*)"""").findAll(english).map { it.groupValues[1] }.toList()
        assertEquals(15, names.size)
        for (name in names) {
            for ((language, file) in listOf("English" to english, "French" to french)) {
                val entry = Regex("""<(string|plurals) name="$name"( translatable="false")?>(.*?)</\1>""", RegexOption.DOT_MATCHES_ALL).find(file)
                assertTrue("$name has no $language", entry != null)
                assertTrue("$name is not held from translators in $language", entry!!.groupValues[2].isNotEmpty())
                val text = entry.groupValues[3]
                assertFalse("$name in $language has an em dash", '—' in text)
                assertTrue("$name in $language runs past three sentences", Regex("[.!?](?=\\s|$)").findAll(text.replace(Regex("<[^>]+>"), " ")).count() <= 3)
            }
        }
    }
}
