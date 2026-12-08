package com.zionhuang.innertube

import com.zionhuang.innertube.models.ArtistItem
import com.zionhuang.innertube.models.PlaylistItem
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.models.response.SearchResponse
import com.zionhuang.innertube.pages.SearchPage
import com.zionhuang.innertube.pages.SearchSummaryPage
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Podcasts and episodes in a search for "the daily": under YouTube Music's Podcasts and Episodes chips, and in All,
 * from its answers to a visitor on 7 Dec 2026 (experiments/features/podcasts/probe, cut down by
 * tools/trim_fixtures.py), read by the same code YouTube.search and YouTube.searchSummary run. Offline.
 *
 * Before podcasts, a show's row was dropped (no parser knew its page), and an episode under a filter took its date
 * for its artist ("2d ago").
 */
@OptIn(ExperimentalSerializationApi::class)
class PodcastSearchTest {

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    private fun search(name: String) =
        json.decodeFromString<SearchResponse>(javaClass.getResource("/podcast/$name")!!.readText())

    @Test
    fun `the Podcasts filter gives shows, each a playlist marked as a podcast`() {
        val result = SearchPage.from(search("search-podcasts.json"))
        val shows = result.items.filterIsInstance<PlaylistItem>()
        assertEquals(result.items.size, shows.size)
        assertEquals(13, shows.size)
        assertTrue(shows.all { it.podcast })
        val daily = shows.first()
        assertEquals("PLdMrbgYfVl-s16D_iT2BJCJ90pWtTO1A4", daily.id)
        assertEquals("The Daily", daily.title)
        assertEquals("New York Times Podcasts", daily.author?.name)
        assertEquals("UCkdnY2hNC0sdlVXPtWuNQ8g", daily.author?.id)
        assertNotNull(daily.thumbnail)
        // A show's id need not be a PL one, and its maker can be missing.
        val debrief = shows.last()
        assertEquals("OLePalS2v5Adwxm7Xjl5_tNCNZ3mF40Zh2Q", debrief.id)
        assertNull(debrief.author)
        assertNotNull(result.continuation)
    }

    @Test
    fun `the Episodes filter gives episodes by their show, never by their date`() {
        val result = SearchPage.from(search("search-episodes.json"))
        val episodes = result.items.filterIsInstance<SongItem>()
        assertEquals(6, episodes.size)
        assertTrue(episodes.all { it.isEpisode })
        val first = episodes.first()
        assertEquals("qVLM5Mq154I", first.id)
        assertEquals(listOf("Daily Devotions" to "MPSPPLQZXhuJwj6KfsQjF7LqBfzcixiQl5sjtH"), first.artists.map { it.name to it.id })
        assertEquals("2d ago", first.published)
        val daily = episodes.single { it.id == "zZD-cGFIls8" }
        assertEquals(listOf("The Daily"), daily.artists.map { it.name })
        assertEquals("Sep 1", daily.published)
        val dates = listOf("2d ago", "1d ago", "3d ago", "Sep 1", "Nov 28", "Nov 25")
        assertTrue(episodes.flatMap { it.artists }.none { it.name in dates })
    }

    @Test
    fun `in French the episodes' dates are YouTube's words and never an artist`() {
        val episodes = SearchPage.from(search("search-episodes-fr.json")).items.filterIsInstance<SongItem>()
        assertEquals("15 avr.", episodes.first().published)
        assertEquals(listOf("The Daily Beast Podcast"), episodes.first().artists.map { it.name })
        val daysAgo = episodes.single { it.id == "qP3I7MWPzp0" }
        assertEquals("il y a 3\u00a0j", daysAgo.published)
        assertEquals(listOf("Daily Devotions"), daysAgo.artists.map { it.name })
    }

    @Test
    fun `All gives the shows under Podcasts and the episodes by their show`() {
        val page = SearchSummaryPage.from(search("search-all.json"))
        val all = page.summaries.flatMap { it.items }
        // The top result, a shelf with no title.
        val top = page.summaries.first()
        assertEquals("", top.title)
        assertEquals("PLdMrbgYfVl-s16D_iT2BJCJ90pWtTO1A4", (top.items.single() as PlaylistItem).id)
        assertTrue((top.items.single() as PlaylistItem).podcast)
        val podcasts = page.summaries.single { it.title == "Podcasts" }.items.map { it as PlaylistItem }
        assertEquals(
            listOf("PLuJA1JMOOYDyKZ3Le9m4-da_Q4r4qn4UG", "PL2GuBjSb-QpN-u-mk9g-VLG7zdGKQ91wK", "PL_ub5-hzvewX4m9O799v4w64IudeW7rXl"),
            podcasts.map { it.id },
        )
        assertEquals("Markets by Zerodha", podcasts.first().author?.name)
        val episode = all.single { it.id == "bd5ABsobEqU" } as SongItem
        assertTrue(episode.isEpisode)
        assertEquals(listOf("The Daily" to "MPSPPLdMrbgYfVl-s16D_iT2BJCJ90pWtTO1A4"), episode.artists.map { it.name to it.id })
        assertEquals("Jul 27", episode.published)
        assertNull(episode.album)
        val beast = all.single { it.id == "f-ICjK2y9V0" } as SongItem
        assertEquals("4d ago", beast.published)
        assertEquals(listOf("The Daily Beast Podcast"), beast.artists.map { it.name })
        // No playlist is a podcast but the podcasts.
        assertTrue(page.summaries.filter { it.title == "Playlists" }.flatMap { it.items }.none { (it as PlaylistItem).podcast })
    }

    @Test
    fun `All's songs, artists, albums and videos read as they did`() {
        val all = SearchSummaryPage.from(search("search-all.json")).summaries.flatMap { it.items }
        val song = all.single { it.id == "nUMGvvar3rE" } as SongItem
        assertEquals("The Daily", song.title)
        assertEquals(listOf("Patrick Cunningham"), song.artists.map { it.name })
        assertFalse(song.isEpisode)
        assertNull(song.published)
        val video = all.single { it.id == "r9nG_ZobxFc" } as SongItem
        assertEquals(listOf("Srpska Mapping"), video.artists.map { it.name })
        assertFalse(video.isEpisode)
        val artist = all.single { it.id == "UCvpU_9DjV-avbDR4_62boKw" } as ArtistItem
        assertEquals("The Daily Still", artist.title)
        assertTrue(all.any { it.id == "MPREb_ofW06L5cxdn" })
    }
}
