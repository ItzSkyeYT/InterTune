/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics

import java.lang.ref.WeakReference
import java.net.URLDecoder
import org.akanework.gramophone.logic.utils.SemanticLyrics

/**
 * Who to thank for lyrics from Unison (Unreleased.LYRICS_UNISON). Its licence asks for "Lyrics from Unison" wherever
 * its lyrics show, and its README for that line linked to the lyric's page there and the submitter's name linked to
 * theirs. The lyrics view puts it under their last line (LyricsCreditLine).
 *
 * It travels in the lyrics as they are kept, as one tag at their end: `[unison:v=…;by=…;key=…]`, on a line of its
 * own after LRC or plain words, whose reader leaves such a tag out of the lines, or in a comment after a TTML
 * document, which its reader never gets to. So the database row has it, a result picked in Search lyrics has it, and
 * lyrics edited by hand keep it unless the tag is taken out.
 */
data class UnisonCredit(
    /** The YouTube video the lyric was submitted for, which its page on Unison is named after. */
    val videoId: String?,
    /** The submitter's name on Unison, or null when it names nobody. */
    val submitter: String?,
    /** The submitter's key, which their page on Unison is named after. */
    val submitterKey: String?,
) {
    /** The lyric's page on Unison, where a listener votes, reports a wrong line or sends a fix; Unison itself without a video. */
    val songLink: String get() = videoId?.takeIf { SAFE.matches(it) }?.let { "$SITE/song/$it" } ?: SITE

    /** The submitter's page on Unison, or null without one. */
    val submitterLink: String? get() = submitterKey?.takeIf { SAFE.matches(it) }?.let { "$SITE/curator/$it" }

    /** The tag kept at the end of the lyrics. Its values are percent-encoded: no "]", no new line, no "--" for a comment. */
    val tag: String
        get() = "[$NAME:" + listOfNotNull(
            videoId?.let { "v=" + encode(it) },
            submitter?.let { "by=" + encode(it) },
            submitterKey?.let { "key=" + encode(it) },
        ).joinToString(";") + "]"

    /** [lyrics] with this credit at their end: in a comment after a TTML document, on a line of its own after anything else. */
    fun appendTo(lyrics: String): String {
        val words = lyrics.trimEnd()
        return if (LyricsMatch.isTtml(words)) "$words\n<!-- $tag -->" else "$words\n$tag"
    }

    companion object {
        const val SITE = "https://unison.betterlyrics.org"
        private const val NAME = "unison"

        // A video id or a key: what may go into a link as it is.
        private val SAFE = Regex("^[A-Za-z0-9_-]+$")
        private val TAG = Regex("""\[unison:([^\]\r\n]*)]""")
        private val TAG_LINE = Regex("""\s*\[unison:[^\]\r\n]*]\s*$""")
        private const val HEX = "0123456789ABCDEF"

        /** The credit kept in [lyrics], or null for lyrics that are not Unison's. */
        fun of(lyrics: String): UnisonCredit? {
            if ("[$NAME:" !in lyrics) return null
            val values = TAG.findAll(lyrics).lastOrNull()?.groupValues?.get(1)?.split(';')
                ?.mapNotNull { part -> part.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to decode(it[1]) } }
                ?.toMap() ?: return null
            return UnisonCredit(
                videoId = values["v"]?.takeIf { it.isNotBlank() },
                submitter = values["by"]?.takeIf { it.isNotBlank() },
                submitterKey = values["key"]?.takeIf { it.isNotBlank() },
            )
        }

        /** [lyrics] without the tag at their end, for showing LRC or plain words as text (lyricsPreview). */
        fun strip(lyrics: String): String = if ("[$NAME:" in lyrics) lyrics.replace(TAG_LINE, "") else lyrics

        private fun encode(value: String): String = buildString {
            for (byte in value.toByteArray(Charsets.UTF_8)) {
                val b = byte.toInt() and 0xFF
                val c = b.toChar()
                if (c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c == '_' || c == '.' || c == '~') {
                    append(c)
                } else {
                    append('%').append(HEX[b shr 4]).append(HEX[b and 0xF])
                }
            }
        }

        private fun decode(value: String): String? = runCatching { URLDecoder.decode(value, "UTF-8") }.getOrNull()
    }
}

/**
 * The credit of each lyrics read from kept text (readKeptLyrics), for the lyrics view to show under their last line.
 * The lines come from Gramophone's reader, whose SemanticLyrics has no room for a credit, and the view shows that very
 * object, so the credit is kept beside it, by identity, for as long as it is alive. Only lyrics with a credit are kept.
 */
object KeptCredits {
    private const val MOST = 16
    private val recent = ArrayDeque<Pair<WeakReference<SemanticLyrics>, UnisonCredit>>()

    /** Keeps the credit [text] carries, if any, beside [lyrics], the lines read from it. */
    fun note(lyrics: SemanticLyrics, text: String) {
        val credit = UnisonCredit.of(text) ?: return
        synchronized(recent) {
            recent.removeAll { (kept, _) -> kept.get().let { it == null || it === lyrics } }
            recent.addLast(WeakReference(lyrics) to credit)
            while (recent.size > MOST) recent.removeFirst()
        }
    }

    /** The credit of [lyrics], when they were read from text that carries one. */
    fun of(lyrics: SemanticLyrics?): UnisonCredit? {
        if (lyrics == null) return null
        return synchronized(recent) { recent.lastOrNull { it.first.get() === lyrics }?.second }
    }
}
