/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow

/**
 * How the levelling of the song playing moves to a loudness that comes once the song is heard. No
 * Android in here, so it is tested; MusicService steps its factor with it.
 *
 * A song's own level is set at once: as it starts (levelAtSongStart), or as its row is read, and
 * while nothing of it is coming out. A loudness can come later than that: a stream fetched again
 * partway into the song, or a download, writes its row anew, with the first loudness it has or
 * with another client's figure. It used to move the volume in one step, up to 13 dB from the level
 * assumed while a song's loudness is unknown to a quiet song's own: a jump under the listener.
 * Ignoring it instead, past the song's opening, left the song at the assumed level for the whole
 * of its first play. So the level ramps there, over [RAMP_MS].
 *
 * The ramp is even in decibels, so each step is heard as the same size, and eased at both ends (a
 * raised cosine), so the change starts and settles without a corner.
 */
object LoudnessRamp {

    /** How long a ramp takes: short enough that the song soon plays at its own level, long enough not to be heard as a step. */
    const val RAMP_MS = 2_000L

    /** How often the factor moves during a ramp: the fade's tick, about 25 steps a second. */
    const val TICK_MS = TransitionFadeEnvelope.TICK_MS

    /**
     * How far into a song a new loudness still sets its level at once. Within the first half second
     * the song is still starting; past it, it is heard.
     */
    const val HEARD_FROM_MS = 500L

    /**
     * Whether a new level for the song playing ramps rather than being set at once: only for
     * [sameSong] (the song the level was last set for, normalisation on or off as it was then),
     * while it is [playing] and [positionMs] into it is past [HEARD_FROM_MS]. A new song starts at
     * its own level, the switch just turned is wanted at once, and while nothing comes out a step
     * is not heard.
     */
    fun ramps(sameSong: Boolean, playing: Boolean, positionMs: Long): Boolean =
        sameSong && playing && positionMs >= HEARD_FROM_MS

    /** The factor [elapsedMs] into a ramp from [from] to [to]: [to] exactly once [rampMs] have gone by. */
    fun factorAt(from: Float, to: Float, elapsedMs: Long, rampMs: Long = RAMP_MS): Float {
        if (from == to || rampMs <= 0L || elapsedMs >= rampMs) return to
        if (elapsedMs <= 0L) return from
        val eased = (1 - cos(PI * elapsedMs / rampMs)) / 2
        // Normalisation never gives a factor of 0, so the way in decibels is the one taken: the
        // straight line is there only so that a 0 at either end cannot divide by zero.
        return if (from > 0f && to > 0f) (from * (to.toDouble() / from).pow(eased)).toFloat()
        else (from + (to - from) * eased).toFloat()
    }

    /** How long until the next step, [elapsedMs] into a ramp of [rampMs]; null once it is over. */
    fun nextStepMs(elapsedMs: Long, rampMs: Long = RAMP_MS): Long? =
        if (elapsedMs >= rampMs) null else min(TICK_MS, rampMs - elapsedMs)
}
