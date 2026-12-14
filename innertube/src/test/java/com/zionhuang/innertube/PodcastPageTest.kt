package com.zionhuang.innertube

import com.zionhuang.innertube.models.MusicMultiRowListItemRenderer
import com.zionhuang.innertube.models.Run
import com.zionhuang.innertube.models.response.BrowseResponse
import com.zionhuang.innertube.pages.PodcastPage
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A podcast's page and its next pages (PodcastPage), from YouTube's answers for The Daily asked as a visitor on
 * 7 Dec 2026 (experiments/features/podcasts/probe, cut down by tools/trim_fixtures.py). Offline.
 */
@OptIn(ExperimentalSerializationApi::class)
class PodcastPageTest {

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    private fun browse(name: String) =
        json.decodeFromString<BrowseResponse>(javaClass.getResource("/podcast/$name")!!.readText())

    private val daily = "PLdMrbgYfVl-s16D_iT2BJCJ90pWtTO1A4"

    @Test
    fun `the page gives the show, what it says about itself and its first twenty episodes`() {
        val page = PodcastPage.from("MPSP$daily", browse("show.json"))!!
        assertEquals(daily, page.podcast.id)
        assertTrue(page.podcast.podcast)
        assertEquals("The Daily", page.podcast.title)
        assertEquals("New York Times Podcasts", page.podcast.author?.name)
        assertEquals("UCkdnY2hNC0sdlVXPtWuNQ8g", page.podcast.author?.id)
        assertTrue(page.podcast.thumbnail!!.contains("podcasts_artwork"))
        assertTrue(page.description!!.startsWith("This is how the news should sound."))
        assertEquals(20, page.episodes.size)
        val first = page.episodes.first()
        assertEquals("Ub7dHQ8aCPM", first.song.id)
        assertEquals("The Woman at the Center of the Nvidia Spy Saga", first.song.title)
        assertEquals("3d ago", first.date)
        assertEquals("24 min", first.durationText)
        assertTrue(first.notes!!.startsWith("Jensen Huang"))
        assertTrue(first.song.isEpisode)
        // The show is its artist, with its page as the artist's id, so every link to the artist lands on the podcast.
        assertEquals(listOf("The Daily" to "MPSP$daily"), first.song.artists.map { it.name to it.id })
        assertEquals("3d ago", first.song.published)
        assertTrue(page.continuation!!.startsWith("4qmFsgJm"))
        // Never the view count for a date.
        assertTrue(page.episodes.none { it.date.orEmpty().contains("views") })
        assertEquals(page.episodes.size, page.episodes.map { it.song.id }.distinct().size)
    }

    @Test
    fun `the next page gives a hundred episodes and the page after`() {
        val first = PodcastPage.from(daily, browse("show.json"))!!
        val more = PodcastPage.continuation(browse("show-more.json"), first.show)
        assertEquals(100, more.episodes.size)
        assertNotNull(more.continuation)
        assertNotEquals(first.continuation, more.continuation)
        val last = more.episodes.last()
        assertEquals("2Zvv9VpDQKo", last.song.id)
        assertEquals("A Landmark Supreme Court Ruling on Voting Rights", last.song.title)
        assertEquals("Apr 30", last.date)
        assertEquals(listOf("MPSP$daily"), last.song.artists.map { it.id })
        assertTrue(more.episodes.all { it.song.isEpisode && it.durationText != null })
    }

    @Test
    fun `in French the date and the length are YouTube's own words`() {
        val page = PodcastPage.from(daily, browse("show-fr.json"))!!
        val first = page.episodes.first()
        assertEquals("il y a 3\u00a0j", first.date)
        // With a no-break space, as YouTube writes French.
        assertEquals("24\u00a0min", first.durationText)
        assertEquals("30\u00a0min", page.episodes[1].durationText)
    }

    @Test
    fun `an episode with no notes and no length still reads`() {
        val bare = json.decodeFromString<MusicMultiRowListItemRenderer>(
            """
            {"title": {"runs": [{"text": "Bonus: a short one"}]},
             "subtitle": {"runs": [{"text": "Jul 3"}]},
             "thumbnail": {"musicThumbnailRenderer": {"thumbnail": {"thumbnails": [{"url": "https://i/x.jpg", "width": 60, "height": 60}]}}},
             "onTap": {"watchEndpoint": {"videoId": "bonus1"}}}
            """.trimIndent()
        )
        val episode = PodcastPage.episode(bare, PodcastPage.showArtist(daily, "The Daily"))!!
        assertEquals("bonus1", episode.song.id)
        assertEquals("Jul 3", episode.date)
        assertNull(episode.durationText)
        assertNull(episode.notes)
        // From a podcast's page it is an episode, even when its endpoint does not say.
        assertTrue(episode.song.isEpisode)
    }

    @Test
    fun `a row with nothing to play is left out`() {
        val noTap = json.decodeFromString<MusicMultiRowListItemRenderer>(
            """{"title": {"runs": [{"text": "Trailer"}]}, "thumbnail": {"musicThumbnailRenderer": {"thumbnail": {"thumbnails": [{"url": "https://i/x.jpg", "width": 60, "height": 60}]}}}}"""
        )
        assertNull(PodcastPage.episode(noTap, null))
    }

    @Test
    fun `a date is the line's last part, and a count alone is no date`() {
        fun runs(vararg parts: String) = parts.flatMapIndexed { i, p -> if (i == 0) listOf(Run(p, null)) else listOf(Run(" • ", null), Run(p, null)) }
        assertEquals("3d ago", PodcastPage.date(runs("111K views", "3d ago")))
        assertEquals("il y a 3 j", PodcastPage.date(runs("111 k vues", "il y a 3 j")))
        assertEquals("Oct 28", PodcastPage.date(runs("Oct 28")))
        assertNull(PodcastPage.date(runs("111K views")))
        assertNull(PodcastPage.date(null))
    }

    @Test
    fun `a podcast's page is told by its browse id`() {
        assertTrue(PodcastPage.isPodcastId("MPSP$daily"))
        assertTrue(!PodcastPage.isPodcastId("UCkdnY2hNC0sdlVXPtWuNQ8g"))
        assertTrue(!PodcastPage.isPodcastId(null))
        assertEquals(daily, PodcastPage.showId("MPSP$daily"))
        assertEquals(daily, PodcastPage.showId(daily))
    }
}
