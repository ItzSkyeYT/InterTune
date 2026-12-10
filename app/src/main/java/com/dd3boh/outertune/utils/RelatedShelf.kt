/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import com.dd3boh.outertune.constants.Unreleased
import com.zionhuang.innertube.models.SongItem

/**
 * Which songs of YouTube's related page go into a song's related list, the graph Quick picks is built from, so anything
 * let in here gets recommended. One rule for the two writers of YouTube's lists: a streamed song's own
 * (MusicService.recoverSong) and a file's, from the song it was matched to (the 0.14 engine's local part, LocalMatchWork).
 */
object RelatedShelf {
    /**
     * [songs], the page's related shelf (other performances are split off in YouTube.related), each once, in YouTube's
     * order, without the song asked about ([askedId]) or a version of the seed's own title ([seedTitle]), which that
     * shelf still sometimes carries, and without an episode while podcasts are in ([episodesOut], Unreleased.PODCASTS).
     */
    fun kept(songs: List<SongItem>, askedId: String, seedTitle: String, episodesOut: Boolean = Unreleased.PODCASTS): List<SongItem> =
        songs
            .distinctBy { it.id }
            .filterNot { it.id == askedId || SongVersions.isVersionOf(it.title, seedTitle) }
            .filterNot { episodesOut && it.isEpisode }
}
