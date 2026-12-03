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

class RowBuildCodecTest {
    @Test
    fun `a row survives the round trip`() {
        val cards = listOf(
            Card("abc", Lane.RELATED, 1.5, 0.1234, DoubleArray(Features.COUNT) { it / 10.0 }, listOf("x_seed", "x_ctx"), "seed1", false),
            Card("def", Lane.AGAIN, -2.0, 0.05, DoubleArray(Features.COUNT), listOf("wildcard"), null, true),
        )
        val back = RowBuildCodec.decode(RowBuildCodec.encode(cards))
        assertEquals(cards.map { it.songId }, back.map { it.songId })
        assertEquals(listOf(Lane.RELATED, Lane.AGAIN), back.map { it.lane })
        assertEquals(0.1234, back[0].p, 1e-9); assertEquals(listOf("x_seed", "x_ctx"), back[0].reasons); assertEquals("seed1", back[0].seedId)
        assertTrue(back[1].sampled); assertEquals(null, back[1].seedId); assertEquals(0.5, back[0].features[5], 1e-9)
    }

    @Test
    fun `provenance bits survive the round trip, and a line from before them reads as none`() {
        val cards = listOf(
            Card("abc", Lane.RELATED, 1.5, 0.1234, DoubleArray(Features.COUNT), listOf("x_seed"), "seed1", false, Provenance.LASTFM or Provenance.CONTESTED),
            Card("def", Lane.EXPLORE, 0.5, 0.05, DoubleArray(Features.COUNT), listOf("new_to_you"), null, true, Provenance.SOURCES),
            Card("ghi", Lane.AGAIN, 0.2, 0.05, DoubleArray(Features.COUNT), listOf("x_act"), null, false),
        )
        val text = RowBuildCodec.encode(cards)
        assertEquals(listOf(6, 3, 0), RowBuildCodec.decode(text).map { it.sources })
        // Seven fields, as every build before version 24 wrote them.
        val old = text.lines().joinToString("\n") { it.split("\t").take(7).joinToString("\t") }
        val back = RowBuildCodec.decode(old)
        assertEquals(listOf("abc", "def", "ghi"), back.map { it.songId })
        assertEquals(listOf(0, 0, 0), back.map { it.sources })
    }

    @Test
    fun `origins survive the round trip, and lines from before them read as none`() {
        val cards = listOf(
            Card("abc", Lane.RELATED, 1.5, 0.1234, DoubleArray(Features.COUNT), listOf("x_seed"), "seed1", false, Provenance.LASTFM or Provenance.CONTESTED,
                Origin.LASTFM_SIMILAR.bit or Origin.ARTIST_SONGS.bit),
            Card("def", Lane.AGAIN, 0.2, 0.05, DoubleArray(Features.COUNT), listOf("x_act"), null, false, 0, Origin.HEARD.bit or Origin.LIBRARY.bit),
            Card("ghi", Lane.EXPLORE, 0.5, 0.05, DoubleArray(Features.COUNT), listOf("new_to_you"), null, true, Provenance.YOUTUBE),
        )
        val text = RowBuildCodec.encode(cards)
        val back = RowBuildCodec.decode(text)
        assertEquals(listOf(Origin.LASTFM_SIMILAR.bit or Origin.ARTIST_SONGS.bit, Origin.HEARD.bit or Origin.LIBRARY.bit, 0), back.map { it.origins })
        assertEquals(listOf(6, 0, 1), back.map { it.sources })
        // The origins come last, so a version that knows eight fields reads a line of nine as it always did.
        assertEquals(listOf(9, 9, 9), text.lines().map { it.split("\t").size })
        // Eight fields, as every build from version 24 to step 3 wrote them, and seven, as before that.
        for (fields in listOf(8, 7)) {
            val old = RowBuildCodec.decode(text.lines().joinToString("\n") { it.split("\t").take(fields).joinToString("\t") })
            assertEquals(listOf("abc", "def", "ghi"), old.map { it.songId })
            assertEquals(listOf(0, 0, 0), old.map { it.origins })
            assertEquals(if (fields == 8) listOf(6, 0, 1) else listOf(0, 0, 0), old.map { it.sources })
        }
    }

    @Test
    fun `nothing and rubbish decode to nothing`() {
        assertTrue(RowBuildCodec.decode(null).isEmpty())
        assertTrue(RowBuildCodec.decode("").isEmpty())
        assertTrue(RowBuildCodec.decode("one\ttwo").isEmpty())
    }
}
