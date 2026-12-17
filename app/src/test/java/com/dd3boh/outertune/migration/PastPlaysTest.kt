/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.migration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Other services' listening histories, read for the history import (16 Dec 2026). */
class PastPlaysTest {
    @Test
    fun `Spotify's extended history keeps songs played 30 s or more, and leaves podcasts and skips out`() {
        val plays = PastPlays.spotifyExtended(
            """[
              {"ts":"2024-03-01T20:15:00Z","ms_played":215000,"master_metadata_track_name":"Billie Jean","master_metadata_album_artist_name":"Michael Jackson","master_metadata_album_album_name":"Thriller"},
              {"ts":"2024-03-01T20:16:00Z","ms_played":4000,"master_metadata_track_name":"Beat It","master_metadata_album_artist_name":"Michael Jackson","master_metadata_album_album_name":"Thriller"},
              {"ts":"2024-03-01T21:00:00Z","ms_played":900000,"master_metadata_track_name":null,"episode_name":"A podcast"}
            ]""",
        )
        assertEquals(1, plays.size)
        assertEquals(ImportedTrack("Billie Jean", listOf("Michael Jackson"), "Thriller"), plays[0].track)
        assertEquals("it began 215 s before it ended", 1709324100000L - 215_000, plays[0].startedAtMs)
    }

    @Test
    fun `Spotify's year of account data is read in UTC`() {
        val plays = PastPlays.spotifyYear("""[{"endTime":"2026-01-02 13:45","artistName":"Daft Punk","trackName":"Get Lucky","msPlayed":250000},{"endTime":"2026-01-02 13:46","artistName":"Daft Punk","trackName":"Around the World","msPlayed":2000}]""")
        assertEquals(listOf("Get Lucky"), plays.map { it.track.title })
        assertEquals(1767361500000L - 250_000, plays[0].startedAtMs)
    }

    @Test
    fun `a Last_fm page leaves the song playing now out and says the next page`() {
        val page = PastPlays.lastFmPage(
            """{"recenttracks":{"track":[
              {"artist":{"#text":"Far Caspian"},"name":"Ghosts","album":{"#text":"Autofiction"},"@attr":{"nowplaying":"true"}},
              {"artist":{"#text":"Far Caspian"},"name":"Ghosts","album":{"#text":"Autofiction"},"date":{"uts":"1765900000","#text":"16 Dec 2025"}}
            ],"@attr":{"page":"1","totalPages":"3","total":"120"}}}""",
        )
        assertEquals(1, page.plays.size)
        assertEquals(1765900000000L, page.plays[0].startedAtMs)
        assertEquals(2L, page.next)
        assertNull(PastPlays.lastFmPage("""{"recenttracks":{"track":[],"@attr":{"page":"3","totalPages":"3"}}}""").next)
    }

    @Test
    fun `a ListenBrainz page gives the time to ask before, and its lengths`() {
        val page = PastPlays.listenBrainzPage(
            """{"payload":{"count":2,"listens":[
              {"listened_at":1765900100,"track_metadata":{"artist_name":"Radiohead","track_name":"Reckoner","release_name":"In Rainbows","additional_info":{"duration_ms":290000}}},
              {"listened_at":1765900000,"track_metadata":{"artist_name":"Radiohead","track_name":"Nude"}}
            ]}}""",
        )
        assertEquals(listOf("Reckoner", "Nude"), page.plays.map { it.track.title })
        assertEquals(290, page.plays[0].track.durationSeconds)
        assertEquals(1765900000L, page.next)
        assertNull(PastPlays.listenBrainzPage("""{"payload":{"count":0,"listens":[]}}""").next)
    }

    @Test
    fun `the most played come first, one song however its title is cased or spaced`() {
        fun play(title: String, artist: String, at: Long) = PastPlay(ImportedTrack(title, listOf(artist)), at)
        val top = PastPlays.mostPlayed(
            listOf(play("Reckoner", "Radiohead", 1), play("reckoner ", "radiohead", 5), play("Nude", "Radiohead", 9), play("Reckoner", "Radiohead", 3)),
            limit = 5,
        )
        assertEquals(listOf(3, 1), top.map { it.plays })
        assertEquals(5L, top[0].lastStartedAtMs)
        assertEquals("Nude", top[1].track.title)
        assertEquals(1, PastPlays.mostPlayed(listOf(play("a", "b", 1), play("c", "d", 2)), limit = 1).size)
    }

    @Test
    fun `an answer that is not a page is an empty last one`() {
        assertEquals(PastPlays.Page(emptyList(), null), PastPlays.lastFmPage("<html>Service unavailable</html>"))
        assertEquals(PastPlays.Page(emptyList(), null), PastPlays.listenBrainzPage(""))
    }

    @Test
    fun `InterTune's own listens on ListenBrainz are left out`() {
        val text = """{"payload":{"listens":[
          {"listened_at":1765900100,"track_metadata":{"artist_name":"Radiohead","track_name":"Reckoner","additional_info":{"submission_client":"InterTune"}}},
          {"listened_at":1765900000,"track_metadata":{"artist_name":"Radiohead","track_name":"Nude","additional_info":{"submission_client":"Pano Scrobbler"}}}
        ]}}"""
        assertEquals(listOf("Nude"), PastPlays.listenBrainzPage(text, ownClient = "InterTune").plays.map { it.track.title })
        assertEquals("the next page still goes by the oldest listed", 1765900000L, PastPlays.listenBrainzPage(text, ownClient = "InterTune").next)
    }
}
