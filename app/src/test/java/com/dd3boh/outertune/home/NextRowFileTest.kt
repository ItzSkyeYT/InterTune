/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.home

import com.dd3boh.outertune.constants.SimilarSource
import com.dd3boh.outertune.engine.BuiltRow
import com.dd3boh.outertune.engine.Card
import com.dd3boh.outertune.engine.Edge
import com.dd3boh.outertune.engine.EngineInput
import com.dd3boh.outertune.engine.Lane
import com.dd3boh.outertune.engine.Lean
import com.dd3boh.outertune.engine.LeanGaveWay
import com.dd3boh.outertune.engine.SongRow
import com.dd3boh.outertune.engine.Weights
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

/**
 * The next pull's row built ahead, kept across processes (NextRowFile, 12 Dec 2026, his "make it FASTER"): it reads back
 * as it was built, every field of every card, and only as this app's whole file; it is offered only after the very row
 * it followed, and NextRow's rules decide the rest at the pull, its stamp unmoved by the order a kept input's lists come in.
 */
class NextRowFileTest {
    private fun card(id: String, lane: Lane, seed: String?, sampled: Boolean = false) = Card(
        songId = id, lane = lane, z = id.hashCode() / 1e9, p = 0.123456789, features = DoubleArray(13) { it * 0.1 + id.length },
        reasons = listOf("x_seed", "x_act"), seedId = seed, sampled = sampled, sources = 3, origins = 64 + 1,
    )

    private val row = BuiltRow(
        cards = listOf(card("a1", Lane.AGAIN, null), card("r1", Lane.RELATED, "s1", sampled = true), card("e1", Lane.EXPLORE, "s2")),
        seeds = listOf("s1", "s2"),
        pool = listOf(card("p1", Lane.ARTIST, null)),
        quotas = mapOf(Lane.AGAIN to 12, Lane.RELATED to 8),
        lastFmShare = 0.25,
        lean = Lean.FAMILIAR, leanPlaced = 12, leadArtistCap = 3, leadWeight = 0.8,
        gaveWay = LeanGaveWay(Lean.ARTIST, nothing = true),
        mixShare = 0.31,
    )

    private val shown = BuiltRow(listOf(card("x", Lane.AGAIN, null), card("y", Lane.RELATED, "s0")), listOf("s0"), emptyList(), emptyMap())
    private val under = NextRow.Under(chip = 0, lean = Lean.FAMILIAR, familiarity = 25, dial = 50, mode = SimilarSource.BOTH, notSeeds = setOf("n2", "n1"))
    private val stamp = NextRow.Stamp(11, 22, 33, listOf(4L, 5L, 6L), 7, 8, 2, 60)

    private fun saved(row: BuiltRow = this.row, stamp: NextRow.Stamp = this.stamp) = NextRowFile.Saved(
        "this app", shown.cards.map { it.songId }, shown.seeds, at = 1_790_000_000_000L, under = under, stamp = stamp, row = row,
        weights = Weights(mapOf("x_act" to 1.5, "b" to -2.75)),
    )

    private fun assertSameCards(expected: List<Card>, actual: List<Card>) {
        assertEquals(expected.size, actual.size)
        for ((e, a) in expected.zip(actual)) {
            assertEquals(listOf(e.songId, e.lane, e.z, e.p, e.reasons, e.seedId, e.sampled, e.sources, e.origins),
                listOf(a.songId, a.lane, a.z, a.p, a.reasons, a.seedId, a.sampled, a.sources, a.origins))
            assertArrayEquals(e.features, a.features, 0.0)
        }
    }

