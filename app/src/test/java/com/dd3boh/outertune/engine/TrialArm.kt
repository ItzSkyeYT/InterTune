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
 * the slider in the middle: since 4 Dec 2026 the same as MIX+ranker+cap3+recent20 (NewAutoTest).
 * Track A's song vectors (STEP-EMB.md): phone (learned at each start from the listener's own sessions and the related
 * lists the phone holds) or global (a table trained on other listeners, an upper bound) says which vectors the judge
 * puts in the input, then emb<N> new songs lifted by N tenths of their closeness to the last songs heard (embNew),
 * fam<N> familiar songs by N tenths of theirs (embFamiliar), knn<N> the N closest new songs as related candidates
 * (embCards): MIX+ranker+cap3+recent20+phone+emb10+knn20.
 */
object TrialArm {
    const val NEW_AUTO = "NEWAUTO"

    /** Which song vectors an arm reads, "phone" or "global", or null for none. */
    fun vectors(name: String): String? = name.split('+').drop(1).firstOrNull { it == "phone" || it == "global" }

    fun lean(name: String): Lean = if (name == NEW_AUTO) NewAuto.lean(Lean.AUTO, on = true)
        else name.substringBefore('+').let { if (it == "MIX") Lean.FAMILIAR else Lean.valueOf(it) }

    fun params(name: String): EngineParams {
        if (name == NEW_AUTO) return NewAuto.params(EngineParams.DEFAULT, Lean.AUTO, on = true, adventurousness = 50)
        val parts = name.split('+')
        return parts.drop(1).fold(if (parts[0] == "MIX") EngineParams.DEFAULT.copy(mixLearned = true) else EngineParams.DEFAULT) { p, change ->
            if (change == "ranker") return@fold p.copy(familiarRanker = true)
            if (change == "newall") return@fold p.copy(mixNewFromAll = true)
            if (change == "phone" || change == "global") return@fold p
            val n = change.dropWhile { it.isLetter() }.toInt()
            when (change.takeWhile { it.isLetter() }) {
                "fresh" -> p.copy(engineFreshHours = n)
                "cap" -> p.copy(maxPerArtist = n)
                "decay" -> p.copy(familiarDecay = n / 10.0)
                "floor" -> p.copy(mixNewMin = n)
                "window" -> p.copy(mixWindowListens = n)
                "recent" -> p.copy(newRecent = n / 10.0)
                "emb" -> p.copy(embNew = n / 10.0)
                "fam" -> p.copy(embFamiliar = n / 10.0)
                "knn" -> p.copy(embCards = n)
                else -> error("unknown change $change in arm $name")
            }
        }
    }
}
