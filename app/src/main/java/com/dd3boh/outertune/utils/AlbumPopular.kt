/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import android.icu.text.CompactDecimalFormat
import com.zionhuang.innertube.pages.AlbumPage
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * An album's page under its big cover (Unreleased.COVER_PAGES, #289): which of its songs are its most played, and the
 * one mark each row has beside its number.
 *
 * Where the plays come from. A YouTube Music album: the counts its own page shows on each row ("1.2B plays"), read from
 * the answer the page loads with anyway (AlbumPage.trackPlays), never a number of ours. A page with no counts gives no
 * dots. An album of files: the listener's own plays of each song, from the play counts the app keeps.
 */
object AlbumPopular {
    /** Fewer songs than this and nothing is singled out: a single's one song is not its most popular. */
    const val FEWEST_SONGS = 3

    /**
     * The places in [plays] (one per song, in the album's order, null for a song with no count) that get a dot: the
     * two most played, or the first alone when the second has under half its plays. None for an album of fewer than
     * [FEWEST_SONGS] songs, none for songs never played, and among equal counts the album's order decides.
     */
    fun picks(plays: List<Long?>): Set<Int> {
        if (plays.size < FEWEST_SONGS) return emptySet()
        val ranked = plays.withIndex().filter { (it.value ?: 0L) > 0L }.sortedByDescending { it.value }
        val first = ranked.getOrNull(0) ?: return emptySet()
        val second = ranked.getOrNull(1) ?: return setOf(first.index)
        return if (second.value!! * 2 < first.value!!) setOf(first.index) else setOf(first.index, second.index)
    }

    /** What stands beside a song's number. */
    enum class Mark { HEART, LIBRARY, DOT, NONE }

    /**
     * A row's one mark, in Ti-Die's order (#289): the heart on a liked song, else the library mark on a YouTube song in
     * the library, else the dot on one of [picks]. A file is in the library by being on the phone, so it never has the
     * library mark: on an album of files every row would.
     */
    fun mark(liked: Boolean, inLibrary: Boolean, isLocal: Boolean, picked: Boolean): Mark = when {
        liked -> Mark.HEART
        inLibrary && !isLocal -> Mark.LIBRARY
        picked -> Mark.DOT
        else -> Mark.NONE
    }

    private fun key(name: String) = name.trim().lowercase()

    /**
     * Who the album is by, to tell a song by someone else: its own artists, or, for an album that names nobody, the
     * artists most of its songs name.
     */
    fun albumCredit(albumArtists: List<String>, songArtists: List<List<String>>): Set<String> =
        albumArtists.map(::key).toSet().ifEmpty {
            songArtists.map { names -> names.map(::key).toSet() }.filter { it.isNotEmpty() }
                .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key.orEmpty()
        }

    /**
     * Whether a song's row names its artists: only when they are not the album's [credit] (a feat., a compilation's
     * songs). Names compared without case or order.
     */
    fun namesArtists(songArtists: List<String>, credit: Set<String>): Boolean =
        songArtists.isNotEmpty() && songArtists.map(::key).toSet() != credit

    /**
     * Whether a song's row on one thin line (his pick of 20 Dec 2026, Apple Music's way) adds a line for its artists:
     * only for an artist who is neither the album's [credit] nor named in its [title], as a compilation's songs have.
     * A feat. stays in the title ("Instant Crush (feat. Julian Casablancas)"), so it adds none. Names compared without
     * case, and only as whole words of the title.
     */
    fun namesArtistsBesideTitle(title: String, songArtists: List<String>, credit: Set<String>): Boolean {
        if (!namesArtists(songArtists, credit)) return false
        val words = key(title)
        fun said(name: String) = name in credit || inWords(words, name)
        return songArtists.map(::key).filter { it.isNotEmpty() }.any { name ->
            // Two artists in one name, as files often have them ("Mira Tolland & Ode"): each said is enough.
            val parts = name.split(JOINERS).map { it.trim() }.filter { it.isNotEmpty() }
            !said(name) && !(parts.size > 1 && parts.all(::said))
        }
    }

    /** What joins two artists in one name: "&", "and", "x", "feat.", "ft.", "featuring", "with", a comma, ";" or "/". */
    private val JOINERS = Regex("""\s+(?:&|and|x|feat\.?|ft\.?|featuring|with)\s+|\s*[,;/]\s*""")

    /** Whether [name] stands in [text] as words of its own, not inside another word ("Ode" is not in "Episode"). */
    private fun inWords(text: String, name: String): Boolean {
        var at = text.indexOf(name)
        while (at >= 0) {
            val before = text.getOrNull(at - 1)
            val after = text.getOrNull(at + name.length)
            if ((before == null || !before.isLetterOrDigit()) && (after == null || !after.isLetterOrDigit())) return true
            at = text.indexOf(name, at + 1)
        }
        return false
    }

    private fun titleKey(title: String) = title.trim().lowercase()

