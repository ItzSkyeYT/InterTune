/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A source's title that names an edition: another release of the song, unless the song's own title names it too. */
class EditionTitleTest {

    @Test
    fun `an edition only the source's title names is another release`() {
        // Unison's answer for "Barsaat" by Banjaare and Roni (23 Nov 2026), plain words with no length to check.
        assertFalse(LyricsMatch.titleMatches("Barsaat", "Barsaat (Brand New Day Edition)"))
        assertFalse(LyricsMatch.titleMatches("Song", "Song - Deluxe Edition"))
        assertFalse(LyricsMatch.titleMatches("Canción", "Canción (Edición Especial)"))
        assertFalse(LyricsMatch.titleMatches("Chanson", "Chanson (Édition Limitée)"))
        val barsaat = LyricsQuery(id = "x", title = "Barsaat", artists = listOf("Banjaare", "Roni"), duration = 187)
        val answer = listOf(Triple("Barsaat (Brand New Day Edition)", "Banjaare", 187.0))
        assertEquals(emptyList<Triple<String, String, Double>>(), LyricsMatch.ranked(answer, barsaat, LyricsMatch.PLAIN_TOLERANCE_SEC, { it.first }, { it.second }, { it.third }))
    }

    @Test
    fun `an edition the song's own title names is the same song`() {
        assertTrue(LyricsMatch.titleMatches("Barsaat (Brand New Day Edition)", "Barsaat - Brand New Day Edition"))
        // Left off by the source, as a remix name often is by LRCLIB.
        assertTrue(LyricsMatch.titleMatches("Song (Deluxe Edition)", "Song"))
        // Two editions are two releases.
        assertFalse(LyricsMatch.titleMatches("Song (Deluxe Edition)", "Song (Anniversary Edition)"))
    }

    @Test
    fun `a remaster is no edition, and other additions are left to the length as before`() {
        assertEquals("Song", LyricsMatch.cleanTitle("Song (Remastered Edition)"))
        assertTrue(LyricsMatch.titleMatches("Song", "Song (2011 Remastered Edition)"))
        assertTrue(LyricsMatch.titleMatches("Macarena", "Macarena (Bayside Boys Remix)"))
        assertTrue(LyricsMatch.titleMatches("Kalyana Virundhu (From \"Dorothy\")", "Kalyana Virundhu"))
    }
}
