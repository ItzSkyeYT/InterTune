/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recs

/**
 * The 0.14 engine's step 4 (experiments/features/recs-engine-014/STEP4.md): how recently the songs that offer a new song
 * were heard. A new song named by the related lists of the last few songs heard is about what the listener is on now; one
 * named only by songs from weeks ago is not. The engine's own x_seed counts the songs that name a song among the few seeds
 * a build draws, each by how strong it is over time, so it cannot tell the two apart.
 *
 * Each song that names the new song votes 1 / (1 + d), where d is the number of other songs heard since that song was
 * last heard: 1 for the song heard last, a half for the one before, a third, and so on. The votes add up and are
 * squashed into [0, 1), so one recent song counts a lot and many old ones never outweigh it by much. Distance is counted
 * in songs, not hours: a row built after a night's sleep still follows the last thing played.
 */
object RecentReferrers {
    /**
     * Each song's distance from now: how many other songs were heard after its last listen, 0 for the song heard last.
     * [newestFirst] is the listen log, newest first; a song in it twice keeps its newest place.
     */
    fun since(newestFirst: Iterable<String>): Map<String, Int> {
        val out = HashMap<String, Int>()
        for (id in newestFirst) if (id !in out) out[id] = out.size
        return out
    }

    /**
     * The vote of the songs in [referrers] for the song they name, in [0, 1): each one heard counts 1 / (1 + its
     * distance in [since]), once however often it is named; a song never heard counts nothing.
     */
    fun vote(referrers: Iterable<String>, since: Map<String, Int>): Double {
        var v = 0.0
        val counted = HashSet<String>()
        for (r in referrers) {
            val d = since[r] ?: continue
            if (counted.add(r)) v += 1.0 / (1 + d)
        }
        return v / (1 + v)
    }
}
