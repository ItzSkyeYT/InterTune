package com.zionhuang.innertube

import com.zionhuang.innertube.models.response.BrowseResponse
import com.zionhuang.innertube.pages.AlbumPage
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What an album's own page says of each song's plays, read for the dots of the album page under its big cover (#289).
 * Offline.
 *
 * resources/album/MPREb_K8qWMWVqXGi-*.json: Random Access Memories' own page, asked signed out as the app asks it
 * (WEB_REMIX) on 27 Nov 2026 in English, French and Japanese, tracking fields and menus taken out
 * (experiments/features/album-page-289/probe_album.py). Each row's third column is its play count there, in the words
 * of the language asked; the playlist page the songs come from has the album's name in that column.
 */
@OptIn(ExperimentalSerializationApi::class)
class AlbumTrackPlaysTest {

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    private fun browse(name: String): BrowseResponse =
        json.decodeFromString(javaClass.getResource("/album/$name.json")!!.readText())

    @Test
    fun `every row of the album's own page says its plays, in the language asked`() {
        val en = AlbumPage.trackPlays(browse("MPREb_K8qWMWVqXGi-en"))
        assertEquals(13, en.size)
        assertEquals(AlbumPage.TrackPlays("Give Life Back to Music", "55M plays"), en[0])
        assertEquals(AlbumPage.TrackPlays("Instant Crush (feat. Julian Casablancas)", "1.2B plays"), en[4])
        assertEquals(AlbumPage.TrackPlays("Get Lucky (feat. Pharrell Williams and Nile Rodgers)", "1.9B plays"), en[7])
        assertEquals("23M plays", en[12].plays)

        val fr = AlbumPage.trackPlays(browse("MPREb_K8qWMWVqXGi-fr"))
        assertEquals("55 M lectures", fr[0].plays)
        assertEquals("1,2 Md lectures", fr[4].plays)
        // The titles are the songs' own, whatever the language.
        assertEquals(en.map { it.title }, fr.map { it.title })

        val ja = AlbumPage.trackPlays(browse("MPREb_K8qWMWVqXGi-ja"))
        assertEquals("再生回数 12億 回", ja[4].plays)
    }

    @Test
    fun `the album page carries them, with nothing asked for them`() {
        val page = YouTube.albumPage("MPREb_K8qWMWVqXGi", browse("MPREb_K8qWMWVqXGi-en"), listedSongs = null)
        assertEquals("Random Access Memories", page.album.title)
        assertEquals(page.songs.map { it.title }, page.plays.map { it.title })
        assertTrue(page.plays.all { it.plays != null })
    }

    @Test
    fun `a page saved two months ago says them the same way, and an answer with no shelf gives none`() {
        // Five More Hours' own page, saved on 30 Sep 2026 (AlbumPageFallbackTest): its one row, its second column empty.
        assertEquals(listOf(AlbumPage.TrackPlays("Five More Hours", "587M plays")), AlbumPage.trackPlays(browse("MPREb_dDFLAnEcWVu")))
        assertNull(AlbumPage.trackPlays(json.decodeFromString<BrowseResponse>("""{"responseContext":{}}""")).firstOrNull())
    }
}