    /**
     * The plays of each song of [titles] (the page's songs, in its order) from [rows], the album page's own titles and
     * counts in its order: row by row when both hold the same titles, else each song by its title, each row once. The
     * two pages often list other videos of the same songs, so ids do not match: titles do. Null for a song no row names.
     */
    fun playsFor(titles: List<String>, rows: List<Pair<String, Long?>>): List<Long?> {
        if (titles.size == rows.size && titles.indices.all { titleKey(titles[it]) == titleKey(rows[it].first) }) {
            return rows.map { it.second }
        }
        val left = rows.toMutableList()
        return titles.map { title ->
            val at = left.indexOfFirst { titleKey(it.first) == titleKey(title) }
            if (at < 0) null else left.removeAt(at).second
        }
    }

    /**
     * The counts of an album page's [rows] as numbers, in the language YouTube was asked in ([hl], YouTube.locale):
     * each row's title with its count, null where it has none or where the album's counts cannot all be read alike
     * (PlayCounts).
     */
    fun counted(rows: List<AlbumPage.TrackPlays>, hl: String): List<Pair<String, Long?>> {
        val locale = Locale.forLanguageTag(hl)
        val counts = PlayCounts.read(rows.map { it.plays }, compactUnits(locale), DecimalFormatSymbols.getInstance(locale).decimalSeparator)
        return rows.mapIndexed { i, row -> row.title to counts[i] }
    }

    /**
     * [locale]'s short units for big numbers and what each stands for, from the phone's own number formats: "K" 10³,
     * "M" 10⁶, "B" 10⁹ in English, "k", "M", "Md" in French, "万" 10⁴ and "億" 10⁸ in Japanese.
     */
    private fun compactUnits(locale: Locale): Map<String, Long> {
        val format = CompactDecimalFormat.getInstance(locale, CompactDecimalFormat.CompactStyle.SHORT)
        val units = LinkedHashMap<String, Long>()
        var n = 1000L
        while (n <= 1_000_000_000_000_000L) {
            val written = format.format(n)
            val number = written.filter { it in '0'..'9' }.toLongOrNull()
            val unit = written.filterNot { it in '0'..'9' }.trim { it.isWhitespace() || it == ' ' || it == ' ' }
            if (number != null && number > 0 && unit.isNotEmpty() && unit !in units) units[unit] = n / number
            n *= 10
        }
        return units
    }
}

/**
 * Play counts as YouTube Music writes them on an album's own page, read as numbers to compare. It writes them short and
 * in the language it was asked in ("1.2B plays", "55 M lectures", "1,2 Mrd. Wiedergaben", "再生回数 12億 回"). [units]
 * are that language's short units with what each stands for, [decimal] its decimal mark.
 *
 * One album's counts are read alike or not at all: with the number and its unit taken out, every count has to leave the
 * same words ("# plays"). A unit that is not in [units] but is on every row is the same on every row, so the counts still
 * compare; one that only some rows have leaves the whole album without counts, rather than putting 431 thousand under 391.
 */
object PlayCounts {
    private val NUMBER = Regex("""[0-9](?:[0-9.,'   ]*[0-9])?""")
    private val SPACES = Regex("""[\s  ]+""")

    private fun isSpace(c: Char) = c.isWhitespace() || c == ' ' || c == ' '

    private class Reading(val value: Long, val words: String)

    private fun readOne(text: String, units: Map<String, Long>, decimal: Char): Reading? {
        val number = NUMBER.find(text) ?: return null
        val digits = number.value
        val point = digits.lastIndexOf(decimal)
        val whole = (if (point >= 0) digits.substring(0, point) else digits).filter { it in '0'..'9' }
        val fraction = if (point >= 0) digits.substring(point + 1).filter { it in '0'..'9' } else ""
        val amount = "${whole.ifEmpty { "0" }}.${fraction.ifEmpty { "0" }}".toDoubleOrNull() ?: return null
        val after = text.substring(number.range.last + 1)
        val rest = after.dropWhile(::isSpace)
        // The longest unit the rest starts with, and a whole word of it: the "M" of "Mio." is not a unit of its own.
        val unit = units.keys.filter { unit ->
            rest.startsWith(unit) && (rest.length == unit.length || !unit.last().isLatinLetter() || !rest[unit.length].isLatinLetter())
        }.maxByOrNull { it.length }
        val value = Math.round(amount * (unit?.let { units[it] } ?: 1L))
        val tail = if (unit != null) " " + rest.substring(unit.length) else after
        val words = (text.substring(0, number.range.first) + "#" + tail).replace(SPACES, " ").trim()
        return Reading(value, words)
    }

    private fun Char.isLatinLetter() = this in 'a'..'z' || this in 'A'..'Z'

    /** [texts] (null where a row has no count) as numbers, in their order: all null when they cannot be read alike. */
    fun read(texts: List<String?>, units: Map<String, Long>, decimal: Char): List<Long?> {
        val readings = texts.map { text -> text?.let { readOne(it, units, decimal) } }
        // A count that could not be read at all is no count; the others must agree on their words.
        val words = readings.filterNotNull().map { it.words }.toSet()
        if (words.size > 1) return texts.map { null }
        return readings.map { it?.value }
    }
}
