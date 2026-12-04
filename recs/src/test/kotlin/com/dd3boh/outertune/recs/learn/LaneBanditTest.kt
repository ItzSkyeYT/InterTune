/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recs.learn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.pow
import kotlin.random.Random

/**
 * The 0.14 engine's per-listener learning of its lanes (experiments/features/recs-engine-014/STEP-LEARN.md): Beta draws,
 * the belief kept per lane, and the share of the row each lane is given from it.
 */
class LaneBanditTest {
    private val priors = listOf(LanePrior(0.10, 4.0), LanePrior(0.02, 4.0), LanePrior(0.015, 4.0), LanePrior(0.01, 4.0))

    @Test
    fun `Beta and Gamma draws have the right mean and spread`() {
        val r = Random(11)
        for ((a, b) in listOf(2.0 to 98.0, 0.5 to 0.5, 30.0 to 170.0, 4.0 to 196.0, 0.2 to 9.8)) {
            val n = 200_000
            var s = 0.0; var s2 = 0.0
            repeat(n) { val x = Beta.draw(a, b, r); assertTrue(x > 0.0 && x < 1.0); s += x; s2 += x * x }
            val mean = s / n; val variance = s2 / n - mean * mean
            val m = a / (a + b); val v = a * b / ((a + b).pow(2) * (a + b + 1))
            assertEquals("Beta($a, $b) mean", m, mean, 4 * kotlin.math.sqrt(v / n) + 1e-9)
            assertEquals("Beta($a, $b) variance", v, variance, 0.05 * v)
        }
        for (shape in listOf(0.3, 1.0, 2.5, 40.0)) {
            val n = 100_000
            val mean = (1..n).sumOf { Beta.gamma(shape, r) } / n
            assertEquals("Gamma($shape) mean", shape, mean, 4 * kotlin.math.sqrt(shape / n))
        }
    }

    @Test
    fun `with nothing seen, the belief is the crowd's and the row is the new Auto's`() {
        val b = LaneBelief(priors, halfLifeDays = 60.0)
        for (l in priors.indices) {
            assertEquals(priors[l].rate, b.mean(l), 1e-12)
            assertEquals(1.0, b.ratios(null)[l], 1e-12)
        }
        // Ratios of one put back exactly the new Auto's count and split, whatever it is.
        for (baseNew in 1..14) for (shares in listOf(doubleArrayOf(0.5625, 0.28125, 0.15625), doubleArrayOf(0.2, 0.3, 0.5), doubleArrayOf(1.0, 0.0, 0.0))) {
            val mix = LaneMix.of(baseNew, shares, 1.0, doubleArrayOf(1.0, 1.0, 1.0), 20, minNew = 1, maxNew = 14)
            assertEquals(baseNew, mix.newCards)
            for (i in shares.indices) assertEquals(shares[i] / shares.sum(), mix.shares[i], 1e-12)
        }
        // Drawn, the belief wanders around the crowd's: its draws average to it.
        val r = Random(3)
        val avg = DoubleArray(priors.size)
        repeat(50_000) { b.ratios(r).forEachIndexed { i, x -> avg[i] += x / 50_000 } }
        for (l in priors.indices) assertEquals("lane $l", 1.0, avg[l], 0.02)
    }

    @Test
    fun `what is seen moves the belief, and old days count for less`() {
        val b = LaneBelief(priors, halfLifeDays = 10.0)
        // Lane 1 played four times in a hundred, twice what the crowd expects, over a thousand cards.
        for (i in 0 until 1000) b.add(1, day = 0, played = i % 25 == 0)
        // Beta(4 + 40, 196 + 960): the crowd's four plays in two hundred cards, then this listener's forty in a thousand.
        assertEquals(44.0 / 1200, b.mean(1), 1e-12)
        assertTrue(b.ratios(null)[1] > 1.8)
        // Lane 0 never played: below the crowd.
        for (i in 0 until 200) b.add(0, day = 0, played = false)
        assertTrue(b.ratios(null)[0] < 0.5)
        // Ten days with a row later, the first day weighs half: one more day's evidence of the same size counts double it.
        val c = LaneBelief(priors, halfLifeDays = 10.0)
        c.add(2, day = 0, played = true)
        for (d in 1..10) c.add(3, day = d.toLong() * 3, played = false)   // days with a row, three calendar days apart
        assertEquals(0.5, c.played(2), 1e-12)
        assertEquals(1.0, c.shown(3) / (1 + 0.5.pow(0.1) + 0.5.pow(0.2) + 0.5.pow(0.3) + 0.5.pow(0.4) + 0.5.pow(0.5) + 0.5.pow(0.6) + 0.5.pow(0.7) + 0.5.pow(0.8) + 0.5.pow(0.9)), 1e-12)
    }

