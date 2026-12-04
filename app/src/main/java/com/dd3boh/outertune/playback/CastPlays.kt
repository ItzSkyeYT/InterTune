/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import androidx.media3.common.Player
import com.dd3boh.outertune.constants.EndReason

/**
 * The rules of a cast play's listen (0.13.5's recorder), apart from the service so they are tested (CastPlaysTest). A
 * play on the phone is closed by the player's own stats, which say nothing while casting: the service follows the
 * receiver's play itself, opening its row at the first sound as for any play, counting the time heard from the
 * receiver's position, and closing it here when the song changes or the cast ends.
 */
object CastPlays {
    /** How often the time heard is brought up to the receiver's position, in memory: what a sudden end can lose. */
    const val TICK_MS = 5_000L

    /** And every so many of those, onto the row, as a play on the phone is checkpointed once a minute. */
    const val TICKS_A_CHECKPOINT = 12

    /**
     * How a cast play ended, by the transition that left it ([reason], a Player transition reason; null when the cast
     * ended or stopped under it): run out or repeated is ended, a skip or a tap on another song skipped, a new queue
     * replaced, the cast ending a stop. A play that failed on the receiver ended in its error unless it ran out.
     * The same rule as a play on the phone ([ListenProgress.endReason]).
     */
    fun endReason(reason: Int?, failed: Boolean): Int = ListenProgress.endReason(
        endedByPlayer = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT,
        failed = failed,
        transition = reason?.let { PlayBook.endReasonOf(it) }?.takeIf { it != EndReason.UNKNOWN },
    )

    /**
     * Where the play was when it ended: where the change that left it said it was ([leftAtMs]), else where the
     * receiver is now ([positionNowMs], the cast ending under it), else the last position seen.
     */
    fun endPosition(leftAtMs: Long?, positionNowMs: Long?, lastSeenMs: Long): Long = leftAtMs ?: positionNowMs ?: lastSeenMs

    /**
     * Whether a play heard for [ratio] of its length (-1 unknown) counts as a play, at the listener's Minimum playback
     * duration ([minPlaybackPercent]), held between 1 and 99 percent as for a play on the phone.
     */
    fun counted(ratio: Float, minPlaybackPercent: Int): Boolean = ratio >= (minPlaybackPercent / 100f).coerceIn(0.01f, 0.99f)
}
