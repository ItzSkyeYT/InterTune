/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Better Lyrics' answer held against the song's length. Its answer names no title or artist; the
 * TTML's body gives the length of the recording it is for, as Apple Music's do.
 */
class BetterLyricsLengthTest {

    // Invented words, nobody's song; the lengths are the ones Better Lyrics gave on 23 Nov 2026.
    private fun ttml(dur: String?) =
        """<tt xmlns="http://www.w3.org/ns/ttml" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="Line">""" +
            """<body${dur?.let { " dur=\"$it\"" }.orEmpty()}><div><p begin="00:00:15.930" end="00:00:23.560">Paper boats</p></div></body></tt>"""

    private fun goodDay(duration: Int) = LyricsQuery(id = "x", title = "Good day (좋은 날)", artists = listOf("IU"), duration = duration)

    @Test
    fun `its length is read the ways Apple Music writes it`() {
        assertEquals(223.95, BetterLyrics.lengthOf(ttml("00:03:43.950"))!!, 0.0005)
        assertEquals(245.506, BetterLyrics.lengthOf(ttml("4:05.506"))!!, 0.0005)
        assertEquals(245.5, BetterLyrics.lengthOf(ttml("245.5s"))!!, 0.0005)
        assertNull(BetterLyrics.lengthOf(ttml(null)))
        assertNull(BetterLyrics.lengthOf(ttml("soon")))
    }

    @Test
    fun `another recording of the song is refused`() {
        // IU's "Good day" is 235 s. Better Lyrics answered with its Japanese version, 3:43.95.
        val japanese = ttml("00:03:43.950")
        assertThrows(NoSuchElementException::class.java) { BetterLyrics.checked(japanese, goodDay(235)) }
        // The same recording a second or two apart is taken, up to the 3 s every timed source has.
        assertEquals(japanese, BetterLyrics.checked(japanese, goodDay(224)))
        assertEquals(japanese, BetterLyrics.checked(japanese, goodDay(226)))
        assertThrows(NoSuchElementException::class.java) { BetterLyrics.checked(japanese, goodDay(227)) }
    }

    @Test
    fun `with no length on either side it is taken`() {
        assertEquals(ttml("00:03:43.950"), BetterLyrics.checked(ttml("00:03:43.950"), goodDay(-1)))
        assertEquals(ttml(null), BetterLyrics.checked(ttml(null), goodDay(235)))
    }

    @Test
    fun `only the automatic lookup holds it to the length, the search offers it whatever it is`() {
        val source = File("src/main/java/com/dd3boh/outertune/lyrics/BetterLyricsProvider.kt").readText()
        val lookup = source.substringAfter("override suspend fun getLyrics(").substringBefore("override suspend fun getAllLyrics(")
        assertTrue(lookup, lookup.contains("fetch(query).mapCatching { BetterLyrics.checked(it, query) }"))
        val search = source.substringAfter("override suspend fun getAllLyrics(").substringBefore("private suspend fun fetch(")
        assertTrue(search, search.contains("fetch(query).onSuccess(callback)") && !search.contains("checked("))
    }
}
