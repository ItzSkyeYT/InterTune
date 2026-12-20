/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CandidatePoolTest {
    private fun list(origin: Origin, via: String?, vararg ids: String) = SourceList(origin, via, ids.toList())

    @Test
    fun `every song carries every source that offered it`() {
        val pool = CandidatePool.gather(
            listOf(
                list(Origin.YOUTUBE_RELATED, "s1", "a", "b"),
                list(Origin.LASTFM_SIMILAR, "s1", "b", "c"),
                list(Origin.LIBRARY, null, "c", "d"),
            )
        )
        assertEquals(4, pool.size)
        assertEquals(Origin.YOUTUBE_RELATED.bit, pool["a"]!!.origins)
        assertEquals(listOf(Origin.YOUTUBE_RELATED, Origin.LASTFM_SIMILAR), Origin.of(pool["b"]!!.origins))
        assertEquals(listOf(Origin.LASTFM_SIMILAR, Origin.LIBRARY), Origin.of(pool["c"]!!.origins))
        assertEquals(listOf(Origin.LIBRARY), Origin.of(pool["d"]!!.origins))
        assertTrue(pool["b"]!!.from(Origin.LASTFM_SIMILAR))
        assertFalse(pool["a"]!!.from(Origin.LIBRARY))
        assertFalse("e" in pool)
        assertNull(pool["e"])
        assertEquals(2, pool.count(Origin.YOUTUBE_RELATED))
        assertEquals(1, pool.countOnly(Origin.YOUTUBE_RELATED))
        assertEquals(0, pool.countOnly(Origin.LASTFM_SIMILAR))
    }

    @Test
    fun `a place keeps its list's song and the rank in it, and each referring song is named once`() {
        val pool = CandidatePool.gather(
            listOf(
                list(Origin.YOUTUBE_RELATED, "s1", "a", "b", "c"),
                list(Origin.YOUTUBE_RELATED, "s2", "c", "a"),
                list(Origin.YOUTUBE_RADIO, "s1", "x", "c"),
            )
        )
        val c = pool["c"]!!
        assertEquals(
            listOf(Place(Origin.YOUTUBE_RELATED, "s1", 2), Place(Origin.YOUTUBE_RELATED, "s2", 0), Place(Origin.YOUTUBE_RADIO, "s1", 1)),
            c.places,
        )
        assertEquals(listOf("s1", "s2"), c.vias(Origin.YOUTUBE_RELATED))
        assertEquals(listOf("s1"), c.vias(Origin.YOUTUBE_RADIO))
        assertEquals(0, c.bestRank(Origin.YOUTUBE_RELATED))
        assertEquals(1, c.bestRank(Origin.YOUTUBE_RADIO))
        assertNull(c.bestRank(Origin.LIBRARY))
        assertEquals(emptyList<String>(), c.vias(Origin.LIBRARY))
    }

    @Test
    fun `a list that names a song twice gives it its first place only`() {
        val pool = CandidatePool.gather(listOf(list(Origin.YOUTUBE_RADIO, "s1", "a", "b", "a")))
        assertEquals(listOf(Place(Origin.YOUTUBE_RADIO, "s1", 0)), pool["a"]!!.places)
        assertEquals(2, pool.size)
    }

    @Test
    fun `a song turned down never enters, and each song is asked about once`() {
        val asked = HashMap<String, Int>()
        val pool = CandidatePool.gather(
            listOf(list(Origin.YOUTUBE_RELATED, "s1", "a", "banned"), list(Origin.LIBRARY, null, "banned", "a", "b")),
        ) { id -> asked[id] = (asked[id] ?: 0) + 1; id != "banned" }
        assertEquals(listOf("a", "b"), pool.all.map { it.songId })
        assertFalse("banned" in pool)
        assertEquals(mapOf("a" to 1, "banned" to 1, "b" to 1), asked)
    }

    @Test
    fun `the same lists make the same pool, in the order songs were first named`() {
        val lists = listOf(
            list(Origin.HEARD, null, "h2", "h1"),
            list(Origin.YOUTUBE_RELATED, "h1", "r1", "h2", "r2"),
            list(Origin.ARTIST_SONGS, "artist1", "r2", "z"),
        )
        val one = CandidatePool.gather(lists)
        val two = CandidatePool.gather(lists)
        assertEquals(listOf("h2", "h1", "r1", "r2", "z"), one.all.map { it.songId })
        assertEquals(one.all.map { it.songId to it.places }, two.all.map { it.songId to it.places })
        assertEquals(0, CandidatePool.EMPTY.size)
        assertEquals(0, CandidatePool.gather(emptyList()).size)
    }

    @Test
    fun `origin bits are fixed, single, and clear of the impression log's contested flag`() {
        // Stored bits never change meaning: a new source takes a new bit at the end. 1 and 2 are the impression log's
        // own source bits (Provenance.YOUTUBE and LASTFM in the app), 4 its CONTESTED flag.
        assertEquals(
            listOf(
                "YOUTUBE_RELATED" to 1, "LASTFM_SIMILAR" to 2, "LISTENBRAINZ_SIMILAR" to 8, "YOUTUBE_RADIO" to 16,
                "LIBRARY" to 32, "HEARD" to 64, "ARTIST_SONGS" to 128, "NEW_RELEASE" to 256, "PLAYED_TOGETHER" to 512,
            ),
            Origin.entries.map { it.name to it.bit },
        )
        for (o in Origin.entries) {
            assertEquals("${o.name} is one bit", 1, o.bit.countOneBits())
            assertEquals(0, o.bit and Origin.CONTESTED_BIT)
        }
        assertEquals(0, Origin.ALL_BITS and Origin.CONTESTED_BIT)
        assertEquals(Origin.entries.toList(), Origin.of(Origin.ALL_BITS or Origin.CONTESTED_BIT))
        assertEquals(Origin.LIBRARY.bit or Origin.HEARD.bit, Origin.bitsOf(listOf(Origin.HEARD, Origin.LIBRARY, Origin.HEARD)))
    }

    @Test
    fun `recall counts the starts whose song was in the pool, by source, new songs apart`() {
        val pool = CandidatePool.gather(
            listOf(
                list(Origin.HEARD, null, "old1", "old2"),
                list(Origin.YOUTUBE_RELATED, "old1", "new1", "old2"),
                list(Origin.LIBRARY, null, "old2"),
            )
        )
        val recall = PoolRecall()
        recall.add(pool, "new1", isNew = true)
        recall.add(pool, "new2", isNew = true)
        recall.add(pool, "old1", isNew = false)
        recall.add(pool, "old2", isNew = false)
        recall.add(pool, "gone", isNew = false)
        assertEquals(5, recall.starts)
        assertEquals(2, recall.new.starts); assertEquals(1, recall.new.inPool)
        assertEquals(1, recall.new.by(Origin.YOUTUBE_RELATED)); assertEquals(1, recall.new.only(Origin.YOUTUBE_RELATED))
        assertEquals(3, recall.heard.starts); assertEquals(2, recall.heard.inPool)
        assertEquals(2, recall.heard.by(Origin.HEARD)); assertEquals(1, recall.heard.only(Origin.HEARD))
        assertEquals(1, recall.heard.by(Origin.YOUTUBE_RELATED)); assertEquals(0, recall.heard.only(Origin.YOUTUBE_RELATED))
        assertEquals(1, recall.heard.by(Origin.LIBRARY))
        assertEquals(5L * pool.size, recall.poolSongs)
        val report = recall.report("test")
        assertTrue(report, report.startsWith("test: 5 starts (2 new), mean pool 3 songs\n"))
        assertTrue(report, "  new songs: in the pool 50.0% of 2\n" in report)
        assertTrue(report, "    YOUTUBE_RELATED: 50.0%, only it 50.0%\n" in report)
        assertTrue(report, "  songs heard before: in the pool 66.7% of 3\n" in report)
        assertTrue(report, "    HEARD: 66.7%, only it 33.3%\n" in report)
        assertFalse("an origin that offered nothing is left out", "LASTFM_SIMILAR" in report)
        assertTrue(PoolRecall().report("none").startsWith("none: 0 starts (0 new), mean pool 0 songs\n"))
    }

    @Test
    fun `a judge that finds the song itself, by any of its versions, counts the same way`() {
        val byPool = PoolRecall()
        val byOrigins = PoolRecall()
        val pool = CandidatePool.gather(listOf(list(Origin.HEARD, null, "a"), list(Origin.YOUTUBE_RELATED, "a", "b")))
        for ((target, isNew) in listOf("a" to false, "b" to true, "c" to true)) {
            byPool.add(pool, target, isNew)
            byOrigins.add(pool.size, pool[target]?.origins, isNew)
        }
        assertEquals(byPool.report("x"), byOrigins.report("x"))
        // Two versions of one song in the pool, from two sources: the song is in it, from both.
        val folded = PoolRecall()
        folded.add(7, Origin.LIBRARY.bit or Origin.LASTFM_SIMILAR.bit, isNew = true)
        folded.add(7, null, isNew = true)
        assertEquals(1, folded.new.inPool); assertEquals(1, folded.new.by(Origin.LIBRARY)); assertEquals(0, folded.new.only(Origin.LIBRARY))
        assertEquals(14L, folded.poolSongs)
    }
}
