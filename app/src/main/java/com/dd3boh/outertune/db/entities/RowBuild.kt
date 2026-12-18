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
 * One assembly of a recommendation row.
 *
 * An impression only means something against the row it belonged to: which source built it, when,
 * under which settings, and with which weights. The unshown candidates are kept for a fortnight so
 * a song the listener went and played on their own can still be recognised as a pick the engine
 * had rated low.
 */
@Immutable
@Entity(tableName = "row_build")
data class RowBuild(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val builtAt: Long,
    /** 1 engine, 2 classic query, 3 YouTube's row, 4 shadow build, 5 compare. */
    val rowKey: Int,
    val sessionId: Long,
    /** Weekday or weekend times night, morning, afternoon, evening: 0 to 7. */
    val bucket: Int = 0,
    val contextChip: Int = 0,
    val dial: Int = 15,
    val engineVersion: Int = 0,
    val seeds: String = "[]",
    val weights: String = "{}",
    val pool: String? = null,
    /** The row's cards as RowBuildCodec text, so Home can show the last build at once and a shadow build can be judged. */
    val cards: String? = null,
    /**
     * The song ids this row actually showed, newline separated, for every source.
     *
     * [cards] only exists for rows the engine built, so the library and YouTube rows were recorded
     * and could never be scored: buildsToScore requires cards, and the panel that asks which row
     * held what was played next could only ever show the engine against its own shadow, which the
     * engine wins by construction because it is the one on screen. Storing the ids for every build
     * is what makes the three sources comparable at all.
     */
    @ColumnInfo(defaultValue = "") val shownIds: String = "",
    /** After the build's day: the listener's picks in that time, and how many the row held. */
    val plays: Int? = null,
    val hits: Int? = null,
    val gradedAt: Long? = null,
    /** The Last.fm share the build aimed its similar songs at; null when it drew on one source. */
    val lastFmShare: Double? = null,
    /**
     * The Quick picks lean that was chosen when the row was built, a [com.dd3boh.outertune.engine.Lean]
     * code: 0 for Auto, and for every row that is not the engine's.
     */
    @ColumnInfo(defaultValue = "0") val lean: Int = 0,
    /**
     * The lean the build followed: 0 when a chip set the chosen one aside, and when the lean had
     * too little to give and the row is Auto's. 1, Never heard, on builds made before it was taken
     * out (Lean.RETIRED_NEVER_HEARD).
     */
    @ColumnInfo(defaultValue = "0") val leanApplied: Int = 0,
    /** What each of the lead lane's impressions weighs in learning, see LeanWeighting; 1 with no lean. */
    @ColumnInfo(defaultValue = "1.0") val leadWeight: Double = 1.0,
    /**
     * Whose row this was built for (ProfileEntity), and so whose its cards (impressions) are. 1 on every row from before
     * profiles (schema 31).
     */
    @ColumnInfo(defaultValue = "1") val profileId: Long = 1,
)
