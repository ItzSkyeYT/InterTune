/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db.entities

import androidx.compose.runtime.Immutable
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Every playback stop, whatever fraction of the song was heard.
 *
 * [Event] is the counted play, written only past the listener's threshold (30% by default), and
 * it stays that way because play counts, Most played and Last.fm read it as "a play". This table
 * is the complete record underneath: the twenty second skip, the song abandoned at the chorus,
 * the one played to the end, each with how it ended and where it was started from. It is what the
 * recommendation engine learns from and what the Stats page reads, and History lists every play
 * in it heard for two seconds or more (see [com.dd3boh.outertune.history.HistoryRule]).
 *
 * Times are true UTC epoch milliseconds, unlike [Event.timestamp], which is the wall clock stored
 * as if it were UTC. [tzOffsetMin] is kept so time-of-day can still be recovered.
 */
@Immutable
@Entity(
    tableName = "listen",
    foreignKeys = [
        ForeignKey(
            entity = SongEntity::class,
            parentColumns = ["id"],
            childColumns = ["songId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("songId"), Index("endedAt"), Index("sessionId"), Index("queueId"), Index(value = ["sourceEventId"], unique = true)]
)
data class Listen(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val songId: String,
    val startedAt: Long,
    val endedAt: Long,
    val tzOffsetMin: Int,
    val playedMs: Long,
    /** -1 when the length was never learned. */
    val durationMs: Long,
    /** playedMs over durationMs, or -1 when the length is unknown. Not clamped: a repeat exceeds 1. */
    val ratio: Float,
    /** An [com.dd3boh.outertune.constants.EndReason] code. */
    val endReason: Int,
    /** A [com.dd3boh.outertune.constants.PlayOrigin] code. */
    val origin: Int,
    /** Position in the row it was started from, or -1. */
    val originSlot: Int,
    val queueId: Long,
    /** How many songs autoplayed in a row before this one, in the same queue. 0 when chosen. */
    val autoplayDepth: Int,
    /** startedAt of the first listen in the session; a new session begins after 30 minutes of silence. */
    val sessionId: Long,
    /** True when this stop also wrote an [Event], that is, it passed the play threshold. */
    val counted: Boolean,
    /** False when the listener has said this queue should not teach the engine. */
    @ColumnInfo(defaultValue = "1") val learn: Boolean = true,
    /** One play of one queue, from the tap that started it. A queue id names a title; this names an episode. */
    @ColumnInfo(defaultValue = "0") val runId: Long = 0,
    /** Where playback was when it stopped, so a later resume from there can be linked to this row. */
    @ColumnInfo(defaultValue = "-1") val endPositionMs: Long = -1,
    /** The earlier fragment this play continued, when the listener paused, left, and came back. */
    val continuesListenId: Long? = null,
    /** The Quick picks impression this play came from, when it did. */
    val impressionId: Long? = null,
    val tappedAt: Long? = null,
    @ColumnInfo(defaultValue = "0") val contextChip: Int = 0,
    /** The legacy `event` row this listen was made from, or that this listen wrote; unique, so a backfill can run twice. */
    val sourceEventId: Long? = null,
    /**
     * What the sound came out of, an [com.dd3boh.outertune.constants.OutputKind] code, read when the row opened: the
     * phone's speaker, headphones, Bluetooth, a car, a cast receiver. By kind only, never a device's name. 0 (unknown) on
     * every row written before 0.13.5, which started recording it for the 0.14 engine; nothing reads it yet.
     */
    @ColumnInfo(defaultValue = "0") val output: Int = 0,
    /**
     * Whose play this was (ProfileEntity, Unreleased.PROFILES): the profile active when it started, so a song playing when
     * somebody switches stays with whoever started it. 1 on every row from before profiles (schema 31).
     */
    @ColumnInfo(defaultValue = "1") val profileId: Long = 1,
)
