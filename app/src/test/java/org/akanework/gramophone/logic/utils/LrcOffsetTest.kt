/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package org.akanework.gramophone.logic.utils

import com.dd3boh.outertune.lyrics.readKeptLyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * An LRC file's [offset:] tag, and one that holds no whole number. Lyrics pasted in the editor with an empty one closed
 * the app: it was read as a number, and the paste was kept, so it closed again each time that song's lyrics were opened.
 */
class LrcOffsetTest {
    private fun starts(tag: String) =
        (parseLrc("$tag\n[00:01.00]Paper\n[00:02.00]boats", trimEnabled = true, multiLineEnabled = true) as SemanticLyrics.SyncedLyrics)
            .text.map { it.text to it.start }

    @Test
    fun `an offset moves every line by its milliseconds, earlier for a positive one`() {
        assertEquals(listOf("Paper" to 750uL, "boats" to 1_750uL), starts("[offset:250]"))
        assertEquals(listOf("Paper" to 750uL, "boats" to 1_750uL), starts("[offset: +250 ]"))
        assertEquals(listOf("Paper" to 1_250uL, "boats" to 2_250uL), starts("[offset:-250]"))
    }

    @Test
    fun `an offset that is no whole number moves nothing`() {
        for (tag in listOf("[offset:]", "[offset: ]", "[offset:0.5]", "[offset:none]")) {
            assertEquals(tag, listOf("Paper" to 1_000uL, "boats" to 2_000uL), starts(tag))
        }
    }

    @Test
    fun `lyrics that cannot be read are no lyrics, never a crash`() {
        assertNull(readKeptLyrics("[99999999999999999999999:01.00]Paper boats", trim = true, multiline = true))
    }
}
