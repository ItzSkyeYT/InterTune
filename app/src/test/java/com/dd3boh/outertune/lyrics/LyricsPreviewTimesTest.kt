/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics

import org.junit.Assert.assertEquals
import org.junit.Test

/** The lyrics search's preview of a result timed by line: its words, never its times (his screenshot of 19 Dec 2026). */
class LyricsPreviewTimesTest {

    @Test
    fun `lines timed by line show their words only`() {
        val lrc = listOf(
            "[ar:SCHWVFTY]",
            "[ti:PATRÃO NO COMANDO]",
            "[00:00.489]Pés sobre o concreto",
            "[00:04.12]",
            "[00:05.30]<00:05.30>Outra <00:05.90>linha",
            "[00:12.00][00:45.00]Refrão",
        ).joinToString("\n")
        assertEquals("Pés sobre o concreto\nOutra linha\nRefrão", lyricsPreview(lrc))
    }

    @Test
    fun `plain words are shown as they are`() {
        assertEquals("one line\n\n[Chorus: two]", lyricsPreview("one line\n\n[Chorus: two]"))
    }
}
