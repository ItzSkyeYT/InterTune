/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recs.rank

/**
 * Which songs of the pool the learned ranker scores at a row build: per kind, the union of the best few by a handful of
 * cheap features ([RankFeatures]), so a pool of tens of thousands of songs costs the trees a few hundred walks. Familiar
 * songs by activation, by how recently heard, by how often lately they opened a session, by what comes after the last
 * session, by plays; new songs by step 4's vote, by the Familiar-first weight of the songs naming them, by a vote that
 * also weighs the place in each list, by their artist's plays. Ties keep the pool's order, so the same pool always gives
 * the same songs.
 */
class RankPrefilter(
    private val familiar: List<Criterion>,
    private val new: List<Criterion>,
    /**
     * The features its criteria read, familiar songs' and new ones' apart, when they are known ([of]'s); null otherwise.
     * A build that knows them works out only those for every song of the pool (RankFeatures.prefilterRow), and the rest
     * for the songs kept.
     */
    val reads: Pair<Set<String>, Set<String>>? = null,
) {
    /** The [take] best by [value], higher first. */
    class Criterion(val name: String, val take: Int, val value: (DoubleArray) -> Double)

    /** Which of [rows] to score; [isNew] says each row's kind. */
    fun keep(rows: List<DoubleArray>, isNew: BooleanArray): BooleanArray {
        val out = BooleanArray(rows.size)
        val v = DoubleArray(rows.size)
        for ((kind, criteria) in listOf(true to new, false to familiar)) {
            var n = 0
            for (i in rows.indices) if (isNew[i] == kind) n++
            val idx = IntArray(n)
            var k = 0
            for (i in rows.indices) if (isNew[i] == kind) idx[k++] = i
            for (c in criteria) {
                for (i in idx) v[i] = c.value(rows[i])
                for (i in best(idx, v, c.take)) out[i] = true
            }
        }
        return out
    }

    companion object {
        /**
         * The [take] first of [idx] in the order a sort by [v] gives (higher first, by Double's own order, then the lower
         * index first), as sorting them all and taking the first [take] did (12 Dec 2026, his "make it FASTER": nine sorts of
         * a pool of tens of thousands, boxed, a build; RankPrefilterTest holds the two to the same songs). The few hundred
         * are kept in a heap whose top is the one of them that comes last, so nothing is sorted whole.
         */
        fun best(idx: IntArray, v: DoubleArray, take: Int): IntArray {
            if (take <= 0) return IntArray(0)
            if (idx.size <= take) return idx
            val heap = IntArray(take)
            var size = 0
            // Whether a comes after b in that order.
            fun after(a: Int, b: Int): Boolean {
                val c = v[a].compareTo(v[b])
                return c < 0 || (c == 0 && a > b)
            }
            for (i in idx) {
                if (size < take) {
                    var at = size++
                    heap[at] = i
                    while (at > 0) {
                        val parent = (at - 1) / 2
                        if (!after(heap[at], heap[parent])) break
                        val t = heap[at]; heap[at] = heap[parent]; heap[parent] = t
                        at = parent
                    }
                } else if (after(heap[0], i)) {
                    heap[0] = i
                    var at = 0
                    while (true) {
                        val l = 2 * at + 1
                        if (l >= size) break
                        val r = l + 1
                        val last = if (r < size && after(heap[r], heap[l])) r else l
                        if (!after(heap[last], heap[at])) break
                        val t = heap[at]; heap[at] = heap[last]; heap[last] = t
                        at = last
                    }
                }
            }
            return heap
        }

        private fun at(name: String): Int = RankFeatures.NAMES.indexOf(name).also { require(it >= 0) { "no feature $name" } }
        private val ACT = at("s_act05"); private val SINCE = at("s_since"); private val OPENS = at("s_opens_dec"); private val PLAYS = at("s_plays")
        private val NEXT = intArrayOf(at("s_next"), at("s_after_sess"), at("s_next_sess"), at("s_open_after_open"))
        private val VOTE = at("r_vote"); private val FAM = at("r_fam_vote"); private val PLACE = at("r_place_vote"); private val ARTIST = at("a_plays")

        /** What [of]'s criteria read: the familiar songs' features, then the new ones'. */
        val OF_READS: Pair<Set<String>, Set<String>> = setOf("s_act05", "s_since", "s_opens_dec", "s_next", "s_after_sess", "s_next_sess",
            "s_open_after_open", "s_plays") to setOf("r_vote", "r_fam_vote", "r_place_vote", "a_plays")

        /** How many to take by each criterion above, in its order: five for familiar songs, four for new ones. */
        fun of(familiar: IntArray, new: IntArray) = RankPrefilter(
            listOf(
                Criterion("s_act05", familiar[0]) { it[ACT] },
                Criterion("recency", familiar[1]) { -it[SINCE] },
                Criterion("s_opens_dec", familiar[2]) { it[OPENS] },
                Criterion("what comes next", familiar[3]) { x -> NEXT.sumOf { x[it] } },
                Criterion("s_plays", familiar[4]) { it[PLAYS] },
            ),
            listOf(
                Criterion("r_vote", new[0]) { it[VOTE] },
                Criterion("r_fam_vote", new[1]) { it[FAM] },
                Criterion("r_place_vote", new[2]) { it[PLACE] },
                Criterion("a_plays", new[3]) { it[ARTIST] },
            ),
            OF_READS,
        )

        /** What the trainer's dump keeps of every build: the widest the ranker was trained on. */
        val DUMP = of(intArrayOf(300, 100, 50, 50, 50), intArrayOf(300, 100, 100, 50))
    }
}
