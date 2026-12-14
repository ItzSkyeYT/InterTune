/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * Wake up to music (#435): the sleep timer stops the music, and at the wake time the queue starts again where it
 * stopped, so you wake to music instead of an alarm and silence.
 *
 * The switch stays on (his choice of 13 Dec 2026): every time the sleep timer stops the music while it is on, a
 * wake-up is armed for the next wake time after the stop. Music put on by hand before then disarms it, since whoever
 * put it on is awake (ScheduledSleep's rule). The alarm that fires checks that it is the wake-up armed, and not one
 * from a phone that was off at the wake time: music never starts hours after the time it was meant for.
 *
 * The rules that need no Android are here, where they are tested; the alarm, the service and the sheet use them.
 */
object WakeUp {
    /** 07:00, in minutes after midnight. */
    const val DEFAULT_TIME = 7 * 60

    /** Stored when nothing is armed. */
    const val NONE = -1L

    /**
     * How late an alarm may go off and still start the music. An exact alarm is on time, so this only covers a phone
     * that was off or restarting at the wake time: a quarter of an hour late is still waking up, noon is not.
     */
    const val LATE_MS = 15 * 60_000L

    /**
     * How early an alarm may go off and still start the music. Earlier than this means the clock was put forward in
     * the night: it is armed again for the time it was meant for.
     */
    const val EARLY_MS = 60_000L

    /** The wake time as stored, kept to a time of day. */
    fun timeOf(stored: Int?): Int = Math.floorMod(stored ?: DEFAULT_TIME, 24 * 60)

    /**
     * The first wake time after [stoppedAt]. Worked out on the zoned clock, so that on a night the clocks change the
     * music comes back at 07:00 on the clock face, and on the day 07:00 does not exist (never, in practice) at the
     * time the zone gives instead.
     */
    fun nextWake(stoppedAt: ZonedDateTime, wakeMinute: Int): ZonedDateTime {
        val m = timeOf(wakeMinute)
        val at = LocalTime.of(m / 60, m % 60)
        val today = stoppedAt.toLocalDate().atTime(at).atZone(stoppedAt.zone)
        return if (today.isAfter(stoppedAt)) today else stoppedAt.toLocalDate().plusDays(1).atTime(at).atZone(stoppedAt.zone)
    }

    /** What an alarm going off at [nowMs] does. */
    enum class Verdict {
        /** The switch was turned off since: nothing plays. */
        OFF,

        /** Nothing is armed, or another wake-up was armed since: nothing plays. */
        NOT_ARMED,

        /** It went off well before the armed time (the clock moved): the alarm is set again for that time. */
        EARLY,

        /** It went off long after the armed time (the phone was off): nothing plays, and the wake-up is dropped. */
        LATE,

        /** On time: the queue starts again where it stopped. */
        PLAY,
    }

    fun onAlarm(armedMs: Long, alarmMs: Long, nowMs: Long, switchOn: Boolean): Verdict = when {
        !switchOn -> Verdict.OFF
        armedMs == NONE || armedMs != alarmMs -> Verdict.NOT_ARMED
        nowMs < armedMs - EARLY_MS -> Verdict.EARLY
        nowMs > armedMs + LATE_MS -> Verdict.LATE
        else -> Verdict.PLAY
    }

    /**
     * Whether music that starts at [nowMs] disarms the wake-up armed for [armedMs]: music put on by hand before the
     * wake time. The wake-up's own start finds nothing armed: the alarm clears it first ([WakeUpReceiver]).
     */
    fun disarmedBy(armedMs: Long, nowMs: Long): Boolean = armedMs != NONE && nowMs < armedMs - EARLY_MS

    /** How long the music takes to come up to its own volume. */
    const val FADE_IN_MS = 60_000L

    /** How long the music has to start before the person is told that it has not (his choice: a notification, no alarm sound). */
    const val START_WITHIN_MS = 45_000L

    /** How long the song it stopped in has to start by itself before a song on the phone is tried instead, with no internet. */
    const val OFFLINE_AFTER_MS = 8_000L

    /**
     * Where the queue goes on with no internet (his word of 14 Dec 2026: "if no internet try to skip to a cached/downloaded
     * song"): the place, in the order the queue plays, of the song it stopped in ([at]) when that one is [onPhone], else of
     * the next one after it that is, and the songs before it last: those have been heard, so they are the likeliest to be
     * kept whole. Null when no song of the queue plays from the phone.
     */
    fun offlineStart(onPhone: List<Boolean>, at: Int): Int? {
        val from = at.coerceIn(0, onPhone.size)
        return (from until onPhone.size).firstOrNull { onPhone[it] } ?: (0 until from).firstOrNull { onPhone[it] }
    }

    /**
     * The volume's factor [elapsedMs] into the wake-up's music: the sleep timer's fade the other way round, from nothing
     * to the volume as it is set.
     */
    fun fadeIn(elapsedMs: Long): Float = SleepTimerRules.fadeFactor(elapsedMs.coerceIn(0L, FADE_IN_MS), FADE_IN_MS)

    /** What a phone that has just started does with the wake-up armed for [armedMs]: set it again, or drop it. */
    fun atBoot(armedMs: Long, nowMs: Long, switchOn: Boolean): Boolean =
        switchOn && armedMs != NONE && nowMs <= armedMs + LATE_MS
}
