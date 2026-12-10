/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import com.zionhuang.innertube.models.Artist
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.models.WatchEndpoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * What of YouTube's related page goes into a song's list, the graph Quick picks is built from: one rule for a streamed
 * song's list (MusicService.recoverSong) and a file's, from the song it was matched to (LocalMatchWork).
 */
class RelatedShelfTest {
    private fun song(id: String, title: String, episode: Boolean = false) = SongItem(
        id = id, title = title, artists = listOf(Artist(name = "Daft Punk", id = null)), thumbnail = "",
        musicVideoType = if (episode) WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.MUSIC_VIDEO_TYPE_PODCAST_EPISODE else null,
    )

    private val shelf = listOf(
        song("asked000001", "Instant Crush"), song("other000001", "One More Time"), song("other000001", "One More Time"),
        song("version0001", "Instant Crush (Slowed)"), song("episode0001", "A talk about Daft Punk", episode = true), song("other000002", "Get Lucky"),
    )

    @Test
    fun `the song asked about, a version of the seed, a song listed twice and an episode stay out, in YouTube's order`() {
        assertEquals(listOf("other000001", "other000002"), RelatedShelf.kept(shelf, "asked000001", "Instant Crush", episodesOut = true).map { it.id })
        // Episodes only while podcasts are in (Unreleased.PODCASTS).
        assertEquals(listOf("other000001", "episode0001", "other000002"), RelatedShelf.kept(shelf, "asked000001", "Instant Crush", episodesOut = false).map { it.id })
    }

    @Test
    fun `a streamed song's list goes through it`() {
        val service = File("src/main/java/com/dd3boh/outertune/playback/MusicService.kt").readText()
        assertTrue("val related = RelatedShelf.kept(relatedPage.songs, mediaId, seedTitle)" in service)
    }
}
