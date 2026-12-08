/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

/**
 * The 0.14 engine's step 7, measured only (experiments/features/recs-engine-014/STEP7.md): which rule of the assembly kept
 * out of the row a song its lane held inside its quota, read from what the assembly told the trace (EngineRow.LaneTrace.pick).
 * Test code: nothing in the app uses it.
 */
object StopReasons {
    /**
     * One pick of the song's lane, seen from the song: whether the pick was drawn at random ([sampled]) rather than taken
     * best first, the place in the lane of the song it took ([chosenPos], -1 when it took none), whether the song was open
     * ([open]) and among the first ones the draw was made from ([inDraw]), and the rule that kept it out ([block], null
     * when it was open).
     */
    class Seen(val sampled: Boolean, val chosenPos: Int, val open: Boolean, val inDraw: Boolean, val block: String?)

    /**
     * Why the song at [pos] in its lane was left out, from its lane's [picks] in order: the rule that kept it out of a
     * best-first pick that would have been its own (one that took a song below it, or none); else the random half, when a
     * draw could have taken it and took another; else the rule that kept it out of every draw; else that it was open but
     * beyond the songs a draw is made from; else that its lane stopped short (its quota cut or handed on, or the row full).
     */
    fun of(picks: List<Seen>, pos: Int): String {
        for (s in picks) if (!s.sampled && s.block != null && (s.chosenPos < 0 || s.chosenPos > pos)) return s.block
        if (picks.any { it.sampled && it.open && it.inDraw }) return "the random half"
        picks.firstOrNull { it.sampled && it.block != null }?.let { return it.block!! }
        if (picks.any { it.sampled && it.open }) return "outside the draw"
        return "its lane stopped short"
    }
}
