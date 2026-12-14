/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback.queues

import com.zionhuang.innertube.models.PlaylistItem
import com.zionhuang.innertube.models.WatchEndpoint

/**
 * Play and Shuffle for a YouTube playlist, on its page (OnlinePlaylistScreen) and in its menu (YouTubePlaylistMenu).
 *
 * Both were drawn only when the page gave YouTube's own endpoint for each, and a page read without them had neither:
 * a user's playlist ("breakcore bangers", his S25U, 9 Dec 2026) showed its songs with no Play and no Shuffle, a tap
 * on a song the only way to start it. Yet the queue those buttons start was always the songs on the page: the
 * endpoint only lent it its playlist id. So with songs there, both are there, and the id comes from the endpoints
 * when the page gave them, else from the playlist itself. The parser reads the endpoints wherever YouTube puts them
 * now (PlaylistPage.headerEndpoints), but the buttons no longer wait on it.
 */
object YouTubePlaylistPlay {
    /**
     * Whether Play is offered: there are songs to play, or YouTube's own Play to ask for them (the menu opened
     * anywhere but the playlist's page has no songs).
     */
    fun showsPlay(playlist: PlaylistItem, hasSongs: Boolean): Boolean = hasSongs || playlist.playEndpoint != null

    /** Whether Shuffle is offered, the same way. */
    fun showsShuffle(playlist: PlaylistItem, hasSongs: Boolean): Boolean = hasSongs || playlist.shuffleEndpoint != null

    /**
     * The playlist id a queue of the playlist's songs carries: the one YouTube's Play gives, else its Shuffle's,
     * else the playlist's own, without the "VL" of its page's browse id. For a user's playlist all three are the
     * same id.
     */
    fun queuePlaylistId(playlist: PlaylistItem): String =
        playlist.playEndpoint?.playlistId
            ?: playlist.shuffleEndpoint?.playlistId
            ?: playlist.id.removePrefix("VL")

    /**
     * YouTube's own Shuffle of the playlist, shuffled here when its endpoint carries no params. A playlist saved
     * while its page gave no endpoints kept none (Library's menu builds its Shuffle from what was saved), and asked
     * without them YouTube answers in order: Shuffle played the playlist from its first song.
     */
    fun shuffleQueue(endpoint: WatchEndpoint): YouTubeQueue = YouTubeQueue(endpoint, startShuffled = endpoint.params == null)
}
