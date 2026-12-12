/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The loudness a song's start is levelled from, kept in memory: what it keeps, and what it never forgets. */
class KnownLoudnessTest {

    @Test
    fun `a loudness is kept, and the newest one for a song wins`() {
        val known = KnownLoudness()
        known.remember("a", 6.25)
        assertEquals(6.25, known["a"]!!, 0.0)
        known.remember("a", -2.0)
        assertEquals(-2.0, known["a"]!!, 0.0)
        assertTrue("a" in known)
        assertNull(known["b"])
        assertFalse("b" in known)
    }

    @Test
    fun `no value, or one that is not a loudness, never takes the place of a known one`() {
        // As the format row keeps its loudness when a stream's answer has none (upsertFormatKeepingLoudness).
        val known = KnownLoudness()
        known.remember("a", 6.25)
        for (nonsense in listOf(null, Double.NaN, Double.POSITIVE_INFINITY, -61.0, 41.0)) {
            known.remember("a", nonsense)
            assertEquals("after $nonsense", 6.25, known["a"]!!, 0.0)
        }
        // Nor is one kept for a song that had none.
        known.remember("b", Double.NaN)
        assertFalse("b" in known)
        // The edges of the band Normalization takes are loudness.
        known.remember("c", -60.0)
        known.remember("d", 40.0)
        assertTrue("c" in known && "d" in known)
    }

    @Test
    fun `it holds a bounded number of songs, letting go of the one used longest ago`() {
        val known = KnownLoudness(capacity = 3)
        known.remember("a", 1.0)
        known.remember("b", 2.0)
        known.remember("c", 3.0)
        // Read, so "a" is the latest used and "b" the oldest.
        assertEquals(1.0, known["a"]!!, 0.0)
        known.remember("d", 4.0)
        assertFalse("b" in known)
        for (id in listOf("a", "c", "d")) assertTrue(id in known)
    }
}