    @Test
    fun `a row built ahead reads back as it was built, every field`() {
        for (s in listOf(saved(), saved(row.copy(lastFmShare = null, gaveWay = null, mixShare = null), stamp.copy(lastListen = null)))) {
            val back = NextRowFile.decode(NextRowFile.encode(s), "this app")!!
            assertEquals(s.afterCards, back.afterCards)
            assertEquals(s.afterSeeds, back.afterSeeds)
            assertEquals(s.at, back.at)
            assertEquals(s.under, back.under)
            assertEquals(s.stamp, back.stamp)
            assertSameCards(s.row.cards, back.row.cards)
            assertSameCards(s.row.pool, back.row.pool)
            assertEquals(s.row.seeds, back.row.seeds)
            assertEquals(s.row.quotas, back.row.quotas)
            assertEquals(s.row.lastFmShare, back.row.lastFmShare)
            assertEquals(s.row.lean, back.row.lean)
            assertEquals(s.row.leanPlaced, back.row.leanPlaced)
            assertEquals(s.row.leadArtistCap, back.row.leadArtistCap)
            assertEquals(s.row.leadWeight, back.row.leadWeight, 0.0)
            assertEquals(s.row.gaveWay, back.row.gaveWay)
            assertEquals(s.row.mixShare, back.row.mixShare)
            assertEquals(s.weights.asMap(), back.weights.asMap())
        }
    }

    @Test
    fun `only this app's whole file reads back, and a file in a folder is put in place whole`() {
        val bytes = NextRowFile.encode(saved())
        assertNull(NextRowFile.decode(bytes, "another app"))
        for (at in listOf(10, bytes.size / 2, bytes.size - 2)) {
            assertNull("a byte changed at $at", NextRowFile.decode(bytes.copyOf().also { it[at] = (it[at] + 1).toByte() }, "this app"))
        }
        assertNull(NextRowFile.decode(bytes.copyOf(bytes.size - 9), "this app"))
        val dir = Files.createTempDirectory("next-row").toFile()
        try {
            assertNull(NextRowFile.read(dir, "this app"))
            NextRowFile.write(dir, saved())
            assertEquals(saved().afterCards, NextRowFile.read(dir, "this app")!!.afterCards)
            assertNull(NextRowFile.read(dir, "another app"))
            NextRowFile.delete(dir)
            assertNull(NextRowFile.read(dir, "this app"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `it is offered only after the very row it followed, read back from the database as the row that was left`() {
        val s = saved()
        // The row on screen as the next process reads it back: a new object, the same cards in order, the same seeds.
        assertTrue(NextRowFile.followed(s, shown.copy(cards = shown.cards.map { it.copy(z = 0.0) }, pool = emptyList())))
        assertFalse(NextRowFile.followed(s, null))
        assertFalse(NextRowFile.followed(s, shown.copy(cards = shown.cards.reversed())))
        assertFalse(NextRowFile.followed(s, shown.copy(cards = shown.cards.take(1))))
        assertFalse(NextRowFile.followed(s, shown.copy(seeds = listOf("s9"))))
    }

    @Test
    fun `the stamp of the same lists does not move with the order their seeds come in, and moves with a list's own order`() {
        val songs = mapOf("s1" to SongRow("s1", "One", "a", "A"), "s2" to SongRow("s2", "Two", "a", "A"), "s3" to SongRow("s3", "Three", "b", "B"))
        val one = listOf(Edge("s1", "s2"), Edge("s1", "s3"))
        val two = listOf(Edge("s2", "s3", 3), Edge("s2", "s1"))
        val input = EngineInput(now = 10_000, songs = songs, listens = emptyList(), edges = one + two)
        // A list fetched again goes after the others in a kept input: the same lists, another order of seeds.
        assertEquals(NextRow.stampOf(input), NextRow.stampOf(input.copy(edges = two + one)))
        // A list's own order is what it is: changed, the stamp changes.
        assertFalse(NextRow.stampOf(input) == NextRow.stampOf(input.copy(edges = one.reversed() + two)))
        // As do a list's songs, and a seed's list moved to another seed.
        assertFalse(NextRow.stampOf(input) == NextRow.stampOf(input.copy(edges = one + two.take(1))))
        assertFalse(NextRow.stampOf(input) == NextRow.stampOf(input.copy(edges = one + two.map { it.copy(seedId = "s3") })))
    }
}
