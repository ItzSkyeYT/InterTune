/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.models

import com.dd3boh.outertune.savedtwice.SavedTwice
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_PODCAST_EPISODE
import com.zionhuang.innertube.models.YTItem
import com.zionhuang.innertube.pages.SearchSummaryPage

/** A song that can go first: neither a video nor a podcast episode. */
private val YTItem.isPlainSong: Boolean
    get() = this is SongItem && !isVideoSong && musicVideoType != MUSIC_VIDEO_TYPE_PODCAST_EPISODE

/**
 * The song searched for first on the All page of a search (OnlineSearchViewModel.showSummary),
 * just above its music video.
 *
 * Searching a song ("sharp dressed man", his S25U, 6 Dec 2026) opened on the music video YouTube
 * puts on top, with the song itself further down. His ask: the first results of a song search
 * should be the songs, not music videos.
 *
 * So when the top result is a music video and its own song is on the page, that one song moves to
 * the very top, above the video: from among the few things YouTube lists under the top result, or
 * else from the first section of songs. Its own song is a plain song (not a video, not an episode)
 * of the same name as the app compares songs (SavedTwice.name: no case, no "(Official Video)" or
 * "(2008 Remaster)"), by the same first artist: the same page, or the same name where one has none.
 * Everything else stays where YouTube put it, covers of the same title among them, and a page
 * without the video's song is left as sent. A top result that is a song, an artist, an album or a
 * playlist is what was searched for and stays first. The Songs, Videos and other chips are
 * untouched: this is for the summary page only.
 *
 * Until 11 Dec 2026 a top section of nothing but videos went under the whole first section of
 * songs, and one mixing the two listed its songs first: a cover could open the page, or a song
 * YouTube lists under the top result go above it ("Thunderstruck", where T.N.T. was one).
 */
fun SearchSummaryPage.songsFirst(): SearchSummaryPage {
    val top = summaries.firstOrNull() ?: return this
    val video = top.items.firstOrNull() as? SongItem ?: return this
    if (!video.isVideoSong) return this
    val listedUnder = top.items.drop(1).firstOrNull { it.isSongOf(video) }
    if (listedUnder != null) {
        return copy(summaries = listOf(top.copy(items = listOf(listedUnder) + top.items.filter { it !== listedUnder })) + summaries.drop(1))
    }
    val songs = summaries.drop(1).firstOrNull { section ->
        section.items.isNotEmpty() && section.items.all { it.isPlainSong }
    } ?: return this
    val song = songs.items.firstOrNull { it.isSongOf(video) } ?: return this
    return copy(summaries = summaries.mapNotNull { section ->
        when {
            section === top -> section.copy(items = listOf(song) + section.items)
            section === songs -> section.copy(items = section.items.filter { it !== song }).takeIf { it.items.isNotEmpty() }
            else -> section
        }
    })
}

/** Whether this is [video]'s own song, as [songsFirst] reads it. */
private fun YTItem.isSongOf(video: SongItem): Boolean {
    if (this !is SongItem || !isPlainSong) return false
    val name = SavedTwice.name(title, artists.map { it.name })
    if (name.isEmpty() || name != SavedTwice.name(video.title, video.artists.map { it.name })) return false
    val artist = artists.firstOrNull() ?: return false
    val videoArtist = video.artists.firstOrNull() ?: return false
    return if (artist.id != null && videoArtist.id != null) artist.id == videoArtist.id
    else SavedTwice.fold(artist.name).let { it.isNotEmpty() && it == SavedTwice.fold(videoArtist.name) }
}
