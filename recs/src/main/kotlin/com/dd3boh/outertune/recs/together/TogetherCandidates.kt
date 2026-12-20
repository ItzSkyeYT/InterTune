/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recs.together

/** One song as the phone holds it: its id, its title and its first artist, as the engine reads them. */
class PhoneSong(val id: String, val title: String, val artist: String?)

/**
 * The phone's songs by the hash of every key they have ([TogetherKey.keys]), and apart by their base keys
 * ([TogetherKey.baseKey]): how a neighbour in the lists, which knows no YouTube id, becomes a song the phone can play with
 * no request. Built once from the song table and kept; on a library used for months that is tens of thousands of
 * titles, so not at every build.
 */
class PhoneIndex(songs: Iterable<PhoneSong> = emptyList()) {
    /** Each key's song id, or a list of ids when several songs share it (most keys have one: no list for them). */
    private val byHash = HashMap<Long, Any>()
    private val byBase = HashMap<Long, Any>()

    init {
        add(songs)
    }

    /**
     * [songs] added: the songs the table gained since the index was built (a new row, one replaced: its keys are added
     * beside the old ones, which only cost a missed match until the index is built again whole).
     */
    fun add(songs: Iterable<PhoneSong>) {
        for (s in songs) {
            val (keys, base) = TogetherKey.keysAndBase(s.title, s.artist)
            for (k in keys) put(byHash, TogetherKey.hash(k), s.id)
            base?.let { put(byBase, TogetherKey.hash(it), s.id) }
        }
    }

    private fun put(map: HashMap<Long, Any>, hash: Long, id: String) {
        when (val had = map[hash]) {
            null -> map[hash] = id
            is String -> if (had != id) map[hash] = arrayListOf(had, id)
            is ArrayList<*> -> @Suppress("UNCHECKED_CAST") (had as ArrayList<String>).let { if (id !in it) it.add(id) }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun read(map: HashMap<Long, Any>, hash: Long): List<String>? = when (val v = map[hash]) {
        null -> null
        is String -> listOf(v)
        else -> v as List<String>
    }

    /**
     * The songs whose keys hash to [hash], in the order they were given; when none, the songs whose base key does (a
     * neighbour "The Sound of Silence" is the phone's "The Sound of Silence (Electric Version)" when that is all it has).
     */
    fun ids(hash: Long): List<String> = read(byHash, hash) ?: read(byBase, hash).orEmpty()

    /** How many distinct keys the phone's songs have. */
    val keys: Int get() = byHash.size
}

/** [song]'s row in [lists]: by its own keys, else by its base key; -1 when the file holds it under neither. */
fun TogetherLists.rowOf(song: PhoneSong): Int {
    val (keys, base) = TogetherKey.keysAndBase(song.title, song.artist)
    val row = rowOf(keys)
    if (row >= 0) return row
    return base?.let { rowOf(TogetherKey.hash(it)) } ?: -1
}

/**
 * A seed's list: the songs on the phone people play right before or after it, strongest first, and the neighbours the
 * phone holds no song for ([elsewhere], rows of the lists file, strongest first), which only a search by name could
 * bring in.
 */
class TogetherList(val seedId: String, val songIds: List<String>, val elsewhere: IntArray)

/**
 * The "played together" lists as a source of candidates (DESIGN-APP.md, part 3): for each seed, the song the listener
 * has just played or played lately, its neighbours in the file that the phone already holds. Nothing is fetched; the
 * listener's songs are looked up in a file on the phone and never leave it.
 */
object TogetherCandidates {
    /** One neighbour can be the same song uploaded several times (its audio, its video); past this it is noise, as in SimilarMatch. */
    const val MAX_PER_NEIGHBOUR = 3

    /**
     * Each seed with a row in [lists] ([rowOf]: its own keys, else its base key), in [seeds]' order: its neighbours on the
     * phone, never the seed itself.
     */
    fun lists(lists: TogetherLists, index: PhoneIndex, seeds: List<PhoneSong>): List<TogetherList> {
        val out = ArrayList<TogetherList>()
        for (seed in seeds) {
            val row = lists.rowOf(seed)
            if (row < 0) continue
            val ids = LinkedHashSet<String>()
            val elsewhere = ArrayList<Int>()
            for (n in lists.neighbours(row)) {
                val found = index.ids(lists.hashOf(n))
                var taken = 0
                for (id in found) {
                    if (id == seed.id || taken == MAX_PER_NEIGHBOUR) continue
                    ids += id
                    taken++
                }
                if (taken == 0) elsewhere += n
            }
            out += TogetherList(seed.id, ids.toList(), elsewhere.toIntArray())
        }
        return out
    }

    /**
     * The songs people play with all of [seeds] together, best first, as the held-out test of 20 Dec 2026 scored them
     * (eval_lists.py, the next 10 songs of a session from its first 3): each neighbour's weight added up over the seeds
     * that name it, or 1 / (rank + 1) in a file without weights. Rows, not songs: a row the phone holds no song for is
     * still a song people play. A seed's own row and the seeds' rows are left out; a tie goes to the lower row.
     */
    fun blend(lists: TogetherLists, seedRows: List<Int>, limit: Int = 20): List<Int> {
        val score = HashMap<Int, Double>()
        val seeds = seedRows.filter { it >= 0 }.toSet()
        for (row in seeds) {
            val ns = lists.neighbours(row)
            val ws = lists.weights(row)
            for ((j, n) in ns.withIndex()) {
                if (n in seeds) continue
                val w = if (ws.size == ns.size) ws[j].toDouble() else 1.0 / (j + 1)
                score[n] = (score[n] ?: 0.0) + w
            }
        }
        return score.entries.sortedWith(compareByDescending<Map.Entry<Int, Double>> { it.value }.thenBy { it.key })
            .take(limit).map { it.key }
    }
}
