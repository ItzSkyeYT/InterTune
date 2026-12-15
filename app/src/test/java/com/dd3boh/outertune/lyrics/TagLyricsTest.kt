/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics

import org.akanework.gramophone.logic.utils.LrcUtils
import org.akanework.gramophone.logic.utils.SemanticLyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which of a song file's own tags its lyrics are taken from (#449). */
class TagLyricsTest {
    private fun tags(vararg all: Pair<String, String>) = all.associate { (name, value) -> name to arrayOf(value) }

    private val timed = "[00:01.00]Hello\n[00:03.50]you"

    @Test
    fun `the lyrics of an MP3, an M4A or a FLAC are found by TagLib's one name for them`() {
        assertEquals("Hello you", TagLyrics.pick(tags("TITLE" to "Song", "LYRICS" to "Hello you")))
        assertEquals("Hello you", TagLyrics.pick(tags("lyrics" to "Hello you")))
        assertEquals("Hello you", TagLyrics.pick(tags("LYRICS:ENG" to "Hello you")))
        assertEquals("Hello you", TagLyrics.pick(tags("UNSYNCEDLYRICS" to "Hello you")))
    }

    @Test
    fun `timed lyrics come before plain ones, wherever each is`() {
        assertEquals(timed, TagLyrics.pick(tags("LYRICS" to "Hello you", "LYRICS:SYNCED" to timed)))
        assertEquals(timed, TagLyrics.pick(tags("UNSYNCEDLYRICS" to "Hello you", "SYNCEDLYRICS" to timed)))
    }

    @Test
    fun `no lyrics is null, an empty tag and a lyricist's name included`() {
        assertNull(TagLyrics.pick(tags("TITLE" to "Song", "LYRICIST" to "Someone")))
        assertNull(TagLyrics.pick(tags("LYRICS" to "  \n")))
        assertNull(TagLyrics.pick(emptyMap()))
    }

    @Test
    fun `timed ones in a tag are read as timed lyrics`() {
        val read = LrcUtils.parseLyrics(TagLyrics.pick(tags("LYRICS" to timed))!!, null, LrcUtils.LrcParserOptions(trim = true, multiLine = true, errorText = null), LrcUtils.LyricFormat.LRC)
        assertTrue("$read", read is SemanticLyrics.SyncedLyrics)
        assertEquals(listOf(1_000uL, 3_500uL), (read as SemanticLyrics.SyncedLyrics).text.map { it.start })
    }
}
