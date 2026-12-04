/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

/**
 * The 0.14 engine's step 5, measured only (experiments/features/recs-engine-014/STEP5.md): two steps out, the related
 * lists of the related songs. A phone keeps related lists only for songs it played; each song those lists name (the
 * first hop) would cost one more request for its own list, as a radio asks for one. This says which songs those are,
 * for the crowd trial to add their lists to the pool and count what they bring. Nothing in the app uses it.
 */
object SecondHop {
    /**
     * The songs a second hop asks about: every song the lists in [edges] of the songs in [from] name, once, that is not
     * in [heard] (a heard song's own list is already held), in the order of [from] and then of each list.
     */
    fun firstHop(edges: List<Edge>, from: Collection<String>, heard: Set<String>): LinkedHashSet<String> {
        val bySeed = edges.groupBy { it.seedId }
        val out = LinkedHashSet<String>()
        for (s in from) for (e in bySeed[s].orEmpty()) if (e.songId !in heard) out += e.songId
        return out
    }

    /** The last [k] distinct songs of [listens], newest first. */
    fun lastHeard(listens: List<ListenRow>, k: Int): List<String> {
        val out = LinkedHashSet<String>()
        for (l in listens.sortedByDescending { it.startedAt }) {
            if (out.size >= k) break
            out += l.songId
        }
        return out.toList()
    }
}
