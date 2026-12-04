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
class RankPrefilter(private val familiar: List<Criterion>, private val new: List<Criterion>) {
    /** The [take] best by [value], higher first. */
    class Criterion(val name: String, val take: Int, val value: (DoubleArray) -> Double)

    /** Which of [rows] to score; [isNew] says each row's kind. */
    fun keep(rows: List<DoubleArray>, isNew: BooleanArray): BooleanArray {
        val out = BooleanArray(rows.size)
        for ((kind, criteria) in listOf(true to new, false to familiar)) {
            val idx = rows.indices.filter { isNew[it] == kind }
            for (c in criteria) {
                val v = DoubleArray(rows.size)
                for (i in idx) v[i] = c.value(rows[i])
                idx.sortedWith(compareByDescending<Int> { v[it] }.thenBy { it }).take(c.take).forEach { out[it] = true }
            }
        }
        return out
    }

    companion object {
        private fun at(name: String): Int = RankFeatures.NAMES.indexOf(name).also { require(it >= 0) { "no feature $name" } }
        private val ACT = at("s_act05"); private val SINCE = at("s_since"); private val OPENS = at("s_opens_dec"); private val PLAYS = at("s_plays")
        private val NEXT = intArrayOf(at("s_next"), at("s_after_sess"), at("s_next_sess"), at("s_open_after_open"))
        private val VOTE = at("r_vote"); private val FAM = at("r_fam_vote"); private val PLACE = at("r_place_vote"); private val ARTIST = at("a_plays")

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
        )

        /** What the trainer's dump keeps of every build: the widest the ranker was trained on. */
        val DUMP = of(intArrayOf(300, 100, 50, 50, 50), intArrayOf(300, 100, 100, 50))
    }
}
