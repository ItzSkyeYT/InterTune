/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db

import com.dd3boh.outertune.db.entities.PlaylistSongMap

/**
 * When each song of a synced playlist went into it, through a sync that writes the playlist anew (0.13.5's recorder,
 * playlist_song_map.addedAt). A sync clears the playlist and writes YouTube's list again, so a date kept nowhere else
 * would be lost at every sync, and every song would read as put in that day.
 *
 * An entry that was there keeps its date: found by YouTube's own id for the entry (setVideoId), else by its song, one
 * row for one entry. An entry new to a playlist the phone already held came with this sync: dated now, the nearest the
 * phone can tell. A playlist's first sync says nothing of when its songs went in: no date. A date that was not known
 * (a row from before 0.13.5) stays unknown. No Android in here, so it is tested (PlaylistAddedAtTest).
 */
object PlaylistAddedAt {
    /** For [after], the playlist's entries in YouTube's order as (song, setVideoId), the date each one gets. */
    fun of(before: List<PlaylistSongMap>, after: List<Pair<String, String?>>, now: Long): List<Long?> {
        val byEntry = HashMap<String, PlaylistSongMap>()
        for (row in before) row.setVideoId?.let { byEntry.putIfAbsent(it, row) }
        val bySong = HashMap<String, ArrayDeque<PlaylistSongMap>>()
        for (row in before) bySong.getOrPut(row.songId) { ArrayDeque() }.addLast(row)
        val taken = HashSet<Int>()
        val heldBefore = before.isNotEmpty()

        fun take(row: PlaylistSongMap?): PlaylistSongMap? = row?.takeIf { taken.add(it.id) }

        return after.map { (songId, entry) ->
            val found = entry?.let { take(byEntry[it]) }
                ?: bySong[songId]?.let { rows -> generateSequence { rows.removeFirstOrNull() }.firstNotNullOfOrNull { take(it) } }
            when {
                found != null -> found.addedAt
                heldBefore -> now
                else -> null
            }
        }
    }
}
