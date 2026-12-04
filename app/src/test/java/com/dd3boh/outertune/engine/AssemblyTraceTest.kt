/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The 0.14 engine's step 7 (experiments/features/recs-engine-014/STEP7.md): the assembly tells a trace each of its picks,
 * for the judges to see which rule kept a new song out of the row. Told or not, the row is the same; what it tells is what
 * it did.
 */
class AssemblyTraceTest {
    /** Everything a build's assembly tells, held to what the assembly must have done. */
    private class Told(private val split: Boolean) : EngineRow.LaneTrace {
        val lanes = HashMap<Lane, List<Candidate>>()
        val chosen = ArrayList<String>()
        var picks = 0; var sampled = 0; var blocked = 0
        val blocks = HashMap<Assembly.Block, Int>()

        override fun lanes(seeds: List<String>, lanes: Map<Lane, List<Candidate>>) {
            // A lean that gives way builds again: what counts is the last build's.
            this.lanes.clear(); this.lanes.putAll(lanes); chosen.clear()
        }

        override fun pick(lane: Lane, slot: Int, open: List<Candidate>, chosen: Candidate?, sampled: Boolean, breadth: Int, placed: List<Candidate>, blockedBy: (Candidate) -> Assembly.Block?) {
            picks++
            assertEquals("the slot is the next one", this.chosen.size, slot)
            assertEquals("the cards placed before", this.chosen, placed.map { it.songId })
            if (chosen == null) assertTrue("nothing taken only when nothing is open", open.isEmpty())
            else {
                assertTrue("$lane took ${chosen.songId}, not open", open.any { it === chosen })
                if (sampled) { this.sampled++; assertTrue("drawn among the first $breadth", breadth >= 1 && open.indexOf(chosen) < breadth) }
                else assertSame("best first is the first open", open.first(), chosen)
                this.chosen += chosen.songId
            }
            for (c in open) assertNull("${c.songId} is open, yet blocked", blockedBy(c))
            // Without a split every candidate left out of the open ones is kept out by a rule (a split narrows the open ones further).
            if (!split) for (c in lanes[lane].orEmpty()) if (open.none { it === c }) {
                val why = blockedBy(c)
                assertNotNull("${c.songId} is left out with no rule", why)
                blocked++; blocks.merge(why!!, 1, Int::plus)
            }
        }
    }

    private fun autos(): List<Pair<String, (EngineParams) -> Pair<EngineParams, Lean>>> = listOf(
        "today's Auto" to { p -> p to Lean.AUTO },
        "the new Auto" to { p -> NewAuto.params(p, Lean.AUTO, on = true, adventurousness = 50) to NewAuto.lean(Lean.AUTO, on = true) },
    )

    @Test
    fun `told or not, every row is the same`() {
        for ((name, auto) in autos()) {
            fun lines(told: Boolean) = AutoRows.lines { input, weights, p, dial, neverPlayed, random, lastFmShare ->
                val (pp, lean) = auto(p)
                EngineRow.build(input, weights, pp, dial, neverPlayed, random, lastFmShare, lean, if (told) Told(lastFmShare != null) else null)
            }
            assertEquals(name, lines(false), lines(true))
        }
    }

    @Test
    fun `what the assembly tells is what it did, and every card it left out was kept out by a rule`() {
        var picks = 0; var sampled = 0; var blocked = 0
        val blocks = HashMap<Assembly.Block, Int>()
        for ((name, auto) in autos()) {
            AutoRows.lines { input, weights, p, dial, neverPlayed, random, lastFmShare ->
                val (pp, lean) = auto(p)
                val told = Told(lastFmShare != null)
                val row = EngineRow.build(input, weights, pp, dial, neverPlayed, random, lastFmShare, lean, told)
                assertEquals("$name: the picks are the row", row.cards.map { it.songId }, told.chosen)
                picks += told.picks; sampled += told.sampled; blocked += told.blocked
                told.blocks.forEach { (b, n) -> blocks.merge(b, n, Int::plus) }
                row
            }
        }
        assertTrue("picks $picks, sampled $sampled", picks > 1_000 && sampled > 100)
        // The two rules step 7 asks about showed up keeping something out, many times.
        assertTrue("rules seen: $blocks", (blocks[Assembly.Block.ARTIST_CAP] ?: 0) > 100 && (blocks[Assembly.Block.COLUMN] ?: 0) > 100)
        assertTrue("candidates kept out: $blocked", blocked > 1_000)
    }
}
