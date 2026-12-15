/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.home

import com.dd3boh.outertune.constants.SimilarSource
import com.dd3boh.outertune.engine.BuiltRow
import com.dd3boh.outertune.engine.Edge
import com.dd3boh.outertune.engine.EngineInput
import com.dd3boh.outertune.engine.EngineInputKeeper
import com.dd3boh.outertune.engine.HeardSet
import com.dd3boh.outertune.engine.Lean
import com.dd3boh.outertune.engine.Weights

/**
 * The next pull's Quick picks, built ahead (Unreleased.HOME_PIPELINE, 12 Dec 2026, his "refreshing to get new songs in
 * quick picks IS TOO SLOW"): once Quick picks' row is in, a start's or a pull's, and Home has settled, the engine builds
 * the row the next pull would build, from the same input and by the same rule (the engine's last row sits the build out,
 * its seeds damped), so the next pull shows it at once. It stands only while nothing that row is built from has changed:
 * the engine's last row, the chip, the lean, Familiarity, Adventurousness, where similar songs come from, the seeds turned
 * down, and the input (a song played or liked, a list fetched, a song turned down); and only in the part of the day it
 * was built for, for [MAX_AGE_MS] at most (a review of 12 Dec 2026: a pull took rows built hours before). Otherwise the
 * pull builds as it always did.
 */
object NextRow {
    /**
     * How long a row built ahead may wait for its pull: the seeds of the last three hours, which a build damps
     * (EngineInputKeeper.PAST_SEEDS_MS), are another set past that.
     */
    const val MAX_AGE_MS = EngineInputKeeper.PAST_SEEDS_MS

    /** What a build is made under, beside its input. */
    data class Under(
        val chip: Int,
        val lean: Lean,
        val familiarity: Int,
        val dial: Int,
        val mode: SimilarSource,
        val notSeeds: Set<String>,
    )

    /**
     * What a build's input held: the songs, the lists, the exclusions and the version links by what they hold (their
     * hash: a list rebuilt equal is the same, one changed in place is not; a review of 12 Dec 2026, where identity had
     * stood in for both), the listens by their number and the last one, and the part of the day the row is built for
     * (dayPartBucket) with the clock's offset from UTC.
     */
    data class Stamp(
        val songs: Int,
        val edges: Int,
        val listens: Int,
        val lastListen: List<Long>?,
        val exclusions: Int,
        val links: Int,
        val bucket: Int,
        val tzOffsetMin: Int,
    )

    /**
     * A row built ahead, with what its build read of the listener: put in place of the build's own when it is taken. What
     * the listener knew ([heard]) is not kept across processes (NextRowFile): null, whatever needs it reads it again.
     */
    class Built(val row: BuiltRow, val heard: HeardSet?, val weights: Weights)

    fun stampOf(input: EngineInput): Stamp = Stamp(
        songs = input.songs.hashCode(),
        edges = listsHash(input.edges),
        listens = input.listens.size,
        lastListen = input.listens.lastOrNull()?.let { listOf(it.id, it.endReason.toLong(), it.startedAt) },
        exclusions = input.exclusions.hashCode(),
        links = input.versionLinks.hashCode(),
        bucket = input.bucket,
        tzOffsetMin = input.tzOffsetMin,
    )

    /**
     * The lists' hash for the stamp: each seed's list by what it holds and in its order, the seeds in any order. A kept
     * input brought up to date puts a list fetched again after the others (EngineInputKeeper), so the same lists come in
     * another order of seeds after another history of updates, a new process's among them (NextRowFile); the order of the
     * seeds is not part of what the input is (EngineInputKeeper's rule), and must not let go of a row built ahead.
     */
    fun listsHash(edges: List<Edge>): Int {
        var sum = 0
        var list = 0
        var seed: String? = null
        for (e in edges) {
            if (e.seedId != seed) {
                sum += list
                seed = e.seedId
                list = e.seedId.hashCode()
            }
            list = 31 * list + e.hashCode()
        }
        return sum + list
    }

    /**
     * Whether a row built ahead after [builtAfter], under [builtUnder], from an input stamped [builtStamp], is the row a
     * pull would build now: [standing] on screen, under [under], from an input stamped [stamp], its input read [age]
     * milliseconds before the pull's. A part not known yet (null: the build has not read it) does not stand.
     */
    fun stands(builtAfter: BuiltRow, standing: BuiltRow?, builtUnder: Under?, under: Under, builtStamp: Stamp?, stamp: Stamp, age: Long): Boolean =
        builtAfter === standing && builtUnder == under && builtStamp == stamp && young(age)

    /** Whether a build under way can still stand: what it has read so far is what the pull has now. */
    fun mayStand(builtAfter: BuiltRow, standing: BuiltRow?, builtUnder: Under?, under: Under, builtStamp: Stamp?, stamp: Stamp, age: Long): Boolean =
        builtAfter === standing && (builtUnder == null || builtUnder == under) && (builtStamp == null || builtStamp == stamp) && young(age)

    /** Under [MAX_AGE_MS], and not from a clock set back since. */
    private fun young(age: Long) = age in 0 until MAX_AGE_MS
}
