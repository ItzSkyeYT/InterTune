/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import com.dd3boh.outertune.utils.SettingsCountTiming.APART
import com.dd3boh.outertune.utils.SettingsCountTiming.DAY
import com.dd3boh.outertune.utils.SettingsCountTiming.GAP
import com.dd3boh.outertune.utils.SettingsCountTiming.HOUR
import com.dd3boh.outertune.utils.SettingsCountTiming.WEEK
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import kotlin.random.Random

/**
 * When the weekly settings count goes (SettingsCountTiming), and that nothing at all goes while it
 * is off (SettingsCountRun): once a week at most, at a moment of its own, never near the daily count.
 */
class SettingsCountTimingTest {
    private val paris = ZoneId.of("Europe/Paris")

    /** 3 Dec 2026, a Thursday, 10:00 UTC. */
    private val thursday = Instant.parse("2026-12-03T10:00:00Z").toEpochMilli()

    private fun at(iso: String) = Instant.parse(iso).toEpochMilli()

    // ---- the week ----

    @Test
    fun `the week is the counter's, UTC and ISO, Monday to Sunday`() {
        assertEquals("2026-W49", SettingsCountTiming.week(thursday))
        assertEquals(at("2026-11-30T00:00:00Z"), SettingsCountTiming.weekStart(thursday))
        assertEquals("2026-W49", SettingsCountTiming.week(at("2026-12-06T23:59:59Z")))
        assertEquals("2026-W50", SettingsCountTiming.week(at("2026-12-07T00:00:00Z")))
        // The turn of the year: ISO weeks belong to the year of their Thursday.
        assertEquals("2026-W53", SettingsCountTiming.week(at("2027-01-01T12:00:00Z")))
        assertEquals("2027-W01", SettingsCountTiming.week(at("2027-01-04T00:00:00Z")))
        assertEquals("2020-W53", SettingsCountTiming.week(at("2021-01-03T12:00:00Z")))
    }

    // ---- one look ----

    private val off = SettingsCountTiming.Daily(on = false, lastDay = null, lastAt = null)

    @Test
    fun `a first look plans a random moment of the week, and sends nothing`() {
        val moments = (1..200).map { seed ->
            val plan = SettingsCountTiming.plan(thursday, paris, null, null, null, off, Random(seed))
            assertFalse(plan.send)
            assertTrue(plan.due in thursday until thursday + 4 * DAY - 10 * HOUR)
            assertEquals(plan.due, plan.next)
            plan.due
        }
        // Spread over the days left, not all at one hour.
        assertTrue(moments.map { (it - thursday) / (6 * HOUR) }.toSet().size >= 10)
    }

    @Test
    fun `the planned moment is kept from one look to the next, and the report goes once it has come`() {
        val due = thursday + 30 * HOUR
        val early = SettingsCountTiming.plan(thursday + HOUR, paris, null, null, due, off, Random(1))
        assertEquals(SettingsCountTiming.Plan(send = false, due = due, next = due), early)
        val now = due + 5 * 60_000
        assertTrue(SettingsCountTiming.plan(now, paris, null, null, due, off, Random(1)).send)
    }

    @Test
    fun `once the week's report has gone, the next one is a moment of next week, three days after it at least`() {
        val sentAt = at("2026-12-06T20:00:00Z") // a Sunday evening
        repeat(200) { seed ->
            val plan = SettingsCountTiming.plan(sentAt + HOUR, paris, "2026-W49", sentAt, null, off, Random(seed))
            assertFalse(plan.send)
            assertEquals("2026-W50", SettingsCountTiming.week(plan.due))
            assertTrue(plan.due >= sentAt + APART)
        }
        // And looked at again during the week it went, nothing goes.
        val again = SettingsCountTiming.plan(sentAt + 2 * HOUR, paris, "2026-W49", sentAt, sentAt - DAY, off, Random(3))
        assertFalse(again.send)
        assertTrue(again.next >= at("2026-12-07T00:00:00Z"))
    }

    // ---- the daily count ----

    private fun day(millis: Long) = ActivePeriod.day(millis, paris)

