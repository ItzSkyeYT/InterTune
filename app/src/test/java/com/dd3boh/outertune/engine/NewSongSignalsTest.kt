/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class NewSongSignalsTest {
    @Test
    fun `a song is beaten by those higher on the first key, then on the next where the first ties`() {
        val target = doubleArrayOf(1.0, 5.0)
        val among = listOf(
            doubleArrayOf(2.0, 0.0),   // higher on the first key: beats it whatever the second says
            doubleArrayOf(1.0, 6.0),   // ties the first, higher on the second: beats it
            doubleArrayOf(1.0, 5.0),   // ties on both
            doubleArrayOf(1.0, 4.0),   // lower on the second
            doubleArrayOf(0.5, 9.0),   // lower on the first
            target,                    // the song itself ties itself
        )
        assertArrayEquals(intArrayOf(2, 2), NewSongSignals.beat(target, among, intArrayOf(0, 1)))
        assertArrayEquals(intArrayOf(1, 4), NewSongSignals.beat(target, among, intArrayOf(0)))
        assertArrayEquals(intArrayOf(2, 2), NewSongSignals.beat(target, among, intArrayOf(1)))
        // A key of minus nought ties nought, as two songs with the same place do.
        assertArrayEquals(intArrayOf(0, 2), NewSongSignals.beat(doubleArrayOf(-0.0), listOf(doubleArrayOf(0.0), doubleArrayOf(-0.0)), intArrayOf(0)))
    }

    @Test
    fun `the lists naming a song are counted by the time they were known`() {
        // Song 2 named by lists known at 10, 30 and 20; song 0 by one at 5; songs 1 and 3 by none.
        val named = NewSongSignals.Named.of(4, intArrayOf(2, 0, 2, 2), longArrayOf(10, 5, 30, 20))
        assertEquals(0, named.at(2, 9))
        assertEquals(1, named.at(2, 10))
        assertEquals(2, named.at(2, 25))
        assertEquals(3, named.at(2, 1_000))
        assertEquals(1, named.at(0, 5))
        assertEquals(0, named.at(1, 1_000))
        assertEquals(0, named.at(3, 1_000))
    }
}
