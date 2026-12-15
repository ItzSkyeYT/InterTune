/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recs

/**
 * One list of songs from one source, in that source's own order: YouTube's related songs of the song [via], a radio
 * page started from [via], the songs of the artist [via], or the library, with no [via].
 */
class SourceList(val origin: Origin, val via: String?, val songIds: List<String>)

/** Where a source put a song: in the list of [origin] from [via], at [rank], 0 first. */
data class Place(val origin: Origin, val via: String?, val rank: Int)

/** A song in the pool, with every place the sources gave it. */
class Pooled internal constructor(val songId: String) {
    /** The bits of every [Origin] that offered it. */
    var origins: Int = 0
        private set

    private val placeList = ArrayList<Place>(2)

    /** Every place, in the order the lists were gathered. */
    val places: List<Place> get() = placeList

    fun from(origin: Origin): Boolean = origins and origin.bit != 0

    /** The vias of [origin]'s lists that hold it, each once: for related songs, the songs that refer it. */
    fun vias(origin: Origin): List<String> {
        val out = ArrayList<String>()
        for (p in placeList) if (p.origin == origin && p.via != null && p.via !in out) out += p.via
        return out
    }

    /** Its best place in any list of [origin], or null when [origin] did not offer it. */
    fun bestRank(origin: Origin): Int? {
        var best: Int? = null
        for (p in placeList) if (p.origin == origin && (best == null || p.rank < best)) best = p.rank
        return best
    }

    /** The number of the list that gave it its last place, as [CandidatePool.gather] counts its lists: one place a list. */
    internal var lastList = -1

    internal fun add(place: Place) {
        origins = origins or place.origin.bit
        placeList += place
    }
}

/**
 * The 0.14 engine's first stage: the songs of every source in one pool, each tagged with where it came from, before
 * anything is scored. The later stages (signals, the ranker, every surface) read the pool; none of them reach for a
 * source of their own.
 *
 * Nothing is fetched here. The lists are what the phone already holds, so nothing of anyone's listening leaves the phone
 * for a pool (his rule of 19 Nov 2026).
 */
class CandidatePool private constructor(private val songs: LinkedHashMap<String, Pooled>) {
    val size: Int get() = songs.size

    operator fun contains(songId: String): Boolean = songId in songs

    operator fun get(songId: String): Pooled? = songs[songId]

    /** Every song, in the order the lists first named them. */
    val all: Collection<Pooled> get() = songs.values

    /** How many songs [origin] offered, alone or with other sources. */
    fun count(origin: Origin): Int = songs.values.count { it.from(origin) }

    /** How many songs [origin] alone offered. */
    fun countOnly(origin: Origin): Int = songs.values.count { it.origins == origin.bit }

    companion object {
        val EMPTY = CandidatePool(LinkedHashMap())

        /**
         * The pool of [lists]. A song several lists name is one entry with every place they gave it; a list that names a
         * song twice gives it its first place only. A song [keep] turns down never enters (a ban, a song that cannot
         * play), and [keep] is asked once a song. The pool keeps the order songs were first named in, so the same lists
         * always make the same pool.
         */
        fun gather(lists: Iterable<SourceList>, keep: (String) -> Boolean = { true }): CandidatePool {
            val songs = LinkedHashMap<String, Pooled>()
            val turnedDown = HashSet<String>()
            // Each song in each list looked up once (12 Dec 2026, his "make it FASTER": a set of the list's songs, emptied
            // for every list, and an index object for every song of every list, on the hundreds of thousands of a large
            // library): a second place from the same list is told by the entry's own count of the list it last came from.
            var listNo = 0
            for (list in lists) {
                listNo++
                val ids = list.songIds
                for (rank in ids.indices) {
                    val id = ids[rank]
                    var entry = songs[id]
                    if (entry == null) {
                        if (id in turnedDown) continue
                        if (!keep(id)) {
                            turnedDown += id
                            continue
                        }
                        entry = Pooled(id)
                        songs[id] = entry
                    } else if (entry.lastList == listNo) continue
                    entry.lastList = listNo
                    entry.add(Place(list.origin, list.via, rank))
                }
            }
            return CandidatePool(songs)
        }
    }
}

/**
 * How often the song played next was in the pool at all, and which sources had offered it: the ceiling every later stage
 * works under, since no ranker can place a song the pool never held. Kept apart for songs new to the listener, which only
 * the pool's outside sources can bring, and songs heard before. The judges (the crowd trial and the fair replay) fill
 * one of these per arm.
 */
class PoolRecall {
    class Tally {
        var starts = 0
            internal set
        var inPool = 0
            internal set
        internal val byCounts = IntArray(Origin.entries.size)
        internal val onlyCounts = IntArray(Origin.entries.size)

        /** The starts whose song [origin] had offered, alone or with others. */
        fun by(origin: Origin): Int = byCounts[origin.ordinal]

        /** The starts whose song only [origin] had offered. */
        fun only(origin: Origin): Int = onlyCounts[origin.ordinal]
    }

    val new = Tally()
    val heard = Tally()

    /** The pools' sizes added up, for the mean. */
    var poolSongs = 0L
        private set

    val starts: Int get() = new.starts + heard.starts

    /** One start: the pool built for it, and [target], the song then played, [isNew] when the listener had never heard it. */
    fun add(pool: CandidatePool, target: String, isNew: Boolean) = add(pool.size, pool[target]?.origins, isNew)

    /**
     * One start where the judge finds the song in the pool itself: [origins], the bits of the sources that offered it,
     * null when the pool did not hold it, and [poolSize]. The fair replay counts another version of the song as the song,
     * as its hits do, so it passes the origins of every version in the pool together.
     */
    fun add(poolSize: Int, origins: Int?, isNew: Boolean) {
        val t = if (isNew) new else heard
        t.starts++
        poolSongs += poolSize
        if (origins == null) return
        t.inPool++
        for (o in Origin.entries) {
            if (origins and o.bit != 0) t.byCounts[o.ordinal]++
            if (origins == o.bit) t.onlyCounts[o.ordinal]++
        }
    }

    /** A few lines for a run's log: how often the song was in the pool, by origin, and how big the pools were. */
    fun report(label: String): String = buildString {
        val all = starts
        append("$label: $all starts (${new.starts} new), mean pool ${if (all == 0) 0 else poolSongs / all} songs\n")
        for ((name, t) in listOf("new songs" to new, "songs heard before" to heard)) {
            append("  $name: in the pool ${percent(t.inPool, t.starts)} of ${t.starts}\n")
            for (o in Origin.entries) {
                if (t.by(o) == 0) continue
                append("    ${o.name}: ${percent(t.by(o), t.starts)}, only it ${percent(t.only(o), t.starts)}\n")
            }
        }
    }

    private fun percent(part: Int, whole: Int): String {
        if (whole == 0) return "-"
        val tenths = (part * 1000L + whole / 2) / whole
        return "${tenths / 10}.${tenths % 10}%"
    }
}
