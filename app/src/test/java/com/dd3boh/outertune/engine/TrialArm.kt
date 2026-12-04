/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

/**
 * A row to build in a trial, by name: a lean, or MIX (Familiar first with the mix learned), then
 * any changes joined by +: fresh<N> the fresh hours, cap<N> the cards one artist may hold,
 * decay<N> Familiar first's decay in tenths, floor<N> the learned mix's fewest new cards,
 * window<N> the listens it reads, ranker Familiar first ordered by FamiliarRanker, newall the
 * mix's new songs from one list (mixNewFromAll), recent<N> the 0.14 engine's step 4: new songs
 * lifted by how recently the songs naming them were heard, at a weight of N tenths (newRecent).
 * FAMILIAR+cap4 is Familiar first with four cards an artist; MIX+newall+ranker the learned mix
 * with both; MIX+ranker+cap3+recent10 the 21 Oct Auto with step 4's signal at weight one.
 * [NEW_AUTO] is the row the app builds as Auto under Unreleased.NEW_ENGINE, through NewAuto itself,
 * the slider in the middle: since 4 Dec 2026 the same as MIX+ranker+cap3+recent20+apart (NewAutoTest).
 * apart (step 7): an artist's new cards counted apart from its familiar ones under the artist rules (newApart).
 */
object TrialArm {
    const val NEW_AUTO = "NEWAUTO"

    fun lean(name: String): Lean = if (name == NEW_AUTO) NewAuto.lean(Lean.AUTO, on = true)
        else name.substringBefore('+').let { if (it == "MIX") Lean.FAMILIAR else Lean.valueOf(it) }

    fun params(name: String): EngineParams {
        if (name == NEW_AUTO) return NewAuto.params(EngineParams.DEFAULT, Lean.AUTO, on = true, adventurousness = 50)
        val parts = name.split('+')
        return parts.drop(1).fold(if (parts[0] == "MIX") EngineParams.DEFAULT.copy(mixLearned = true) else EngineParams.DEFAULT) { p, change ->
            if (change == "ranker") return@fold p.copy(familiarRanker = true)
            if (change == "newall") return@fold p.copy(mixNewFromAll = true)
            if (change == "apart") return@fold p.copy(newApart = true)
            val n = change.dropWhile { it.isLetter() }.toInt()
            when (change.takeWhile { it.isLetter() }) {
                "fresh" -> p.copy(engineFreshHours = n)
                "cap" -> p.copy(maxPerArtist = n)
                "decay" -> p.copy(familiarDecay = n / 10.0)
                "floor" -> p.copy(mixNewMin = n)
                "window" -> p.copy(mixWindowListens = n)
                "recent" -> p.copy(newRecent = n / 10.0)
                else -> error("unknown change $change in arm $name")
            }
        }
    }
}
