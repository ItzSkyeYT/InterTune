/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.constants.EndReason
import org.junit.Assert.assertEquals
import org.junit.Test

class SecondHopTest {
    private fun listen(id: String, at: Long) = ListenRow(id, at, at + 1_000, 1_000, 1_000, EndReason.ENDED, 0, 0, 1, 0)

    @Test
    fun `the first hop is every song the lists of the chosen songs name, once, that the listener has not heard`() {
        val edges = listOf(
            Edge("h1", "a"), Edge("h1", "b"), Edge("h1", "h2"),
            Edge("h2", "b"), Edge("h2", "c"),
            Edge("h3", "d"),
        )
        val heard = setOf("h1", "h2", "h3")
        // Both lists, in the order of the songs asked about and of their lists; h2 is heard, so it has its own list already.
        assertEquals(listOf("a", "b", "c"), SecondHop.firstHop(edges, listOf("h1", "h2"), heard).toList())
        assertEquals(listOf("b", "c", "a"), SecondHop.firstHop(edges, listOf("h2", "h1"), heard).toList())
        // Every heard song's list: what a phone would ask about for the whole second hop.
        assertEquals(setOf("a", "b", "c", "d"), SecondHop.firstHop(edges, heard, heard))
        // A song with no list names nothing, and nothing is asked about twice.
        assertEquals(emptyList<String>(), SecondHop.firstHop(edges, listOf("x"), heard).toList())
        assertEquals(listOf("a", "b", "c"), SecondHop.firstHop(edges + Edge("h1", "a", Provenance.LASTFM), listOf("h1", "h2"), heard).toList())
    }

    @Test
    fun `the last songs heard are the newest first, each once`() {
        val listens = listOf(listen("a", 1_000), listen("b", 2_000), listen("a", 3_000), listen("c", 4_000), listen("d", 5_000))
        assertEquals(listOf("d", "c", "a"), SecondHop.lastHeard(listens, 3))
        assertEquals(listOf("d", "c", "a", "b"), SecondHop.lastHeard(listens, 10))
        assertEquals(emptyList<String>(), SecondHop.lastHeard(emptyList(), 5))
    }
}