    @Test
    fun `with the daily count on, a report waits for the day's count, then keeps two hours away from it`() {
        val now = at("2026-12-03T14:00:00Z") // 15:00 in Paris
        // Not counted today yet, yesterday's count long ago: now. Today's count keeps its distance itself (nearReport).
        val notYet = SettingsCountTiming.Daily(on = true, lastDay = day(now - DAY), lastAt = now - DAY)
        assertNull(SettingsCountTiming.dailyWait(now, paris, notYet, Random(1)))
        // Not counted today yet, but yesterday's count was an hour ago (just before midnight): two hours after it.
        val lastNight = SettingsCountTiming.Daily(on = true, lastDay = day(now - DAY), lastAt = now - HOUR)
        assertTrue(SettingsCountTiming.dailyWait(now, paris, lastNight, Random(1))!! >= now - HOUR + GAP)
        // Counted an hour ago: two hours after it at least.
        val justNow = SettingsCountTiming.Daily(on = true, lastDay = day(now), lastAt = now - HOUR)
        val after = SettingsCountTiming.dailyWait(now, paris, justNow, Random(1))!!
        assertTrue(after >= now - HOUR + GAP)
        // Counted three hours ago, with the evening still ahead: now.
        assertNull(SettingsCountTiming.dailyWait(now, paris, SettingsCountTiming.Daily(true, day(now), now - 3 * HOUR), Random(1)))
        // Counted by a build that kept no time: after midnight.
        val unknown = SettingsCountTiming.dailyWait(now, paris, SettingsCountTiming.Daily(true, day(now), null), Random(1))!!
        assertTrue(unknown >= SettingsCountTiming.nextMidnight(now, paris) + GAP)
        // Late in the evening, counted five hours ago: now; tomorrow's count keeps its own distance (nearReport).
        val late = at("2026-12-03T22:30:00Z") // 23:30 in Paris
        assertNull(SettingsCountTiming.dailyWait(late, paris, SettingsCountTiming.Daily(true, day(late), late - 5 * HOUR), Random(1)))
        // Off, nothing to keep away from.
        assertNull(SettingsCountTiming.dailyWait(now, paris, off, Random(1)))
    }

    @Test
    fun `just turned on, the first report goes at once, past the daily count's gap, once a week and three days apart`() {
        val now = at("2026-12-03T14:00:00Z") // a Thursday, 15:00 in Paris
        val countedJustNow = SettingsCountTiming.Daily(on = true, lastDay = day(now), lastAt = now - 10 * 60_000)
        val first = SettingsCountTiming.plan(now, paris, null, null, null, countedJustNow, Random(1), soon = true)
        assertTrue(first.send)
        assertEquals(now, first.next)
        // Without soon the same look waits for the daily count's gap, or a moment of the week.
        assertFalse(SettingsCountTiming.plan(now, paris, null, null, null, countedJustNow, Random(1)).send)
        // This week's has gone: not again.
        val again = SettingsCountTiming.plan(now, paris, SettingsCountTiming.week(now), now - HOUR, null, countedJustNow, Random(1), soon = true)
        assertFalse(again.send)
        // Last week's went twelve hours ago (Sunday night): three days apart still.
        val monday = at("2026-11-30T10:00:00Z")
        val sunday = monday - 12 * HOUR
        val tooSoon = SettingsCountTiming.plan(monday, paris, SettingsCountTiming.week(sunday), sunday, null, off, Random(1), soon = true)
        assertFalse(tooSoon.send)
        assertTrue(tooSoon.next >= sunday + APART)
    }

    @Test
    fun `turned on with no network, the report stays at once for the next try`() = runBlocking {
        val outcome = SettingsCountRun.look(
            on = true,
            state = SettingsCountState(true, null, null, null, off, soon = true),
            now = thursday, zone = paris, random = Random(5),
            report = { SettingsCount.report(emptyMap(), "0.14") },
            post = { SettingsCountPosted.FAILED },
        )
        assertNull(outcome.sent)
        assertTrue(outcome.failed)
    }

    @Test
    fun `the daily count keeps the same distance after a report`() {
        assertTrue(SettingsCountTiming.nearReport(thursday + HOUR, thursday))
        assertFalse(SettingsCountTiming.nearReport(thursday + GAP, thursday))
        assertFalse(SettingsCountTiming.nearReport(thursday - HOUR, thursday))
        assertFalse(SettingsCountTiming.nearReport(thursday, null))
    }

    // ---- a year of it ----

