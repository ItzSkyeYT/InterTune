/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/**
 * Which YouTube Music song a file on the phone is, looked for once (the 0.14 engine's local part, Unreleased.NEW_ENGINE:
 * engine/LocalMatcher, LocalMatchWork). A file looked for with no answer has its row too, so it is not asked again every
 * day. Goes with its song.
 */
@Entity(
    tableName = "local_match",
    foreignKeys = [
        ForeignKey(
            entity = SongEntity::class,
            parentColumns = ["id"],
            childColumns = ["songId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class LocalMatch(
    /** The file's song. */
    @PrimaryKey val songId: String,
    /** The YouTube Music song it is; null when none surely is, or it had nothing to be looked for with. */
    val youtubeId: String?,
    /** How sure: LocalMatcher.BY_ID, BY_TAGS, NONE or NO_TAGS. */
    val how: Int,
    /** How close the song found is, TrackMatch's total: 1.0 by the id the file carries, 0 with none. */
    val score: Double,
    /** What it was looked for with (LocalMatcher.tagsKey): new tags, a new look. */
    val tags: Int,
    val matchedAt: Long,
    /** When its similar songs were last asked of YouTube Music, 0 never. */
    @ColumnInfo(defaultValue = "0") val listAt: Long = 0,
)
