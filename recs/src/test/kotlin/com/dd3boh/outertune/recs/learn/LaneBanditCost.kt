/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recs.learn

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.Locale
import kotlin.random.Random

/**
 * What the learner costs (track C, STEP-LEARN.md): a card learned, a build's draws and shares, and the whole belief folded
 * from four months of a heavy listener's impression log. Gated on `LEARN_COST=1`, since timings vary with the machine;
 * it prints, it does not judge.
 */
class LaneBanditCost {
    @Test
    fun cost() {
        assumeTrue("LEARN_COST not set", System.getenv("LEARN_COST") == "1")
        val priors = listOf(LanePrior(0.15, 3.0), LanePrior(0.02, 1.0), LanePrior(0.015, 1.0), LanePrior(0.01, 1.0))
        val r = Random(1)
        // Four months of rows: twelve builds a day of twenty cards, every card graded.
        val log = (0 until 120 * 12 * 20).map { Shown(r.nextInt(4), (it / 240).toLong(), r.nextDouble() < 0.05) }
        fun time(times: Int, f: () -> Unit): Double {
            repeat(times / 10) { f() }
            val t0 = System.nanoTime()
            repeat(times) { f() }
            return (System.nanoTime() - t0).toDouble() / times
        }
        var sink = 0.0
        val b = LaneBelief(priors, 60.0)
        var day = 0L; var n = 0
        val add = time(2_000_000) { b.add(n % 4, day, n % 20 == 0); n++; if (n % 240 == 0) day++ }
        val draw = time(200_000) { sink += b.ratios(r)[1] }
        val base = doubleArrayOf(0.5625, 0.28125, 0.15625)
        val mix = time(200_000) { val x = b.ratios(r); sink += LaneMix.of(6, base, x[0], doubleArrayOf(x[1], x[2], x[3]), 20, 4, 10).newCards }
        val fold = time(200) { sink += LaneBelief.of(priors, 60.0, log).shown(0) }
        println(String.format(Locale.ROOT, "learner cost: a card learned %.0f ns; a build's four draws %.2f us; draws and the row's shares %.2f us; the belief folded from %d cards (four months of twelve rows a day) %.2f ms; state %d numbers (%d bytes as doubles) [%.1f]",
            add, draw / 1e3, mix / 1e3, log.size, fold / 1e6, b.numbers, b.numbers * 8, sink % 10))
    }
}
