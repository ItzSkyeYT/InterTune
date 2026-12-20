/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Where the played-together lists are wired (Unreleased.PLAYED_TOGETHER), read from the sources as the flag tests read
 * them: always with the 0.14 engine beside the flag, nothing fetched without the listener's yes, the edges merged before
 * the files' twins, and every text in English and French.
 */
class PlayedTogetherWiringTest {
    private val main = File("src/main/java/com/dd3boh/outertune")
    private fun code(path: String) = File(main, path).readText()
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.substringBefore("//") }

    @Test
    fun `the flag is read with the 0_14 engine beside it, everywhere`() {
        assertTrue("fun on(): Boolean = Unreleased.PLAYED_TOGETHER && Unreleased.NEW_ENGINE" in code("engine/PlayedTogether.kt"))
        val readers = main.walkTopDown().filter { it.extension == "kt" && it.name != "Unreleased.kt" }
            .filter { Regex("""Unreleased\.PLAYED_TOGETHER\b""").containsMatchIn(code(it.relativeTo(main).path)) }
            .map { it.relativeTo(main).path }.sorted().toList()
        assertEquals(
            listOf("engine/PlayedTogether.kt", "ui/screens/HomeScreen.kt", "ui/screens/settings/RecommendationsSettings.kt", "ui/screens/settings/SettingsIndex.kt"),
            readers,
        )
        for (path in readers) {
            for (line in code(path).lines().filter { "Unreleased.PLAYED_TOGETHER" in it }) {
                assertTrue("$path: $line", "Unreleased.NEW_ENGINE" in line)
            }
        }
    }

    @Test
    fun `nothing is fetched without a yes, and only on Wi-Fi`() {
        val work = code("utils/PlayedTogetherDownload.kt")
        assertTrue(".setRequiredNetworkType(NetworkType.UNMETERED)" in work)
        // The download is started from the two places that ask: the card's Download and the row's tap.
        val starters = main.walkTopDown().filter { it.extension == "kt" }
            .filter { "PlayedTogetherWork.start(" in code(it.relativeTo(main).path) }.map { it.name }.toList()
        assertEquals(listOf("PlayedTogetherViews.kt"), starters)
        val views = code("ui/screens/PlayedTogetherViews.kt")
        assertEquals(2, Regex("""PlayedTogetherWork\.start\(""").findAll(views).count())
        assertTrue("onAsked(true)\n                    scope.launch(Dispatchers.IO) { PlayedTogetherWork.start(context) }" in views)
    }

    @Test
    fun `the lists' edges are merged before the files' twins, at a whole read and for each list read again`() {
        val loader = code("engine/EngineLoader.kt")
        val merge = loader.indexOf("together.also { it.reset(songs.values) }.merge(stored)")
        val twins = loader.indexOf("LocalTwins.apply(")
        assertTrue(merge in 0 until twins)
        assertTrue("together()?.also { it.ensure { database.engineSongs().map { r -> songRow(r, emptySet()) } } }?.merge(stored) ?: stored" in loader)
        assertTrue(".also { rows -> together()?.add(rows) }" in loader)
        val home = code("viewmodels/HomeViewModel.kt")
        assertTrue("EngineLoader.KeptReads(database, together = { PlayedTogether.edges(context) })" in home)
        assertTrue("together = PlayedTogether.edges(context))" in home)
    }

    @Test
    fun `every text is in English and in French, held from translators`() {
        val res = File("src/main/res")
        val names = Regex("""<string name="(played_together[a-z_]*)" translatable="false">""")
        val en = names.findAll(File(res, "values/strings-ot.xml").readText()).map { it.groupValues[1] }.toList()
        val fr = names.findAll(File(res, "values-fr/strings-ot.xml").readText()).map { it.groupValues[1] }.toList()
        assertTrue(en.size >= 12)
        assertEquals(en.sorted(), fr.sorted())
    }
}
