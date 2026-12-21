/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune

import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.dd3boh.outertune.playback.CarSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * "Play X" as voice assistants, car systems and automation apps send it: a play-from-search
 * intent with the words in SearchManager.QUERY and no data.
 *
 * The manifest named the action only inside the YouTube link filters, which also want a link, so a
 * plain request never reached the app. This pins the filter, what MainActivity takes from the
 * intent and the request it hands the media session. What the session then plays needs a device.
 *
 * The filter stays on MainActivity itself: the YouTube links moved to an activity that "Open links
 * in InterTune" can turn off, and a voice request must not go with it (OpenLinksTest).
 */
class PlayFromSearchTest {

    private class Filter(val actions: Set<String>, val categories: Set<String>, val data: List<Map<String, String>>)

    /** MainActivity's intent filters, as the manifest declares them. */
    private fun mainActivityFilters(): List<Filter> = filtersOf("activity", ".MainActivity")

    /**
     * The filters of the activity that carries the links (OpenLinksTest), which "Open links in
     * InterTune" turns on and off: the YouTube links are there and no longer on MainActivity.
     */
    private fun linkFilters(): List<Filter> = filtersOf("activity", ".OpenLinksActivity")

    private fun filtersOf(tag: String, name: String): List<Filter> {
        val manifest = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/AndroidManifest.xml"))
        val activity = manifest.getElementsByTagName(tag).elements()
            .single { it.getAttribute("android:name") == name }
        return activity.getElementsByTagName("intent-filter").elements().map { filter ->
            fun named(tag: String) = filter.getElementsByTagName(tag).elements().map { it.getAttribute("android:name") }.toSet()
            Filter(
                actions = named("action"),
                categories = named("category"),
                data = filter.getElementsByTagName("data").elements().map { data ->
                    (0 until data.attributes.length).associate { data.attributes.item(it).nodeName to data.attributes.item(it).nodeValue }
                },
            )
        }
    }

    private fun org.w3c.dom.NodeList.elements(): List<Element> = (0 until length).map { item(it) as Element }

    @Test
    fun `a play-from-search intent with no data matches a filter of MainActivity`() {
        assertEquals("android.media.action.MEDIA_PLAY_FROM_SEARCH", MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
        // An intent with no data only matches a filter with none, and startActivity only finds a
        // filter with the default category.
        val plain = mainActivityFilters().filter {
            MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH in it.actions && it.data.isEmpty()
        }
        assertEquals(1, plain.size)
        assertTrue(plain.single().categories.toString(), "android.intent.category.DEFAULT" in plain.single().categories)
    }

    @Test
    fun `the YouTube links still open the app`() {
        val links = linkFilters().filter { "android.intent.action.VIEW" in it.actions && it.data.isNotEmpty() }
        fun opens(scheme: String, host: String? = null) = links.any { filter ->
            filter.data.any { it["android:scheme"] == scheme } &&
                (host == null || filter.data.any { it["android:host"] == host })
        }
        for (host in listOf("youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com", "youtu.be")) {
            assertTrue(host, opens("https", host))
        }
        assertTrue(opens("vnd.youtube"))
    }

    @Test
    fun `the words of a plain request, trimmed, and empty when it names nothing`() {
        val action = MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH
        assertEquals("daft punk", searchToPlay(action, hasData = false, query = "  daft punk "))
        // "Play some music": resume, rather than nothing.
        assertEquals("", searchToPlay(action, hasData = false, query = ""))
        assertEquals("", searchToPlay(action, hasData = false, query = null))
    }

    @Test
    fun `a link, or any other intent, is not a play from search`() {
        // With data it is no request for words, and the link handling has it.
        assertNull(searchToPlay(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH, hasData = true, query = "daft punk"))
        assertNull(searchToPlay("android.intent.action.VIEW", hasData = false, query = "daft punk"))
        assertNull(searchToPlay(MainActivity.ACTION_PLAY_LIKED, hasData = false, query = null))
        assertNull(searchToPlay(null, hasData = false, query = "daft punk"))
    }

    @Test
    fun `a search that could not be made is not told as nothing found`() {
        // The session's search failing, or the session gone, was told as nothing found (audit of
        // 2 Nov 2026, 3.8). Only an answer with nothing in it is that now.
        val source = File("src/main/java/com/dd3boh/outertune/MainActivity.kt").readText()
        val play = source.substringAfter("private fun playFromSearch(").substringBefore("\n    }\n")
        assertTrue(play, play.contains("R.string.play_search_failed"))
        val caught = play.substringAfter("} catch (e: Exception) {").substringBefore("}")
        assertTrue(caught, !caught.contains("no_results_found"))
    }

    @Test
    fun `nothing found and no answer are told apart`() {
        assertEquals(PlaySearch.PLAY, playSearchOutcome(3))
        assertEquals(PlaySearch.NOTHING, playSearchOutcome(0))
        // The session failed, answered with an error, or was gone.
        assertEquals(PlaySearch.FAILED, playSearchOutcome(null))
    }

    @Test
    fun `the row that says why YouTube gave nothing is no song found`() {
        fun row(id: String, playable: Boolean) = MediaItem.Builder().setMediaId(id)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(id).setIsPlayable(playable).setIsBrowsable(!playable).build())
            .build()
        val song = row("search/daft punk/abcdefghijk", playable = true)
        val again = row(CarSearch.againId("daft punk"), playable = false)
        assertEquals(PlaySearch.PLAY, playSearchOutcome(songsFound(listOf(song))))
        assertEquals("the library's songs, with YouTube's half missing", 1, songsFound(listOf(song, again)))
        assertEquals(PlaySearch.NOTHING, playSearchOutcome(songsFound(emptyList())))
        // Offline, or refused, with no such song in the library: the search did not work, and nothing is played. Counted as a
        // song, the last queue started instead of the one asked for.
        assertEquals(PlaySearch.FAILED, playSearchOutcome(songsFound(listOf(again))))
        val source = File("src/main/java/com/dd3boh/outertune/MainActivity.kt").readText()
        val play = source.substringAfter("private fun playFromSearch(").substringBefore("\n    }\n")
        assertTrue(play, "songsFound(result.value.orEmpty())" in play)
    }

    @Test
    fun `the request is a search as the session takes one from Android Auto`() {
        // No id and no uri: MediaLibrarySessionCallback reads that as a search, and plays by the words.
        val request = searchPlayRequest("daft punk")
        assertEquals("", request.mediaId)
        assertNull(request.requestMetadata.mediaUri)
        assertEquals("daft punk", request.requestMetadata.searchQuery)
        assertEquals("", searchPlayRequest("").requestMetadata.searchQuery)
    }
}
