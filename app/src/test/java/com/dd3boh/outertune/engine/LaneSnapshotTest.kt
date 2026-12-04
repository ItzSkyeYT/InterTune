/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.recs.learn.LanePrior
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * The learning trial's shortcut (the 0.14 engine's track C, STEP-LEARN.md): a row with other quotas, assembled again from
 * the lanes and dice of one build ([LaneSnapshot]), is the row a build with those quotas gives, card for card; where it
 * cannot be sure it says so, and the trial builds. And the arms' parameters give the quotas they mean.
 */
class LaneSnapshotTest {
    private val splits = listOf(
        null,
        doubleArrayOf(0.8, 0.1, 0.1), doubleArrayOf(0.3, 0.6, 0.1), doubleArrayOf(0.4, 0.2, 0.4), doubleArrayOf(2 / 3.0, 1 / 3.0, 0.0),
        doubleArrayOf(0.0, 0.0, 1.0), doubleArrayOf(0.1, 0.1, 0.8),
    )

    /** The new Auto's parameters on whatever an AutoRows case gives, the slider in the middle. */
    private fun newAuto(p: EngineParams) = NewAuto.params(p, Lean.AUTO, on = true, adventurousness = 50)

    private fun cards(row: List<LaneSnapshot.Placed>) = row.map { "${it.songId}/${it.lane}" }
    private fun cards(row: BuiltRow) = row.cards.map { "${it.songId}/${it.lane}" }

    @Test
    fun `assembled again under any count and split, a row is the one a build gives`() {
        var worlds = 0; var again = 0; var built = 0
        AutoRows.lines { input, weights, p, dial, neverPlayed, random, lastFmShare ->
            // The crowd's builds: Auto with no chip, the slider in the middle, one source.
            if (input.chip == ContextChip.AUTO && dial == 0.5 && !neverPlayed && lastFmShare == null) {
                worlds++
                val pn = newAuto(p)
                val seed = 1_000L + worlds
                val snap = LaneSnapshot.build(input, pn, Lean.FAMILIAR, seed, weights)
                // Counting the dice changes nothing, and the build's own quotas give back its own row.
                assertEquals(cards(EngineRow.build(input, weights, pn, random = Random(seed), stored = Lean.FAMILIAR)), cards(snap.row))
                assertEquals(cards(snap.row), cards(snap.reassemble(pn) ?: error("the build's own quotas are always assembled again")))
                assertEquals(cards(snap.row), cards(snap.reassemble(mixParams(pn, snap.row.rowNewCards(), baseShares(pn)))!!))
                for (n in 1..14) for (s in splits) {
                    val p2 = mixParams(pn, n, s ?: baseShares(pn))
                    val r = snap.reassemble(p2)
                    if (r == null) { built++; continue }
                    again++
                    assertEquals("$n new cards, split ${s?.toList()}", cards(snap.built(p2)), cards(r))
                }
                // MixShare over the last listens only: its own share worked out again, and the row a build gives.
                for (w in listOf(5, 20, 50)) {
                    val p2 = pn.copy(mixWindowListens = w)
                    val r = snap.reassemble(p2) ?: run { built++; null } ?: continue
                    again++
                    assertEquals("window $w", cards(snap.built(p2)), cards(r))
                }
            }
            EngineRow.build(input, weights, p, dial, neverPlayed, random, lastFmShare)
        }
        assertTrue("worlds $worlds", worlds >= 15)
        // Most rows are assembled again; the rest are where only a build can tell (a row short enough to give way to
        // Auto's, as the small library's are, or an explore lane the build would top up and the kept one was not).
        assertTrue("assembled again $again, built $built", again > 800 && built < again)
    }

    @Test
    fun `the arms' parameters give the quotas they mean`() {
        val pn = newAuto(EngineParams.DEFAULT)
        // The new Auto's own split of its new cards: related 0.36, artist 0.18, explore 0.10 of the row's blend.
        val base = baseShares(pn)
        assertEquals(0.5625, base[0], 1e-12); assertEquals(0.28125, base[1], 1e-12); assertEquals(0.15625, base[2], 1e-12)
        for (n in 1..14) for (s in splits) {
            val shares = s ?: base
            val q = EngineRow.shape(mixParams(pn, n, shares), 0.5, false, ContextChip.AUTO, Lean.FAMILIAR, MixShare.newCards(0.3, mixParams(pn, n, shares))).quotas
            assertEquals(20 - n, q[Lane.AGAIN]); assertEquals(0, q[Lane.REDISCOVER])
            val got = listOf(q.getValue(Lane.RELATED), q.getValue(Lane.ARTIST), q.getValue(Lane.EXPLORE))
            assertEquals(n, got.sum())
            // Each lane its share of the new cards, rounded by largest remainder: never a whole card off.
            for (i in 0..2) assertTrue("$n ${shares.toList()}: $got", kotlin.math.abs(got[i] - shares[i] / shares.sum() * n) < 1.0)
        }
        // At the new Auto's own count and split, the quotas are the new Auto's, whatever its learned share.
        for (share in listOf(0.05, 0.27, 0.46, 0.9)) {
            val n = MixShare.newCards(share, pn)
            val own = EngineRow.shape(pn, 0.5, false, ContextChip.AUTO, Lean.FAMILIAR, n).quotas
            val arm = mixParams(pn, n, base)
            assertEquals(own, EngineRow.shape(arm, 0.5, false, ContextChip.AUTO, Lean.FAMILIAR, MixShare.newCards(share, arm)).quotas)
        }
    }

    @Test
    fun `an arm that has learned nothing, at the belief's mean, is the new Auto`() {
        val pn = newAuto(EngineParams.DEFAULT)
        val priors = listOf(LanePrior(0.1, 4.0), LanePrior(0.02, 4.0), LanePrior(0.015, 4.0), LanePrior(0.01, 4.0))
        val arm = LearnArm.of("LEARN:ts=0", priors)
        val fixed = LearnArm.of("FIX:d=0", null)
        for (n in 4..10) {
            val row = BuiltRow(emptyList(), emptyList(), emptyList(), EngineRow.shape(pn, 0.5, false, ContextChip.AUTO, Lean.FAMILIAR, n).quotas, mixShare = n / 20.0)
            for (a in listOf(arm, fixed)) {
                val p = a.params(pn, row, Random(1))
                assertEquals(a.name, row.quotas, EngineRow.shape(p, 0.5, false, ContextChip.AUTO, Lean.FAMILIAR, MixShare.newCards(n / 20.0, p)).quotas)
            }
        }
        // What it learns goes to the lane it was shown in; the pool's lanes it does not tell apart are left out.
        val learner = arm as LearnArm.Learner
        learner.learn(3, listOf(Lane.AGAIN to true, Lane.ARTIST to false, Lane.ARTIST to true, Lane.REDISCOVER to true))
        assertEquals(1.0, learner.belief.shown(0), 0.0); assertEquals(1.0, learner.belief.played(0), 0.0)
        assertEquals(2.0, learner.belief.shown(2), 0.0); assertEquals(1.0, learner.belief.played(2), 0.0)
        assertEquals(0.0, learner.belief.shown(1) + learner.belief.shown(3), 0.0)
        assertEquals(0.0, (learner.fresh() as LearnArm.Learner).belief.shown(0), 0.0)
    }
}
