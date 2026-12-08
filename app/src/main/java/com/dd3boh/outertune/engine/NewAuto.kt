/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

/**
 * The Auto of the 0.14 engine, behind Unreleased.NEW_ENGINE: the row designed on 21 Oct 2026 and measured as
 * "MIX+ranker+cap3" (TrialArm), until 20 Nov two developer switches of the debug app. Familiar first, with the share
 * of new songs learned from what the listener plays and nudged by the slider, the familiar songs in FamiliarRanker's
 * order, three cards an artist. On 467 Last.fm listeners it held the session's first song 0.170 of the time against
 * today's Auto's 0.035, and 0.268 against 0.048 on his own history (experiments/features/recs-014/BASELINE.md).
 *
 * Since 4 Dec 2026 (the engine's step 4) its new songs are lifted by how recently the songs that name them were heard,
 * at [NEW_RECENT]: measured as "MIX+ranker+cap3+recent20", it found 29 of the new songs the crowd went on to play against
 * 19, at the same hit@20 (0.172 against 0.170), and 0.267 against 0.268 on his history
 * (experiments/features/recs-engine-014/STEP4.md). And since step 7 (the same day) an artist's new cards are counted
 * apart from its familiar ones under the cap of cards an artist and one artist a column (EngineParams.newApart): measured
 * as "MIX+ranker+cap3+recent20+apart", hit@20 0.178 against 0.172 and 39 new songs found against 29 on the crowd, and on
 * his history 0.267 both, 65 new songs against 62 (STEP7.md).
 *
 * Since track B (4 Dec 2026, STEP-LTR.md) the order inside that shape is a learned ranker's (EngineParams.learnedOrder,
 * LearnedOrder), trained on the crowd: on 140 listeners it never saw, hit@20 0.231 against 0.164, 21 new songs found
 * against 16; cross-fitted over all 467, 0.231 against 0.172 and 49 new songs against 29. On his history the wired row
 * (the model trained on all 467, a card passed over and a like on top) holds 0.286 of his picks against 0.267, with
 * fewer new songs among them, 45 against 62. The model is the app's asset LearnedOrder.ASSET; without it the row is the
 * one above.
 *
 * It stands in for Auto and nothing else: a lean the listener picks is built as it always was, Discover keeps its own
 * settings, and with the flag off Auto is today's blend, the fallback. Plain functions, so the JVM tests cover them.
 */
object NewAuto {
    /**
     * How much a new song's score gains from the vote of the songs recently heard that name it (EngineParams.newRecent):
     * the crowd's pick among 1, 2 and 4 on 3 Dec 2026, by the rule written down before the numbers were in.
     */
    const val NEW_RECENT = 2.0

    /** Whether the row for the listener's [chosen] lean is the new Auto's, with the flag [on]. */
    fun applies(chosen: Lean, on: Boolean): Boolean = on && chosen == Lean.AUTO

    /**
     * The lean the row is built under: Familiar first for Auto under the new engine, which is also what the row's
     * build is logged under, so the judges can tell the two Autos apart. Home's chip and heading read Familiar first
     * as Auto (HomeScreen), so the listener still sees the Auto they chose.
     */
    fun lean(chosen: Lean, on: Boolean): Lean = if (applies(chosen, on)) Lean.FAMILIAR else chosen

    /**
     * The engine's parameters for that row: [p] with the mix learned and nudged by [adventurousness] (0 to 100), new songs
     * lifted at [NEW_RECENT], an artist's new cards counted apart from its familiar ones, and the learned order; or [p] as
     * it is.
     */
    fun params(p: EngineParams, chosen: Lean, on: Boolean, adventurousness: Int): EngineParams =
        if (applies(chosen, on)) p.copy(mixLearned = true, familiarRanker = true, maxPerArtist = 3, mixNudge = MixShare.nudge(adventurousness),
            newRecent = NEW_RECENT, newApart = true, learnedOrder = true)
        else p
}
