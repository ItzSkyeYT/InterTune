/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics

import org.akanework.gramophone.logic.utils.SemanticLyrics
import org.akanework.gramophone.logic.utils.parseTtml
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.kxml2.io.KXmlParser

/**
 * Apple's lyrics, as Better Lyrics hands them on, translate a line's backing vocals inside the line's
 * translation, as a `<span ttm:role="x-bg">` before or after the rest. The reader expected plain text
 * there, threw, and the whole answer was refused for that one line, so the song fell to a source with
 * no word timing (seen 8 Dec 2026 while looking at a tester's report on Stray Kids' "Holiday"). The
 * backing part now goes in brackets where it stands. The words below are made up; the shape is Apple's.
 */
class BackingVocalTranslationTest {

    private val bg = """<span xmlns:ttm="http://www.w3.org/ns/ttml#metadata" ttm:role="x-bg" xmlns="http://www.w3.org/ns/ttml">"""

    private val ttml = """
        <tt xmlns="http://www.w3.org/ns/ttml" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" itunes:timing="Word" xml:lang="ko"><head><metadata><ttm:agent type="person" xml:id="v1"/><iTunesMetadata xmlns="http://music.apple.com/lyric-ttml-internal" leadingSilence="0.160"><translations><translation type="subtitle" xml:lang="en-US"><text for="L1">$bg(Let's go)</span>We leave on holiday</text><text for="L2">The sun is waiting${bg}waiting</span></text><text for="L3">Pack your bags tonight</text><text for="L4"/><text for="L5">Here we go$bg(go)</span></text></translation></translations></iTunesMetadata></metadata></head><body dur="0:20.000"><div begin="1.000" end="18.000"><p begin="1.000" end="4.000" itunes:key="L1" ttm:agent="v1"><span ttm:role="x-bg"><span begin="1.000" end="1.600">(가자)</span></span> <span begin="1.800" end="2.600">휴가를</span> <span begin="2.600" end="4.000">떠나요</span></p><p begin="5.000" end="8.000" itunes:key="L2" ttm:agent="v1"><span begin="5.000" end="6.000">태양이</span> <span begin="6.000" end="7.000">기다려</span> <span ttm:role="x-bg"><span begin="7.000" end="8.000">(기다려)</span></span></p><p begin="9.000" end="11.000" itunes:key="L3" ttm:agent="v1"><span begin="9.000" end="10.000">오늘밤</span> <span begin="10.000" end="11.000">짐을 싸</span></p><p begin="12.000" end="14.000" itunes:key="L4" ttm:agent="v1"><span begin="12.000" end="13.000">라라라</span> <span begin="13.000" end="14.000">라라</span></p><p begin="15.000" end="18.000" itunes:key="L5" ttm:agent="v1"><span begin="15.000" end="16.000">Here</span> <span begin="16.000" end="16.500">we</span> <span begin="16.500" end="17.000">go</span> <span ttm:role="x-bg"><span begin="17.000" end="18.000">(go)</span></span></p></div></body></tt>
    """.trimIndent()

    private fun read(): SemanticLyrics.SyncedLyrics {
        val lyrics = parseTtml(null, ttml, KXmlParser())
        assertTrue("the whole answer was refused: $lyrics", lyrics is SemanticLyrics.SyncedLyrics)
        return lyrics as SemanticLyrics.SyncedLyrics
    }

    @Test
    fun `a translation holding a backing part is read, with that part in brackets where it stands`() {
        assertEquals(
            listOf("(Let's go) We leave on holiday", "The sun is waiting (waiting)", "Pack your bags tonight"),
            read().text.filter { it.isTranslated }.map { it.text },
        )
    }

    @Test
    fun `the sung lines keep their words timed one by one`() {
        val lines = read().text.filter { !it.isTranslated && it.text.isNotBlank() }
        val first = lines.single { it.text == "휴가를 떠나요" }
        assertEquals(2, first.words?.size)
        assertEquals(1_800uL, first.start)
        assertTrue(lines.any { it.text == "라라라 라라" })
    }

    @Test
    fun `an empty translation gives its line none, and a line said again with its backing part is left out`() {
        val lines = read().text.filter { it.text.isNotBlank() }
        val l4 = lines.indexOfFirst { it.text == "라라라 라라" }
        assertTrue(l4 != -1)
        assertTrue(!lines[l4 + 1].isTranslated)
        assertTrue(lines.none { it.isTranslated && it.text.startsWith("Here we go") })
    }
}
