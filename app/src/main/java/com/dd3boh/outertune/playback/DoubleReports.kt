/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import kotlin.math.abs

/**
 * A report of media3's play-time counter that repeats one it has just made, told apart from the report of another play.
 *
 * The counter (PlaybackStatsListener, 1.8.0) reports by session, not by play, and its session manager
 * (DefaultPlaybackSessionManager) can hold two sessions for one play, as when one has the play's window sequence number
 * and the other none, which it keeps "until we know more". A session counts every moment the player plays from the time it
 * was first the current one, so two made current before the song sounded carry the same time heard, and the change that
 * leaves the song can finish both. Seen on 17 Dec 2026 in three walks of three, a listening room's song reached by the
 * room's seek: the same ratio twice, 8 to 30 ms apart. The first report closes the play. The second found no play left in
 * the book and wrote a whole row of its own, counted: an event, a play count, a scrobble to Last.fm and ListenBrainz and a
 * ping to YouTube's history, for one listen.
 *
 * A report of a song within [WINDOW_MS] of the last one of that song, with the same time heard give or take
 * [TOLERANCE_MS], is that second report: another play of the song could not have been heard that long in the time between
 * them. Reports with no time heard are never one (see PlayBook.takeUnplayed). Main thread, where the counter calls back,
 * in the order it finishes its sessions.
 */
class DoubleReports {
    private class Report(val playedMs: Long, val at: Long)

    private val recent = HashMap<String, Report>()

    /**
     * Whether the report of [id], [playedMs] heard, coming at [at] by SystemClock.elapsedRealtime, repeats the last one
     * of that song. A report that does not is kept to be compared with.
     */
    @Synchronized
    fun repeats(id: String, playedMs: Long, at: Long): Boolean {
        if (playedMs <= 0L) return false
        recent.values.removeAll { at - it.at !in 0..WINDOW_MS }
        val last = recent[id]
        if (last != null && abs(playedMs - last.playedMs) <= TOLERANCE_MS) return true
        recent[id] = Report(playedMs, at)
        return false
    }

    companion object {
        /** How long after a song's report a repeat of it can come: the two sessions are finished in one go. */
        const val WINDOW_MS = 1_000L

        /** How far apart the two sessions' times may be: each is stamped by the events it took, milliseconds apart. */
        const val TOLERANCE_MS = 250L
    }
}
