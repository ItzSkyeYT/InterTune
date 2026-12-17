/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Keep rooms in my history and the room's moves (his asks of 16 Dec 2026), read from the source: off, a room's play is kept
 * nowhere, wherever Pause listen history is read; and every seek by which a room moves this phone to another song is told to
 * the player first, so the song it leaves is not this phone's skip (RoomMoves).
 */
class RoomPlaysWiringTest {
    private val service = File("src/main/java/com/dd3boh/outertune/playback/MusicService.kt").readText()
    private val session = File("src/main/java/com/dd3boh/outertune/together/TogetherSession.kt").readText()

    @Test
    fun `off, a room's play is kept nowhere, as under Pause listen history`() {
        assertTrue("if (listenHistoryPaused || info.roomOff) { info.rowReady.complete(0L); return }" in service)
        // Media3 reports a play twice now and then: the second, with no play left in the book, goes by the room as it is.
        assertTrue("val roomOff = plays.oldest(mediaItem.mediaId)?.roomOff ?: (together.value != null && !countRoomPlays)" in service)
        assertTrue("val historyPaused = dataStore.get(PauseListenHistoryKey, false) || roomOff" in service)
        assertTrue("val historyPaused = dataStore.get(PauseListenHistoryKey, false) || info.roomOff" in service)
        assertTrue("if (dataStore.get(PauseListenHistoryKey, false) || currentStart(mediaId)?.roomOff == true) return" in service)
        assertTrue("roomOff = together.value != null && !countRoomPlays," in service)
        // Every place the pause is read as it is needed also reads the room's switch: the three above.
        assertEquals(3, Regex("PauseListenHistoryKey, false\\)").findAll(service).count())
    }

    @Test
    fun `every seek of the room's to a song is told to the player first`() {
        val seeks = Regex("player\\.seekTo\\(index").findAll(session).count()
        assertEquals(seeks, Regex("service\\.roomMoves\\(index\\)").findAll(session).count())
        assertTrue("val left = RoomMoves.reasonFor(reason, roomMovedAt, SystemClock.elapsedRealtime())" in service)
        assertTrue("plays.transition(left, id, info)" in service)
    }
}
