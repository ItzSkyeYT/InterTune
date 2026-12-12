/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

/**
 * Play it again (Unreleased.UPDATE_FIRST, DESIGN.md part (a) step 6), for a playback report kept before an update: the
 * same song from just before where it failed, and what that comes to. The same error code and HTTP status: it still fails,
 * and Report a problem opens with both errors. 15 s past the point where it failed: it plays now, nothing is sent, and the
 * kept report goes. Kept apart from the player so the rules are tested without a phone; Home's card plays and looks.
 */
object PlayItAgain {
    /** How far before the point where it failed the song starts again: just before, so the point comes soon. */
    const val BEFORE_MS = 5_000L

    /** How far past that point it has to play to count as playing now. */
    const val PAST_MS = 15_000L

    /** How long the song may take to start before the check gives up: no answer, no song, a listening room in the way. */
    const val START_MS = 30_000L

    /** How often the player is looked at. */
    const val LOOK_MS = 500L

    /** A song's end, this close: a failure near the end needs the song to end, not 15 s more than it has. */
    private const val END_MS = 2_000L

    /** The song to play again ([songId]), where it failed ([failedAtMs]), and its error ([UpdateFirst.playbackSignature]). */
    data class Plan(val songId: String, val failedAtMs: Long, val signature: String) {
        /** Where it starts: just before the point, or the top. */
        val startMs: Long get() = (failedAtMs - BEFORE_MS).coerceAtLeast(0)

        /** Where it counts as playing now: 15 s past the point, or the song's end when that comes first. */
        fun playsAt(durationMs: Long?): Long {
            val past = failedAtMs + PAST_MS
            return if (durationMs != null && durationMs > 0 && past > durationMs - END_MS) maxOf(failedAtMs, durationMs - END_MS) else past
        }
    }

    /** What a kept report plays again: a playback report whose log names its song ([UpdateFirst.replayable]), or null. */
    fun planOf(report: WaitingReport): Plan? =
        if (!UpdateFirst.replayable(report)) null else Plan(report.songId!!, (report.atMs ?: 0L).coerceAtLeast(0), report.signature)

    enum class Verdict {
        /** Not yet: it is loading, playing toward the point, or being tried again by the player. */
        WAIT,

        /** The same error code and HTTP status as before the update. */
        STILL_FAILS,

        /** 15 s past the point, or to the song's end when that comes first, without an error. */
        PLAYS_NOW,

        /** Another error: not the one kept, so nothing is said; the question stays on Home. */
        OTHER_ERROR,

        /** Left before the point (another song played, or it never started): the question stays on Home. */
        LEFT,
    }

    /**
     * One play again, looked at every [LOOK_MS] ([see]), with the errors the player meets told as they come ([failed]).
     * A position or an error from before it began is no answer: it counts only once the song was seen before the point.
     */
    class Watch(private val plan: Plan) {
        private var started = false
        private var durationMs: Long? = null

        /** The last error on the song that the player has not got past: the answer if it skips on to another song. */
        private var failedWith: String? = null

        /** The player met an error ([signature]) while this song played: skip on error may move on before the next look. */
        fun failed(signature: String) {
            if (started) failedWith = signature
        }

        /**
         * One look: the [song] the player holds, its [positionMs] and [duration], the error it stands on now ([error], from
         * after the play began) and whether it is [paused], as the player is once it stops on an error. [sinceMs]: since
         * the play began.
         */
        fun see(song: String?, positionMs: Long, duration: Long?, error: String?, paused: Boolean, sinceMs: Long): Verdict {
            if (song == plan.songId) {
                if (duration != null && duration > 0) durationMs = duration
                if (!started && positionMs < plan.playsAt(durationMs)) started = true
                if (!started) return waitOrLeave(sinceMs)
                if (error != null) {
                    failedWith = error
                    // Stopped on it, as it stopped before the update. Still playing: a quiet retry or a wait for the network.
                    return if (paused) judge(error) else Verdict.WAIT
                }
                failedWith = null
                return if (positionMs >= plan.playsAt(durationMs)) Verdict.PLAYS_NOW else Verdict.WAIT
            }
            if (!started) return waitOrLeave(sinceMs)
            // Another song now, the point not reached: skipped past its error (skip on error), or another one picked.
            return failedWith?.let(::judge) ?: Verdict.LEFT
        }

        private fun judge(error: String) = if (error == plan.signature) Verdict.STILL_FAILS else Verdict.OTHER_ERROR

        private fun waitOrLeave(sinceMs: Long) = if (sinceMs > START_MS) Verdict.LEFT else Verdict.WAIT
    }
}
