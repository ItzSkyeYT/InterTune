/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recs.embed

/**
 * Co-listening as a graph, the data a song's vector is learned from (the 0.14 engine's track A, 4 Dec 2026,
 * experiments/features/recs-engine-014/STEP-EMB.md): two songs are linked by how often they were played close together in
 * one session, and a song is linked to each song of its related list, which is other people's co-listening as the phone
 * holds it (YouTube's related songs; on the crowd, the songs others played within two plays of it).
 *
 * The weights are symmetric and kept once per pair. Songs are numbered in the order they were first named, so the same
 * sessions and lists always give the same graph.
 */
class CoListening private constructor(
    /** The songs, by their number. */
    val ids: List<String>,
    /** Row i's links are [col] and [weight] from rowStart[i] until rowStart[i + 1], both directions stored. */
    internal val rowStart: IntArray,
    internal val col: IntArray,
    internal val weight: DoubleArray,
) {
    val size: Int get() = ids.size

    /** The number of distinct linked pairs. */
    val pairs: Int get() = col.size / 2

    /** The weight between songs [a] and [b], 0 when they are not linked. */
    fun weight(a: Int, b: Int): Double {
        for (k in rowStart[a] until rowStart[a + 1]) if (col[k] == b) return weight[k]
        return 0.0
    }

    /** A song's number, or -1. */
    fun indexOf(id: String): Int = index[id] ?: -1

    private val index: Map<String, Int> by lazy { HashMap<String, Int>(ids.size * 2).also { m -> ids.forEachIndexed { i, id -> m[id] = i } } }

    /**
     * Gathers the links. [window]: plays up to this many apart in one session are linked, each time they meet (the
     * related lists of the crowd were made the same way, two plays); [listWeight]: what one place in a related list is
     * worth against one such meeting.
     */
    class Builder(private val window: Int = 2, private val listWeight: Double = 1.0) {
        private val index = HashMap<String, Int>()
        private val ids = ArrayList<String>()
        // Every meeting in a session and every place in a list as (smaller number << 32 | larger number), counted when
        // the graph is built: plain arrays rather than a map of boxed pairs, so a phone's graph of a few hundred thousand
        // meetings costs a few megabytes, and the same graph comes out whatever the order they came in.
        private val sessionKeys = Keys()
        private val listKeys = Keys()

        private class Keys {
            var at = LongArray(1024)
            var count = 0
            fun add(a: Int, b: Int) {
                if (a == b) return
                if (count == at.size) at = at.copyOf(count * 2)
                at[count++] = if (a < b) (a.toLong() shl 32) or b.toLong() else (b.toLong() shl 32) or a.toLong()
            }
            fun sorted(): LongArray = at.copyOf(count).also { it.sort() }
        }

        fun node(id: String): Int = index.getOrPut(id) { ids += id; ids.size - 1 }

        /** One session's plays, in the order they were played. */
        fun session(songs: List<String>): Builder {
            val n = IntArray(songs.size) { node(songs[it]) }
            for (i in n.indices) for (k in 1..window) if (i + k < n.size) sessionKeys.add(n[i], n[i + k])
            return this
        }

        /** The related list of [seed], in its order; every song of it is linked to [seed], once however often it is named. */
        fun list(seed: String, songs: List<String>): Builder {
            val s = node(seed)
            val seen = HashSet<String>()
            for (id in songs) if (seen.add(id)) listKeys.add(s, node(id))
            return this
        }

        fun build(): CoListening {
            val n = ids.size
            val a = sessionKeys.sorted()
            val b = listKeys.sorted()
            // Merge the two sorted runs: each pair once, its meetings at 1 and its list places at listWeight.
            val pairKey = LongArray(a.size + b.size)
            val pairWeight = DoubleArray(a.size + b.size)
            var pairs = 0; var i = 0; var j = 0
            while (i < a.size || j < b.size) {
                val fromA = j >= b.size || (i < a.size && a[i] <= b[j])
                val key = if (fromA) a[i++] else b[j++]
                val w = if (fromA) 1.0 else listWeight
                if (pairs > 0 && pairKey[pairs - 1] == key) pairWeight[pairs - 1] += w else { pairKey[pairs] = key; pairWeight[pairs] = w; pairs++ }
            }
            val degree = IntArray(n)
            for (k in 0 until pairs) { degree[(pairKey[k] ushr 32).toInt()]++; degree[(pairKey[k] and 0xffffffffL).toInt()]++ }
            val rowStart = IntArray(n + 1)
            for (r in 0 until n) rowStart[r + 1] = rowStart[r] + degree[r]
            val fill = rowStart.copyOf(n)
            val col = IntArray(rowStart[n])
            val weight = DoubleArray(rowStart[n])
            for (k in 0 until pairs) {
                val x = (pairKey[k] ushr 32).toInt(); val y = (pairKey[k] and 0xffffffffL).toInt(); val w = pairWeight[k]
                col[fill[x]] = y; weight[fill[x]++] = w
                col[fill[y]] = x; weight[fill[y]++] = w
            }
            return CoListening(ids.toList(), rowStart, col, weight)
        }
    }
}
