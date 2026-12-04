/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.recap

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import com.dd3boh.outertune.R
import com.dd3boh.outertune.utils.LocaleDateFormat
import java.text.NumberFormat
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.util.Locale

/**
 * The Recap's numbers, days and times in the phone's language, and its sentences with the
 * numbers and names in them set in bold, as the mock has them.
 */
class RecapWords(private val context: Context, private val year: Int) {
    private val locale: Locale = context.resources.configuration.locales[0] ?: Locale.getDefault()
    private val numbers = NumberFormat.getIntegerInstance(locale)
    private val dayMonth = LocaleDateFormat(locale, "dMMMM", "d MMMM")
    private val dayMonthYear = LocaleDateFormat(locale, "dMMMMy", "d MMMM y")
    private val dayShort = LocaleDateFormat(locale, "dMMM", "d MMM")
    private val monthShort = LocaleDateFormat(locale, "LLL", "LLL")
    private val monthLong = LocaleDateFormat(locale, "MMMM", "MMMM")
    // The clock as the phone keeps it: its own 24-hour switch, which the language's habit does not override. An app in
    // English on a phone set to 24 hours read "4:00 PM" on the hour slide (Niko, #testers, 26 Nov 2026).
    private val twentyFour = runCatching { DateFormat.is24HourFormat(context) }.getOrDefault(false)
    private val clock = LocaleDateFormat(locale, if (twentyFour) "Hm" else "hm", if (twentyFour) "HH:mm" else "h:mm a")
    private val hourOnly = LocaleDateFormat(locale, if (twentyFour) "H" else "h", if (twentyFour) "HH" else "h a")
    private val twelveHours = !twentyFour

    fun number(n: Number): String = numbers.format(n)

    /**
     * "14 June", with its year when that is not the Recap's, held together: a sentence breaks its line before it or after
     * it, never inside it. At text size 1.3 the streak's line read "Music every day from June 2 to December" with "3." alone
     * under it (4 Dec 2026).
     */
    fun day(epochDay: Long): String = together(dayOnLines(epochDay))

    /** [day] with its spaces as they are, for a place that may set it on two lines: the first slide's strip, the card. */
    fun dayOnLines(epochDay: Long): String {
        val date = LocalDate.ofEpochDay(epochDay)
        return if (date.year == year) dayMonth.format(date) else dayMonthYear.format(date)
    }

    /** "20 Sep". */
    fun dayShort(epochDay: Long): String = dayShort.format(LocalDate.ofEpochDay(epochDay))

    /** "Jun", for the ticks under a chart. */
    fun monthShort(epochDay: Long): String = monthShort.format(LocalDate.ofEpochDay(epochDay))

    /** "August", as it reads inside a sentence. */
    fun month(month: Int): String = monthLong.format(YearMonth.of(year, month).atDay(1))

    /**
     * "11:31", or "11:31 AM" where the phone keeps twelve hours (its own setting, not its language), held together as
     * [day] is: at text size 2.0 the hour slide's note read "Your busiest hour was 6:00" with "PM" on the next line.
     */
    fun time(minuteOfDay: Int): String = together(timeOnLines(minuteOfDay))

    /** [time] with its space as it is, for the first song's badge, which sets "7:00" and "AM" on two lines. */
    fun timeOnLines(minuteOfDay: Int): String = clock.format(LocalTime.of(minuteOfDay / 60 % 24, minuteOfDay % 60))

    fun hour(hour: Int): String = time(hour * 60)

    /**
     * The hour as short as it reads, for the year's card where room is short: without its
     * minutes where the language counts twelve hours ("6 PM"), else as [hour] has it ("18:00").
     */
    fun hourShort(hour: Int): String = if (twelveHours) hourOnly.format(LocalTime.of(hour % 24, 0)) else hour(hour)

    fun minutes(ms: Long): Long = (ms + 30_000) / 60_000

    /** A count as a plural takes it, an Int: the minutes are Longs. */
    fun quantity(n: Long): Int = n.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()

    /** "8 h 7 min", "45 min". */
    fun length(ms: Long): String {
        val total = minutes(ms)
        val h = total / 60
        val m = total % 60
        return if (h > 0) context.getString(R.string.recap_hours_minutes, number(h), number(m))
        else context.getString(R.string.recap_minutes_only, number(m))
    }

    fun plays(n: Int): String = context.resources.getQuantityString(R.plurals.recap_plays, n, number(n))
    fun skips(n: Int): String = context.resources.getQuantityString(R.plurals.recap_skips, n, number(n))

    /**
     * The string [id] with its arguments put in, those marked true set in bold. The arguments are
     * %1$s to %9$s, in any order the language puts them.
     */
    fun bold(id: Int, vararg args: Pair<String, Boolean>): AnnotatedString = fill(context.getString(id), args)

    fun boldPlural(id: Int, quantity: Int, vararg args: Pair<String, Boolean>): AnnotatedString =
        fill(context.resources.getQuantityString(id, quantity), args)

    private fun fill(template: String, args: Array<out Pair<String, Boolean>>): AnnotatedString = buildAnnotatedString {
        var at = 0
        for (m in PLACE.findAll(template)) {
            append(template.substring(at, m.range.first).replace("%%", "%"))
            val (text, strong) = args.getOrNull(m.groupValues[1].toInt() - 1) ?: ("" to false)
            if (strong) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(text) } else append(text)
            at = m.range.last + 1
        }
        append(template.substring(at).replace("%%", "%"))
    }

    companion object {
        private val PLACE = Regex("""%(\d)\$[sd]""")

        /** [text] with its spaces made ones a line never breaks at (no-break spaces): one word, as a line sees it. */
        fun together(text: String): String = text.replace(' ', ' ')
    }
}
