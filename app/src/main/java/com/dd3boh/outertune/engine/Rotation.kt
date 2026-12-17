/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

/**
 * Cards that sit a build out (his "yes" of 17 Dec 2026 to rows that rotate; experiments/features/recs-think-1217/PLAN.md,
 * step 3, thought through with Kimi). A song shown on [SIT_OUT_AFTER] visits to Home or more within [WINDOW_MS], with no
 * play of it since, sits out the next build, familiar or new: a row passed over again and again no longer comes back the
 * same. The passed-over term (x_imp, through [SeenCard]) still ranks the others; this is the floor under it. A song
 * comes back once fewer of its showings stand in the window, or as soon as it is played. Plain Kotlin, for the JVM tests.
 */
object Rotation {
    /** Showings since its last play that put a song out of the next build. */
    const val SIT_OUT_AFTER = 3

    /** How far back showings count: a song left alone this long comes back. */
    const val WINDOW_MS = 3 * 24 * 60 * 60 * 1000L

    /**
     * The version groups ([groupOf]) that sit this build out at [now]: shown ([seen]) at least [SIT_OUT_AFTER] times within
     * [WINDOW_MS] and after the last time a version of it was played ([playedAt]: each play's song and start).
     */
    fun sittingOut(seen: List<SeenCard>, playedAt: List<Pair<String, Long>>, groupOf: (String) -> String, now: Long): Set<String> {
        val lastPlay = HashMap<String, Long>()
        for ((songId, at) in playedAt) {
            val g = groupOf(songId)
            if (at > (lastPlay[g] ?: Long.MIN_VALUE)) lastPlay[g] = at
        }
        val shown = HashMap<String, Int>()
        for (card in seen) {
            if (card.seenAt < now - WINDOW_MS) continue
            val g = groupOf(card.songId)
            if (card.seenAt <= (lastPlay[g] ?: Long.MIN_VALUE)) continue
            shown[g] = (shown[g] ?: 0) + 1
        }
        return shown.filterValues { it >= SIT_OUT_AFTER }.keys
    }
}
