/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.podcasts

import com.dd3boh.outertune.db.MusicDatabase
import com.dd3boh.outertune.db.entities.EpisodeEntity
import com.dd3boh.outertune.models.MediaMetadata
import com.zionhuang.innertube.pages.PodcastPage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap

/**
 * The podcast episodes the player service knows (Unreleased.PODCASTS): which songs are episodes, and where each one
 * stands. The places are held in memory and written through to the episode table, so a change of song reads nothing
 * on the main thread. Filled from the table as the service starts ([load]), from the list an episode was picked from,
 * from its own metadata as it comes to play ([says]) and from the stream's answer, before any sound ([know]), and as
 * places are written. Mark as played and unplayed come here too, from the menus through the player connection, as a
 * like goes to the service, so a play and a mark never write past each other (EpisodeProgress.playWrites).
 * Thread-safe: the main thread, the resolver and the stats thread all ask.
 */
class Episodes(private val database: MusicDatabase) {

    private val ids: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val places = ConcurrentHashMap<String, EpisodeEntity>()

    /** Moves on as the set of episodes grows, so the player's screen asks again ([isEpisode]) about the song on it. */
    private val _known = MutableStateFlow(0)
    val known: StateFlow<Int> = _known.asStateFlow()

    /** When each episode was last marked, for the play it was marked during. In memory: a new process is a new play. */
    private val marks = ConcurrentHashMap<String, Long>()

    /** Every place in the table, read once on the database's thread. A place written meanwhile is newer and stays. */
    fun load() = database.query {
        allEpisodes().forEach { row ->
            places.putIfAbsent(row.id, row)
            ids += row.id
            everKnown += row.id
        }
        _known.update { it + 1 }
    }

    /** [id] is an episode: its own metadata ([says]), the list it was picked from or the stream's answer said so. */
    fun know(id: String) {
        everKnown += id
        if (ids.add(id)) _known.update { it + 1 }
    }

    fun isEpisode(id: String, metadata: MediaMetadata? = null): Boolean = id in ids || says(metadata)

    /** Where episode [id] carries on, starting with the player at [playerAtMs]: see EpisodeProgress.resumeAt. */
    fun resumeAt(id: String, playerAtMs: Long): Long? = EpisodeProgress.resumeAt(places[id], playerAtMs)

    /**
     * A play's place, by the play that started at [playStartedAt]: heard to [positionMs] of [durationMs] (0 when not
     * known), or run to its end ([ended]). Nothing once a mark was made during that play.
     */
    fun heard(id: String, showId: String?, positionMs: Long, durationMs: Long, ended: Boolean, playStartedAt: Long) {
        if (!EpisodeProgress.playWrites(playStartedAt, marks[id])) return
        write(EpisodeProgress.heard(id, places[id], showId, positionMs, durationMs, ended, System.currentTimeMillis()))
    }

    /**
     * Clear listen history took every place (DatabaseDao.clearListenHistory): the ones held here go too, so none is
     * written back or resumed from. Which songs are episodes is kept: that is no history.
     */
    fun forget() {
        places.clear()
        marks.clear()
        _known.update { it + 1 }
    }

    /** Mark as played or unplayed, from the menus. */
    fun mark(id: String, showId: String?, played: Boolean) {
        val now = System.currentTimeMillis()
        marks[id] = now
        write(EpisodeProgress.marked(id, places[id], showId, played, now))
    }

    /** In memory at once, then on the table on the database's one writing thread, in the order they were made. */
    private fun write(row: EpisodeEntity) {
        places[row.id] = row
        know(row.id)
        database.transaction { upsertEpisode(row) }
    }

    companion object {
        /** Every episode known in this process, for the notes made where no service is at hand (ActivityLog). */
        private val everKnown: MutableSet<String> = ConcurrentHashMap.newKeySet()

        /** Whether [id] is an episode this process has known: its list said so, its stream did, or it has a place. */
        fun isKnown(id: String): Boolean = id in everKnown

        /**
         * Whether [metadata] itself says it is an episode: the list it was picked from marked it, or its artist is a
         * podcast ([showOf]). A song's row keeps no such mark, but it keeps its artists with their ids, so a queue, a
         * playlist or a download read back from the database after a restart still says so.
         */
        fun says(metadata: MediaMetadata?): Boolean = metadata?.isEpisode == true || showOf(metadata) != null

        /** An episode's podcast, from its artist: the show stands as an episode's artist, under its page's id (MPSP). */
        fun showOf(metadata: MediaMetadata?): String? =
            metadata?.artists?.firstOrNull { PodcastPage.isPodcastId(it.id) }?.id?.let(PodcastPage::showId)
    }
}
