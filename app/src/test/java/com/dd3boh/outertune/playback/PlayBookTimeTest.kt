/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import androidx.media3.common.Player
import com.dd3boh.outertune.constants.EndReason
import com.dd3boh.outertune.together.RoomMoves
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * How long a play was heard and when it ended, as its row has them: media3's time held to the time the play was in
 * progress, from its first sound to the change that left it. A session media3 left open after its song went on counting
 * the next one, with the numbers of the room walk of 17 Dec 2026 (experiments/features/room-plays/proof-1217, run 1):
 * Memories, 195 s long, sounded at 16:22:49.5, left by the host's skip at 16:24:30.2, and closed only by the guest's own
 * Next at 16:25:18 with 148.8 s, its ratio 0.763.
 */
class PlayBookTimeTest {
    private val seek = Player.MEDIA_ITEM_TRANSITION_REASON_SEEK
    private val newQueue = Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED

    /** SystemClock.elapsedRealtime, as the book reads it. */
    private var now = 0L
    private val book = PlayBook<PlayEnd>(clock = { now })

    // Memories, by SystemClock.elapsedRealtime.
    private val sounded = 1_000_000L
    private val leftByTheHost = sounded + 100_700
    private val ownNext = leftByTheHost + 47_800

    /** The room's seek to the host's next song, as the service hands it to the book (RoomMoves). */
    private val hostsSkip = RoomMoves.reasonFor(seek, movedAt = leftByTheHost - 30, now = leftByTheHost)

    /** Memories sounding, left by the host's skip to Take On Me, and Take On Me left by the guest's own Next. */
    private fun walk(): PlayEnd {
        val memories = PlayEnd()
        now = sounded
        book.transition(seek, "SlPhMPnQ58k", memories)
        memories.soundedAt = sounded
        now = leftByTheHost
        book.transition(hostsSkip, "djV11Xbc914", PlayEnd())
        now = ownNext
        book.transition(seek, "btPJPFnesV4", PlayEnd())
        return memories
    }

    @Test
    fun `a play is left at the change that moves on from it, by the book's clock`() {
        val memories = PlayEnd()
        now = sounded
        book.transition(seek, "SlPhMPnQ58k", memories)
        assertEquals("not left while it plays", 0L, memories.leftAt)
        now = leftByTheHost
        book.transition(hostsSkip, "djV11Xbc914", PlayEnd())
        assertEquals(leftByTheHost, memories.leftAt)
        assertEquals(EndReason.REPLACED, memories.transition)
        // The player emptied leaves the play it held as well.
        val takeOnMe = book.current("djV11Xbc914")!!
        now = ownNext
        book.transition(newQueue, null, null)
        assertEquals(ownNext, takeOnMe.leftAt)
    }

    @Test
    fun `a session that ran on into the next song is held to its own play`() {
        assertEquals(100_700L, PlayBook.heardMs(reportedMs = 148_800, soundedAt = sounded, leftAt = leftByTheHost, now = ownNext))
    }

    @Test
    fun `within its own play media3's time is kept as it is`() {
        // Heard to the change, paused in it, or a few milliseconds over at either end.
        assertEquals(100_650L, PlayBook.heardMs(100_650, sounded, leftByTheHost, now = leftByTheHost + 12))
        assertEquals(60_000L, PlayBook.heardMs(60_000, sounded, leftByTheHost, now = leftByTheHost + 12))
        assertEquals(100_740L, PlayBook.heardMs(100_740, sounded, leftByTheHost, now = leftByTheHost + 12))
        assertEquals(100_700L + PlayBook.LEEWAY_MS, PlayBook.heardMs(100_700 + PlayBook.LEEWAY_MS, sounded, leftByTheHost, ownNext))
    }

    @Test
    fun `a play the player still held when its stats came is held to now`() {
        // Its stats closed it with the player emptied, or released, and no change came first: a stop.
        assertEquals(30_000L, PlayBook.heardMs(30_000, sounded, leftAt = 0, now = sounded + 30_050))
        assertEquals(30_050L, PlayBook.heardMs(90_000, sounded, leftAt = 0, now = sounded + 30_050))
    }

    @Test
    fun `a play the service never saw sound keeps media3's time`() {
        assertEquals(148_800L, PlayBook.heardMs(148_800, soundedAt = 0, leftAt = leftByTheHost, now = ownNext))
    }

    @Test
    fun `a play ended at the change that left it, not when its stats came`() {
        val wallAtOwnNext = 1_797_524_718_098L
        assertEquals(wallAtOwnNext - 47_800, PlayBook.endedAt(wallAtOwnNext, now = ownNext, leftAt = leftByTheHost))
        // Its stats came with the change, as nearly always: then.
        assertEquals(wallAtOwnNext - 3, PlayBook.endedAt(wallAtOwnNext, now = leftByTheHost + 3, leftAt = leftByTheHost))
        // Not left: now.
        assertEquals(wallAtOwnNext, PlayBook.endedAt(wallAtOwnNext, now = ownNext, leftAt = 0))
    }

    @Test
    fun `the late close of 17 Dec writes Memories as it was heard, ended by the host's skip`() {
        walk()
        // Its stats come with the guest's own Next, 47.8 s after the host's skip left it.
        val closed = runBlocking { book.close("SlPhMPnQ58k", endedByPlayer = false) {} }
        val memories = closed.play!!
        assertEquals("the room's move, as its own change gave it", EndReason.REPLACED, closed.endReason)
        val heard = PlayBook.heardMs(148_800, memories.soundedAt, memories.leftAt, ownNext)
        assertEquals(100_700L, heard)
        assertEquals(0.516f, heard / 195_000f, 0.001f)
        val wallAtOwnNext = 1_797_524_718_098L
        assertEquals(wallAtOwnNext - 47_800, PlayBook.endedAt(wallAtOwnNext, ownNext, memories.leftAt))
    }
}
