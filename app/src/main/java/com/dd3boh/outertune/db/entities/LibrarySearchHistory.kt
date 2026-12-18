/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Words searched in the library, its search's own history, as [SearchHistory] is YouTube Music's. Apart from that one:
 * mixed in one list, the words of each search crowded the other's. Kept once a library search is done (a result opened
 * or played, the bar's search key), never as the words are typed; newest first by [id]. Pause and Clear search history,
 * in Settings, are for both. Each profile has its own (Unreleased.PROFILES): the same words once per profile.
 */
@Entity(
    tableName = "library_search_history",
    indices = [Index(
        value = ["profileId", "query"],
        unique = true
    )]
)
data class LibrarySearchHistory(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val query: String,
    /** Whose search this was (ProfileEntity). 1 on every row from before profiles (schema 31). */
    @ColumnInfo(defaultValue = "1") val profileId: Long = 1,
)
