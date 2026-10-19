/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wearlink

/**
 * The protocol's version, which alone decides whether a phone and a watch can talk: the two apps'
 * own versions do not, so either can be updated without the other as long as they share one.
 */
object Protocol {
    /** The newest version this build speaks. Raised only when a meaning changes. */
    const val NEWEST = 1

    /** The oldest version this build still speaks. */
    const val OLDEST = 1

    fun hello(role: Role, appVersion: String, device: String) = Hello(role, OLDEST, NEWEST, appVersion, device)
}

sealed interface Agreement {
    /** Both speak [version], the newest version they share. */
    data class Speak(val version: Int) : Agreement

    /** No version in common, and [update] is the side that is behind: the one to update. */
    data class NoCommonVersion(val update: Role) : Agreement
}

/** What two sides that sent [ours] and [theirs] can speak. */
fun agree(ours: Hello, theirs: Hello): Agreement {
    val newest = minOf(ours.highest, theirs.highest)
    val oldest = maxOf(ours.lowest, theirs.lowest)
    if (newest >= oldest) return Agreement.Speak(newest)
    // With nothing in common, one side's newest is older than the other's oldest: that side is behind.
    return Agreement.NoCommonVersion(if (ours.highest < theirs.lowest) ours.role else theirs.role)
}
