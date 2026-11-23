/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.akanework.gramophone.logic.utils.SemanticLyrics
import org.akanework.gramophone.logic.utils.isComposerTtml
import org.akanework.gramophone.logic.utils.parseTtml
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.kxml2.io.KXmlParser

/**
 * TTML made in Better Lyrics' Composer, as Unison sends it: minutes:seconds from the start of the song under
 * Composer's own namespace, and no Apple namespace. Read with the standard's rules "0:21.433" was no time at all and
 * the whole answer was dropped as unreadable (23 Nov 2026). The answers are Unison's of that day
 * (src/test/resources/lyrics/unison), their sung words replaced by invented ones.
 */
class ComposerTtmlTest {

    private fun lyricsOf(name: String): String =
        requireNotNull(javaClass.getResourceAsStream("/lyrics/unison/$name")) { "missing $name" }.use { it.readBytes().decodeToString() }
            .let { Json.parseToJsonElement(it).jsonObject.getValue("data").jsonObject.getValue("lyrics").jsonPrimitive.content }

    private fun lines(name: String): List<SemanticLyrics.LyricLine> {
        val read = parseTtml(null, lyricsOf(name), KXmlParser())
        assertTrue("$name was not read as timed lines", read is SemanticLyrics.SyncedLyrics)
        return (read as SemanticLyrics.SyncedLyrics).text
    }

    @Test
    fun `Composer's TTML is read as Unison sends it, from either of its hosts`() {
        // composer.betterlyrics.org and no Apple namespace: "First Love".
        val firstLove = lines("first-love-ttml-composer.json")
        assertEquals(21_433uL, firstLove.first().start)
        assertTrue(firstLove.any { it.words?.firstOrNull()?.timeRange == 21_433uL..21_776uL })
        // composer.boidu.dev, the same Composer before it moved: "アイドル", every line timed word by word.
        val idol = lines("idol-ttml-composer.json")
        assertEquals(589uL..1_395uL, idol.first().words!!.first().timeRange)
        assertTrue(idol.all { !it.words.isNullOrEmpty() })
    }

    @Test
    fun `only Composer's namespace is taken for it`() {
        assertTrue(isComposerTtml("https://composer.betterlyrics.org/ttml"))
        // With a mark of the submitter's after it, as one of Unison's answers has.
        assertTrue(isComposerTtml("https://composer.betterlyrics.org/ttml(QnktTm92YVRhcGVKYW1AQmV0dGVyTHlyaWNz)"))
        assertTrue(isComposerTtml("https://composer.boidu.dev/ttml"))
        assertFalse(isComposerTtml("http://www.w3.org/ns/ttml"))
        assertFalse(isComposerTtml("https://composer.example.com/ttml"))
        assertFalse(isComposerTtml(null))
    }
}
