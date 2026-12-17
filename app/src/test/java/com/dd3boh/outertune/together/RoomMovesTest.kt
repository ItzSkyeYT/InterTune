/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

import androidx.media3.common.Player
import com.dd3boh.outertune.constants.EndReason
import com.dd3boh.outertune.playback.PlayBook
import org.junit.Assert.assertEquals
import org.junit.Test

/** The room's moves are never this phone's skips (16 Dec 2026). */
class RoomMovesTest {
    private val seek = Player.MEDIA_ITEM_TRANSITION_REASON_SEEK

    @Test
    fun `a song the room moved this phone off is replaced, not skipped`() {
        val reason = RoomMoves.reasonFor(seek, movedAt = 10_000, now = 10_400)
        assertEquals(EndReason.REPLACED, PlayBook.endReasonOf(reason))
    }

    @Test
    fun `the listener's own next stays a skip, and so does one long after the room's last move`() {
        assertEquals(EndReason.SKIPPED, PlayBook.endReasonOf(RoomMoves.reasonFor(seek, movedAt = 0, now = 10_400)))
        assertEquals(EndReason.SKIPPED, PlayBook.endReasonOf(RoomMoves.reasonFor(seek, movedAt = 10_000, now = 10_000 + RoomMoves.WITHIN_MS + 1)))
        // A song that ran out is the same whoever moved last.
        assertEquals(EndReason.ENDED, PlayBook.endReasonOf(RoomMoves.reasonFor(Player.MEDIA_ITEM_TRANSITION_REASON_AUTO, movedAt = 10_000, now = 10_100)))
    }
}
