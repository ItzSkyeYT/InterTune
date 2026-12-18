/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db.entities

import androidx.compose.runtime.Immutable
import androidx.room.ColumnInfo
import androidx.room.Entity

/**
 * One learned number of the recommendation engine, with the prior it started from and the bounds
 * it may never leave. Eighteen of them in all; none belongs to a song or an artist. Each profile
 * learns its own (Unreleased.PROFILES): the profile is part of the key.
 */
@Immutable
@Entity(tableName = "engine_weight", primaryKeys = ["profileId", "name"])
data class EngineWeight(
    val name: String,
    val value: Float,
    val prior: Float,
    val lo: Float,
    val hi: Float,
    val updates: Int = 0,
    /** Whose learning this is (ProfileEntity). 1 on every row from before profiles (schema 31). */
    @ColumnInfo(defaultValue = "1") val profileId: Long = 1,
)
