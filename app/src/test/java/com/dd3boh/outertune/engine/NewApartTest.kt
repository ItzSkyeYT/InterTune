/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * The 0.14 engine's step 7 (experiments/features/recs-engine-014/STEP7.md), a trial arm only: with
 * [EngineParams.newApart] the assembly counts an artist's new cards apart from its familiar ones (Again and Rediscover)
 * under the cap of cards an artist and the rule of one artist a column, so a familiar card no longer takes a new card's
 * place. TrialArm's apart turns it on, and since 4 Dec 2026 the new Auto under Unreleased.NEW_ENGINE (NewAuto); nothing
 * else does.
 */
class NewApartTest {
    private val base = "MIX+ranker+cap3+recent20"

    private fun card(id: String, lane: Lane, artist: String, z: Double) = Candidate(id, lane, DoubleArray(Features.COUNT), z, null, artist, id)

    @Test
    fun `the arm is the step 4 Auto with the artist rules counted apart, and nothing else, and only the new Auto turns it on`() {
        assertFalse(EngineParams.DEFAULT.newApart)
        assertFalse(TrialArm.params(base).newApart)
        val arm = TrialArm.params("$base+apart")
        assertTrue(arm.newApart)
        assertEquals(TrialArm.params(base), arm.copy(newApart = false))
        assertEquals(TrialArm.lean(base), TrialArm.lean("$base+apart"))
        // Since 4 Dec 2026 what the flag builds as Auto counts them apart, whatever the slider; with the flag off it never does.
        assertTrue(TrialArm.params(TrialArm.NEW_AUTO).newApart)
        for (a in listOf(0, 50, 100)) {
            assertTrue(NewAuto.params(EngineParams.DEFAULT, Lean.AUTO, on = true, adventurousness = a).newApart)
            assertFalse(NewAuto.params(EngineParams.DEFAULT, Lean.AUTO, on = false, adventurousness = a).newApart)
        }
    }

    @Test
    fun `familiar cards of an artist no longer cap its new card out`() {
        // One slot a column, so only the cap can keep a card out. Familiar first leads (three cards an artist there) with
        // two cards of artist X; the artist lane may hold two an artist, and its one card comes next.
        val lanes = mapOf(
            Lane.AGAIN to listOf(card("f1", Lane.AGAIN, "x", 5.0), card("f2", Lane.AGAIN, "x", 4.0), card("f3", Lane.AGAIN, "x", 3.0)),
            Lane.ARTIST to listOf(card("n1", Lane.ARTIST, "x", 1.0), card("n2", Lane.ARTIST, "z", 0.5)),
        )
        val quotas = mapOf(Lane.AGAIN to 3, Lane.ARTIST to 1)
        val p = EngineParams.DEFAULT.copy(columns = 1, maxPerArtist = 2)
        fun row(apart: Boolean) = Assembly(lanes, quotas, Weights.PRIORS, p.copy(newApart = apart), Random(1), null, Lane.AGAIN, 3).run().map { it.first.songId }
        assertEquals(listOf("f1", "f2", "n2", "f3"), row(apart = false))
        assertEquals(listOf("f1", "f2", "n1", "f3"), row(apart = true))
    }

    @Test
    fun `a familiar card of an artist no longer keeps its new card out of the column, and new cards still keep to the rules among themselves`() {
        // One column of four: Familiar first places f1 (artist X) and f2 (artist Y), then the artist lane's two cards.
        val lanes = mapOf(
            Lane.AGAIN to listOf(card("f1", Lane.AGAIN, "x", 5.0), card("f2", Lane.AGAIN, "y", 4.0)),
            Lane.ARTIST to listOf(card("n1", Lane.ARTIST, "x", 2.0), card("n2", Lane.ARTIST, "x", 1.9), card("n3", Lane.ARTIST, "z", 0.5)),
        )
        val quotas = mapOf(Lane.AGAIN to 2, Lane.ARTIST to 2)
        val p = EngineParams.DEFAULT.copy(columns = 4, maxPerArtist = 3)
        fun row(apart: Boolean) = Assembly(lanes, quotas, Weights.PRIORS, p.copy(newApart = apart), Random(1), null, Lane.AGAIN, 3).run().map { it.first.songId }
        val classic = row(apart = false)
        assertFalse("f1 keeps X's new cards out of the column: $classic", "n1" in classic || "n2" in classic)
        val apart = row(apart = true)
        assertTrue("n1 shares the column with f1: $apart", "n1" in apart)
        // Two new cards of X would still be two of one artist in one column.
        assertFalse("n2 beside n1: $apart", "n2" in apart)
    }
}
