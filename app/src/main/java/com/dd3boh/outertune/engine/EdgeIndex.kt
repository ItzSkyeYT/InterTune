/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

/**
 * What a build reads of the input's related lists, made in one pass over the edges (12 Dec 2026, his "make it FASTER": a
 * build went over every edge three or four times, once for each of these and once more for the pool's lists, which on a
 * large library is a few hundred thousand steps each, and in a new process's first build each step was the interpreter's).
 * Each is exactly what the build made on its own before (EdgeIndexTest): [bySeed] as `edges.groupBy { it.seedId }` (the
 * seeds in the order their first edge comes, each seed's edges in order), [referrers] each song's seeds in the edges'
 * order, [lists] each seed's lists' Provenance bits.
 */
class EdgeIndex(edges: List<Edge>) {
    val bySeed = LinkedHashMap<String, MutableList<Edge>>()
    val referrers = HashMap<String, MutableList<String>>()
    val lists = HashMap<String, Int>()

    init {
        for (e in edges) {
            bySeed.getOrPut(e.seedId) { ArrayList() }.add(e)
            referrers.getOrPut(e.songId) { ArrayList() }.add(e.seedId)
            lists[e.seedId] = (lists[e.seedId] ?: 0) or (e.sources and Provenance.LISTS)
        }
    }
}
