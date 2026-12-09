/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * A song tapped in a search's top result reaches the player with no album, and Better Lyrics keeps its lyrics under the
 * album too, so they were never found for it (Stray Kids' "Holiday", 8 Dec 2026: 200 with "DO IT", 401 without). The
 * lookup now finds the album first: the player's, else the database's, else YouTube's queue entry for the song.
 */
class LyricsAlbumTest {

    @Test
    fun `the player's album is kept and nothing else is asked`() = runBlocking {
        var asked = 0
        assertEquals("DO IT", LyricsLookup.albumFor("DO IT", 50, { asked++; "Other" }))
        assertEquals(0, asked)
    }

    @Test
    fun `with none from the player the first lookup that names one is taken, and the later ones are not asked`() = runBlocking {
        var later = 0
        assertEquals("DO IT", LyricsLookup.albumFor(null, 50, { " " }, { "DO IT" }, { later++; "Other" }))
        assertEquals("DO IT", LyricsLookup.albumFor("  ", 50, { null }, { " DO IT " }))
        assertEquals(0, later)
    }

    @Test
    fun `a lookup that fails or takes too long is passed over`() = runBlocking {
        assertEquals("DO IT", LyricsLookup.albumFor(null, 50, { throw IllegalStateException("no database") }, { "DO IT" }))
        assertEquals("DO IT", LyricsLookup.albumFor(null, 50, { delay(5_000); "Too late" }, { "DO IT" }))
        assertNull(LyricsLookup.albumFor(null, 50, { null }, { delay(5_000); "Too late" }))
    }
}
