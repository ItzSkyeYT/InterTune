/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recs.rank

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class RankRowTest {
    /** [n] songs of one kind, each its own artist unless [artists] says how many artists share them, scores falling from [top]. */
    private fun songs(prefix: String, n: Int, isNew: Boolean, artists: Int = n, top: Double = 10.0) =
        (0 until n).map { Ranked("$prefix$it", "${prefix}art${it % artists}", "$prefix$it", isNew, top - it * 0.1) }

    private fun row(c: List<Ranked>, newCards: Int, p: RankRow.Params = RankRow.Params(), seed: Int = 1) = RankRow.assemble(c, newCards, p, Random(seed))

    @Test
    fun `the row holds the new cards it was given and familiar ones in every other place, best first`() {
        val fam = songs("f", 40, false); val new = songs("n", 40, true)
        val r = row(fam + new, 6)
        assertEquals(20, r.size)
        assertEquals(6, r.count { it.first.isNew })
        // Without sampling the picks are the best of each kind.
        assertEquals((0 until 6).map { "n$it" }.toSet(), r.filter { it.first.isNew }.map { it.first.songId }.toSet())
        assertEquals((0 until 14).map { "f$it" }.toSet(), r.filter { !it.first.isNew }.map { it.first.songId }.toSet())
        assertTrue(r.none { it.second })
        // The first column is the familiar songs', as under Familiar first.
        assertTrue(r.take(4).none { it.first.isNew })
    }

    @Test
    fun `never two versions of a song, never more cards an artist than the cap, never one artist twice in a column`() {
        // Familiar songs by four artists, new ones by three, one artist shared by both kinds.
        val fam = (0 until 30).map { Ranked("f$it", "a${it % 4}", "g${it % 25}", false, 10.0 - it * 0.1) }
        val new = (0 until 30).map { Ranked("n$it", "a${it % 3}", "n$it", true, 5.0 - it * 0.1) }
        for (apart in listOf(false, true)) {
            val r = row(fam + new, 6, RankRow.Params(apart = apart))
            assertEquals(r.size, r.map { it.first.group }.toSet().size)
            val per = r.groupingBy { it.first.artistId to (apart && it.first.isNew) }.eachCount()
            assertTrue("apart=$apart: $per", per.values.all { it <= 3 })
            for (col in r.indices.groupBy { it / 4 }.values) {
                val cards = col.map { r[it].first }
                val keys = cards.map { it.artistId to (apart && it.isNew) }
                assertEquals("apart=$apart column $cards", keys.size, keys.toSet().size)
            }
        }
    }

    @Test
    fun `counted apart, an artist's familiar cards never take its new card's place`() {
        // One artist holds the best familiar songs and the fourth best new one, which the new cards reach once that artist's
        // familiar cards have filled its three places.
        val fam = (0 until 10).map { Ranked("f$it", "x", "f$it", false, 10.0 - it) } + songs("g", 20, false, top = 0.0)
        val new = songs("m", 3, true, top = 9.5) + Ranked("nx", "x", "nx", true, 9.0) + songs("n", 20, true, top = 0.0)
        assertTrue("shared cap: the artist's three familiar cards keep its new song out", row(fam + new, 4).none { it.first.songId == "nx" })
        assertTrue("apart: it is in", row(fam + new, 4, RankRow.Params(apart = true)).any { it.first.songId == "nx" })
    }

    @Test
    fun `a kind that runs short hands its places to the other`() {
        val r = row(songs("f", 40, false) + songs("n", 2, true), 6)
        assertEquals(20, r.size)
        assertEquals(2, r.count { it.first.isNew })
        val r2 = row(songs("f", 3, false) + songs("n", 40, true), 6)
        assertEquals(20, r2.size)
        assertEquals(3, r2.count { !it.first.isNew })
        assertEquals(0, row(emptyList(), 6).size)
    }

    @Test
    fun `with sampling, the first half of each kind is its best and the rest is drawn from the next few, the same dice the same row`() {
        val c = songs("f", 60, false) + songs("n", 60, true)
        val p = RankRow.Params(sample = true)
        val r = row(c, 6, p, seed = 7)
        assertEquals(r, row(c, 6, p, seed = 7))
        val newPicks = r.filter { it.first.isNew }
        assertEquals(6, newPicks.size)
        assertEquals(listOf("n0", "n1", "n2"), newPicks.take(3).map { it.first.songId })
        assertTrue(newPicks.take(3).none { it.second } && newPicks.drop(3).all { it.second })
        // Drawn from the next three times the quota at most.
        assertTrue(newPicks.drop(3).all { it.first.songId.drop(1).toInt() < 3 + 18 })
        val differs = (1..20).count { s -> row(c, 6, p, seed = s).map { it.first.songId } != r.map { it.first.songId } }
        assertTrue("other dice give other rows: $differs of 20", differs >= 10)
    }

    @Test
    fun `with a seed cap, no more new cards named by one seed than it allows`() {
        val fam = songs("f", 40, false)
        val new = (0 until 40).map { Ranked("n$it", "na$it", "n$it", true, 10.0 - it * 0.1, seed = "s${it % 2}") }
        val free = row(fam + new, 8)
        assertEquals(8, free.count { it.first.isNew })
        val capped = row(fam + new, 8, RankRow.Params(maxPerSeed = 3))
        val bySeed = capped.filter { it.first.isNew }.groupingBy { it.first.seed }.eachCount()
        assertTrue("$bySeed", bySeed.values.all { it <= 3 })
        assertEquals("the new places the seeds cannot fill go to familiar songs", 6, capped.count { it.first.isNew })
        assertEquals(20, capped.size)
    }
}
