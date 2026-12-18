/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

/**
 * One mood per row, softly (his 17 Dec 2026: "it just feels cluttered and doesn't match my moods";
 * experiments/features/recs-think-1217/PLAN.md, step 4, thought through with Kimi). The learned order scores every
 * candidate on how the listener behaves and nothing in it says what the music sounds like, so a row of twenty could come
 * from ten moods. The run lifts the candidates it points to: one its songs' related lists name, or one by an artist of
 * the run. The run is what the listener chose in the session under way: started by them or inside something they chose
 * (an album, a playlist), not a radio's autoplay, heard rather than skipped, never a song someone else put on in a room,
 * within [Features.RUN_WINDOW_MS], at most [RUN_SONGS] songs with a song's versions counted once. A nudge, never a filter
 * or a sort: the model's own scores lie about 0.47 apart between the 20th and the 60th candidate and 0.01 to 0.03 between
 * neighbours at the cut (Kimi's reading of the shipped model, KIMI-ROUND3.md), so [WEIGHT_NEW] moves cards near the cut
 * and leaves the rest. No run, no lift: the row is today's. Plain Kotlin, for the JVM tests.
 */
object MoodRun {
    /** The newest songs of the run, a song's versions counted once. */
    const val RUN_SONGS = 5

    /** What a new candidate fully in the run gains, in the units of the model's score. */
    const val WEIGHT_NEW = 0.2

    /** What a familiar one gains: half, since repeat listening is the stronger evidence for Familiar first's cards. */
    const val WEIGHT_FAMILIAR = 0.1

    /** The run's version groups, its songs and their artists. */
    class Run(val groups: Set<String>, val songs: Set<String>, val artists: Set<String>)

    /** The run at [EngineInput.now] under [p]; null when nothing was chosen and heard in the window, and then no mood. */
    fun of(input: EngineInput, groups: VersionGroups, p: EngineParams = EngineParams.DEFAULT): Run? {
        val chosen = input.listens.asSequence()
            .filter { it.learn && it.startedAt >= input.now - Features.RUN_WINDOW_MS && it.startedAt <= input.now }
            .filter { it.autoplayDepth == 0 || Signals.insideChosenContainer(it.origin) }
            .filter { Signals.engagement(it, input.songs[it.songId]?.likedAt, p) >= p.justPlayedEngagement }
            .sortedByDescending { it.startedAt }
            .toList()
        val session = chosen.firstOrNull()?.sessionId ?: return null
        val runGroups = LinkedHashSet<String>()
        val songs = HashSet<String>()
        for (l in chosen) {
            if (l.sessionId != session) continue
            val g = groups.groupOf(l.songId)
            if (g !in runGroups && runGroups.size >= RUN_SONGS) continue
            runGroups += g
            songs += l.songId
        }
        return Run(runGroups, songs, songs.mapNotNullTo(HashSet()) { input.songs[it]?.artistId })
    }

    /** How many of [run]'s songs, a song's versions counted once, name each song in their related lists ([bySeed]). */
    fun named(run: Run, bySeed: Map<String, List<Edge>>, groups: VersionGroups): Map<String, Int> {
        val byGroup = HashMap<String, HashSet<String>>()
        for (song in run.songs) byGroup.getOrPut(groups.groupOf(song)) { HashSet() }.addAll(bySeed[song].orEmpty().map { it.songId })
        val out = HashMap<String, Int>()
        for (named in byGroup.values) for (id in named) out[id] = (out[id] ?: 0) + 1
        return out
    }

    /**
     * From 0 to 1, how far a song ([group] its version group) sits in [run]'s mood: named by two of its songs (by one, a
     * half), or by one of its artists. Nothing for a song of the run itself or a version of one.
     */
    fun fit(songId: String, group: String, artistId: String?, run: Run, named: Map<String, Int>): Double {
        if (group in run.groups) return 0.0
        val byLists = minOf(1.0, (named[songId] ?: 0) / 2.0)
        val byArtist = if (artistId != null && artistId in run.artists) 0.6 else 0.0
        return maxOf(byLists, byArtist)
    }

    /** What a candidate's score gains at [fit]: new at [WEIGHT_NEW], familiar at [WEIGHT_FAMILIAR]. */
    fun lift(isNew: Boolean, fit: Double): Double = (if (isNew) WEIGHT_NEW else WEIGHT_FAMILIAR) * fit
}
