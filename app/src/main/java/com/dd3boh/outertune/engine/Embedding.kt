/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.recs.embed.CoListening
import com.dd3boh.outertune.recs.embed.RecentContext

/**
 * Track A of the 0.14 engine (experiments/features/recs-engine-014/STEP-EMB.md): what a phone's own song vectors are
 * learned from, read off an [EngineInput], and the last songs a closeness is measured from. Only trial arms read it; the
 * vectors themselves are plain Kotlin in :recs (SongVectors).
 */
object Embedding {
    /**
     * The listens heard well, as the engine counts them (meant to teach, engagement at least
     * [EngineParams.justPlayedEngagement], a like inside a bulk import not counted), oldest first.
     */
    fun heardWell(input: EngineInput, p: EngineParams = EngineParams.DEFAULT): List<ListenRow> {
        // Likes that arrived by the hundred inside a minute are an import, as LibraryStats reads them.
        val byMinute = HashMap<Long, MutableList<String>>()
        for (s in input.songs.values) s.likedAt?.let { byMinute.getOrPut(it / 60_000L) { ArrayList() } += s.id }
        val bulk = byMinute.values.filter { it.size > p.bulkLikeThreshold }.flatten().toHashSet()
        return input.listens.filter { l ->
            l.learn && Signals.engagement(l, input.songs[l.songId]?.likedAt?.takeIf { l.songId !in bulk }, p) >= p.justPlayedEngagement
        }.sortedWith(compareBy<ListenRow> { it.startedAt }.thenBy { it.id })
    }

    /**
     * The graph a listener's vectors are learned from: their sessions heard well (plays up to [window] apart linked, each
     * meeting once), and every related list the phone holds (each song of a list linked to the song it is of, [listWeight]
     * a place; at 0 no list, the sessions alone). [heard] is [heardWell] when the caller has it already.
     */
    fun graph(input: EngineInput, p: EngineParams = EngineParams.DEFAULT, window: Int = 2, listWeight: Double = 1.0,
              heard: List<ListenRow> = heardWell(input, p)): CoListening {
        val b = CoListening.Builder(window, listWeight)
        var session = ArrayList<String>()
        var at: Long? = null
        for (l in heard) {
            if (at != null && l.sessionId != at) { b.session(session); session = ArrayList() }
            session += l.songId
            at = l.sessionId
        }
        if (session.isNotEmpty()) b.session(session)
        // A list place worth nothing leaves the lists out: the listener's own sessions alone, the songs heard.
        if (listWeight > 0) {
            val lists = LinkedHashMap<String, MutableList<String>>()
            for (e in input.edges) lists.getOrPut(e.seedId) { ArrayList() } += e.songId
            for ((seed, songs) in lists) b.list(seed, songs)
        }
        return b.build()
    }

    /** The last [count] distinct songs heard well, newest first, each weighed 1 / (1 + songs heard since): what closeness is to. */
    fun recent(heard: List<ListenRow>, count: Int): List<Pair<String, Double>> =
        RecentContext.of(heard.asReversed().asSequence().map { it.songId }.asIterable(), count)
}
