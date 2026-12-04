/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.recs.RecentReferrers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * The 0.14 engine's step 4 (experiments/features/recs-engine-014/STEP4.md): in the lanes that hold new songs, a song never
 * heard well gains [EngineParams.newRecent] times the vote of the songs heard well whose related lists name it, each by how
 * recently it was heard ([RecentReferrers]). A trial arm turns it on (TrialArm's recent<N>), and since 4 Dec 2026 the new
 * Auto under Unreleased.NEW_ENGINE at weight 2 (NewAuto); nothing else does.
 */
class NewRecentTest {
    private val base = "MIX+ranker+cap3"

    /** The 21 Oct Auto's changes, put on whatever parameters an AutoRows case gives. */
    private fun auto(p: EngineParams) = p.copy(mixLearned = true, familiarRanker = true, maxPerArtist = 3)

    @Test
    fun `the arm is the 21 Oct Auto with the lift and nothing else, and only the new Auto turns it on`() {
        assertEquals(0.0, EngineParams.DEFAULT.newRecent, 0.0)
        assertEquals(0.0, TrialArm.params(base).newRecent, 0.0)
        val arm = TrialArm.params("$base+recent10")
        assertEquals(1.0, arm.newRecent, 0.0)
        assertEquals(TrialArm.params(base), arm.copy(newRecent = 0.0))
        assertEquals(TrialArm.lean(base), TrialArm.lean("$base+recent10"))
        assertEquals(0.5, TrialArm.params("$base+recent5").newRecent, 0.0)
        // Since 4 Dec 2026 what the flag builds as Auto carries it at the crowd's weight, whatever the slider; with the flag
        // off it carries none (NewAutoTest, AutoUnchangedTest).
        for (a in listOf(0, 50, 100)) {
            assertEquals(2.0, NewAuto.params(EngineParams.DEFAULT, Lean.AUTO, on = true, adventurousness = a).newRecent, 0.0)
            assertEquals(0.0, NewAuto.params(EngineParams.DEFAULT, Lean.AUTO, on = false, adventurousness = a).newRecent, 0.0)
        }
    }

    @Test
    fun `off, every row is the very row it was, traced or not`() {
        val lean = TrialArm.lean(base)
        fun lines(change: (EngineParams) -> EngineParams, trace: EngineRow.LaneTrace?) = AutoRows.lines { input, weights, p, dial, neverPlayed, random, lastFmShare ->
            EngineRow.build(input, weights, change(p), dial, neverPlayed, random, lastFmShare, lean, trace)
        }
        val plain = lines(::auto, null)
        var traced = 0
        assertEquals(plain, lines(::auto, EngineRow.LaneTrace { _, _ -> traced++ }))
        assertTrue("the trace was told: $traced", traced >= plain.size)
        assertEquals(plain, lines({ auto(it).copy(newRecent = 0.0) }, null))
    }

    @Test
    fun `on, a new song's score gains the weight times its vote, and nothing else moves`() {
        val weight = 2.0
        var looked = 0; var lifted = 0; var unmoved = 0
        AutoRows.lines { input, weights, p, dial, neverPlayed, random, lastFmShare ->
            val off = HashMap<Lane, List<Candidate>>(); val on = HashMap<Lane, List<Candidate>>()
            EngineRow.build(input, weights, auto(p), dial, neverPlayed, Random(7), lastFmShare, Lean.FAMILIAR, EngineRow.LaneTrace { _, l -> off.clear(); off.putAll(l) })
            EngineRow.build(input, weights, auto(p).copy(newRecent = weight), dial, neverPlayed, Random(7), lastFmShare, Lean.FAMILIAR, EngineRow.LaneTrace { _, l -> on.clear(); on.putAll(l) })
            // The vote as the engine defines it: the songs heard well, newest first, and every song whose list names the card's.
            val stats = LibraryStats(input, auto(p))
            val since = RecentReferrers.since(input.listens.filter { l ->
                l.learn && Signals.engagement(l, input.songs[l.songId]?.likedAt?.takeIf { l.songId !in stats.bulkLikeSongIds }) >= 0.5
            }.sortedByDescending { it.startedAt }.map { it.songId })
            val naming = HashMap<String, MutableList<String>>()
            for (e in input.edges) naming.getOrPut(e.songId) { ArrayList() } += e.seedId
            assertEquals("the same lanes", off.keys, on.keys)
            for ((lane, cards) in on) {
                val before = off.getValue(lane).associateBy { it.songId }
                assertEquals("$lane holds the same songs", before.keys, cards.mapTo(HashSet()) { it.songId })
                for (c in cards) {
                    looked++
                    val newSong = lane in setOf(Lane.RELATED, Lane.ARTIST, Lane.EXPLORE) && c.x[Features.NOVEL] >= 0.5
                    val lift = if (newSong) weight * RecentReferrers.vote(naming[c.songId].orEmpty(), since) else 0.0
                    if (lift > 0) lifted++ else unmoved++
                    assertEquals("$lane ${c.songId}", before.getValue(c.songId).z + lift, c.z, 1e-12)
                    assertTrue("$lane ${c.songId}: the features stay as they were", before.getValue(c.songId).x.contentEquals(c.x))
                }
                // The lane is in the order of its scores, lifted ones included (explore is two runs: new artists, then the rest).
                if (lane != Lane.EXPLORE) assertEquals("$lane", cards.sortedByDescending { it.z }.map { it.z }, cards.map { it.z })
            }
            EngineRow.build(input, weights, auto(p), dial, neverPlayed, random, lastFmShare, Lean.FAMILIAR)
        }
        assertTrue("candidates looked at: $looked, lifted $lifted, unmoved $unmoved", lifted > 500 && unmoved > 500)
    }
}
