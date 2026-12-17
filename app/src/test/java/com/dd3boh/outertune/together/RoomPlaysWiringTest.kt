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
 * Keep rooms in my history (his ask of 16 Dec 2026), read from the source: off, a room's play is kept nowhere, wherever
 * Pause listen history is read.
 */
class RoomPlaysWiringTest {
    private val service = File("src/main/java/com/dd3boh/outertune/playback/MusicService.kt").readText()

    @Test
    fun `off, a room's play is kept nowhere, as under Pause listen history`() {
        assertTrue("if (listenHistoryPaused || info.roomOff) { info.rowReady.complete(0L); return }" in service)
        assertTrue("val historyPaused = dataStore.get(PauseListenHistoryKey, false) || plays.oldest(mediaItem.mediaId)?.roomOff == true" in service)
        assertTrue("val historyPaused = dataStore.get(PauseListenHistoryKey, false) || info.roomOff" in service)
        assertTrue("if (dataStore.get(PauseListenHistoryKey, false) || currentStart(mediaId)?.roomOff == true) return" in service)
        assertTrue("roomOff = together.value != null && !countRoomPlays," in service)
        // Every place the pause is read as it is needed also reads the room's switch: the three above.
        assertEquals(3, Regex("PauseListenHistoryKey, false\\)").findAll(service).count())
    }
}
