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
import com.zionhuang.innertube.models.YTItem
import com.zionhuang.innertube.pages.SearchSummaryPage

/** A music video or an upload; an album's track and the unknown are songs here, as in ContentFilter. */
private val YTItem.isVideo: Boolean
    get() = this is SongItem && isVideoSong

/**
 * Songs before videos on the All page of a search (OnlineSearchViewModel.showSummary).
 *
 * Searching a song ("sharp dressed man", his S25U, 6 Dec 2026) opened on the untitled top
 * section's videos: the music video, a live one and two covers, with the real songs only under
 * them, in the Songs section. His ask: the first results of a song search should be the songs, not
 * music videos.
 *
 * So when the top section holds nothing but videos and a section of songs follows it, the songs
 * move above it; a top section that mixes the two lists its songs before its videos. Every section
 * and every item stays, each section in YouTube's own order. A top result that is an artist, an
 * album or a playlist is what was searched for and stays first, and the Songs, Videos and other
 * chips are untouched: this is for the summary page only.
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
        section.items.isNotEmpty() && section.items.all { it is SongItem && !it.isVideoSong }
    } ?: return this
    return copy(summaries = listOf(songs) + summaries.filter { it !== songs })
}
