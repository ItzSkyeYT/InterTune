/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.constants.EndReason
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What 0.13.5's recorder keeps with each card Home shows: the new Auto's ranker signals, step 4's vote, and the text
 * they are kept as. The vote's cases are the 0.14 line's RecentReferrersTest, to the bit; the ranker's signals are what
 * its scores are worked out from (FamiliarRankerTest holds the scores to the fitted ranker's).
 */
class CardSignalsTest {
    private val t = 1_789_135_200_000L
    private val hour = 3_600_000L
    private val day = 86_400_000L

    @Test
    fun `a card's signals read back as they were written, four decimals each`() {
        val ranker = DoubleArray(FamiliarRanker.SIGNALS) { it * 0.5 - 3.25 }
        val text = CardSignals.encode(ranker, 0.333333)
        assertTrue(text, text.startsWith("1|-3.2500,-2.7500,"))
        assertTrue(text, text.endsWith("|0.3333"))
        val read = CardSignals.decode(text)
        assertNotNull(read)
        read!!
        assertArrayEquals(ranker, read.ranker, 1e-9)
        assertEquals(0.3333, read.vote, 1e-9)
        // A song outside the ranker's pool: no signals, the vote all the same.
        val none = CardSignals.encode(null, 0.0)
        assertEquals("1||0.0000", none)
        assertNull(CardSignals.decode(none)!!.ranker)
        assertEquals(0.0, CardSignals.decode(none)!!.vote, 0.0)
    }

    @Test
    fun `text it cannot read is nothing, never a wrong card`() {
        for (bad in listOf(null, "", "2||0.5", "1|0.5", "1|1,2,3|0.5", "1||x", "x|y|z")) assertNull(bad, CardSignals.decode(bad))
    }

    @Test
    fun `a song's distance is the other songs heard since its last listen`() {
        val since = CardSignals.since(listOf("c", "b", "a", "b"))
        assertEquals(mapOf("c" to 0, "b" to 1, "a" to 2), since)
        assertEquals(emptyMap<String, Int>(), CardSignals.since(emptyList()))
    }

    @Test
    fun `the song heard last votes most, and the votes add up below one`() {
        val since = CardSignals.since(listOf("c", "b", "a"))
        val byLast = CardSignals.vote(listOf("c"), since)
        val byOlder = CardSignals.vote(listOf("a"), since)
        assertEquals(0.5, byLast, 1e-12)
        assertEquals(1.0 / 3 / (1 + 1.0 / 3), byOlder, 1e-12)
        assertTrue(byLast > byOlder)
        val both = CardSignals.vote(listOf("c", "a"), since)
        assertTrue(both > byLast && both < 1.0)
    }

    @Test
    fun `a song never heard counts nothing, and a song named twice counts once`() {
        val since = CardSignals.since(listOf("c", "b"))
        assertEquals(0.0, CardSignals.vote(listOf("x", "y"), since), 0.0)
        assertEquals(0.0, CardSignals.vote(emptyList(), since), 0.0)
        assertEquals(CardSignals.vote(listOf("b"), since), CardSignals.vote(listOf("b", "b", "x"), since), 0.0)
    }

    @Test
    fun `many old songs never outweigh one heard just now by much`() {
        val since = CardSignals.since(listOf("now") + (1..50).map { "old$it" })
        assertTrue(CardSignals.vote((30..50).map { "old$it" }, since) < CardSignals.vote(listOf("now"), since))
    }

    private fun listen(song: String, at: Long, session: Long, played: Long = 200_000) =
        ListenRow(song, at, at + played, played, 200_000, EndReason.ENDED, 0, 0, session, 60)

    private fun input(): EngineInput {
        val songs = listOf("a", "b", "c", "new1", "new2", "far").associateWith { SongRow(it, it, "artist-$it", "Artist $it") }
        val listens = listOf(
            listen("c", t - 30 * day, 1),
            listen("a", t - 2 * day, 2),
            listen("b", t - 2 * day + 210_000, 2),
            // Heard for ten seconds: not heard well, and so neither a vote nor a song of the ranker.
            listen("far", t - hour, 3, played = 10_000),
        )
        val edges = listOf(
            Edge("b", "new1"), Edge("a", "new1"),
            Edge("c", "new2"),
            Edge("far", "new2"),
        )
        return EngineInput(t, songs, listens, edges, tzOffsetMin = 60)
    }

    @Test
    fun `each card gets the ranker's signals of its song and the vote of the songs heard well that name it`() {
        val input = input()
        val got = CardSignals.of(input, listOf("a", "new1", "new2", "unknown"))
        assertEquals(setOf("a", "new1", "new2", "unknown"), got.keys)
        val ranker = FamiliarRanker.signals(input)
        // A song heard well is in the ranker's pool: its eighteen signals, exactly as the ranker read them.
        val a = CardSignals.decode(got.getValue("a"))!!
        assertArrayEquals(ranker.getValue("a"), a.ranker, 1e-4)
        // A song never heard has none.
        assertNull(CardSignals.decode(got.getValue("new1"))!!.ranker)
        // The songs heard well, newest first: b (0), a (1), c (2). new1 is named by b and a, new2 by c (and by a song
        // never heard well, which counts nothing).
        val heard = CardSignals.since(listOf("b", "a", "c"))
        assertEquals(CardSignals.vote(listOf("b", "a"), heard), CardSignals.decode(got.getValue("new1"))!!.vote, 1e-4)
        assertEquals(CardSignals.vote(listOf("c"), heard), CardSignals.decode(got.getValue("new2"))!!.vote, 1e-4)
        assertTrue(CardSignals.decode(got.getValue("new1"))!!.vote > CardSignals.decode(got.getValue("new2"))!!.vote)
        // A song nothing names, or that the table does not hold: nothing at all.
        assertEquals("1||0.0000", got.getValue("unknown"))
    }

    @Test
    fun `the ranker's scores are its signals through its weights, as on the 0_14 line`() {
        val input = input()
        val signals = FamiliarRanker.signals(input)
        val scores = FamiliarRanker.scores(input)
        assertEquals(signals.keys, scores.keys)
        assertTrue(signals.values.all { it.size == FamiliarRanker.SIGNALS })
        // A song not to learn from changes nothing: the ranker reads only songs heard well and meant to teach.
        val notLearned = input.copy(listens = input.listens + listen("new2", t - hour, 4).copy(learn = false))
        assertEquals(scores, FamiliarRanker.scores(notLearned))
    }

    @Test
    fun `no cards, no work`() {
        assertEquals(emptyMap<String, String>(), CardSignals.of(input(), emptyList()))
    }
}
