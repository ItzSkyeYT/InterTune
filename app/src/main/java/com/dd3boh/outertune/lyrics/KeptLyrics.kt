/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics

import android.util.Log
import org.akanework.gramophone.logic.utils.SemanticLyrics
import org.akanework.gramophone.logic.utils.parseLrc
import org.akanework.gramophone.logic.utils.parseTtml

private const val TAG = "KeptLyrics"

/**
 * Lyrics as kept, read whatever their form: TTML, as Better Lyrics gives, or LRC and plain text, as
 * the others do. Everything that turns kept lyrics into lines goes through here: the lookup, a
 * result picked in Search lyrics and lyrics edited by hand. The last two used to read everything as
 * LRC, so a Better Lyrics result picked in the search showed as a page of markup (19 Oct 2026).
 *
 * Lyrics that carry a credit, as Unison's do, have it kept beside the lines read (KeptCredits), for
 * the lyrics view to show under their last line.
 */
fun readKeptLyrics(text: String, trim: Boolean, multiline: Boolean): SemanticLyrics? =
    readKeptLines(text, trim, multiline)?.also { KeptCredits.note(it, text) }

private fun readKeptLines(text: String, trim: Boolean, multiline: Boolean): SemanticLyrics? {
    // TTML that cannot be read is no lyrics, never lines of markup: read as LRC, every tag of it
    // came out as the words of the song.
    if (LyricsMatch.isTtml(text)) return readTtml(text)
    return parseLrc(text, trim, multiline)
}

/** TTML read into lines, or null when it cannot be read. */
fun readTtml(text: String): SemanticLyrics? =
    runCatching { parseTtml(null, text) }.onFailure { Log.w(TAG, "TTML lyrics could not be read: ${it.message}") }.getOrNull()

/** What a result in Search lyrics shows of itself: its words, never TTML's markup nor a credit's tag. */
fun lyricsPreview(text: String): String {
    if (!LyricsMatch.isTtml(text)) return lrcWords(UnisonCredit.strip(text))
    return readTtml(text)?.unsyncedText?.map { it.first }?.filter { it.isNotBlank() }?.joinToString("\n").orEmpty()
}

/**
 * The words of lyrics timed by line, without their times and tags ([00:00.489], [ar:SCHWVFTY], <00:05.30>), for the
 * search's preview: his screenshot of 19 Dec 2026 showed "[00:00.489]Pés sobre o concreto". Lines left with no words
 * are dropped, so two lines of preview show two lines of words. Plain words pass as they are.
 */
internal fun lrcWords(text: String): String {
    if (!LyricsMatch.isSynced(text)) return text
    return text.lineSequence()
        .filterNot { LRC_TAG.matches(it.trim()) }
        .map { it.replace(LRC_LINE_TIMES, "").replace(LRC_WORD_TIME, "").trim() }
        .filter { it.isNotEmpty() }
        .joinToString("\n")
}

private val LRC_LINE_TIMES = Regex("""^(\s*\[\d{1,3}:\d{2}(?:[.:]\d{1,3})?])+""")
private val LRC_WORD_TIME = Regex("""<\d{1,3}:\d{2}(?:[.:]\d{1,3})?>""")
private val LRC_TAG = Regex("""^\[[A-Za-z#]+:[^\]]*]$""")
