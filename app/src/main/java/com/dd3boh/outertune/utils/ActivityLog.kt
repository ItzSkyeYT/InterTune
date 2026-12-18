/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import android.content.Context
import android.util.Log
import com.dd3boh.outertune.constants.PauseListenHistoryKey
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.db.Converters
import com.dd3boh.outertune.db.MusicDatabase
import com.dd3boh.outertune.db.entities.ListenSignal
import com.dd3boh.outertune.podcasts.Episodes
import java.time.LocalDateTime

/**
 * Something the listener did about a song from the interface: added it to a playlist, downloaded
 * it, shared it, opened its lyrics or its artist, took it out of the queue. Each lands in
 * `listen_signal`, against the song's open listen when it is the one playing, under the same
 * privacy switch as the listen log itself.
 */
object ActivityLog {
    fun note(context: Context, database: MusicDatabase, songId: String, kind: Int, value: Float = 0f) {
        // Nothing done about a podcast episode teaches the engine (Unreleased.PODCASTS).
        if (Unreleased.PODCASTS && Episodes.isKnown(songId)) return
        if (context.dataStore.get(PauseListenHistoryKey, false)) return
        database.query {
            runCatching { noteSignal(songId, kind, value) }
                .onFailure { Log.w("ActivityLog", "Could not record activity", it) }
        }
    }

    /**
     * Takes back what [note] wrote of [kind] about [songId] at [since] or later, the newest only: the
     * queue sheet's Undo of a removal, a tap on the message the removal showed, so the note has long been
     * written by then.
     */
    fun takeBack(database: MusicDatabase, songId: String, kind: Int, since: Long) {
        database.query {
            runCatching { dropLastSignal(songId, kind, since) }
                .onFailure { Log.w("ActivityLog", "Could not take back activity", it) }
        }
    }

    /**
     * One act about several songs at once (Play next and Add to queue, 0.13.5): a row for each of [songIds], in one
     * transaction, each with their number as its value, so a song put in alone is told from one of a whole album. Not
     * tied to a listen: the songs are only going into the queue. Under the same switch as [note].
     */
    fun noteAll(context: Context, database: MusicDatabase, songIds: List<String>, kind: Int) {
        // Not a podcast episode's (Unreleased.PODCASTS), as in [note].
        val songIds = if (Unreleased.PODCASTS) songIds.filterNot(Episodes::isKnown) else songIds
        if (songIds.isEmpty() || context.dataStore.get(PauseListenHistoryKey, false)) return
        val at = System.currentTimeMillis()
        val together = songIds.size.toFloat()
        database.transaction {
            runCatching {
                // The active profile's, who put them in (Unreleased.PROFILES).
                val profileId = activeProfileId()
                songIds.forEach { insertSignal(ListenSignal(listenId = null, songId = it, kind = kind, value = together, at = at, profileId = profileId)) }
            }.onFailure { Log.w("ActivityLog", "Could not record activity", it) }
        }
    }

    /**
     * Before the write that takes [songId]'s like back, on the database thread that makes it and inside its transaction
     * when it has one: an UNLIKE, dated, with how long the like had stood, if the song is liked now (0.13.5). Under the
     * same switch as [note]. Never throws: a row not written never stops the unlike itself.
     */
    fun unlikeNow(context: Context, database: MusicDatabase, songId: String) {
        // A like a podcast episode had from before is taken back without a word to the engine (Unreleased.PODCASTS).
        if (Unreleased.PODCASTS && Episodes.isKnown(songId)) return
        if (context.dataStore.get(PauseListenHistoryKey, false)) return
        runCatching { database.noteUnlike(songId, System.currentTimeMillis(), Converters().dateToTimestamp(LocalDateTime.now())!!) }
            .onFailure { Log.w("ActivityLog", "Could not record an unlike", it) }
    }
}
