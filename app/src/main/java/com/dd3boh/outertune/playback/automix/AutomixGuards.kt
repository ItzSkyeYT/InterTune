/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback.automix

import com.dd3boh.outertune.mix.pill.PlainReason

/**
 * Whether one change of song may be mixed at all, from a snapshot of the player and the settings.
 * Pure, so tested; AutomixController takes the snapshot. A change that may not be mixed is the
 * change of today, and the reason goes in the log.
 *
 * The planner asks some of these again (length, album, the same song), as a second guard; these
 * are the ones only the player knows: what comes next, the repeat mode, casting, the speed, and
 * the audio settings under which a held end would not be what is heard.
 *
 * Crossfade plays on the same stage under the same guards: with it on, a change may be made with
 * AutoMix off, and every other refusal stands.
 */
object AutomixGuards {

    /** Shorter than this, on either side, a song is played whole. */
    const val MIN_SONG_MS = 60_000L

    /** One side of a change: a queue item as the player has it. */
    class Song(val id: String, val albumId: String?, val durationMs: Long)

    class Snapshot(
        /** AutoMix's setting for the queue playing. */
        val settingOn: Boolean,
        /** Whether the stage is in the chain for the song playing: it joins a stream only as the stream starts. */
        val stageInChain: Boolean,
        val casting: Boolean,
        val repeatOne: Boolean,
        val current: Song?,
        /** What follows [current], by the timeline with the real repeat and shuffle modes; null at the end of the queue. */
        val next: Song?,
        val speed: Float,
        val pitch: Float,
        val skipSilence: Boolean,
        /**
         * Head tracking, kept for the log's picture of the player but no reason to refuse (his word
         * of 6 Nov 2026, "it should play regardless"). It was refused with the switch alone, so a
         * switch left on with spatial audio off held every change back. The cost, with head
         * tracking really running: the stage sits after spatial audio (withAutomix), so the end it
         * holds carries the head's direction of when it was held, up to the hold's length.
         */
        val headTracking: Boolean,
        val upmix: Boolean,
        /** The experimental Ambience above 0: it delays everything by 21 ms and adds to every drain, so the next song's frames would not be where its opening says. */
        val ambience: Boolean,
        /** The full build's FFmpeg decoders, which the next song's opening is not read with. */
        val ffmpeg: Boolean,
        val sleepTimer: Boolean,
        /** Crossfade's setting (Unreleased.CROSSFADE), which may make a change with AutoMix off. */
        val crossfadeOn: Boolean = false,
        /** Whether either side is a podcast episode (Unreleased.PODCASTS): talk is never blended into music. */
        val episode: Boolean = false,
    )

    /** Why a change may not be mixed: the reason a pill or the queue's line names, and the line for the log. */
    class Refusal(val reason: PlainReason, val log: String)

    /** Why this change may not be mixed, or null when it may. */
    fun whyNot(s: Snapshot): String? = refusal(s)?.log

    /** Why this change may not be mixed, as a reason for the screen and a line for the log, or null when it may. */
    fun refusal(s: Snapshot): Refusal? {
        val current = s.current
        val next = s.next
        fun no(reason: PlainReason, log: String) = Refusal(reason, log)
        return when {
            // Never on a screen: with AutoMix off nothing is said about the next change.
            !s.settingOn && !s.crossfadeOn -> no(PlainReason.YOUR_CHOICE, "AutoMix is off")
            s.casting -> no(PlainReason.CASTING, "casting")
            s.episode -> no(PlainReason.NO_FIT, "a podcast episode is on one side")
            current == null -> no(PlainReason.NOT_READY, "nothing is playing")
            s.repeatOne -> no(PlainReason.REPEAT_ONE, "repeat one is on")
            next == null -> no(PlainReason.NO_FIT, "nothing comes next")
            next.id == current.id -> no(PlainReason.SAME_SONG, "the same song comes again")
            sameAlbum(current, next) -> no(PlainReason.RUN_TOGETHER, "the two songs are from one album")
            current.durationMs in 0 until MIN_SONG_MS -> no(PlainReason.SHORT_SONG, "this song is under a minute")
            current.durationMs < 0 -> no(PlainReason.NOT_READY, "this song's length is not known")
            next.durationMs in 0 until MIN_SONG_MS -> no(PlainReason.SHORT_SONG, "the next song is under a minute")
            next.durationMs < 0 -> no(PlainReason.NOT_READY, "the next song's length is not known")
            s.speed != 1f || s.pitch != 1f -> no(PlainReason.SPEED, "the speed or the pitch is not as recorded")
            s.skipSilence -> no(PlainReason.SKIP_SILENCE, "skip silence is on")
            s.upmix -> no(PlainReason.SPATIAL, "the surround upmix is on")
            s.ambience -> no(PlainReason.SPATIAL, "the spatial Ambience is on")
            s.ffmpeg -> no(PlainReason.DECODER, "FFmpeg decodes this build's audio")
            s.sleepTimer -> no(PlainReason.SLEEP_TIMER, "a sleep timer is set")
            !s.stageInChain -> no(PlainReason.FROM_NEXT, "AutoMix was not on yet as this song started")
            else -> null
        }
    }

    /** Two songs of one album run into each other as their album has them. */
    fun sameAlbum(a: Song, b: Song): Boolean {
        val album = a.albumId?.takeIf { it.isNotBlank() } ?: return false
        return album == b.albumId
    }
}