    @Test
    fun `the belief worked out from the log at once is the one kept as the cards came in`() {
        val r = Random(5)
        val log = (0 until 3000).map { Shown(lane = r.nextInt(4), day = (it / 40).toLong() * 2, played = r.nextDouble() < 0.05) }
        val kept = LaneBelief(priors, 30.0).also { b -> for (s in log) b.add(s.lane, s.day, s.played) }
        val once = LaneBelief.of(priors, 30.0, log.shuffled(Random(9)))
        for (l in priors.indices) {
            assertEquals(kept.shown(l), once.shown(l), 1e-9)
            assertEquals(kept.played(l), once.played(l), 1e-9)
        }
        assertEquals(2 * priors.size + 1, kept.numbers)
    }

    @Test
    fun `a lane that does better gets more of the row, within the bounds`() {
        val base = doubleArrayOf(0.5625, 0.28125, 0.15625)
        // The artist lane twice as good as the crowd's: its share doubles before the shares are put back to one.
        val m = LaneMix.of(6, base, 1.0, doubleArrayOf(1.0, 2.0, 1.0), 20, 4, 10)
        assertEquals(2 * base[1] / (base[0] + 2 * base[1] + base[2]), m.shares[1], 1e-12)
        assertTrue(m.shares[0] < base[0] && m.shares[2] < base[2])
        assertEquals(1.0, m.shares.sum(), 1e-12)
        // New songs played more than the crowd's, familiar ones as much: more new cards; less: fewer; never past the bounds.
        assertTrue(LaneMix.of(6, base, 1.0, doubleArrayOf(2.0, 2.0, 2.0), 20, 4, 10).newCards > 6)
        assertTrue(LaneMix.of(6, base, 2.0, doubleArrayOf(1.0, 1.0, 1.0), 20, 4, 10).newCards < 6)
        assertEquals(10, LaneMix.of(6, base, 0.01, doubleArrayOf(5.0, 5.0, 5.0), 20, 4, 10).newCards)
        assertEquals(4, LaneMix.of(6, base, 50.0, doubleArrayOf(0.1, 0.1, 0.1), 20, 4, 10).newCards)
        // The familiar lane and the new block as a whole move together: the same factor on every lane changes nothing.
        val same = LaneMix.of(7, base, 3.0, doubleArrayOf(3.0, 3.0, 3.0), 20, 4, 10)
        assertEquals(7, same.newCards)
        for (i in base.indices) assertEquals(base[i], same.shares[i], 1e-12)
        // With the count or the split left alone, only the other one moves.
        val countOnly = LaneMix.of(6, base, 1.0, doubleArrayOf(3.0, 1.0, 1.0), 20, 4, 10, split = false)
        for (i in base.indices) assertEquals(base[i], countOnly.shares[i], 1e-12)
        assertTrue(countOnly.newCards > 6)
        assertEquals(6, LaneMix.of(6, base, 1.0, doubleArrayOf(3.0, 1.0, 1.0), 20, 4, 10, count = false).newCards)
    }

    @Test
    fun `drawn, the row keeps trying every lane while it knows little, and settles once it knows`() {
        val base = doubleArrayOf(0.5625, 0.28125, 0.15625)
        fun counts(b: LaneBelief, seed: Int): List<Int> {
            val r = Random(seed)
            return (0 until 2000).map {
                val x = b.ratios(r)
                LaneMix.of(6, base, x[0], doubleArrayOf(x[1], x[2], x[3]), 20, 4, 10).newCards
            }
        }
        // A new belief tries several counts around the new Auto's six; the bounds clip its low draws more than its high
        // ones, so on average it shows a little more than six (6.47 at these priors, numpy's own Beta draws agree).
        val fresh = counts(LaneBelief(priors, 60.0), 1)
        assertTrue("a new belief tries several counts: ${fresh.toSet()}", fresh.toSet().size >= 4)
        assertEquals(6.47, fresh.average(), 0.15)
        // A listener whose familiar cards are played three times as often as the crowd's and new ones as the crowd's.
        val known = LaneBelief(priors, 60.0)
        for (i in 0 until 3000) known.add(0, 0, i % 10 < 3)
        for (lane in 1..3) for (i in 0 until 3000) known.add(lane, 0, abs(i * 7919 % 1000) < 1000 * priors[lane].rate)
        val settled = counts(known, 2)
        assertTrue("settled on fewer new cards: ${settled.average()}", settled.average() < 4.6)
        assertTrue(settled.count { it == 4 } > 1500)
    }
}
