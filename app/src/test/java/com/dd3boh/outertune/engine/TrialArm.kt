/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.engine.rank.LtrArm
import com.dd3boh.outertune.recs.rank.TreeEnsemble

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
 * LTR and its changes (rank/LtrArm, track B's learned ranker) are not EngineRow's: the judges build them through LtrArm,
 * and here they have the new Auto's lean and parameters, which set the row's number of new cards. learned (track B wired,
 * 4 Dec 2026): the learned order (EngineParams.learnedOrder), whose model [learned] gives every arm that sets it, NEWAUTO
 * among them: MIX+ranker+cap3+recent20+apart+learned is the new Auto since then.
 */
object TrialArm {
    const val NEW_AUTO = "NEWAUTO"

    fun lean(name: String): Lean = if (name == NEW_AUTO || LtrArm.handles(name)) NewAuto.lean(Lean.AUTO, on = true)
        else name.substringBefore('+').let { if (it == "MIX") Lean.FAMILIAR else Lean.valueOf(it) }

    fun params(name: String): EngineParams {
        if (name == NEW_AUTO || LtrArm.handles(name)) return NewAuto.params(EngineParams.DEFAULT, Lean.AUTO, on = true, adventurousness = 50)
        val parts = name.split('+')
        return parts.drop(1).fold(if (parts[0] == "MIX") EngineParams.DEFAULT.copy(mixLearned = true) else EngineParams.DEFAULT) { p, change ->
            if (change == "ranker") return@fold p.copy(familiarRanker = true)
            if (change == "newall") return@fold p.copy(mixNewFromAll = true)
            if (change == "apart") return@fold p.copy(newApart = true)
            if (change == "learned") return@fold p.copy(learnedOrder = true)
            val n = change.dropWhile { it.isLetter() }.toInt()
            when (change.takeWhile { it.isLetter() }) {
                "fresh" -> p.copy(engineFreshHours = n)
                "cap" -> p.copy(maxPerArtist = n)
                "decay" -> p.copy(familiarDecay = n / 10.0)
                "floor" -> p.copy(mixNewMin = n)
                "window" -> p.copy(mixWindowListens = n)
                "raise" -> p.copy(mixRaiseListens = n)
                "recent" -> p.copy(newRecent = n / 10.0)
                else -> error("unknown change $change in arm $name")
            }
        }
    }

    /**
     * The model an arm's build is handed (EngineRow.build's learned): the shipped one, the app's asset, for every arm whose
     * parameters set the learned order (NEWAUTO, +learned); null for the others and for LTR arms, which LtrArm builds.
     */
    fun learned(name: String): TreeEnsemble? = if (!LtrArm.handles(name) && params(name).learnedOrder) LtrArm.shipped else null
}
