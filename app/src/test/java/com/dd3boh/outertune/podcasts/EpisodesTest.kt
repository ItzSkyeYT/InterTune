/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.podcasts

import com.dd3boh.outertune.db.entities.ArtistEntity
import com.dd3boh.outertune.db.entities.Song
import com.dd3boh.outertune.db.entities.SongEntity
import com.dd3boh.outertune.models.MediaMetadata
import com.dd3boh.outertune.models.toMediaMetadata
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_PODCAST_EPISODE
import com.zionhuang.innertube.pages.PodcastPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An episode is known by what its own metadata says (Episodes.says, Unreleased.PODCASTS): the mark of the list it was
 * picked from, or its show standing as its artist under the show's page id (MPSP). A song's row keeps no mark, but it
 * keeps its artists, so a queue, a playlist or a download read back from the database after a restart is still an
 * episode, and its place is kept and nothing of it reaches History, Stats or the engine.
 */
class EpisodesTest {

    private val show = PodcastPage.showArtist("PLdMrbgYfVl-s16D_iT2BJCJ90pWtTO1A4", "The Daily")

    /** A row as the queue's rebuild reads it (QueueDao.readQueue: it.song.toMediaMetadata()), with no episode mark. */
    private fun stored(id: String, vararg artists: ArtistEntity) =
        Song(SongEntity(id = id, title = id, duration = 1_500, localPath = null), artists = artists.toList()).toMediaMetadata()

    @Test
    fun `an episode read back from its song row after a restart is still an episode, by its show`() {
        val episode = stored("ep1", ArtistEntity(id = show.id!!, name = show.name))
        assertFalse("the row keeps no mark", episode.isEpisode)
        assertTrue(Episodes.says(episode))
        assertEquals("PLdMrbgYfVl-s16D_iT2BJCJ90pWtTO1A4", Episodes.showOf(episode))
    }

    @Test
    fun `a song is never one, its artist's page a channel or a name of the phone's`() {
        assertFalse(Episodes.says(stored("song1", ArtistEntity(id = "UCabc", name = "An artist"))))
        assertFalse(Episodes.says(stored("song2", ArtistEntity(id = "LA1234", name = "A local artist", isLocal = true))))
        assertFalse(Episodes.says(stored("song3")))
        assertFalse(Episodes.says(null))
        assertNull(Episodes.showOf(stored("song1", ArtistEntity(id = "UCabc", name = "An artist"))))
    }

    @Test
    fun `an episode picked from a list says so by its mark, a show or none`() {
        val picked = SongItem(
            id = "ep2",
            title = "An episode",
            artists = listOf(show),
            album = null,
            duration = null,
            thumbnail = "https://example.com/t.jpg",
            musicVideoType = MUSIC_VIDEO_TYPE_PODCAST_EPISODE,
        ).toMediaMetadata()
        assertTrue(picked.isEpisode)
        assertTrue(Episodes.says(picked))
        // Marked by its list with no show known: still one.
        assertTrue(Episodes.says(MediaMetadata(id = "ep3", title = "x", artists = emptyList(), duration = -1, genre = null, isEpisode = true)))
    }
}
