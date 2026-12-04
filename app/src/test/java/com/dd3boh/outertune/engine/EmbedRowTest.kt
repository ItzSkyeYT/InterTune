/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.recs.embed.Closeness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Track A of the 0.14 engine (experiments/features/recs-engine-014/STEP-EMB.md): song vectors read through
 * EngineInput.closeness. New songs gain [EngineParams.embNew] times their closeness to the last songs heard, familiar ones
 * [EngineParams.embFamiliar] times theirs, and the [EngineParams.embCards] closest new songs join the related lane. Only
 * trial arms turn any of it on; off, or with no closeness in the input, every row is the row it was.
 */
class EmbedRowTest {
    private val base = "MIX+ranker+cap3+recent20"

    /** The new Auto's changes, put on whatever parameters an AutoRows case gives. */
    private fun auto(p: EngineParams) = p.copy(mixLearned = true, familiarRanker = true, maxPerArtist = 3, newRecent = 2.0)

    /** A closeness for tests: a fixed number in [-1, 1] for each song but those ending in 7, which it does not know. */
    private val fake = object : Closeness {
        override fun of(songId: String): Double? = if (songId.endsWith("7")) null else ((songId.hashCode() and 0x7fffffff) % 2001) / 1000.0 - 1
        override fun nearest(k: Int, keep: (String) -> Boolean): List<String> =
            AutoRows.cases.flatMap { AutoRows.songs(it).keys }.distinct().filter { of(it) != null }
                .sortedWith(compareByDescending<String> { of(it)!! }.thenBy { it }).filter(keep).take(k)
    }

    @Test
    fun `the arms read vectors and set the track's parameters, and nothing in the app does`() {
        assertEquals(0.0, EngineParams.DEFAULT.embNew, 0.0)
        assertEquals(0.0, EngineParams.DEFAULT.embFamiliar, 0.0)
        assertEquals(0, EngineParams.DEFAULT.embCards)
        val arm = TrialArm.params("$base+phone+emb10+fam5+knn20")
        assertEquals(1.0, arm.embNew, 0.0); assertEquals(0.5, arm.embFamiliar, 0.0); assertEquals(20, arm.embCards)
        assertEquals(TrialArm.params(base), arm.copy(embNew = 0.0, embFamiliar = 0.0, embCards = 0))
        assertEquals(TrialArm.params(TrialArm.NEW_AUTO), TrialArm.params("$base+global"))
        assertEquals("phone", TrialArm.vectors("$base+phone+emb10"))
        assertEquals("global", TrialArm.vectors("$base+global+knn50"))
        assertNull(TrialArm.vectors(base))
        assertNull(TrialArm.vectors(TrialArm.NEW_AUTO))
        for (a in listOf(0, 50, 100)) for (on in listOf(true, false)) {
            val p = NewAuto.params(EngineParams.DEFAULT, Lean.AUTO, on, a)
            assertEquals(0.0, p.embNew, 0.0); assertEquals(0.0, p.embFamiliar, 0.0); assertEquals(0, p.embCards)
        }
    }

    @Test
    fun `off, or with no closeness, every row is the very row it was`() {
        fun lines(change: (EngineParams) -> EngineParams, closeness: Closeness?) = AutoRows.lines { input, weights, p, dial, neverPlayed, random, lastFmShare ->
            EngineRow.build(input.copy(closeness = closeness), weights, change(p), dial, neverPlayed, random, lastFmShare, Lean.FAMILIAR)
        }
        val plain = lines(::auto, null)
        assertEquals("a closeness nobody asks for", plain, lines(::auto, fake))
        assertEquals("the parameters on with no closeness", plain, lines({ auto(it).copy(embNew = 1.5, embFamiliar = 0.7, embCards = 30) }, null))
        // And today's Auto, with every lean the app has, the same with and without a closeness nobody asks for.
        for (lean in Lean.entries) {
            fun today(c: Closeness?) = AutoRows.lines { input, weights, p, dial, neverPlayed, random, lastFmShare ->
                EngineRow.build(input.copy(closeness = c), weights, p, dial, neverPlayed, random, lastFmShare, lean)
            }
            assertEquals("$lean", today(null), today(fake))
        }
    }

