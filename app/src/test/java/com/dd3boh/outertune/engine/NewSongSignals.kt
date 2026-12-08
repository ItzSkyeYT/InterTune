/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

/**
 * The 0.14 engine's step 6, the diagnosis (experiments/features/recs-engine-014/STEP6.md): how the crowd trial's probe
 * ranks the new song a listener went on to play against the other new songs of the pool, by one signal or by several in
 * turn, and how many of the crowd's lists named a song by a given time. Test code: nothing in the app uses it.
 */
object NewSongSignals {
    /**
     * How many of [among] beat [target] on [keys] taken in turn, each higher better (the next key decides only where the
     * ones before tie), and how many tie it on all of them, [target] itself included if it is among them.
     */
    fun beat(target: DoubleArray, among: Iterable<DoubleArray>, keys: IntArray): IntArray {
        var better = 0; var ties = 0
        for (x in among) {
            var c = 0
            for (k in keys) {
                if (x[k] > target[k]) { c = 1; break }
                if (x[k] < target[k]) { c = -1; break }
            }
            if (c > 0) better++ else if (c == 0) ties++
        }
        return intArrayOf(better, ties)
    }

    /**
     * The crowd's lists grouped by the song they name: the first-known times of the lists naming song i are
     * known[start[i] until start[i + 1]], sorted.
     */
    class Named private constructor(private val start: IntArray, private val known: LongArray) {
        /** How many lists named [song] by [t]: how far the crowd as a whole had taken to it then. */
        fun at(song: Int, t: Long): Int {
            if (song < 0 || song + 1 >= start.size) return 0
            var lo = start[song]; var hi = start[song + 1]
            val from = lo
            while (lo < hi) { val mid = (lo + hi) ushr 1; if (known[mid] <= t) lo = mid + 1 else hi = mid }
            return lo - from
        }

        companion object {
            /** From the lists' songs [rel] and the times [knownAt] they were first known, for songs 0 until [songs]. */
            fun of(songs: Int, rel: IntArray, knownAt: LongArray): Named {
                val start = IntArray(songs + 1)
                for (r in rel) start[r + 1]++
                for (i in 0 until songs) start[i + 1] += start[i]
                val fill = start.copyOf()
                val known = LongArray(rel.size)
                for (j in rel.indices) known[fill[rel[j]]++] = knownAt[j]
                for (i in 0 until songs) known.sort(start[i], start[i + 1])
                return Named(start, known)
            }
        }
    }
}
