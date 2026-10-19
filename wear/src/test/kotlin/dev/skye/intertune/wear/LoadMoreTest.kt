/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear

import dev.skye.intertune.wear.ui.askOnceNearEnd
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A long list comes 25 rows at a time. Over the link a page takes a moment to arrive, so the next
 * one is asked for once, a few rows before the end, and never again while it is on its way.
 */
class LoadMoreTest {

    // Morning run: the heading, Play on phone, Shuffle and Keep on watch above the songs, so song
    // row r is item r + 4. The first page holds 25 of its 34 songs.
    private val itemsBefore = 4
    private val loaded = 25
    private val total = 34

    private fun asksFor(vararg lastOnScreen: Int): Int = runBlocking {
        var asks = 0
        askOnceNearEnd(flowOf(*lastOnScreen.toTypedArray()), itemsBefore, loaded, total) { asks++ }
        asks
    }

    @Test
    fun `turning the crown through the last rows asks for the next page once`() {
        // Rows 16 to 24 come into view one by one: rows 20 and on are within 5 of the end.
        assertEquals(1, asksFor(20, 22, 23, 24, 25, 26, 27, 28))
    }

    @Test
    fun `nothing is asked while the end is still far`() {
        assertEquals(0, asksFor(4, 8, 12, 16, 23))
    }

    @Test
    fun `nothing is asked once every row has come`() = runBlocking {
        var asks = 0
        askOnceNearEnd(flowOf(30, 36, 37), itemsBefore, loaded = 34, total = 34) { asks++ }
        assertEquals(0, asks)
    }
}