    @Test
    fun `on, a new song gains embNew times its closeness and a familiar one embFamiliar times its, and nothing else moves`() {
        val wNew = 1.5; val wFam = 0.7
        var newLifted = 0; var famLifted = 0; var unmoved = 0
        AutoRows.lines { input, weights, p, dial, neverPlayed, random, lastFmShare ->
            val off = HashMap<Lane, List<Candidate>>(); val on = HashMap<Lane, List<Candidate>>()
            val withVectors = input.copy(closeness = fake)
            EngineRow.build(withVectors, weights, auto(p), dial, neverPlayed, Random(7), lastFmShare, Lean.FAMILIAR, EngineRow.LaneTrace { _, l -> off.clear(); off.putAll(l) })
            val built = EngineRow.build(withVectors, weights, auto(p).copy(embNew = wNew, embFamiliar = wFam), dial, neverPlayed, Random(7), lastFmShare, Lean.FAMILIAR,
                EngineRow.LaneTrace { _, l -> on.clear(); on.putAll(l) })
            // The familiar lift is Familiar first's (its Again lane in FamiliarRanker's order); a chip that sets the lean
            // aside builds the blend's Again lane, which keeps its own score.
            val familiarFirst = built.lean == Lean.FAMILIAR
            assertEquals(off.keys, on.keys)
            for ((lane, cards) in on) {
                val before = off.getValue(lane).associateBy { it.songId }
                if (lane != Lane.AGAIN) assertEquals("$lane holds the same songs", before.keys, cards.mapTo(HashSet()) { it.songId })
                for (c in cards) {
                    val was = before[c.songId] ?: continue   // the Again lane's two hundred may change at its edge
                    val newSong = lane in setOf(Lane.RELATED, Lane.ARTIST, Lane.EXPLORE) && c.x[Features.NOVEL] >= 0.5
                    // A familiar song outside FamiliarRanker's pool sits at -1e9 plus its passed-over penalty, and stays there.
                    val ranked = familiarFirst && lane == Lane.AGAIN && was.z > -1e8
                    val lift = when {
                        newSong -> wNew * (fake.of(c.songId) ?: 0.0)
                        ranked -> wFam * (fake.of(c.songId) ?: 0.0)
                        else -> 0.0
                    }
                    when {
                        lift == 0.0 -> unmoved++
                        newSong -> newLifted++
                        else -> famLifted++
                    }
                    assertEquals("$lane ${c.songId}", was.z + lift, c.z, 1e-12)
                    assertTrue(was.x.contentEquals(c.x))
                }
                if (lane != Lane.EXPLORE) assertEquals("$lane", cards.sortedByDescending { it.z }.map { it.z }, cards.map { it.z })
            }
            EngineRow.build(input, weights, auto(p), dial, neverPlayed, random, lastFmShare, Lean.FAMILIAR)
        }
        assertTrue("new $newLifted, familiar $famLifted, unmoved $unmoved", newLifted > 300 && famLifted > 300 && unmoved > 100)
    }

    @Test
    fun `knn adds the closest new songs no seed names to the related lane, and only those`() {
        val k = 12
        var added = 0
        AutoRows.lines { input, weights, p, dial, neverPlayed, random, lastFmShare ->
            val off = HashMap<Lane, List<Candidate>>(); val on = HashMap<Lane, List<Candidate>>()
            var seeds: List<String> = emptyList()
            val withVectors = input.copy(closeness = fake)
            EngineRow.build(withVectors, weights, auto(p), dial, neverPlayed, Random(7), lastFmShare, Lean.FAMILIAR, EngineRow.LaneTrace { s, l -> seeds = s; off.clear(); off.putAll(l) })
            EngineRow.build(withVectors, weights, auto(p).copy(embCards = k), dial, neverPlayed, Random(7), lastFmShare, Lean.FAMILIAR, EngineRow.LaneTrace { _, l -> on.clear(); on.putAll(l) })
            for (lane in on.keys - Lane.RELATED) assertEquals("$lane", off[lane]!!.map { it.songId to it.z }, on[lane]!!.map { it.songId to it.z })
            val before = off[Lane.RELATED].orEmpty().map { it.songId }.toSet()
            val now = on[Lane.RELATED].orEmpty()
            val extra = now.filter { it.songId !in before }
            // Every song the seeds' lists named is still there with its score; the rest are the closest new songs.
            for (c in off[Lane.RELATED].orEmpty()) assertEquals(c.z, now.first { it.songId == c.songId }.z, 0.0)
            val named = input.edges.filter { it.seedId in seeds }.mapTo(HashSet()) { it.songId }
            for (c in extra) {
                assertTrue("${c.songId} was not named by a seed", c.songId !in named)
                assertTrue("${c.songId} is new", c.x[Features.NOVEL] >= 0.5)
                assertNull("${c.songId} has no seed", c.seedId)
            }
            assertTrue(extra.size <= k)
            added += extra.size
            EngineRow.build(input, weights, auto(p), dial, neverPlayed, random, lastFmShare, Lean.FAMILIAR)
        }
        assertTrue("songs the closeness brought: $added", added > 50)
    }
}
