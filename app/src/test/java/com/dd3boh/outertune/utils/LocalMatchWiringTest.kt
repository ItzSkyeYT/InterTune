/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Similar songs for your files (the 0.14 engine's local part, experiments/features/local-recs/DESIGN.md) is held where it
 * is meant to be: behind Unreleased.NEW_ENGINE, nothing about a file asked while the switch or local media is off, on
 * Wi-Fi only, every request as a visitor, and its words held from translators with their French. The rules live in
 * several files, so this reads them, as the app's other wiring tests do; the logic itself is LocalMatcherTest's,
 * LocalMatchPassTest's and LocalTwinsTest's.
 */
class LocalMatchWiringTest {
    private val sources = File("src/main/java/com/dd3boh/outertune")
    private fun code(path: String) = File(sources, path).readText()

    private val work = code("utils/LocalMatchWork.kt")

    @Test
    fun `the engine's input points edges at files only under the flag and with the switch on`() {
        assertTrue("fun twins(context: Context): Boolean = Unreleased.NEW_ENGINE && on(context.dataStore[LocalFilesSimilarKey])" in work)
        assertTrue("fun on(stored: Boolean?): Boolean = stored ?: DEFAULT_ON" in work)
        assertTrue(LocalMatchWork.on(null) == LocalMatchWork.DEFAULT_ON && LocalMatchWork.on(false) == false && LocalMatchWork.on(true))
        assertTrue("EngineLoader.load(database, now, mode = m, localTwins = LocalMatchWork.twins(context))" in code("viewmodels/HomeViewModel.kt"))
        val loader = code("engine/EngineLoader.kt")
        // Off by default, so nothing else that reads the engine's input changes.
        assertTrue("localTwins: Boolean = false," in loader)
        assertTrue("edges = if (!localTwins) edges else LocalTwins.apply(" in loader)
    }

    @Test
    fun `files are looked up only with the flag, the switch and local media on, on Wi-Fi with the battery not low`() {
        assertTrue(Regex("""fun allowed\(context: Context\): Boolean =\s+twins\(context\) && context\.dataStore\.get\(LocalLibraryEnableKey, true\)""").containsMatchIn(work))
        assertTrue(".setRequiredNetworkType(NetworkType.UNMETERED)" in work && ".setRequiresBatteryNotLow(true)" in work)
        assertTrue("if (!LocalMatchWork.allowed(applicationContext)) return@withContext Result.success()" in work)
        assertTrue("fun soon(context: Context) {\n        if (!allowed(context)) return" in work)
        // Asked again before every request: turned off or YouTube refusing this network, the pass stops there.
        assertTrue("mayAsk = { !stopped() && !Throttle.isBlocked && allowed(context) }" in work)
        assertTrue("if (Unreleased.NEW_ENGINE) GlobalScope.launch(Dispatchers.IO) { runCatching { LocalMatchWork.follow(this@App) } }" in code("App.kt"))
        for (scan in listOf("MainActivityUtils.kt", "ui/screens/settings/fragments/LocalMediaSettingsFrag.kt")) {
            assertTrue(scan, "if (Unreleased.NEW_ENGINE) runCatching { LocalMatchWork.soon(context) }" in code(scan))
        }
    }

    @Test
    fun `every request about a file goes as a visitor`() {
        // The search: the import's, as a visitor.
        assertTrue("search = ImportSearch::songs," in work)
        assertTrue("YouTube.search(query, YouTube.SearchFilter.FILTER_SONG, anonymous = true)" in code("migration/ImportSearch.kt"))
        // The id a file carries: get_queue, which names no account.
        assertTrue("songById = { id -> YouTube.queue(listOf(id)).getOrThrow().firstOrNull { it.id == id } }," in work)
        val inner = File("../innertube/src/main/java/com/zionhuang/innertube/InnerTube.kt").readText()
        val getQueue = inner.substringAfter("suspend fun getQueue(").substringBefore("suspend fun ")
        assertTrue("ytClient(client)\n" in getQueue && "client.toContext(locale, visitorData, null)" in getQueue)
        // The match's page and its related songs.
        assertTrue("YouTube.nextAsVisitor(WatchEndpoint(videoId = id), YouTube.visitorData)" in work)
        assertTrue("YouTube.related(it, anonymous = true)" in work)
        assertTrue("innerTube.browse(WEB_REMIX, endpoint.browseId, anonymous = anonymous)" in File("../innertube/src/main/java/com/zionhuang/innertube/YouTube.kt").readText())
        // What a browse sends as a visitor is RelatedAsVisitorTest's.
    }

    @Test
    fun `a file's list is kept by the rule a streamed song's is`() {
        assertTrue("RelatedShelf.kept(it.songs, youtubeId, file.title)" in code("engine/LocalMatcher.kt"))
        assertTrue("val related = RelatedShelf.kept(relatedPage.songs, mediaId, seedTitle)" in code("playback/MusicService.kt"))
    }

    @Test
    fun `turned off, the passes stop and the files' similar songs go, and turned on, a pass comes soon`() {
        val model = code("viewmodels/RecommendationsViewModel.kt")
        val set = model.substringAfter("fun setLocalFilesSimilar(on: Boolean)").substringBefore("\n    }) {}")
        assertTrue("context.dataStore.edit { it[LocalFilesSimilarKey] = on }" in set)
        assertTrue("if (on) LocalMatchWork.soon(context)" in set)
        assertTrue("LocalMatchWork.stop(context)" in set && "database.forgetFileLists()" in set)
        // Written before the lists go, so a pass that asks again after this sees the switch off and keeps nothing.
        assertTrue(set.indexOf("context.dataStore.edit") < set.indexOf("database.forgetFileLists()"))
    }

    @Test
    fun `the switch is on Settings only under the flag, with local media on, and in its search`() {
        val page = code("ui/screens/settings/RecommendationsSettings.kt")
        assertTrue("if (Unreleased.NEW_ENGINE && localMedia) {" in page)
        assertTrue("rememberPreference(LocalFilesSimilarKey, defaultValue = LocalMatchWork.DEFAULT_ON)" in page)
        assertTrue("onCheckedChange = { viewModel.setLocalFilesSimilar(it) }," in page)
        assertTrue(
            "SettingEntry(Tour.ROUTE_RECOMMENDATIONS, R.string.local_files_similar, R.string.local_files_similar_description, there = Unreleased.NEW_ENGINE)," in
                code("ui/screens/settings/SettingsIndex.kt"),
        )
    }

    @Test
    fun `its words are held from translators, with their French beside them`() {
        val english = File("src/main/res/values/strings-ot.xml").readText()
        val french = File("src/main/res/values-fr/strings-ot.xml").readText()
        for (name in listOf("local_files_similar", "local_files_similar_description", "local_files_similar_info")) {
            val en = Regex("""<string name="$name" translatable="false">([^<]+)</string>""").find(english)?.groupValues?.get(1)
            val fr = Regex("""<string name="$name" translatable="false">([^<]+)</string>""").find(french)?.groupValues?.get(1)
            assertTrue("$name in English, held", en != null)
            assertTrue("$name in French, held", fr != null)
            assertNotEquals(name, en, fr)
            for (text in listOf(en!!, fr!!)) assertFalse("$name has a long dash", '—' in text)
        }
        // What goes is said, in both languages: titles and artists, never the account or the file's name.
        val info = Regex("""<string name="local_files_similar_info" translatable="false">([^<]+)</string>""")
        assertTrue("title and artist" in info.find(english)!!.groupValues[1] && "never your account" in info.find(english)!!.groupValues[1])
        assertTrue("le titre et l\\'artiste" in info.find(french)!!.groupValues[1] && "jamais votre compte" in info.find(french)!!.groupValues[1])
    }
}
