/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recs.together

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The lists file as export_lists.py writes it: together-sample.itpt (four well-known seeds and their 12 strongest
 * neighbours from the 14 days of 20 Dec 2026, every list cut to the songs in the file), and together-sample.txt, the same
 * file in words, which the reader must agree with row for row.
 */
class TogetherListsTest {
    private val dir = File("src/test/resources/together")
    private val bytes = File(dir, "together-sample.itpt").readBytes()
    private val lists = TogetherLists.open(ArrayBytes(bytes))!!

    /** together-sample.txt: each row's key, then its neighbours' keys with their weights, in order. */
    private val words: List<Pair<String, List<Pair<String, Int>>>> =
        File(dir, "together-sample.txt").readLines().filter { it.isNotEmpty() && !it.startsWith("#") }.map { line ->
            val cells = line.split('\t').filter { it.isNotEmpty() }
            cells[0] to cells.drop(1).map { c ->
                val open = c.lastIndexOf(" (")
                c.substring(0, open) to c.substring(open + 2, c.length - 1).toInt()
            }
        }

    @Test
    fun `the header says what the file holds`() {
        assertEquals(words.size, lists.rows)
        assertEquals(12, lists.neighboursPerRow)
        assertEquals(8, lists.weightBits)
        assertTrue(lists.hasNames)
        assertTrue("days as yyyymmdd: ${lists.firstDay} to ${lists.lastDay}", lists.firstDay in 20261201..lists.lastDay && lists.lastDay < 20270101)
    }

    @Test
    fun `every row is found by its key, with its neighbours and weights in order`() {
        for ((key, neighbours) in words) {
            val row = lists.rowOf(TogetherKey.hash(key))
            assertTrue("$key is in the file", row >= 0)
            assertEquals(TogetherKey.hash(key), lists.hashOf(row))
            val got = lists.neighbours(row).map { n -> words.first { TogetherKey.hash(it.first) == lists.hashOf(n) }.first }
            assertEquals(key, neighbours.map { it.first }, got)
            assertArrayEquals(key, neighbours.map { it.second }.toIntArray(), lists.weights(row))
            // The name kept for a search gives the row's own key back.
            val (artist, title) = lists.name(row)!!
            assertEquals(key, TogetherKey.key(title, artist))
        }
    }

    @Test
    fun `rows are in hash order, and a song the file does not hold has no row`() {
        for (r in 1 until lists.rows) assertTrue(lists.hashOf(r - 1) < lists.hashOf(r))
        assertEquals(-1, lists.rowOf(TogetherKey.hash("nobody — no song at all")))
        assertEquals(-1, lists.rowOf(listOf("nobody — a", "nobody — b")))
        val bohemian = lists.rowOf(TogetherKey.hash("queen — bohemian rhapsody"))
        assertEquals(bohemian, lists.rowOf(listOf("nobody — a", "queen — bohemian rhapsody")))
    }

    @Test
    fun `a file this version cannot read whole is refused, never half read`() {
        fun with(at: Int, value: Int) = bytes.copyOf().also { it[at] = value.toByte() }
        assertNotNull(TogetherLists.open(ArrayBytes(bytes)))
        assertNull("magic", TogetherLists.open(ArrayBytes(with(0, 'X'.code))))
        assertNull("format version", TogetherLists.open(ArrayBytes(with(4, 2))))
        assertNull("key version", TogetherLists.open(ArrayBytes(with(6, TogetherKey.VERSION + 1))))
        assertNull("bytes a neighbour", TogetherLists.open(ArrayBytes(with(14, 5))))
        assertNull("weight bits", TogetherLists.open(ArrayBytes(with(15, 4))))
        assertNull("cut short", TogetherLists.open(ArrayBytes(bytes.copyOf(bytes.size - 1))))
        assertNull("only the header", TogetherLists.open(ArrayBytes(bytes.copyOf(64))))
        assertNull("nothing", TogetherLists.open(ArrayBytes(ByteArray(10))))
        // More rows than the file has room for.
        assertNull("rows", TogetherLists.open(ArrayBytes(with(9, 1))))
    }
}
