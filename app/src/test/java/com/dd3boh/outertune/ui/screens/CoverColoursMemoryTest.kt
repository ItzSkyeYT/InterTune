/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens

import androidx.compose.ui.graphics.Color
import com.dd3boh.outertune.utils.LocalArtworkPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The covers' colours kept for the app's run, so that a page under its big cover that you go back to or open again
 * has them from its first frame (#289's pages, Unreleased.COVER_PAGES).
 */
class CoverColoursMemoryTest {

    private fun colours(n: Int) = CoverColours(Color(0xFF000000 + n), listOf(Color(0xFF100000 + n), Color(0xFF200000 + n)))

    @Test
    fun `gives back what it was given, for the same cover however it was made again`() {
        val memory = CoverColoursMemory()
        memory["https://lh3.googleusercontent.com/cover=w100-h100"] = colours(1)
        memory[LocalArtworkPath("/storage/emulated/0/Music/a.flac", 100, 100)] = colours(2)
        assertEquals(colours(1), memory["https://lh3.googleusercontent.com/cover=w100-h100"])
        // A file's cover is a new LocalArtworkPath each time a page asks: equal ones are the same cover.
        assertEquals(colours(2), memory[LocalArtworkPath("/storage/emulated/0/Music/a.flac", 100, 100)])
        assertNull(memory[LocalArtworkPath("/storage/emulated/0/Music/a.flac", 200, 200)])
        assertNull(memory["never seen"])
    }

    @Test
    fun `keeps the last 32`() {
        val memory = CoverColoursMemory()
        for (n in 1..33) memory["cover $n"] = colours(n)
        assertNull(memory["cover 1"])
        for (n in 2..33) assertEquals(colours(n), memory["cover $n"])
    }

    @Test
    fun `forgets the one used longest ago, not the one stored first`() {
        val memory = CoverColoursMemory(kept = 3)
        memory["a"] = colours(1)
        memory["b"] = colours(2)
        memory["c"] = colours(3)
        // Opened again: now the one used last.
        assertEquals(colours(1), memory["a"])
        memory["d"] = colours(4)
        assertNull(memory["b"])
        assertEquals(colours(1), memory["a"])
        assertEquals(colours(3), memory["c"])
        assertEquals(colours(4), memory["d"])
    }

    @Test
    fun `a cover stored again takes its new colours`() {
        val memory = CoverColoursMemory()
        memory["a"] = colours(1)
        memory["a"] = colours(2)
        assertEquals(colours(2), memory["a"])
    }
}
