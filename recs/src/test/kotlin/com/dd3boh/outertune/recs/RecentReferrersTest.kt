/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentReferrersTest {
    @Test
    fun `a song's distance is the other songs heard since its last listen`() {
        // Newest first: c was heard last, then b, then a, then b again before that.
        val since = RecentReferrers.since(listOf("c", "b", "a", "b"))
        assertEquals(mapOf("c" to 0, "b" to 1, "a" to 2), since)
        assertEquals(emptyMap<String, Int>(), RecentReferrers.since(emptyList()))
    }

    @Test
    fun `the song heard last votes most, and the votes add up below one`() {
        val since = RecentReferrers.since(listOf("c", "b", "a"))
        val byLast = RecentReferrers.vote(listOf("c"), since)
        val byOlder = RecentReferrers.vote(listOf("a"), since)
        assertEquals(0.5, byLast, 1e-12)          // 1 / (1 + 1)
        assertEquals(1.0 / 3 / (1 + 1.0 / 3), byOlder, 1e-12)
        assertTrue(byLast > byOlder)
        val both = RecentReferrers.vote(listOf("c", "a"), since)
        assertTrue(both > byLast && both < 1.0)
    }

    @Test
    fun `a song never heard counts nothing, and a song named twice counts once`() {
        val since = RecentReferrers.since(listOf("c", "b"))
        assertEquals(0.0, RecentReferrers.vote(listOf("x", "y"), since), 0.0)
        assertEquals(0.0, RecentReferrers.vote(emptyList(), since), 0.0)
        assertEquals(RecentReferrers.vote(listOf("b"), since), RecentReferrers.vote(listOf("b", "b", "x"), since), 0.0)
    }

    @Test
    fun `many old songs never outweigh one heard just now by much`() {
        val log = listOf("now") + (1..50).map { "old$it" }
        val since = RecentReferrers.since(log)
        val one = RecentReferrers.vote(listOf("now"), since)
        val manyOld = RecentReferrers.vote((30..50).map { "old$it" }, since)
        assertTrue("one song heard last $one, twenty-one heard long ago $manyOld", manyOld < one)
    }
}
