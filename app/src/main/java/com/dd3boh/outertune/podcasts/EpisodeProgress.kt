/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.podcasts

import com.dd3boh.outertune.db.entities.EpisodeEntity

/**
 * Where a podcast episode carries on, when it counts as played, and what its row says (Unreleased.PODCASTS). Plain
 * Kotlin, every rule held by EpisodeProgressTest. Copied from the podcast apps: AntennaPod's Smart mark as played (an
 * episode with 30 s or less left is played, its default) and its place written while it plays; Spotify's and Apple
 * Podcasts' played episode, which starts again from the top.
 */
object EpisodeProgress {

    /** With this little left, an episode counts as played: AntennaPod's Smart mark as played, at its default. */
    const val PLAYED_WITHIN_MS = 30_000L

    /** Heard for less than this, an episode starts from the top: a tap that only had a look at it. */
    const val RESUME_FROM_MS = 5_000L

    /**
     * A player that starts an episode past this is putting a queue back at its own place (a restart, a queue switched
     * to): it is left where it is.
     */
    const val PLAYER_PLACED_MS = 2_000L

    /**
     * Where an episode with [place] carries on when it starts with the player at [playerAtMs], or null to leave it:
     * no place, played, under [RESUME_FROM_MS] in, [PLAYED_WITHIN_MS] or less left, or a player already past
     * [PLAYER_PLACED_MS].
     */
    fun resumeAt(place: EpisodeEntity?, playerAtMs: Long): Long? {
        if (place == null || place.playedAt != null) return null
        if (place.positionMs < RESUME_FROM_MS) return null
        if (place.durationMs > 0 && place.durationMs - place.positionMs <= PLAYED_WITHIN_MS) return null
        if (playerAtMs > PLAYER_PLACED_MS) return null
        return place.positionMs
    }

    /** Whether an episode at [positionMs] of [durationMs] (0 when not known) is played: run to its end, or nearly. */
    fun isPlayed(positionMs: Long, durationMs: Long, ended: Boolean): Boolean =
        ended || (durationMs > 0 && durationMs - positionMs <= PLAYED_WITHIN_MS)

    /**
     * The place a play writes for episode [id] heard to [positionMs] of [durationMs] at [now], over [before]: played,
     * from the top next time, when [isPlayed]; else in progress at [positionMs], a played one included (heard again,
     * it is in progress again). The show and a length already known are kept when this play does not know them.
     */
    fun heard(id: String, before: EpisodeEntity?, showId: String?, positionMs: Long, durationMs: Long, ended: Boolean, now: Long): EpisodeEntity {
        val length = durationMs.takeIf { it > 0 } ?: before?.durationMs ?: 0L
        val played = isPlayed(positionMs, length, ended)
        return EpisodeEntity(
            id = id,
            showId = showId ?: before?.showId,
            positionMs = if (played) 0L else positionMs.coerceAtLeast(0L),
            durationMs = length,
            playedAt = if (played) (before?.playedAt ?: now) else null,
            heardAt = now,
        )
    }

    /** Mark as played or unplayed: either way from the top, as the podcast apps do. */
    fun marked(id: String, before: EpisodeEntity?, showId: String?, played: Boolean, now: Long): EpisodeEntity =
        EpisodeEntity(
            id = id,
            showId = showId ?: before?.showId,
            positionMs = 0L,
            durationMs = before?.durationMs ?: 0L,
            playedAt = if (played) now else null,
            heardAt = now,
        )

    /**
     * Whether a play that started at [playStartedAt] may still write the episode's place. A mark made during that play
     * ([markedAt]) wins over everything the play writes after it: marked as played at 10 minutes, the next minute's
     * checkpoint does not make it in progress again.
     */
    fun playWrites(playStartedAt: Long, markedAt: Long?): Boolean = markedAt == null || markedAt < playStartedAt

    /** Whole minutes left, rounded up, at least one: "13 min left" at 12 min 1 s. */
    fun minutesLeft(positionMs: Long, durationMs: Long): Int =
        ((durationMs - positionMs).coerceAtLeast(0L) + 59_999L).div(60_000L).toInt().coerceAtLeast(1)

    /** What an episode's row says about it. */
    sealed interface State {
        /** Not started: its length, as YouTube writes it. */
        data object New : State

        /** Started and not finished: the time left, and how far it got for the bar. Null for a length not known. */
        data class Started(val minutesLeft: Int?, val fraction: Float?) : State

        data object Played : State
    }

    fun state(place: EpisodeEntity?): State = when {
        place == null -> State.New
        place.playedAt != null -> State.Played
        place.positionMs < RESUME_FROM_MS -> State.New
        place.durationMs <= 0 -> State.Started(null, null)
        else -> State.Started(
            minutesLeft(place.positionMs, place.durationMs),
            (place.positionMs.toFloat() / place.durationMs).coerceIn(0f, 1f),
        )
    }

    /** [minutes] as hours and minutes, for "1 hr 16 min": the hours are 0 under an hour. */
    fun hoursAndMinutes(minutes: Int): Pair<Int, Int> = (minutes / 60) to (minutes % 60)
}