    /**
     * A year of a phone: the app opened 0 to 3 times a day at random moments, the daily count going at
     * the first opening it may (ActiveCount, ActivePeriod, and nearReport), and the settings count's
     * looks run at the moment each one asks for, a little late as WorkManager runs them. Returns the
     * moments the reports went and the moments the daily counts went.
     */
    private fun year(seed: Int, zone: ZoneId, dailyOn: Boolean): Pair<List<Long>, List<Long>> = runBlocking {
        val random = Random(seed)
        val start = thursday + random.nextLong(0, DAY)
        val end = start + 52 * WEEK
        // The openings of the app.
        val opens = mutableListOf<Long>()
        var dayStart = start - start % DAY
        while (dayStart < end) {
            repeat(random.nextInt(0, 4)) { opens += dayStart + random.nextLong(0, DAY) }
            dayStart += DAY
        }
        opens.sort()
        val reports = mutableListOf<Long>()
        val pings = mutableListOf<Long>()
        var state = SettingsCountState(enabled = true, sentWeek = null, sentAt = null, due = null, daily = SettingsCountTiming.Daily(dailyOn, null, null))
        var look = start
        var opened = 0
        while (look < end) {
            // The openings before this look, each counting the day if it may.
            while (opened < opens.size && opens[opened] <= look) {
                val open = opens[opened++]
                val today = ActivePeriod.day(open, zone)
                if (dailyOn && state.daily.lastDay != today && !SettingsCountTiming.nearReport(open, state.sentAt)) {
                    pings += open
                    state = state.copy(daily = SettingsCountTiming.Daily(true, today, open))
                }
            }
            val outcome = SettingsCountRun.look(
                on = true, state = state, now = look, zone = zone, random = random,
                report = { SettingsCount.report(emptyMap(), "0.14") },
                post = { SettingsCountPosted.TAKEN },
            )
            if (outcome.sent != null) {
                reports += look
                state = state.copy(sentWeek = outcome.sentWeek, sentAt = outcome.sentAt)
            }
            state = state.copy(due = outcome.due)
            val next = outcome.next ?: error("a look with the switch on always plans the next")
            assertTrue("the next look is later", next >= look)
            look = maxOf(next, look + 60_000) + random.nextLong(0, 30 * 60_000)
        }
        reports to pings
    }

    @Test
    fun `over a year, once a week at most, three days apart at least, and never near the daily count`() {
        for ((seed, zone) in listOf(1 to paris, 2 to paris, 3 to ZoneId.of("America/Los_Angeles"), 4 to ZoneId.of("Pacific/Auckland"), 5 to ZoneId.of("Asia/Kolkata"))) {
            val (reports, pings) = year(seed, zone, dailyOn = true)
            val weeks = reports.map { SettingsCountTiming.week(it) }
            assertEquals("$seed: two in one week", weeks.size, weeks.toSet().size)
            reports.zipWithNext().forEach { (a, b) -> assertTrue("$seed: ${b - a} ms apart", b - a >= APART) }
            for (report in reports) {
                // Never within two hours of a daily count, on either side (the rule since the release scan of 7 Dec 2026:
                // a report may come before the day's count, which then keeps its own distance).
                val before = pings.lastOrNull { it <= report }
                val after = pings.firstOrNull { it > report }
                if (before != null) assertTrue("$seed: ${(report - before) / 60_000} min after the daily count", report - before >= GAP)
                if (after != null) assertTrue("$seed: ${(after - report) / 60_000} min before the next one", after - report >= GAP)
            }
            // Most weeks have their report: the app is opened on most days.
            assertTrue("$seed: ${reports.size} of 52", reports.size >= 40)
            // At moments of their own, not at one hour.
            assertTrue(reports.map { Instant.ofEpochMilli(it).atZone(zone).hour }.toSet().size >= 6)
        }
    }

    @Test
    fun `with the daily count off, a report every week at a moment of its own`() {
        val (reports, pings) = year(7, paris, dailyOn = false)
        assertTrue(pings.isEmpty())
        val weeks = reports.map { SettingsCountTiming.week(it) }
        assertEquals(weeks.size, weeks.toSet().size)
        assertTrue("${reports.size} of 52", reports.size >= 48)
        assertTrue(reports.map { Instant.ofEpochMilli(it).atZone(paris).dayOfWeek }.toSet().size >= 5)
    }

    // ---- off is nothing at all ----

