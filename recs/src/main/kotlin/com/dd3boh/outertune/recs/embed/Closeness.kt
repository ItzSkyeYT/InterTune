/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recs.embed

/**
 * How close songs are to what the listener is on, by song vectors (the 0.14 engine's track A, 4 Dec 2026,
 * experiments/features/recs-engine-014/STEP-EMB.md): what a row's build may ask of them, whichever vectors they are
 * (learned on the phone from its own listening and related lists, or a table trained on other listeners).
 */
interface Closeness {
    /** How close [songId] is, higher closer; null for a song the vectors do not know. */
    fun of(songId: String): Double?

    /** The [k] songs [keep] accepts that are closest, closest first. */
    fun nearest(k: Int, keep: (String) -> Boolean): List<String>
}

/**
 * The songs a context is made of: the latest distinct songs heard, newest first, each weighed 1 / (1 + d), d the
 * number of other songs heard since (as step 4's RecentReferrers counts them), at most [count] of them.
 */
object RecentContext {
    fun of(newestFirst: Iterable<String>, count: Int): List<Pair<String, Double>> {
        val out = ArrayList<Pair<String, Double>>()
        val seen = HashSet<String>()
        for (id in newestFirst) {
            if (out.size >= count) break
            if (seen.add(id)) out += id to 1.0 / (1 + out.size)
        }
        return out
    }
}
