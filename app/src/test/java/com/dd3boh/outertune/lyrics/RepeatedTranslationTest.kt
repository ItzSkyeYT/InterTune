/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics

import org.akanework.gramophone.logic.utils.SemanticLyrics
import org.akanework.gramophone.logic.utils.parseLrc
import org.akanework.gramophone.logic.utils.parseTtml
import org.akanework.gramophone.logic.utils.sameWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.kxml2.io.KXmlParser

/**
 * Apple's lyrics, as Better Lyrics hands them on, carry an English translation of every line of a song
 * not sung in English, and a line already in English is "translated" into itself. The lyrics view drew
 * it twice, the second time smaller, as a translation (a tester's screenshot of 8 Dec 2026, Stray Kids'
 * "Holiday"; in the 23 Nov 2026 measurement 57 of the 327 translated lines were their own line again,
 * NewJeans' "Hype Boy" 30 of 66). Such a translation is left out; a real one stays. The words below are
 * made up; the shape is Apple's.
 */
class RepeatedTranslationTest {

    private val ttml = """
        <tt xmlns="http://www.w3.org/ns/ttml" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" itunes:timing="Word" xml:lang="en"><head><metadata><ttm:agent type="person" xml:id="v1"/><iTunesMetadata xmlns="http://music.apple.com/lyric-ttml-internal" leadingSilence="0.160"><translations><translation type="subtitle" xml:lang="en-US"><text for="L1">The rain keeps falling today</text><text for="L2">We dance until the morning</text><text for="L3">hold on, don’t let go</text><text for="L4">I'm a five star chef</text></translation></translations><songwriters><songwriter>Someone</songwriter></songwriters></iTunesMetadata></metadata></head><body dur="0:30.000"><div begin="1.000" end="12.000"><p begin="1.000" end="3.000" itunes:key="L1" ttm:agent="v1"><span begin="1.000" end="1.800">오늘도</span> <span begin="1.800" end="2.400">비가</span> <span begin="2.400" end="3.000">내려요</span></p><p begin="4.000" end="6.000" itunes:key="L2" ttm:agent="v1"><span begin="4.000" end="4.500">We</span> <span begin="4.500" end="5.000">dance</span> <span begin="5.000" end="5.500">until</span> <span begin="5.500" end="6.000">the morning</span></p><p begin="7.000" end="9.000" itunes:key="L3" ttm:agent="v1"><span begin="7.000" end="8.000">Hold on,</span> <span begin="8.000" end="9.000">don't let go</span></p><p begin="10.000" end="12.000" itunes:key="L4" ttm:agent="v1"><span begin="10.000" end="11.000">I'm a five star</span> <span begin="11.000" end="12.000">셰프</span></p></div></body></tt>
    """.trimIndent()

    private fun shown(lyrics: SemanticLyrics?): List<Pair<String, Boolean>> {
        assertNotNull("the lyrics were not read", lyrics)
        return (lyrics as SemanticLyrics.SyncedLyrics).text.filter { it.text.isNotBlank() }.map { it.text to it.isTranslated }
    }

    @Test
    fun `a line in English keeps no English translation of itself, and a Korean line keeps its own`() {
        assertEquals(
            listOf(
                "오늘도 비가 내려요" to false,
                "The rain keeps falling today" to true,
                "We dance until the morning" to false,
                "Hold on, don't let go" to false,
                "I'm a five star 셰프" to false,
                "I'm a five star chef" to true,
            ),
            shown(parseTtml(null, ttml, KXmlParser())),
        )
    }

    @Test
    fun `the line itself keeps its words, timed one by one`() {
        val lines = (parseTtml(null, ttml, KXmlParser()) as SemanticLyrics.SyncedLyrics).text
        val english = lines.single { it.text == "We dance until the morning" }
        assertEquals(4, english.words?.size)
        assertEquals(4_000uL, english.start)
    }

    @Test
    fun `in LRC a second line at the same time that repeats the first is left out too`() {
        val lrc = """
            [00:01.00]오늘도 비가 내려요
            [00:01.00]The rain keeps falling today
            [00:04.00]We dance until the morning
            [00:04.00]We dance until the morning
            [00:07.00]Hold on, don't let go
            [00:07.00]hold on dont let go
            [00:10.00]Last line
        """.trimIndent()
        for (multiLine in listOf(true, false)) {
            assertEquals(
                listOf(
                    "오늘도 비가 내려요" to false,
                    "The rain keeps falling today" to true,
                    "We dance until the morning" to false,
                    "Hold on, don't let go" to false,
                    "Last line" to false,
                ),
                shown(parseLrc(lrc, trimEnabled = true, multiLineEnabled = multiLine)),
            )
        }
    }

    @Test
    fun `the same words whatever their case, spaces, punctuation and width`() {
        assertTrue(sameWords("You know, I’m here", "you know im HERE"))
        assertTrue(sameWords("Du-du-du, du-du-du", "Du du du du du du"))
        assertTrue(sameWords("Ｈｅｌｌｏ ｗｏｒｌｄ", "Hello world"))
    }

    @Test
    fun `other words, other accents or nothing to compare are never the same`() {
        assertFalse(sameWords("Hello world", "Hello, word"))
        assertFalse(sameWords("Coroná", "Corona"))
        assertFalse(sameWords("कि", "का"))
        assertFalse(sameWords("", ""))
        assertFalse(sameWords("...", "!!!"))
    }
}
