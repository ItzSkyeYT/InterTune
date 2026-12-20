/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.recs.Origin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/**
 * Each card's sources in the impression log (his yes of 3 Dec 2026; the 0.14 engine's step 3): the card's Provenance bits
 * as they always were, and its origins from 16 up, written by [CardImpressions] for every impression the app makes from
 * a card. Old rows, which have none, read as they did, and so do new ones by every reader there is (SourcesMaskedTest
 * holds the readers to it).
 */
class CardImpressionsTest {
    @Test
    fun `the log keeps the origins from 16 up, clear of Provenance's bits and the contested flag`() {
        assertEquals(16 or 32 or 64 or 128 or 256, CardImpressions.ORIGIN_BITS)
        assertEquals(0, CardImpressions.ORIGIN_BITS and (Provenance.LISTS or Provenance.CONTESTED))
        val related = setOf(Origin.YOUTUBE_RELATED, Origin.LASTFM_SIMILAR, Origin.LISTENBRAINZ_SIMILAR, Origin.PLAYED_TOGETHER)
        for (o in Origin.entries) assertEquals(o.name, o !in related, o.bit and CardImpressions.ORIGIN_BITS != 0)
    }

    @Test
    fun `every card's impression carries its Provenance bits as before and its origins from 16 up, on every AutoRows build`() {
        var cards = 0
        val logged = HashSet<Origin>()
        AutoRows.lines { input, weights, p, dial, neverPlayed, random, lastFmShare ->
            val row = EngineRow.build(input, weights, p, dial, neverPlayed, random, lastFmShare)
            for ((slot, c) in (row.cards + row.pool).withIndex()) {
                cards++
                val i = CardImpressions.shown(7, c.songId, slot, 1, 1_000L, c)
                // Provenance's bits, 1, 2, 8 and the contested flag 4, exactly as the card has them.
                assertEquals(c.songId, c.sources, i.sources and (Provenance.LISTS or Provenance.CONTESTED))
                assertEquals(c.songId, c.origins and CardImpressions.ORIGIN_BITS, CardImpressions.origins(i.sources))
                assertEquals(c.songId, CardImpressions.sources(c), i.sources)
                logged += Origin.of(CardImpressions.origins(i.sources))
                // The lanes whose sources are all from 16 up always say one: the log, the library, a played artist's songs.
                if (c.lane in setOf(Lane.AGAIN, Lane.ARTIST, Lane.REDISCOVER)) assertTrue("${c.lane} ${c.songId}", CardImpressions.origins(i.sources) != 0)
                // Everything else as the writer in HomeViewModel always wrote it.
                assertEquals(c.lane.ordinal + 1, i.lane); assertEquals(c.sampled, i.sampled); assertEquals(c.p.toFloat(), i.p)
                assertEquals(c.features.joinToString(",") { String.format(Locale.ROOT, "%.4f", it) }, i.features)
                assertEquals(c.reasons.joinToString(","), i.reasons)
                assertEquals(7L, i.buildId); assertEquals(slot, i.slot); assertEquals(1, i.team); assertEquals(1_000L, i.visibleAt)
            }
            row
        }
        assertTrue("$cards cards", cards > 1_000)
        assertEquals(setOf(Origin.LIBRARY, Origin.HEARD, Origin.ARTIST_SONGS), logged)
        // A card of another source's row (YouTube's shelf, the classic query) has no record: nothing, as before.
        val other = CardImpressions.shown(7, "x", 0, 3, 1_000L, null)
        assertEquals(0, other.sources); assertEquals(0, other.lane); assertEquals(null, other.features)
    }

    @Test
    fun `a row with origins reads as it did without them, by every reader there is, and a row from before has none`() {
        val combos = listOf(0, 16, 32, 64, 128, 256, 32 or 64, 64 or 128, 32 or 64 or 128, CardImpressions.ORIGIN_BITS)
        for (old in 0..15) {
            assertEquals("a row written before step 3 holds no origins: $old", 0, CardImpressions.origins(old))
            for (o in combos) {
                val v = old or o
                assertEquals(Provenance.isEvidence(old), Provenance.isEvidence(v))
                assertEquals(Provenance.both(old), Provenance.both(v))
                assertEquals(old and Provenance.LISTS, v and Provenance.LISTS)
                assertEquals(old and Provenance.SECOND, v and Provenance.SECOND)
                assertEquals(old and Provenance.CONTESTED, v and Provenance.CONTESTED)
                assertEquals(o, CardImpressions.origins(v))
            }
        }
        // The share under Both, from the same cards with and without their origins: the same, to the bit.
        val day = 86_400_000L
        val rows = (0 until 120).map { i ->
            val second = i % 3 != 0
            val played = i % 4 == 0 || (second && i % 5 == 0)
            SourceEvidence(
                "s$i", team = if (i % 5 == 0) 4 else 1, lane = if (i % 7 == 0) 4 else 1,
                sources = (if (second) (if (i % 2 == 0) Provenance.LASTFM else Provenance.LISTENBRAINZ) else Provenance.YOUTUBE) or Provenance.CONTESTED,
                visibleAt = (i % 9) * day + i * 1000L, outcome = if (played) Outcome.PLAYED else Outcome.IGNORED, y = if (played) 0.9f else 0f,
            )
        }
        val before = SourceMix.share(rows, 0)
        assertTrue("the share has something to go on", before.compared)
        for (shift in combos.indices) assertEquals(before, SourceMix.share(rows.mapIndexed { k, r -> r.copy(sources = r.sources or combos[(k + shift) % combos.size]) }, 0))
    }

    @Test
    fun `every impression the app makes from a card is written through CardImpressions`() {
        val files = KotlinSource.mainFiles()
        val made = ArrayList<String>()
        for (f in files) {
            val code = KotlinSource.split(f.readText()).code
            for (m in Regex("""(?<![\w.])Impression\(""").findAll(code)) {
                if (Regex("""class\s+$""").containsMatchIn(code.substring(maxOf(0, m.range.first - 20), m.range.first))) continue
                // The call's arguments, to the parenthesis that closes it.
                var depth = 0; var end = m.range.last
                while (end < code.length) { if (code[end] == '(') depth++ else if (code[end] == ')' && --depth == 0) break; end++ }
                val args = code.substring(m.range.last + 1, end)
                made += "${f.name}: " + when {
                    f.name == "CardImpressions.kt" -> "the writer"
                    "sources = CardImpressions.sources(" in args -> "through CardImpressions"
                    else -> "by hand: Impression(${args.trim().take(200)})"
                }
            }
        }
        // Quick picks' and Discover's cards on screen (HomeViewModel, through CardImpressions.shown) and the pool picks
        // (EngineLearning): the only impressions there are.
        assertEquals(listOf("CardImpressions.kt: the writer", "EngineLearning.kt: through CardImpressions"), made.sorted())
        val home = KotlinSource.split(files.first { it.name == "HomeViewModel.kt" }.readText()).code
        assertTrue("HomeViewModel's impressionOf is CardImpressions.shown", Regex("""fun impressionOf\([^)]*\)[^=]*=\s*CardImpressions\.shown\(""").containsMatchIn(home))
    }
}
