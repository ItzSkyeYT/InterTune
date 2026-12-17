/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.migration

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A history read page after page, newest first, down to the last time (16 Dec 2026). */
class HistoryPagesTest {
    private fun play(at: Long) = PastPlay(ImportedTrack("Song $at", listOf("Artist")), at)

    /** Pages of three plays, newest first, from 10 down to 1; each page's next is the following page's number. */
    private val pages = listOf(listOf(10L, 9, 8), listOf(7L, 6, 5), listOf(4L, 3, 2), listOf(1L))
    private fun fetch(asked: MutableList<Long?>): suspend (Long?) -> PastPlays.Page? = { cursor ->
        asked += cursor
        val i = (cursor ?: 0L).toInt()
        pages.getOrNull(i)?.let { PastPlays.Page(it.map(::play), if (i + 1 < pages.size) (i + 1).toLong() else null) }
    }

    @Test
    fun `the walk stops at the last time, oldest first, the newest start kept for the next`() {
        val asked = mutableListOf<Long?>()
        val got = runBlocking { HistoryPages.gather(null, sinceMs = 5, most = 100, fetch = fetch(asked)) }
        assertEquals(listOf(6L, 7, 8, 9, 10), got.plays.map { it.startedAtMs })
        assertEquals(10L, got.newestStartMs)
        assertEquals("no page past the one that reached the last time", listOf(null, 1L), asked)
        assertFalse(got.leftOlder)
    }

    @Test
    fun `the first time, everything down to the last page, and no more than most, the newest kept`() {
        val all = runBlocking { HistoryPages.gather(null, sinceMs = 0, most = 100, fetch = fetch(mutableListOf())) }
        assertEquals(10, all.plays.size)
        val some = runBlocking { HistoryPages.gather(null, sinceMs = 0, most = 4, fetch = fetch(mutableListOf())) }
        assertEquals(listOf(7L, 8, 9, 10), some.plays.map { it.startedAtMs })
        assertTrue(some.leftOlder)
    }

    @Test
    fun `a page that could not be read ends the walk with what was gathered`() {
        val got = runBlocking {
            HistoryPages.gather(null, sinceMs = 0, most = 100) { cursor -> if (cursor == null) PastPlays.Page(listOf(play(10), play(9)), 1) else null }
        }
        assertEquals(listOf(9L, 10), got.plays.map { it.startedAtMs })
    }
}
