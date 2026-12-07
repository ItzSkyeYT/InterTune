/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.models

import androidx.datastore.preferences.core.Preferences
import com.dd3boh.outertune.constants.BlockedArtistsKey
import com.dd3boh.outertune.constants.HideExplicitKey
import com.dd3boh.outertune.constants.HideVideoSongsKey
import com.dd3boh.outertune.constants.Unreleased
import com.zionhuang.innertube.models.AlbumItem
import com.zionhuang.innertube.models.PlaylistItem
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.models.YTItem
import com.zionhuang.innertube.pages.ArtistPage
import com.zionhuang.innertube.pages.HomePage
import com.zionhuang.innertube.pages.SearchSummaryPage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * What the two switches under Settings > Library and content keep out: explicit songs and
 * albums, and songs that are music videos or uploads. A third for Shorts was taken out before 0.12
 * (his word, 18 Oct 2026): YouTube Music sends none to these places, so it hid nothing.
 *
 * It applies where YouTube chooses what to offer: Home's rows from YouTube (Quick picks among
 * them when YouTube fills it), search results, an artist's page and its lists, and what a radio or
 * autoplay adds to the queue. It does not apply to what the listener opened by name, an album or a
 * playlist, nor to the library and the rows built from it: a stored song does not keep YouTube's
 * marks, so there is nothing to tell an explicit one by.
 *
 * The blocked artists ([blocked], Unreleased.ARTIST_BLOCK) are hidden here too, with whatever
 * they are on. Unlike the switches they also leave the library and the listener's playlists,
 * and their songs are never played (ArtistBlock).
 *
 * The songs the listener chose not to play ([dontPlay], with the same flag) are hidden nowhere:
 * search, Home and an artist's page still show them, to be picked. Only what a radio or autoplay
 * adds leaves them out ([radio], [queue]), and the player passes over one it comes to (DontPlay).
 */
data class ContentFilter(
    val explicit: Boolean = false,
    val videoSongs: Boolean = false,
    val blocked: ArtistBlock = ArtistBlock.NONE,
    val dontPlay: DontPlay = DontPlay.NONE,
    /**
     * Whether podcasts are shown (Unreleased.PODCASTS). A podcast is a playlist to YouTube, and search, Home and an
     * artist's page now read its row as one marked [PlaylistItem.podcast], where no parser knew it and it was dropped:
     * without the feature it is hidden here, the one door a podcast has into today's lists.
     */
    val podcasts: Boolean = Unreleased.PODCASTS,
) {
    /** Nothing hidden from the pages. A radio may still leave a song out: see [dontPlay]. */
    val isOff: Boolean
        get() = !explicit && !videoSongs && blocked.isEmpty && podcasts

    /** Whether [item] is one the switches or a block keep out. A song of unknown kind is kept. */
    fun hides(item: YTItem): Boolean = blocked.hides(item) || when (item) {
        is SongItem -> (explicit && item.explicit) || (videoSongs && item.isVideoSong)
        is AlbumItem -> explicit && item.explicit
        is PlaylistItem -> !podcasts && item.podcast
        else -> false
    }

    fun <T : YTItem> apply(items: List<T>): List<T> = if (isOff) items else items.filterNot(::hides)

    /** Whether a radio or autoplay leaves [item] out: what is hidden, and a song not to play. */
    fun leavesOut(item: SongItem): Boolean = hides(item) || dontPlay.covers(item)

    /**
     * A radio's first page without what is hidden or not to play, but with the song at [start]
     * even when it is one of them: the listener chose that one. Gives the songs and where that
     * song now stands.
     */
    fun radio(items: List<SongItem>, start: Int): Pair<List<SongItem>, Int> {
        if (isOff && dontPlay.isEmpty) return items to start
        val kept = ArrayList<SongItem>(items.size)
        var at = 0
        items.forEachIndexed { index, item ->
            if (index == start) at = kept.size
            if (index == start || !leavesOut(item)) kept += item
        }
        return kept to at
    }

    /** A radio's or autoplay's next page, its top-up included, without what is hidden or not to play. */
    fun queue(items: List<SongItem>): List<SongItem> =
        if (isOff && dontPlay.isEmpty) items else items.filterNot(::leavesOut)

    /** Home's rows without what is hidden; a row left empty goes. */
    fun home(page: HomePage): HomePage = if (isOff) page else
        page.copy(sections = page.sections.map { it.copy(items = apply(it.items)) }.filter { it.items.isNotEmpty() })

    /** The first page of a search, the same way. */
    fun search(page: SearchSummaryPage): SearchSummaryPage = if (isOff) page else
        page.copy(summaries = page.summaries.map { it.copy(items = apply(it.items)) }.filter { it.items.isNotEmpty() })

    /** An artist's page, the same way: its songs, albums, singles, videos and playlists. */
    fun artist(page: ArtistPage): ArtistPage = if (isOff) page else
        page.copy(sections = page.sections.map { it.copy(items = apply(it.items)) }.filter { it.items.isNotEmpty() })

    companion object {
        fun of(preferences: Preferences) = ContentFilter(
            explicit = preferences[HideExplicitKey] ?: false,
            videoSongs = preferences[HideVideoSongsKey] ?: false,
            // Not in a build without the feature, even from a restored backup: it would hide
            // artists with no page to bring them back from.
            blocked = if (Unreleased.ARTIST_BLOCK) ArtistBlock.read(preferences[BlockedArtistsKey]) else ArtistBlock.NONE,
        )

        private val state = MutableStateFlow(ContentFilter())

        /** The switches as they stand, followed by App from the settings. */
        val changes: StateFlow<ContentFilter> = state

        /**
         * Read by the queues and the pages, which have no settings of their own to follow. Set
         * by App, at start and at every change.
         */
        var current: ContentFilter
            get() = state.value
            set(value) {
                state.value = value
            }
    }
}
