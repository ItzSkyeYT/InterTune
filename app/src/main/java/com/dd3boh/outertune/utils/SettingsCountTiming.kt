/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.IsoFields
import java.time.temporal.TemporalAdjusters
import kotlin.random.Random

/**
 * When the weekly settings count goes (SettingsCount says what it is).
 *
 * Once a week at most: one report in each week, the week as the counter files it (UTC, Monday to
 * Sunday), never two closer than [APART]. At a random moment of the week, picked on the phone, so
 * that it goes on its own and not when the app is opened.
 *
 * And never near the daily count, which carries the install's name of the month: the two are kept
 * apart so that nothing can join them, the time they arrive included. A report goes [GAP] after the
 * last daily count at least; the daily count, which goes once a local day at the first opening of the
 * app (ActiveCount), keeps the same distance after a report ([nearReport]). Until 0.13.5's release
 * scan (7 Dec 2026) a report also waited for the day's count and for [GAP] before midnight: a phone
 * first opened in the evening never sent, and one not opened was woken every few hours. With the
 * daily count off there is nothing to keep away from.
 *
 * No Android in here, so it is tested (SettingsCountTimingTest).
 */
object SettingsCountTiming {
    const val HOUR = 3_600_000L
    const val DAY = 24 * HOUR
    const val WEEK = 7 * DAY

    /** How far a report keeps from the daily count, before it and after it. */
    const val GAP = 2 * HOUR

    /** The least time between two reports, a week's turn included. */
    const val APART = 3 * DAY

    /** The week [millis] is in, as the counter files reports: "2026-W49", UTC. */
    fun week(millis: Long): String {
        val date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
        return "%d-W%02d".format(date.get(IsoFields.WEEK_BASED_YEAR), date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR))
    }

    /** When the week of [millis] began: Monday 00:00 UTC. */
    fun weekStart(millis: Long): Long =
        Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
            .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    /** The next local midnight after [millis]: from it, the daily count may go again. */
    fun nextMidnight(millis: Long, zone: ZoneId): Long =
        Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    /**
     * The daily count as this phone last sent it: whether it is on, the local day it last went
     * (ActivePeriod.day) and when. [lastAt] is unknown for a count sent by a build before this one.
     */
    data class Daily(val on: Boolean, val lastDay: String?, val lastAt: Long?)

    /**
     * What a look finds: whether a report goes now, the moment this week's (or next week's) report
     * is planned for, [due], kept between looks, and when to look again, [next].
     */
    data class Plan(val send: Boolean, val due: Long, val next: Long)

    /**
     * What to do at [now], given the week the last report went in ([sentWeek], [sentAt]), the moment
     * planned for the next one ([due], kept from the last look) and the [daily] count.
     */
    fun plan(
        now: Long,
        zone: ZoneId,
        sentWeek: String?,
        sentAt: Long?,
        due: Long?,
        daily: Daily,
        random: Random,
        soon: Boolean = false,
    ): Plan {
        val start = weekStart(now)
        val end = start + WEEK
        // Not before this week's start, nor sooner than APART after the last report.
        val earliest = maxOf(start, (sentAt ?: Long.MIN_VALUE / 2) + APART)
        // Just turned on (the switch, or setup's yes): the report goes at once, his word of 7 Dec 2026 ("as soon as
        // the person flips it on it must send it"), once a week still and APART after the last one. The daily
        // count's gap is not waited for: the counter keeps no time for a report, only its week.
        if (soon && sentWeek != week(now) && now >= earliest) return Plan(send = true, due = now, next = now)
        if (sentWeek == week(now) || maxOf(now, earliest) >= end) {
            // This week's has gone, or there is no time left in it: a moment of the next week.
            val until = end + WEEK
            // A report dated after the next week's end is a clock that went back: the week's last moment.
            val from = maxOf(end, (sentAt ?: Long.MIN_VALUE / 2) + APART).coerceAtMost(until - 1)
            val next = if (due != null && due >= from && due < until) due else random.nextLong(from, until)
            return Plan(send = false, due = next, next = next)
        }
        // A moment of this week: the one planned at the last look, or a new one from now on.
        val planned = if (due != null && due >= earliest && due < end) due else random.nextLong(maxOf(now, earliest), end)
        if (now < planned) return Plan(send = false, due = planned, next = planned)
        val wait = dailyWait(now, zone, daily, random)
        return if (wait == null) Plan(send = true, due = planned, next = now)
        else Plan(send = false, due = planned, next = wait)
    }

    /**
     * Null when a report may go now as far as the daily count goes, or when to look again: a
     * report goes on a day whose count has gone, [GAP] after it and [GAP] before the next midnight.
     */
    fun dailyWait(now: Long, zone: ZoneId, daily: Daily, random: Random): Long? {
        if (!daily.on) return null
        val countedToday = daily.lastDay == ActivePeriod.day(now, zone)
        val at = daily.lastAt
        if (!countedToday) {
            // Not counted yet today: the report may go now, GAP after the last count (yesterday's, maybe late).
            // The day's count keeps the same distance itself at the next opening (ActiveCount through
            // nearReport), so the phone is not woken every few hours for an opening that may never come, and a
            // phone first opened in the evening still sends (both found by 0.13.5's release scan, 7 Dec 2026).
            return if (at == null || at > now || now - at >= GAP) null else at + GAP + random.nextLong(0, HOUR)
        }
        if (at == null || at > now) {
            // Counted today by a build that kept no time, or a clock that went back: after midnight.
            return nextMidnight(now, zone) + random.nextLong(GAP, 8 * HOUR)
        }
        // GAP after today's count, late in the evening too: tomorrow's count keeps its own distance (nearReport).
        return if (now - at >= GAP) null else at + GAP + random.nextLong(0, HOUR)
    }

    /**
     * Whether the daily count should wait at [now] because a report went at [reportAt]: the other
     * side of [GAP], for the day the daily count is turned on just after a report. Its next look,
     * at the next opening of the app, sends it.
     */
    fun nearReport(now: Long, reportAt: Long?): Boolean = reportAt != null && now in reportAt until reportAt + GAP
}

