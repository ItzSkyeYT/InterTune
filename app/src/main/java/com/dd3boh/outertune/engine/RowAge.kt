/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

/**
 * How old a row of Home's is when it is shown again. Every showing is logged as a build of its own (HomeViewModel's
 * quickPicksShown and discoverShown), so the newest build of a row shown at every start was always minutes old: its
 * age, and on Balanced the listens since it, started again each time, and a row stood for days (17 Dec 2026, his "the
 * same cards every time"; found with Kimi). A row's age is its first showing's: the oldest build of the newest run of
 * builds that hold the same songs. Plain Kotlin, so the JVM tests cover it.
 */
object RowAge {
    /** How many of a row's latest builds are looked through: past this many showings, no rule keeps a row anyway. */
    const val LOOK_BACK = 50

    /**
     * The build that [newestFirst]'s first one was first shown in: walking back while each build holds the same songs
     * ([songsOf]), the oldest of them. The first itself when its songs are not known, and null when there is none.
     */
    fun <T> firstShowing(newestFirst: List<T>, songsOf: (T) -> List<String>?): T? {
        val newest = newestFirst.firstOrNull() ?: return null
        val songs = songsOf(newest)?.takeIf { it.isNotEmpty() } ?: return newest
        var first: T = newest
        for (build in newestFirst.drop(1)) {
            if (songsOf(build) != songs) break
            first = build
        }
        return first
    }
}
