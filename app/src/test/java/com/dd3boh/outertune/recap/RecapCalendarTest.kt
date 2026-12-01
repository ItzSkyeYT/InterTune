/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class RecapCalendarTest {
    private fun d(year: Int, month: Int, day: Int) = LocalDate.of(year, month, day)

    @Test
    fun `the reveal day of 2026 is the first Wednesday of December`() {
        assertEquals(d(2026, 12, 2), RecapCalendar.revealDay(2026))
        assertEquals(DayOfWeek.WEDNESDAY, RecapCalendar.revealDay(2026).dayOfWeek)
    }

    @Test
    fun `nothing is on show before the first reveal day, then that year's until the next one`() {
        assertNull(RecapCalendar.yearOnShow(d(2026, 10, 23)))
        assertNull(RecapCalendar.yearOnShow(d(2026, 12, 1)))
        assertEquals(2026, RecapCalendar.yearOnShow(d(2026, 12, 2)))
        assertEquals(2026, RecapCalendar.yearOnShow(d(2027, 6, 1)))
        assertEquals(2026, RecapCalendar.yearOnShow(d(2027, 12, 1)))
        assertEquals(2027, RecapCalendar.yearOnShow(d(2027, 12, 2)))
    }

    @Test
    fun `the developer's early reveal puts this year's on show`() {
        assertEquals(2026, RecapCalendar.yearOnShow(d(2026, 10, 23), revealedEarly = true))
    }

    @Test
    fun `the pop-up comes once, from the reveal day to the end of January`() {
        assertFalse(RecapCalendar.popUpOwed(d(2026, 12, 1), shownYear = 0))
        assertTrue(RecapCalendar.popUpOwed(d(2026, 12, 2), shownYear = 0))
        assertTrue(RecapCalendar.popUpOwed(d(2027, 1, 31), shownYear = 0))
        // Shown once: not again, on any day.
        assertFalse(RecapCalendar.popUpOwed(d(2026, 12, 3), shownYear = 2026))
        // Too late to spring up; the banners on the Stats page and in Settings are still there.
        assertFalse(RecapCalendar.popUpOwed(d(2027, 2, 1), shownYear = 0))
        // The next year's comes on its own day, after last year's was shown.
        assertTrue(RecapCalendar.popUpOwed(d(2027, 12, 2), shownYear = 2026))
    }

    @Test
    fun `the banner stands on Home from the reveal day to the end of January, opened or not`() {
        assertFalse(RecapCalendar.onHome(d(2026, 12, 1)))
        assertTrue(RecapCalendar.onHome(d(2026, 12, 2)))
        assertTrue(RecapCalendar.onHome(d(2027, 1, 31)))
        // Then not again until the next year's day.
        assertFalse(RecapCalendar.onHome(d(2027, 2, 1)))
        assertFalse(RecapCalendar.onHome(d(2027, 12, 1)))
        assertTrue(RecapCalendar.onHome(d(2027, 12, 2)))
        // The developer's early reveal puts it there at once.
        assertTrue(RecapCalendar.onHome(d(2026, 10, 23), revealedEarly = true))
    }

    @Test
    fun `the banner stands on the Stats page from the reveal day to the end of February, opened or not`() {
        assertFalse(RecapCalendar.inStats(d(2026, 12, 1)))
        assertTrue(RecapCalendar.inStats(d(2026, 12, 2)))
        assertTrue(RecapCalendar.inStats(d(2027, 2, 28)))
        assertFalse(RecapCalendar.inStats(d(2027, 3, 1)))
        assertFalse(RecapCalendar.inStats(d(2027, 12, 1)))
        assertTrue(RecapCalendar.inStats(d(2027, 12, 2)))
        // A leap year's February has a day more.
        assertEquals(d(2028, 2, 29), RecapCalendar.bannerUntil(2027))
        assertTrue(RecapCalendar.inStats(d(2028, 2, 29)))
        assertFalse(RecapCalendar.inStats(d(2028, 3, 1)))
        // The developer's early reveal puts it there at once.
        assertTrue(RecapCalendar.inStats(d(2026, 10, 23), revealedEarly = true))
    }

    @Test
    fun `Settings' banner stands until two days after the story is opened, and until the Stats page's goes when it never is`() {
        // Never opened: Settings goes by the Stats page's season alone (rememberRecapInSettings asks both).
        assertTrue(RecapCalendar.inSettings(d(2027, 2, 28), 2026, openedOn = null))
        // Opened on the reveal day: that day and the next, then no more.
        assertTrue(RecapCalendar.inSettings(d(2026, 12, 2), 2026, openedOn = d(2026, 12, 2)))
        assertTrue(RecapCalendar.inSettings(d(2026, 12, 3), 2026, openedOn = d(2026, 12, 2)))
        assertFalse(RecapCalendar.inSettings(d(2026, 12, 4), 2026, openedOn = d(2026, 12, 2)))
        assertFalse(RecapCalendar.inSettings(d(2027, 2, 1), 2026, openedOn = d(2026, 12, 2)))
        // Opened late: two days from then.
        assertTrue(RecapCalendar.inSettings(d(2027, 1, 21), 2026, openedOn = d(2027, 1, 20)))
        assertFalse(RecapCalendar.inSettings(d(2027, 1, 22), 2026, openedOn = d(2027, 1, 20)))
        // Last year's opening says nothing about this year's Recap.
        assertTrue(RecapCalendar.inSettings(d(2027, 12, 20), 2027, openedOn = d(2026, 12, 2)))
    }

    @Test
    fun `the day the story was opened is written down the first time only, and only for the Recap on show`() {
        assertEquals(d(2026, 12, 5), RecapCalendar.openedOn(d(2026, 12, 5), opened = 2026, known = null))
        // Opened again: the first day stays, so the banner doesn't come back.
        assertNull(RecapCalendar.openedOn(d(2026, 12, 20), opened = 2026, known = d(2026, 12, 5)))
        // The next year's, after last year's was opened.
        assertEquals(d(2027, 12, 2), RecapCalendar.openedOn(d(2027, 12, 2), opened = 2027, known = d(2026, 12, 5)))
        // Last year's, from a notification left in the shade, and a look before the first reveal day.
        assertNull(RecapCalendar.openedOn(d(2027, 12, 3), opened = 2026, known = null))
        assertNull(RecapCalendar.openedOn(d(2026, 11, 26), opened = 2026, known = null))
    }

    @Test
    fun `an early reveal owes the pop-up until it has been shown`() {
        assertTrue(RecapCalendar.popUpOwed(d(2026, 10, 23), shownYear = 0, revealedEarly = true))
        assertFalse(RecapCalendar.popUpOwed(d(2026, 10, 23), shownYear = 2026, revealedEarly = true))
    }

    @Test
    fun `a Recap opened from its notification or a banner counts as its pop-up, which then never brings it up again`() {
        // The notification tapped on the reveal day, or a banner in January: that year's pop-up is done.
        assertEquals(2026, RecapCalendar.popUpShownBy(d(2026, 12, 2), opened = 2026))
        assertEquals(2026, RecapCalendar.popUpShownBy(d(2027, 1, 15), opened = 2026))
        assertFalse(RecapCalendar.popUpOwed(d(2026, 12, 3), shownYear = RecapCalendar.popUpShownBy(d(2026, 12, 2), opened = 2026)!!))
        // A look from the developer options before the reveal day is not the reveal: the pop-up still comes on the day.
        assertNull(RecapCalendar.popUpShownBy(d(2026, 11, 26), opened = 2026))
        // Unless today is the reveal day by those options.
        assertEquals(2026, RecapCalendar.popUpShownBy(d(2026, 11, 26), opened = 2026, revealedEarly = true))
        // Last year's, from a notification left in the shade all year: this year's pop-up still comes.
        assertNull(RecapCalendar.popUpShownBy(d(2027, 12, 3), opened = 2026))
        assertTrue(RecapCalendar.popUpOwed(d(2027, 12, 3), shownYear = 2026))
    }
}