    @Test
    fun `while it is off nothing is sent, not even once, nor made, nor planned`() = runBlocking {
        val random = Random(11)
        for (round in 0 until 2000) {
            val now = thursday + random.nextLong(-30 * DAY, 30 * DAY)
            val enabled = listOf(null, false, true)[round % 3]
            // On in this build only every other round, so that a yes in a build without it is off too.
            val on = round % 2 == 0
            if (on && enabled == true) continue
            val state = SettingsCountState(
                enabled = enabled,
                sentWeek = if (random.nextBoolean()) null else SettingsCountTiming.week(now - random.nextLong(0, 20 * DAY)),
                sentAt = if (random.nextBoolean()) null else now - random.nextLong(0, 20 * DAY),
                // Due long ago, as for an install that said yes once and then no.
                due = if (random.nextBoolean()) null else now - random.nextLong(0, 10 * DAY),
                daily = SettingsCountTiming.Daily(random.nextBoolean(), null, null),
            )
            val outcome = SettingsCountRun.look(
                on = on, state = state, now = now, zone = paris, random = random,
                report = { error("a report was made while it is off ($round)") },
                post = { error("something was sent while it is off ($round)") },
            )
            assertEquals(SettingsCountOutcome(), outcome)
            assertNull(outcome.next)
        }
    }

    @Test
    fun `what goes is the report's text, and the very text is kept for the page`() = runBlocking {
        val report = SettingsCount.report(mapOf("darkMode" to "ON", "skipSilence" to true), "0.14")
        val posted = mutableListOf<String>()
        val due = thursday - HOUR
        val outcome = SettingsCountRun.look(
            on = true,
            state = SettingsCountState(true, null, null, due, off),
            now = thursday, zone = paris, random = Random(5),
            report = { report },
            post = { posted += it; SettingsCountPosted.TAKEN },
        )
        assertEquals(listOf(report.text), posted)
        assertSame(posted.single(), outcome.sent)
        assertEquals(thursday, outcome.sentAt)
        assertEquals("2026-W49", outcome.sentWeek)
        assertEquals("2026-W50", SettingsCountTiming.week(outcome.due!!))
        assertEquals(outcome.due, outcome.next)
        // The page shows that very text.
        assertSame(outcome.sent, SettingsCount.shown(outcome.sent, outcome.sentAt) { error("not made") }.text)
    }

    @Test
    fun `a report the counter did not take is not kept, and tried again the same week a little later`() = runBlocking {
        val due = thursday - HOUR
        val outcome = SettingsCountRun.look(
            on = true,
            state = SettingsCountState(true, null, null, due, off),
            now = thursday, zone = paris, random = Random(5),
            report = { SettingsCount.report(emptyMap(), "0.14") },
            post = { SettingsCountPosted.FAILED },
        )
        assertNull(outcome.sent)
        assertNull(outcome.sentWeek)
        assertEquals(due, outcome.due)
        assertTrue(outcome.next!! in thursday + HOUR until thursday + 4 * HOUR)
    }

    @Test
    fun `a report turned away for good is not kept, and nothing more goes until next week`() = runBlocking {
        val sentAt = thursday - 6 * DAY
        val outcome = SettingsCountRun.look(
            on = true,
            state = SettingsCountState(true, SettingsCountTiming.week(sentAt), sentAt, thursday - HOUR, off),
            now = thursday, zone = paris, random = Random(5),
            report = { SettingsCount.report(emptyMap(), "0.14") },
            post = { SettingsCountPosted.REFUSED },
        )
        assertNull(outcome.sent)
        assertNull(outcome.sentAt)
        assertNull(outcome.sentWeek)
        assertEquals("2026-W50", SettingsCountTiming.week(outcome.due!!))
        assertEquals(outcome.due, outcome.next)
        // A counter not ready for it (404), a report it calls wrong (400): refused. Down, slow or busy: later.
        for (code in listOf(400, 401, 403, 404, 405, 413)) assertEquals("$code", SettingsCountPosted.REFUSED, SettingsCountPosted.of(code))
        for (code in listOf(408, 429, 500, 502, 503, 522)) assertEquals("$code", SettingsCountPosted.FAILED, SettingsCountPosted.of(code))
        for (code in listOf(200, 201, 204)) assertEquals("$code", SettingsCountPosted.TAKEN, SettingsCountPosted.of(code))
    }
}
