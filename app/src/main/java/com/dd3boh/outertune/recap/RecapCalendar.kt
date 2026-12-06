/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recap

import java.time.LocalDate
import java.time.MonthDay
import java.time.YearMonth

/**
 * When the Recap shows. Once a year, from one reveal day, it opens by itself over the app, as a
 * full-screen pop-up that can be closed, and only once. From then on a banner opens it again: at
 * the top of the Stats page until the end of February, at the top of Settings until then too, or
 * until two days after its story was opened, and at the top of Home for the pop-up's weeks, until
 * it was watched as far as its year card (rememberRecapOnHome). Plain dates, no clock: the caller
 * says what today is.
 */
object RecapCalendar {
    /** The first year there is a Recap of. */
    const val FIRST_YEAR = 2026

    /**
     * The reveal day, the same every year. A constant for now: 2 December, the first Wednesday of
     * December in 2026. Whether it stays the 2nd or moves with the first Wednesday each year is
     * not decided yet.
     */
    val REVEAL: MonthDay = MonthDay.of(12, 2)

    /**
     * The pop-up is not owed after this day of the next year: a Recap that springs up in March
     * is a stale one. The banners on the Stats page and in Settings stay a month longer.
     */
    val POP_UP_UNTIL: MonthDay = MonthDay.of(1, 31)

    fun revealDay(year: Int): LocalDate = REVEAL.atYear(year)

    /**
     * The year whose Recap is on show on [today]: the latest whose reveal day has come, or null
     * before the first. [revealedEarly] is the developer options' "today is the reveal day" of a
     * debug build, which puts this year's on show at once.
     */
    fun yearOnShow(today: LocalDate, revealedEarly: Boolean = false): Int? {
        if (revealedEarly) return today.year
        val year = if (!today.isBefore(revealDay(today.year))) today.year else today.year - 1
        return year.takeIf { it >= FIRST_YEAR }
    }

    /**
     * Whether the pop-up is owed on [today]: a year is on show, its pop-up has not been shown yet
     * ([shownYear] is the last year whose was, 0 for none), and its season has not ended.
     */
    fun popUpOwed(today: LocalDate, shownYear: Int, revealedEarly: Boolean = false): Boolean {
        val year = yearOnShow(today, revealedEarly) ?: return false
        if (shownYear >= year) return false
        return revealedEarly || !today.isAfter(POP_UP_UNTIL.atYear(year + 1))
    }

    /**
     * The year to write down as the pop-up's when the Recap of [opened] was opened another way on
     * [today] (its notification, a banner): the one on show, when that is the Recap opened, so the
     * pop-up does not bring up by itself what was just watched. Null for last year's Recap, whose
     * pop-up says nothing about this year's, and before any is on show: a look from the developer
     * options before the reveal day is not the reveal.
     */
    fun popUpShownBy(today: LocalDate, opened: Int, revealedEarly: Boolean = false): Int? {
        val year = yearOnShow(today, revealedEarly) ?: return null
        return year.takeIf { opened >= it }
    }

    /**
     * Whether the banner also stands at the top of Home on [today]: from the reveal day until
     * [POP_UP_UNTIL] of the next year, opened or not. A longer one on Home would go stale.
     */
    fun onHome(today: LocalDate, revealedEarly: Boolean = false): Boolean {
        val year = yearOnShow(today, revealedEarly) ?: return false
        return revealedEarly || !today.isAfter(POP_UP_UNTIL.atYear(year + 1))
    }

    /** How many days Settings' banner stands once the Recap's story was opened, that day included. */
    const val DAYS_IN_SETTINGS = 2L

    /** The last day of the Stats page's banner, and of Settings' for a Recap never opened: the end of the next year's February. */
    fun bannerUntil(year: Int): LocalDate = YearMonth.of(year + 1, 2).atEndOfMonth()

    /** Whether the banner stands on the Stats page on [today]: from the reveal day until [bannerUntil], opened or not. */
    fun inStats(today: LocalDate, revealedEarly: Boolean = false): Boolean {
        val year = yearOnShow(today, revealedEarly) ?: return false
        return revealedEarly || !today.isAfter(bannerUntil(year))
    }

    /**
     * Whether Settings' banner, which is only ever there while the Stats page's is ([inStats]),
     * still stands on [today] for [year]'s Recap: until its story is opened, and the day it's
     * opened and the one after ([DAYS_IN_SETTINGS]). [openedOn] is the day it was first opened
     * ([openedOn]), null for never; one from before that year's reveal day is an earlier Recap's.
     */
    fun inSettings(today: LocalDate, year: Int, openedOn: LocalDate?): Boolean {
        val first = openedOn?.takeUnless { it.isBefore(revealDay(year)) } ?: return true
        return today.isBefore(first.plusDays(DAYS_IN_SETTINGS))
    }

    /**
     * The day to write down when the story of [opened]'s Recap is opened on [today], or null to
     * leave [known], the day written down before: only the first time counts, so that looking at
     * it again doesn't bring the banner back, and only for the Recap on show.
     */
    fun openedOn(today: LocalDate, opened: Int, known: LocalDate?): LocalDate? =
        today.takeIf { yearOnShow(today) == opened && (known == null || known.isBefore(revealDay(opened))) }
}
