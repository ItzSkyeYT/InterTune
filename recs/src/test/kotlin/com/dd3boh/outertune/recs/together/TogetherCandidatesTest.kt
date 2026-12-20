/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recs.together

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The lists as a source: a seed the phone played, found in the file by its YouTube title, and its neighbours turned into
 * songs the phone already holds, by their own YouTube titles. Over together-sample.itpt and its words.
 */
class TogetherCandidatesTest {
    private val dir = File("src/test/resources/together")
    private val lists = TogetherLists.open(ArrayBytes(File(dir, "together-sample.itpt").readBytes()))!!
    private val words: Map<String, List<Pair<String, Int>>> =
        File(dir, "together-sample.txt").readLines().filter { it.isNotEmpty() && !it.startsWith("#") }.associate { line ->
            val cells = line.split('\t').filter { it.isNotEmpty() }
            cells[0] to cells.drop(1).map { c ->
                val open = c.lastIndexOf(" (")
                c.substring(0, open) to c.substring(open + 2, c.length - 1).toInt()
            }
        }

    /** Songs as YouTube names them: two uploads of one neighbour, a version of the seed, songs the file never names. */
    private val phone = listOf(
        PhoneSong("seed", "Queen – Bohemian Rhapsody (Official Video Remastered)", "Queen"),
        PhoneSong("seed-live", "Bohemian Rhapsody (Live Aid 1985)", "Queen"),
        PhoneSong("good-company", "Good Company (Remastered 2011)", "Queen"),
        PhoneSong("sweet-lady", "Queen - Sweet Lady (Official Lyric Video)", "Queen"),
        PhoneSong("sweet-lady-2", "Sweet Lady - Remastered 2011", "Queen"),
        PhoneSong("prophet", "The Prophet's Song", "Queen"),
        PhoneSong("love", "Love Of My Life [Official Video]", "Queen"),
        PhoneSong("other", "A Song Nobody Plays", "Queen"),
        PhoneSong("hey-jude", "Hey Jude (Remastered 2015)", "The Beatles"),
    )
    private val index = PhoneIndex(phone)

    @Test
    fun `a seed's neighbours become the phone's songs, in the lists' order, never the seed`() {
        val got = TogetherCandidates.lists(lists, index, listOf(phone[0]))
        assertEquals(1, got.size)
        val l = got[0]
        assertEquals("seed", l.seedId)
        // What the file says Bohemian Rhapsody's neighbours are, in order, as the phone's songs that have their keys.
        val byKey = phone.groupBy { TogetherKey.key(it.title, it.artist) }
        val want = words.getValue("queen — bohemian rhapsody").flatMap { (k, _) -> byKey[k].orEmpty().map { it.id } }
        assertTrue("the sample has some of them on this phone: $want", want.size >= 3)
        assertEquals(want, l.songIds)
        assertTrue("seed" !in l.songIds && "seed-live" !in l.songIds && "other" !in l.songIds)
        // Both uploads of Sweet Lady, side by side; the neighbours the phone has no song for wait as rows, in order.
        assertEquals(l.songIds.indexOf("sweet-lady") + 1, l.songIds.indexOf("sweet-lady-2"))
        val elsewhere = l.elsewhere.map { r -> words.keys.first { TogetherKey.hash(it) == lists.hashOf(r) } }
        assertEquals(words.getValue("queen — bohemian rhapsody").map { it.first }.filter { it !in byKey }, elsewhere)
    }

    @Test
    fun `a seed the file does not know gives no list`() {
        val unknown = PhoneSong("x", "A Song Nobody Plays", "Nobody")
        assertEquals(emptyList<String>(), TogetherCandidates.lists(lists, index, listOf(unknown)).map { it.seedId })
        assertEquals(listOf("seed", "hey-jude"), TogetherCandidates.lists(lists, index, listOf(unknown, phone[0], phone[8])).map { it.seedId })
    }

    @Test
    fun `several seeds blend by their weights added up, the seeds left out`() {
        val seeds = listOf("queen — bohemian rhapsody", "queen — good company", "queen — sweet lady")
        val rows = seeds.map { lists.rowOf(TogetherKey.hash(it)) }
        val score = HashMap<String, Int>()
        for (s in seeds) for ((k, w) in words.getValue(s)) if (k !in seeds) score[k] = (score[k] ?: 0) + w
        val want = score.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }
            .thenBy { lists.rowOf(TogetherKey.hash(it.key)) }).map { it.key }.take(5)
        val got = TogetherCandidates.blend(lists, rows, 5).map { r -> words.keys.first { TogetherKey.hash(it) == lists.hashOf(r) } }
        assertEquals(want, got)
        assertTrue(got.none { it in seeds })
    }
}
