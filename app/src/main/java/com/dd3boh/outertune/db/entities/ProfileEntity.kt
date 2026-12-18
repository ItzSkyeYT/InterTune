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
 * A person who listens on this phone (Unreleased.PROFILES). Their history, play counts, Stats, Recap and
 * recommendations are theirs: every row of those carries the profileId of the person it belongs to
 * (db/ProfileSql.TABLES), and every read of them goes through a view that keeps to the active profile (MyRows.kt).
 * The music, likes, saves, playlists, downloads and sign-ins stay the phone's, shared by everyone for now.
 *
 * Profile 1 holds everything recorded before there were profiles (schema 31), so an update loses nobody anything. Its
 * [name] is empty until somebody gives it one, and then it shows as the YouTube account's name, or as "Me".
 */
@Immutable
@Entity(tableName = "profile")
data class ProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Empty for the first profile until it is named: see the class's note. */
    val name: String,
    /** The circle behind the profile's letter, as an ARGB colour. */
    val colour: Int,
    val createdAt: Long,
    /** The one listening now. Exactly one profile is active, which ProfileSql.ENSURE puts right whenever the database opens. */
    @ColumnInfo(defaultValue = "0") val active: Boolean = false,
)
