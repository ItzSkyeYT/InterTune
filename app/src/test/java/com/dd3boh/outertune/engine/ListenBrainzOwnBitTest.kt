/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.recs.Origin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

/**
 * ListenBrainz's similar songs, in Last.fm's place (Unreleased.LB_SIMILAR), carry a bit of their own: the 0.14 engine's
 * Origin.LISTENBRAINZ_SIMILAR (8), from the edges the engine reads to its cards and the impression log. On the tester
 * line they carried Last.fm's 2, and nothing a phone kept could tell the two apart. Nothing else moves: the same lists
 * build the same rows, take the same places in the split under Both and teach the same share, whichever second source's
 * bit they carry, since a build reads one second source and never both.
 */
class ListenBrainzOwnBitTest {
    /** [bits] with Last.fm's bit given to ListenBrainz. */
    private fun toListenBrainz(bits: Int) =
        if (bits and Provenance.LASTFM != 0) bits - Provenance.LASTFM + Provenance.LISTENBRAINZ else bits

    /** [bits] with ListenBrainz's bit given back to Last.fm. */
    private fun toLastFm(bits: Int) =
        if (bits and Provenance.LISTENBRAINZ != 0) bits - Provenance.LISTENBRAINZ + Provenance.LASTFM else bits

    @Test
    fun `ListenBrainz's bit is the 0_14 engine's own for it, clear of YouTube's, Last_fm's and the contested flag`() {
        assertEquals(Origin.LISTENBRAINZ_SIMILAR.bit, Provenance.LISTENBRAINZ)
        assertEquals(0, Provenance.LISTENBRAINZ and (Provenance.SOURCES or Provenance.CONTESTED))
        assertEquals(Provenance.LASTFM or Provenance.LISTENBRAINZ, Provenance.SECOND)
        assertEquals(Provenance.YOUTUBE or Provenance.SECOND, Provenance.LISTS)
        // A card ListenBrainz alone proposed from a song with both lists says which one the listener prefers, as Last.fm's did.
        assertTrue(Provenance.isEvidence(Provenance.LISTENBRAINZ or Provenance.CONTESTED))
        assertFalse(Provenance.isEvidence(Provenance.LISTENBRAINZ))
        assertFalse(Provenance.isEvidence(Provenance.YOUTUBE or Provenance.LISTENBRAINZ or Provenance.CONTESTED))
        assertTrue(Provenance.both(Provenance.YOUTUBE or Provenance.LISTENBRAINZ))
        assertTrue(Provenance.both(Provenance.SOURCES))
        assertFalse(Provenance.both(Provenance.LISTENBRAINZ))
        assertFalse(Provenance.both(Provenance.YOUTUBE or Provenance.CONTESTED))
    }

    @Test
    fun `the same lists with ListenBrainz's bit build the same rows, its cards carrying that bit and never Last_fm's`() {
        var listenBrainzCards = 0
        var contested = 0
        var lastFmCards = 0
        val withLastFm = AutoRows.lines { input, weights, p, dial, neverPlayed, random, share ->
            EngineRow.build(input, weights, p, dial, neverPlayed, random, share)
        }
        val withListenBrainz = AutoRows.lines { input, weights, p, dial, neverPlayed, random, share ->
            val listenBrainz = input.copy(edges = input.edges.map { it.copy(sources = toListenBrainz(it.sources)) })
            val row = EngineRow.build(listenBrainz, weights, p, dial, neverPlayed, random, share)
            for (c in row.cards + row.pool) {
                if (c.sources and Provenance.LISTENBRAINZ != 0) listenBrainzCards++
                if (c.sources and Provenance.LISTENBRAINZ != 0 && c.sources and Provenance.CONTESTED != 0) contested++
                if (c.sources and Provenance.LASTFM != 0) lastFmCards++
            }
            // Read back with Last.fm's bit, every line must be the one Last.fm's lists gave.
            row.copy(cards = row.cards.map { it.copy(sources = toLastFm(it.sources)) }, pool = row.pool.map { it.copy(sources = toLastFm(it.sources)) })
        }
        assertEquals(withLastFm, withListenBrainz)
        // The worlds have ListenBrainz's cards, some from songs with both lists, and nothing carries Last.fm's bit.
        assertTrue("$listenBrainzCards cards", listenBrainzCards > 100)
        assertTrue("$contested contested", contested > 0)
        assertEquals(0, lastFmCards)
    }

    @Test
    fun `the split under Both gives ListenBrainz the places it gave Last_fm, credited to its own bit`() {
        val quotas = mapOf(Lane.RELATED to 7, Lane.EXPLORE to 2, Lane.AGAIN to 0, Lane.ARTIST to 0, Lane.REDISCOVER to 0)
        val kinds = listOf(Provenance.YOUTUBE or Provenance.CONTESTED, Provenance.LASTFM or Provenance.CONTESTED, Provenance.SOURCES or Provenance.CONTESTED, 0)
        fun lanes(bits: (Int) -> Int) = listOf(Lane.RELATED, Lane.EXPLORE).associateWith { lane ->
            (0 until 60).map { k -> Candidate("${lane}_$k", lane, DoubleArray(Features.COUNT), -0.1 * k, null, "art_${lane}_$k", "g_${lane}_$k", bits(k)) }
        }
        val lastFm = lanes { kinds[it % 4] }
        val listenBrainz = lanes { toListenBrainz(kinds[it % 4]) }
        var credited = 0
        for (s in listOf(0.2, 0.5, 0.8)) repeat(50) { k ->
            val a = Assembly(lastFm, quotas, Weights.PRIORS, EngineParams.DEFAULT, Random(k.toLong()), s)
            val b = Assembly(listenBrainz, quotas, Weights.PRIORS, EngineParams.DEFAULT, Random(k.toLong()), s)
            assertEquals(a.run().map { it.first.songId to it.second }, b.run().map { it.first.songId to it.second })
            assertEquals(a.credited.map(::toListenBrainz), b.credited)
            assertFalse(Provenance.LASTFM in b.credited)
            credited += b.credited.count { it == Provenance.LISTENBRAINZ }
        }
        assertTrue(credited > 0)
    }

    @Test
    fun `ListenBrainz's cards teach the share exactly as Last_fm's did`() {
        val day = 86_400_000L
        val rows = (0 until 90).map { i ->
            val second = i % 3 != 0
            val played = i % 4 == 0 || (second && i % 5 == 0)
            SourceEvidence(
                "s$i", team = if (i % 5 == 0) 4 else 1, lane = if (i % 7 == 0) 4 else 1,
                sources = (if (second) Provenance.LASTFM else Provenance.YOUTUBE) or Provenance.CONTESTED,
                visibleAt = (i % 9) * day + i * 1000L, outcome = if (played) Outcome.PLAYED else Outcome.IGNORED, y = if (played) 0.9f else 0f,
            )
        }
        val lastFm = SourceMix.share(rows, 0)
        val listenBrainz = SourceMix.share(rows.map { it.copy(sources = toListenBrainz(it.sources)) }, 0)
        assertTrue("both sides have cards", lastFm.compared)
        assertTrue("the share has moved from half", abs(lastFm.share - 0.5) > 0.01)
        assertEquals(lastFm, listenBrainz)
    }
}
