/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db.entities

import androidx.compose.runtime.Immutable
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Where a podcast episode stands on this phone (Unreleased.PODCASTS): how far it was heard and whether it was played to
 * its end (podcasts/EpisodeProgress.kt has the rules). [id] is the episode's video id, as its song row has it. No foreign
 * key to the song table: Mark as played works on an episode never played, which has no song row, and a clean-up of songs
 * never loses a place. Nothing here is a listen: Stats, History, the Recap and the engine never read this table.
 */
@Immutable
@Entity(tableName = "episode")
data class EpisodeEntity(
    @PrimaryKey val id: String,
    /** Its podcast's playlist id, when known (its page, or the show its row named). */
    val showId: String? = null,
    /** Where it was last heard, from its start: 0 when not started, or once played. */
    @ColumnInfo(defaultValue = "0") val positionMs: Long = 0L,
    /** Its length as the player read it, 0 when not known. */
    @ColumnInfo(defaultValue = "0") val durationMs: Long = 0L,
    /** When it was played to its end or marked as played; null when not. */
    val playedAt: Long? = null,
    /** When it was last heard here, or marked. */
    val heardAt: Long? = null,
)
