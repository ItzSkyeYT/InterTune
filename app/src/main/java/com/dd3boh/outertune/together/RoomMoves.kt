/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

import androidx.media3.common.Player

/**
 * A song a listening room moved this phone off is not this phone's skip (his "yes", 16 Dec 2026): a guest follows the room
 * by seeking (TogetherSession), which the player reports as the listener seeking, and the play it left was written as
 * skipped, so the host's skip of a song the guest put in taught the guest's recommendations. A move the room makes is
 * written as the queue changed under the song instead (EndReason.REPLACED), which nothing learns from. The guest's own
 * next, where everyone may control, is not the room's move and stays the guest's.
 */
object RoomMoves {
    /** The room's seek and the song change it makes come this close together, or the change is not the room's. */
    const val WITHIN_MS = 1_500L

    /** The player's [reason] for a song change at [now], the room having moved this phone at [movedAt] (0: never). */
    fun reasonFor(reason: Int, movedAt: Long, now: Long): Int =
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK && movedAt > 0L && now - movedAt in 0..WITHIN_MS) {
            Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED
        } else {
            reason
        }
}
