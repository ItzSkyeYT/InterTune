/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db.entities

import androidx.compose.runtime.Immutable
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Something the recommendation rows must not suggest: a song (and its other versions) or an
 * artist, banned, snoozed for a while, or rested automatically after a skip. Touches only the
 * recommendation rows, never search, library, playlists or radio, but for a song the listener
 * chose not to play, which radios and autoplay leave out too (DontPlay).
 *
 * Each profile has its own (Unreleased.PROFILES): one target once per profile, so the unique index leads with it.
 */
@Immutable
@Entity(tableName = "recommendation_exclusion", indices = [Index(value = ["profileId", "kind", "targetId"], unique = true)])
data class RecommendationExclusion(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** 1 song, 2 artist. */
    val kind: Int,
    val targetId: String,
    val label: String,
    /**
     * 1 ban, 2 snooze, 3 automatic rest, 4 gone from YouTube (GoneSongs), 5 don't play (DontPlay),
     * 6 don't play set over a ban, which lifted is the ban again.
     * The strongest reason wins on conflict.
     */
    val reason: Int,
    val createdAt: Long,
    /** Null: until removed. */
    val expiresAt: Long? = null,
    /** Whose this is (ProfileEntity). 1 on every row from before profiles (schema 31). */
    @ColumnInfo(defaultValue = "1") val profileId: Long = 1,
)
