package com.dd3boh.outertune.db.entities

import androidx.compose.runtime.Immutable
import androidx.room.ColumnInfo
import androidx.room.Entity

/**
 * A data class, like every row: a song carries its play counts, and a song read again has to equal
 * the one read before, or whatever shows it draws again for nothing (RowsCompareByValueTest).
 *
 * A month's count is one person's (Unreleased.PROFILES): the profile is part of the key, so two people who played the
 * same song in the same month each have their own row.
 */
@Immutable
@Entity(
    tableName = "playCount",
    primaryKeys = ["profileId", "song", "year", "month"]
)
data class PlayCountEntity(
    val song: String, // song id
    val year: Int = -1,
    val month: Int = -1,
    val count: Int = -1,
    /** Whose plays these are (ProfileEntity). 1 on every row from before profiles (schema 31). */
    @ColumnInfo(defaultValue = "1") val profileId: Long = 1,
)