/**
 * What the phone holds of the settings count between looks.
 *
 * @param enabled the switch: null where it was never answered, which is off
 */
data class SettingsCountState(
    val enabled: Boolean?,
    val sentWeek: String?,
    val sentAt: Long?,
    val due: Long?,
    val daily: SettingsCountTiming.Daily,
    /** Just turned on: the first report goes at once (SettingsCountTiming.plan). */
    val soon: Boolean = false,
)

/**
 * What one look leaves: the text that went ([sent], word for word, for the page that shows it) with
 * its moment and week, the moment planned for the next report, and when to look again. A [next] of
 * null is never: the switch is off, and nothing is planned.
 */
data class SettingsCountOutcome(
    val sent: String? = null,
    val sentAt: Long? = null,
    val sentWeek: String? = null,
    val due: Long? = null,
    val next: Long? = null,
    /** The report was to go and could not be sent (no answer, a busy counter): the next look tries again. */
    val failed: Boolean = false,
)

/** What the counter did with a report's text. */
enum class SettingsCountPosted {
    /** Taken: the week's report has gone. */
    TAKEN,

    /**
     * Turned away for good, an answer of 4xx (a counter not yet ready for it answers 404): the same
     * text would be turned away again, so nothing more this week. Nothing went, so nothing is kept.
     */
    REFUSED,

    /** Not reached, or not taken for now (no signal, 5xx, 408, 429, the switch gone off): a little later. */
    FAILED,
    ;

    companion object {
        /** What the counter's answer [code] says. */
        fun of(code: Int): SettingsCountPosted = when {
            code in 200..299 -> TAKEN
            code == 408 || code == 429 || code !in 400..499 -> FAILED
            else -> REFUSED
        }
    }
}

/** One look at the settings count: whether a report goes, and what to keep. No Android here. */
object SettingsCountRun {
    /**
     * @param on whether this build counts settings at all: Unreleased.SETTINGS_COUNT, and a counter
     *   to send to (Polls.isConfigured)
     * @param report the report as it would go now; made only when it goes
     * @param post sends a report's text, and says what the counter did with it
     */
    suspend fun look(
        on: Boolean,
        state: SettingsCountState,
        now: Long,
        zone: ZoneId,
        random: Random,
        report: () -> SettingsCount.Report,
        post: suspend (String) -> SettingsCountPosted,
    ): SettingsCountOutcome {
        // Off is nothing at all: no report made, nothing sent, nothing planned.
        if (!on || state.enabled != true) return SettingsCountOutcome()
        val plan = SettingsCountTiming.plan(now, zone, state.sentWeek, state.sentAt, state.due, state.daily, random, state.soon)
        if (!plan.send) return SettingsCountOutcome(due = plan.due, next = plan.next)
        val text = report().text
        val week = SettingsCountTiming.week(now)
        return when (post(text)) {
            SettingsCountPosted.TAKEN -> {
                val after = SettingsCountTiming.plan(now, zone, week, now, null, state.daily, random)
                SettingsCountOutcome(sent = text, sentAt = now, sentWeek = week, due = after.due, next = after.next)
            }
            SettingsCountPosted.REFUSED -> {
                // A moment of next week, as after a report, but nothing went: no text, no week, no time kept.
                val after = SettingsCountTiming.plan(now, zone, week, state.sentAt, null, state.daily, random)
                SettingsCountOutcome(due = after.due, next = after.next)
            }
            // The same week, a little later.
            SettingsCountPosted.FAILED -> SettingsCountOutcome(
                due = plan.due,
                next = now + random.nextLong(SettingsCountTiming.HOUR, 4 * SettingsCountTiming.HOUR),
                failed = true,
            )
        }
    }
}
