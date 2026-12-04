/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recs.rank

import kotlin.math.exp
import kotlin.random.Random

/**
 * A song of the pool with the learned ranker's score: [group] is its version group, [isNew] never heard well, [seed] the
 * song heard most lately whose related list names it (for [RankRow.Params.maxPerSeed]), null when none does.
 */
class Ranked(val songId: String, val artistId: String?, val group: String, val isNew: Boolean, val score: Double, val seed: String? = null) {
    override fun toString() = songId
}

/**
 * The learned ranker's row (STEP-LTR.md): the row's shape is the new Auto's, only the order is learned. The row holds the
 * new cards it is given (the learned mix, MixShare, in the app) and familiar ones everywhere else, each kind best first by
 * the ranker's score, under the rules every row keeps: never two versions of a song, at most [Params.maxPerArtist] cards
 * an artist, never one artist twice in a column. As under Familiar first, the first column is the familiar songs', then
 * the kind furthest behind its share takes the next place (new first on a tie, as the related lane before Again), and a
 * kind with nothing it may place hands its places to the other, so the row stays full while either has songs.
 *
 * [Params.maxPerSeed], when set, keeps the engine's rule of at most that many new cards named by one seed, a new card's
 * seed being the latest song heard whose list names it.
 *
 * [Params.apart] counts an artist's new and familiar cards apart under both artist rules (step 7's arm). [Params.sample]
 * keeps the first half of each kind's places for its best and draws the rest from the next [Params.sampleBreadth] times
 * as many, by exp(score / temperature), as the engine's assembly draws, so a refresh is a different row.
 */
object RankRow {
    class Params(
        val rowSize: Int = 20,
        val columns: Int = 4,
        val maxPerArtist: Int = 3,
        val apart: Boolean = false,
        val sample: Boolean = false,
        val temperature: Double = 1.0,
        val sampleBreadth: Int = 3,
        val maxPerSeed: Int? = null,
    )

    /** The row: each card with whether it was drawn rather than taken best first, in place order. */
    fun assemble(candidates: List<Ranked>, newCards: Int, p: Params = Params(), random: Random = Random.Default): List<Pair<Ranked, Boolean>> {
        val order = compareByDescending<Ranked> { it.score }.thenBy { it.songId }
        val kinds = arrayOf(candidates.filter { it.isNew }.sortedWith(order), candidates.filter { !it.isNew }.sortedWith(order))
        val NEW = 0; val FAM = 1
        val quota = intArrayOf(newCards.coerceIn(0, p.rowSize), p.rowSize - newCards.coerceIn(0, p.rowSize))
        // A kind with too few songs to fill its places hands the rest to the other.
        for (k in 0..1) {
            val spare = quota[k] - kinds[k].size
            if (spare > 0) { quota[k] -= spare; quota[1 - k] += spare }
        }
        val used = IntArray(2)
        val placed = ArrayList<Pair<Ranked, Boolean>>(p.rowSize)
        val groups = HashSet<String>()
        val perArtist = HashMap<Pair<String, Boolean>, Int>()
        val perSeed = HashMap<String, Int>()
        val inColumn = HashMap<Int, HashSet<Pair<String, Boolean>>>()
        fun key(c: Ranked) = c.artistId?.let { it to (p.apart && c.isNew) }
        fun allowed(c: Ranked, slot: Int): Boolean {
            if (c.group in groups) return false
            if (p.maxPerSeed != null && c.isNew && c.seed != null && (perSeed[c.seed] ?: 0) >= p.maxPerSeed) return false
            val k = key(c) ?: return true
            return (perArtist[k] ?: 0) < p.maxPerArtist && k !in inColumn[slot / p.columns].orEmpty()
        }
        fun place(c: Ranked, sampled: Boolean, kind: Int) {
            val slot = placed.size
            placed += c to sampled
            groups += c.group
            if (c.isNew && c.seed != null) perSeed[c.seed] = (perSeed[c.seed] ?: 0) + 1
            key(c)?.let { k -> perArtist[k] = (perArtist[k] ?: 0) + 1; inColumn.getOrPut(slot / p.columns) { HashSet() } += k }
            used[kind]++
        }
        fun pick(kind: Int): Pair<Ranked, Boolean>? {
            val slot = placed.size
            val open = kinds[kind].filter { allowed(it, slot) }
            if (open.isEmpty()) return null
            if (!p.sample || used[kind] < (quota[kind] + 1) / 2) return open.first() to false
            val breadth = open.take(maxOf(1, p.sampleBreadth * quota[kind]))
            val w = DoubleArray(breadth.size) { exp((breadth[it].score - breadth[0].score) / p.temperature) }
            var r = random.nextDouble() * w.sum()
            for (i in breadth.indices) { r -= w[i]; if (r <= 0) return breadth[i] to true }
            return breadth.last() to true
        }
        // A kind that has nothing it may place now gives up its remaining places to the other.
        fun giveUp(kind: Int) {
            val spare = quota[kind] - used[kind]
            quota[kind] = used[kind]
            quota[1 - kind] += spare
        }
        // The first column is the familiar songs', as far as they have cards they may place.
        while (used[FAM] < minOf(quota[FAM], p.columns)) {
            val c = pick(FAM) ?: break
            place(c.first, c.second, FAM)
        }
        val base = intArrayOf(0, used[FAM])
        var guard = 0
        while (placed.size < quota[NEW] + quota[FAM] && guard++ < p.rowSize * 8) {
            var next = -1; var behind = Double.NEGATIVE_INFINITY
            for (k in intArrayOf(NEW, FAM)) {
                if (quota[k] <= used[k]) continue
                val b = 1.0 - (used[k] - base[k]).toDouble() / maxOf(1, quota[k] - base[k])
                if (b > behind) { behind = b; next = k }
            }
            if (next < 0) break
            val c = pick(next)
            if (c == null) { giveUp(next); if (quota[1 - next] <= used[1 - next] || kinds[1 - next].none { allowed(it, placed.size) }) break; continue }
            place(c.first, c.second, next)
        }
        return placed
    }
}
