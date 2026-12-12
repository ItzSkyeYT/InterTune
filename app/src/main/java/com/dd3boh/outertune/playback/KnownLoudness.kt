/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

/**
 * The stored loudness of the songs about to play and just played, in memory, so that a song's
 * level is set the moment it starts (MusicService.levelAtSongStart). The database cannot be asked
 * on the main thread, and its answer came a moment into the song: the song's opening played at the
 * level of the song before, then stepped to its own. Fed wherever a song's loudness passes: the
 * stream's answer, the row of the song playing, and the row of the song that comes next.
 *
 * As the row does (DatabaseDao.upsertFormatKeepingLoudness), it never forgets a loudness for want
 * of one: no value, or a value outside the band Normalization takes, leaves what it had. Any thread.
 */
class KnownLoudness(private val capacity: Int = CAPACITY) {

    /** Kept in the order last used, the oldest let go past [capacity]. */
    private val loudness = object : LinkedHashMap<String, Double>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Double>?): Boolean = size > capacity
    }

    /** Keeps [loudnessDb] for [id], when it is a loudness at all. */
    @Synchronized
    fun remember(id: String, loudnessDb: Double?) {
        if (loudnessDb == null || !loudnessDb.isFinite() || loudnessDb !in -60.0..40.0) return
        loudness[id] = loudnessDb
    }

    /** The loudness kept for [id], null when none is. */
    @Synchronized
    operator fun get(id: String): Double? = loudness[id]

    @Synchronized
    operator fun contains(id: String): Boolean = loudness.containsKey(id)

    companion object {
        /** Far more songs than a queue has around the one playing, in a few kilobytes. */
        const val CAPACITY = 256
    }
}
