/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

/**
 * When a song's loudness lookup may ask one more client (YTPlayerUtils.loudnessFor). No Android and
 * no clock of its own, so it is tested: LoudnessRepair asks it with the time and waits as it says.
 *
 * WHY. The repair asks VISIONOS about each song, one after the other with a gap between songs
 * (LoudnessRepair.REQUEST_GAP_MS). When VISIONOS gives no loudness, up to three more clients are
 * asked about the same song. Unpaced, a batch of a few hundred songs on a day VISIONOS turns them
 * away would be hundreds more requests a minute: the very thing that gets a network refused.
 *
 * So a song's first request goes as it always did, and each extra one:
 *  - waits until [gapMs] after the request before it went;
 *  - goes only while fewer than [perMinute] extra ones went in the last minute, and waits otherwise;
 *  - goes only while this run has asked fewer than [perRun] extra ones: after that the run asks
 *    VISIONOS alone, and a song it cannot answer is asked again at the next run;
 *  - never goes while YouTube is refusing this network (Throttle): it refuses by address, not by
 *    client, so one more client would be one more refusal.
 */
class LoudnessPacing(
    private val gapMs: Long = GAP_MS,
    private val perMinute: Int = PER_MINUTE,
    private val perRun: Int = PER_RUN,
) {

    sealed interface Turn {
        /** It goes now, and is counted. */
        data object Go : Turn

        /** Ask again in [ms]. */
        data class Wait(val ms: Long) : Turn

        /** No extra client: the song's lookup ends with what it has. */
        data object Stop : Turn
    }

    /** When the last request went, a song's first ones included. */
    private var lastAt: Long? = null

    /** When each extra request of the last minute went, oldest first. */
    private val extraTimes = ArrayDeque<Long>()

    private var extras = 0

    /** The extra requests this run has made, for the repair's log. */
    val extrasThisRun: Int
        @Synchronized get() = extras

    /** A new run of the repair: its extra requests are counted from none. The last minute's still count. */
    @Synchronized
    fun newRun() {
        extras = 0
    }

    /**
     * Whether a request may go at [nowMs]: [extra] for any client after a song's first, [refused]
     * while YouTube is refusing this network. A song's first request always goes.
     */
    @Synchronized
    fun turn(nowMs: Long, extra: Boolean, refused: Boolean): Turn {
        if (extra) {
            if (refused || extras >= perRun) return Turn.Stop
            while (extraTimes.isNotEmpty() && extraTimes.first() <= nowMs - MINUTE_MS) extraTimes.removeAt(0)
            val afterGap = lastAt?.let { it + gapMs - nowMs } ?: 0L
            val afterMinute = if (extraTimes.size >= perMinute) extraTimes.first() + MINUTE_MS - nowMs else 0L
            val wait = maxOf(afterGap, afterMinute)
            if (wait > 0L) return Turn.Wait(wait)
            extraTimes.addLast(nowMs)
            extras++
        }
        lastAt = nowMs
        return Turn.Go
    }

    companion object {
        /** A second from the request before: about three times the repair's own gap between songs. */
        const val GAP_MS = 1_000L

        /**
         * Extra requests in any minute. VISIONOS alone is asked at most about twice a second, so
         * this keeps what the extra clients add to a small part of that, however many songs
         * VISIONOS turns away.
         */
        const val PER_MINUTE = 15

        /** Extra requests in one run: enough for a run of a few hundred songs in which VISIONOS turns away one in ten. */
        const val PER_RUN = 150

        const val MINUTE_MS = 60_000L
    }
}
