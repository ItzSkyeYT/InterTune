/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.models

import com.zionhuang.innertube.models.AlbumItem
import com.zionhuang.innertube.models.ArtistItem
import com.zionhuang.innertube.models.PlaylistItem
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_PODCAST_EPISODE
import com.zionhuang.innertube.models.YTItem
import com.zionhuang.innertube.pages.SearchSummary
import com.zionhuang.innertube.pages.SearchSummaryPage

/** A music video or an upload; an album's track and the unknown are songs here, as in ContentFilter. */
private val YTItem.isVideo: Boolean
    get() = this is SongItem && isVideoSong

/** A song to put first: neither a video nor a podcast episode, whose section (Episodes) is no section of songs. */
private val YTItem.isPlainSong: Boolean
    get() = this is SongItem && !isVideoSong && musicVideoType != MUSIC_VIDEO_TYPE_PODCAST_EPISODE

/**
 * Songs before videos on the All page of a search (OnlineSearchViewModel.showSummary).
 *
 * Searching a song ("sharp dressed man", his S25U, 6 Dec 2026) opened on the untitled top
 * section's videos: the music video, a live one and two covers, with the real songs only under
 * them, in the Songs section. His ask: the first results of a song search should be the songs, not
 * music videos.
 *
 * So when the top section holds nothing but videos and a section of songs follows it, the songs
 * move above it; a top section that mixes the two lists its songs before its videos. Every item
 * stays, each section in YouTube's own order. A top result that is an artist, an album or a
 * playlist is what was searched for and stays first, and the Songs, Videos and other chips are
 * untouched: this is for the summary page only.
 *
 * YouTube now sends that page flat (8 Dec 2026, the app's own request repeated: SongsFirstTest's
 * saved answer), with the top result in a card that has no heading. Under the songs, those videos
 * would read as more of them, so they lead the Videos section instead, just under the songs.
 */
fun SearchSummaryPage.songsFirst(): SearchSummaryPage {
    val top = summaries.firstOrNull() ?: return this
    val topResult = top.items.firstOrNull()
    if (topResult is ArtistItem || topResult is AlbumItem || topResult is PlaylistItem) return this
    val videos = top.items.filter { it.isVideo }
    if (videos.isEmpty()) return this
    if (videos.size < top.items.size) {
        // The top section mixes the two: its songs first, its videos after, each in YouTube's order.
        return copy(summaries = listOf(top.copy(items = top.items.filterNot { it.isVideo } + videos)) + summaries.drop(1))
    }
    // Nothing but videos on top: the first section of plain songs, when one follows, goes above them.
    val songs = summaries.drop(1).firstOrNull { section ->
        section.items.isNotEmpty() && section.items.all { it.isPlainSong }
    } ?: return this
    val rest = summaries.drop(1).filter { it !== songs }
    if (top.title.isNotBlank()) return copy(summaries = listOf(songs, top) + rest)
    // No heading of its own: its videos head the Videos section, which comes up under the songs.
    val moreVideos = rest.firstOrNull { it.title == SearchSummary.VIDEOS }
    val allVideos = SearchSummary(SearchSummary.VIDEOS, (top.items + moreVideos?.items.orEmpty()).distinctBy { it.id })
    return copy(summaries = listOf(songs, allVideos) + rest.filter { it !== moreVideos })
}
