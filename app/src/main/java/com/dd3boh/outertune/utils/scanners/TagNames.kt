/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils.scanners

import android.content.Context
import com.dd3boh.outertune.constants.TagKeepWholeKey
import com.dd3boh.outertune.constants.TagRescanOwedKey
import com.dd3boh.outertune.constants.TagSplitMarksKey
import com.dd3boh.outertune.utils.dataStore
import com.dd3boh.outertune.utils.editOrSay
import com.dd3boh.outertune.utils.get
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The artists and genres a local file's tags name, with Unreleased.TAGS_KEEP_AMPERSAND on.
 *
 * Every scanner cut an artist tag, and a genre tag, at ";", "ft.", "feat.", "&" and "," wherever they stood
 * (ArtistCredit.fromTag): Simon & Garfunkel was two artists, Earth, Wind & Fire three, and R&B the genres R and
 * B (PhatDawg's duplicates, 14 Nov 2026). The leading players read tags another way, and this is theirs:
 * - a file that lists its artists one by one (ID3v2.4, Vorbis comments, MP4) is read as it is, each value one
 *   name, and a list in its ARTISTS tag wins over ARTIST (Navidrome, Picard's tags);
 * - a single value is cut only at the marks ticked under Settings > Local media > Split artists at, ";" and
 *   feat. or ft. by default, never at "&" or "," unless asked (Navidrome's defaults, Auxio's "Multi-value
 *   separators", Poweramp's "Symbols to split multiple artists");
 * - names under Never split are never cut, wherever they stand in a tag (Navidrome's ArtistSplitExceptions,
 *   Poweramp's list of unsplit artists);
 * - a genre is cut at ";" only.
 *
 * No Android in the rules themselves, so they are tested; [rules] reads the two settings, and [rescanOwed] and
 * [rescanDone] the mark of the full rescan a save of them owes.
 */
object TagNames {

    /**
     * The marks an artist tag can be cut at, as the dialog lists them, with the word each is stored as. Nothing in
     * this order is meaningful but the dialog's.
     */
    enum class Mark(val stored: String) {
        /** Anywhere: "Calvin Harris; Dua Lipa". */
        SEMICOLON(";"),

        /**
         * feat. and ft. with their dot, and the word featuring, in any capitals, after a space or an opening bracket:
         * "Daft Punk feat. Pharrell Williams", "Daft Punk (feat. Pharrell Williams)", "Eminem ft.Rihanna". Without a
         * dot the word is part of a name, wherever it stands: "Little Feat & Friends", "Little Feat feat. Bonnie
         * Raitt" (Little Feat and Bonnie Raitt), "Juniel feat. FT Island". Every reader cut at feat. and ft. before
         * (ArtistCredit.fromTag); featuring is new.
         */
        FEAT("feat"),

        /** With a space on each side only, so that R&B is never cut: "Hall & Oates". */
        AMPERSAND("&"),

        /** Anywhere: "Kygo, Selena Gomez". */
        COMMA(","),

        /** Anywhere: "Rihanna/Drake". AC/DC goes under Never split. */
        SLASH("/"),

        /** With a space on each side only, so that MAMAMOO+ is never cut: "Rihanna + Drake". */
        PLUS("+"),
    }

    /** How a tag of one value is cut: at [marks], never inside a name of [keepWhole]. */
    data class Rules(val marks: Set<Mark>, val keepWhole: List<String> = emptyList()) {
        companion object {
            /** What a new install has, and an install that never changed them: ";" and feat. or ft., nothing kept. */
            val DEFAULT = Rules(setOf(Mark.SEMICOLON, Mark.FEAT))
        }
    }

    /** A genre: cut at ";" only, whatever is ticked for the artists. */
    private val GENRE = Rules(setOf(Mark.SEMICOLON))

    private val CUTS: Map<Mark, Regex> = mapOf(
        Mark.SEMICOLON to Regex(";"),
        // Group 1 is the bracket before the word, when there is one: its closing one goes with it.
        Mark.FEAT to Regex("""(?:\s+|\s*([(\[])\s*)(?:featuring(?=\s)|feat\.|ft\.)""", RegexOption.IGNORE_CASE),
        Mark.AMPERSAND to Regex("""(?<=\s)&(?=\s)"""),
        Mark.COMMA to Regex(","),
        Mark.SLASH to Regex("/"),
        Mark.PLUS to Regex("""(?<=\s)\+(?=\s)"""),
    )

    /**
     * The artists of a file, from the values of its ARTIST tag, [artistValues], and of its ARTISTS tag,
     * [artistsValues]. A list is the file's own, each value one name, never cut: ARTISTS of two values or more, else
     * ARTIST of two or more. Otherwise the one ARTIST value is cut by [rules] ([split]). An ARTISTS tag of one value
     * is read only when the file has no ARTIST: it can be a whole list in one text, which no mark may cut without
     * cutting AC/DC (Picard joins the list with "/" in ID3v2.3: "Daft Punk/Pharrell Williams", where ARTIST reads
     * "Daft Punk feat. Pharrell Williams").
     *
     * @param listed false where each value is a whole tag with its values written out in one text, as FFmpeg
     *   gives them ("A;B" for two values): an ARTISTS text is then a list when it holds two values, and each ARTIST
     *   text is cut by [rules].
     */
    fun artists(artistValues: List<String>, artistsValues: List<String>, rules: Rules, listed: Boolean = true): List<String> {
        val artist = artistValues.filter { it.isNotBlank() }
        val artists = artistsValues.filter { it.isNotBlank() }
        val list = if (listed) artists else artists.flatMap { it.split(';') }.filter { it.isNotBlank() }
        if (list.size > 1) return tidy(list)
        val one = artist.ifEmpty { artists }
        return if (listed && one.size > 1) tidy(one) else tidy(one.flatMap { split(it, rules) })
    }

    /**
     * The genres of a file, from the values of its genre tag: two or more are its own list, each value one genre
     * ("Funk / Soul" stays whole), and one value is cut at ";" only. R&B, Drum & Bass and Hip-Hop/Rap stay whole
     * whatever is ticked for the artists. [listed] as for [artists].
     */
    fun genres(values: List<String>, listed: Boolean = true): List<String> {
        val given = values.filter { it.isNotBlank() }
        return if (listed && given.size > 1) tidy(given) else tidy(given.flatMap { split(it, GENRE) })
    }

    /**
     * The names one tag value holds, cut at the marks of [rules] and at none inside a name of Never split, found
     * in any capitals at word edges, wherever it stands. The file's own spelling is kept. A bracket opened before
     * feat. goes with its closing one ("Daft Punk (feat. Pharrell Williams)" is Daft Punk and Pharrell Williams).
     * Each name trimmed, a lone & or + at either end of one dropped ("A, B, & C" with only "," ticked is A, B and
     * C), no empty name, and each once, in any capitals, in the order of the tag.
     */
    fun split(text: String?, rules: Rules): List<String> {
        if (text.isNullOrBlank()) return emptyList()
        val kept = keptSpans(text, rules.keepWhole)
        val cuts = ArrayList<IntRange>()
        val dropped = HashSet<Int>()
        for (mark in Mark.entries) {
            if (mark !in rules.marks) continue
            for (found in CUTS.getValue(mark).findAll(text)) {
                if (kept.any { it.overlaps(found.range) }) continue
                cuts += found.range
                // Only feat.'s pattern has a group: asked of the others, the matcher throws.
                val bracket = (if (mark == Mark.FEAT) found.groups[1]?.value else null) ?: continue
                val closing = text.indexOf(if (bracket == "(") ')' else ']', found.range.last + 1)
                if (closing >= 0 && kept.none { closing in it }) dropped += closing
            }
        }
        val pieces = ArrayList<String>()
        var from = 0
        for (cut in cuts.sortedBy { it.first }) {
            if (cut.first < from) {
                from = maxOf(from, cut.last + 1)
                continue
            }
            pieces += piece(text, from, cut.first, dropped)
            from = cut.last + 1
        }
        pieces += piece(text, from, text.length, dropped)
        return tidy(pieces)
    }

    /**
     * The stored artist or genre that [name] is, out of [rows]: the very same name, in any capitals (the one
     * spelled as [name] first), else null, for a new row. A rescan linked by a name's part: Rock went under Hard
     * Rock, the R of R&B under any genre with an r in it, and Daryl Hall under Daryl Hall & John Oates.
     */
    fun <T> sameName(name: String, rows: List<T>, nameOf: (T) -> String): T? {
        val wanted = name.trim()
        return rows.firstOrNull { nameOf(it).trim() == wanted }
            ?: rows.firstOrNull { nameOf(it).trim().equals(wanted, ignoreCase = true) }
    }

    // ---- the two settings ----

    /** TagSplitMarksKey as a new install has it: what [Rules.DEFAULT] ticks. */
    val DEFAULT_MARKS: String = marksToStore(Rules.DEFAULT.marks)

    /**
     * The marks TagSplitMarksKey holds: the defaults while it was never set (null), none for an empty text, and
     * a word that is no mark of [Mark] skipped.
     */
    fun marksFrom(stored: String?): Set<Mark> {
        if (stored == null) return Rules.DEFAULT.marks
        val words = stored.split(WHITESPACE).filter { it.isNotEmpty() }
        return Mark.entries.filter { it.stored in words }.toSet()
    }

    /** [marks] as TagSplitMarksKey stores them: their words, in the dialog's order, a space between. */
    fun marksToStore(marks: Set<Mark>): String = Mark.entries.filter { it in marks }.joinToString(" ") { it.stored }

    /** The names TagKeepWholeKey holds, one a line: trimmed, no empty line, each once in any capitals. */
    fun namesFrom(stored: String?): List<String> =
        stored.orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }

    /** [names] as TagKeepWholeKey stores them, tidied as [namesFrom] reads them. */
    fun namesToStore(names: List<String>): String = namesFrom(names.joinToString("\n")).joinToString("\n")

    /** The rules the two stored texts make. */
    fun rulesFrom(marks: String?, names: String?): Rules = Rules(marksFrom(marks), namesFrom(names))

    /** The rules this phone's settings make. Read only with Unreleased.TAGS_KEEP_AMPERSAND on. */
    fun rules(context: Context): Rules = rulesFrom(context.dataStore[TagSplitMarksKey], context.dataStore[TagKeepWholeKey])

    // ---- the full rescan a save owes ----

    /**
     * The mark a save of either setting leaves in TagRescanOwedKey, after [owed], the one there: the moment, and
     * never twice the same, so that a rescan can tell a save made after it read the settings.
     */
    fun owedAfter(owed: Long?, now: Long): Long = maxOf(now, (owed ?: 0L) + 1)

    /** The mark of the full rescan a save of either setting still owes, or null. Read only with the flag on. */
    fun rescanOwed(context: Context): Long? = context.dataStore[TagRescanOwedKey]

    /**
     * A full rescan that read the mark [owedAt] before the settings has been through every file: the mark goes,
     * unless a save made since owes another one.
     */
    suspend fun rescanDone(context: Context, owedAt: Long) {
        context.editOrSay { if (it[TagRescanOwedKey] == owedAt) it.remove(TagRescanOwedKey) }
    }

    /**
     * Returns once no scan is under way in [state], the scanner's (LocalMediaScanner.scannerState): let go (-1), or
     * idle (0) for [settleMs] on end. A scan passes through 0 between its steps, for a second at most, and the
     * YouTube Music lookup after the scan at launch can leave the scanner at 0 for good, where a wait for -1 never
     * ended.
     */
    suspend fun awaitScannerFree(state: Flow<Int>, settleMs: Long = 2_000) {
        while (true) {
            if (state.first { it <= 0 } < 0) return
            if (withTimeoutOrNull(settleMs) { state.first { it != 0 } } == null) return
        }
    }

    // ---- inside ----

    private val WHITESPACE = Regex("""\s+""")

    /** A lone & or + left at the start or the end of a name by a cut beside it. */
    private val LONE_JOINER = Regex("""^[&+](?:\s+|$)|\s+[&+]$""")

    /** Where the names of [keepWhole] stand in [text]: in any capitals, at word edges. */
    private fun keptSpans(text: String, keepWhole: List<String>): List<IntRange> {
        val spans = ArrayList<IntRange>()
        for (raw in keepWhole) {
            val name = raw.trim()
            if (name.isEmpty()) continue
            var at = text.indexOf(name, 0, ignoreCase = true)
            while (at >= 0) {
                val end = at + name.length
                // A name that starts or ends with a letter or a digit is not found inside a longer word.
                val edgeBefore = at == 0 || !name.first().isLetterOrDigit() || !text[at - 1].isLetterOrDigit()
                val edgeAfter = end == text.length || !name.last().isLetterOrDigit() || !text[end].isLetterOrDigit()
                if (edgeBefore && edgeAfter) spans += at until end
                at = text.indexOf(name, at + 1, ignoreCase = true)
            }
        }
        return spans
    }

    private fun IntRange.overlaps(other: IntRange) = first <= other.last && other.first <= last

    /** The text between two cuts, with the closing brackets of a bracketed feat. left out. */
    private fun piece(text: String, from: Int, to: Int, dropped: Set<Int>): String =
        if (dropped.none { it in from until to }) text.substring(from, to)
        else (from until to).filter { it !in dropped }.map { text[it] }.joinToString("")

    private fun tidy(names: List<String>): List<String> {
        val seen = HashSet<String>()
        return names.map { it.trim().replace(LONE_JOINER, "").trim() }
            .filter { it.isNotEmpty() && seen.add(it.lowercase()) }
    }
}
