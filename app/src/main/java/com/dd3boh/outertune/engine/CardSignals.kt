/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import java.util.Locale

/**
 * What the 0.14 engine would have known of a card Home shows, kept with its impression (impression.signals) by 0.13.5's
 * recorder so that 0.14 learns from its first day with weeks of cards behind it. Nothing reads it on the 0.13 line.
 *
 * Two things, each as the 0.14 line works it out (experiments/features/recs-engine-014):
 * - the new Auto's ranker signals ([FamiliarRanker.signals]), the eighteen numbers its familiar songs are ordered by,
 *   for a song of the ranker's pool; none for any other song, which the ranker never scores;
 * - step 4's vote ([vote], RecentReferrers on the 0.14 line, to the bit): the songs heard well whose related lists name
 *   the card's song, each by 1 / (1 + the songs heard well since it was last heard), squashed into [0, 1). For every
 *   card, heard or not: the 0.14 engine lifts only new songs by it, and what it learns can tell them apart.
 *
 * Written as text, version first, so a later version can add to it and still read this one:
 * `1|<the 18 signals, four decimals, comma separated, or nothing>|<the vote, four decimals>`. About 140 characters
 * with the ranker's signals, 10 without.
 */
object CardSignals {
    const val VERSION = 1

    /** One card's signals, read back: [ranker] null for a song outside the ranker's pool. */
    class Read(val ranker: DoubleArray?, val vote: Double)

    fun encode(ranker: DoubleArray?, vote: Double): String = buildString {
        append(VERSION).append('|')
        ranker?.joinTo(this, ",") { four(it) }
        append('|').append(four(vote))
    }

    /** [text] as [encode] wrote it, or null for anything else (a later version this one cannot read included). */
    fun decode(text: String?): Read? {
        val parts = text?.split('|') ?: return null
        if (parts.size != 3 || parts[0] != VERSION.toString()) return null
        val ranker = if (parts[1].isEmpty()) null else parts[1].split(',').map { it.toDoubleOrNull() ?: return null }.toDoubleArray()
        if (ranker != null && ranker.size != FamiliarRanker.SIGNALS) return null
        return Read(ranker, parts[2].toDoubleOrNull() ?: return null)
    }

    /**
     * For each of [ids], from [input] as Home holds it for its builds: [ids]' songs' signals, encoded. Reads the whole
     * listen log twice (the ranker's fold and the songs heard well, newest first) and every edge once, keeping only the
     * edges that name one of [ids]: tens of milliseconds on a library used for months, off the main thread.
     */
    fun of(input: EngineInput, ids: Collection<String>, p: EngineParams = EngineParams.DEFAULT): Map<String, String> {
        if (ids.isEmpty()) return emptyMap()
        val ranker = FamiliarRanker.signals(input, p)
        // As the 0.14 line's EngineRow reads the songs heard well for its vote: what is not to learn from left out, and
        // likes stamped by the hundred (an import) not taken for when a song was heard.
        val bulk = LibraryStats(input, p).bulkLikeSongIds
        val heard = since(
            input.listens.filter { l ->
                l.learn && Signals.engagement(l, input.songs[l.songId]?.likedAt?.takeIf { l.songId !in bulk }, p) >= p.justPlayedEngagement
            }.sortedByDescending { it.startedAt }.map { it.songId }
        )
        val wanted = ids.toHashSet()
        val referrers = HashMap<String, MutableList<String>>()
        for (e in input.edges) if (e.songId in wanted) referrers.getOrPut(e.songId) { ArrayList() }.add(e.seedId)
        return wanted.associateWith { id -> encode(ranker[id], vote(referrers[id].orEmpty(), heard)) }
    }

    /**
     * Each song's distance from now: how many other songs were heard after its last listen, 0 for the song heard last.
     * [newestFirst] is the songs heard, newest first; a song in it twice keeps its newest place. RecentReferrers.since.
     */
    fun since(newestFirst: Iterable<String>): Map<String, Int> {
        val out = HashMap<String, Int>()
        for (id in newestFirst) if (id !in out) out[id] = out.size
        return out
    }

    /**
     * The vote of the songs in [referrers] for the song they name, in [0, 1): each one heard counts 1 / (1 + its
     * distance in [since]), once however often it names it; a song never heard counts nothing. RecentReferrers.vote.
     */
    fun vote(referrers: Iterable<String>, since: Map<String, Int>): Double {
        var v = 0.0
        val counted = HashSet<String>()
        for (r in referrers) {
            val d = since[r] ?: continue
            if (counted.add(r)) v += 1.0 / (1 + d)
        }
        return v / (1 + v)
    }

    private fun four(x: Double): String = String.format(Locale.ROOT, "%.4f", x)
}
