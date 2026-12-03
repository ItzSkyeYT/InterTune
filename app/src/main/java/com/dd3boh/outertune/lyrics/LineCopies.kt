/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics

import org.akanework.gramophone.logic.utils.SemanticLyrics

/**
 * Lyrics whose lines each carry a second copy in another script, written as backing vocals: the
 * answer Unison gave for Hikaru Utada's "First Love" (23 Nov 2026) had a Korean phonetic copy under
 * 19 of its 32 lines ("最後のキスは" with "사이고노 키스와"), which the lyrics view draws as a second,
 * smaller line under each.
 *
 * Such an answer is refused by the automatic lookup, not cleaned (LyricsLookup.firstFound). In it
 * the word timing belonged to the copy and the song's own lines had line timing only, which other
 * sources give as well; and a cleaner that guessed wrong would take real backing vocals out of a
 * song without a word, where a refusal that guesses wrong only leaves the song to the next source.
 * Real backing vocals in another script are few: KALYANI's two Malayalam lines and a hum in 80
 * Hindi ones, and none in the 107 Better Lyrics answers measured. The lyrics search still offers it.
 */
object LineCopies {

    /** Whether half the sung lines or more, and three at least, have a copy in another script. */
    fun doubled(lyrics: SemanticLyrics): Boolean {
        val lines: List<Pair<String, Boolean>> = when (lyrics) {
            // Translations are lines of their own, which the view shows on purpose: left out.
            is SemanticLyrics.SyncedLyrics -> lyrics.text.filterNot { it.isTranslated }.map { it.text to (it.speaker?.isBackground == true) }
            is SemanticLyrics.UnsyncedLyrics -> lyrics.unsyncedText.map { it.first to (it.second?.isBackground == true) }
        }
        var sung = 0
        var copied = 0
        var i = 0
        while (i < lines.size) {
            val (text, background) = lines[i++]
            if (background) continue
            val own = Letters.of(text) ?: continue
            sung++
            // The backing lines right after a line are its own.
            var copy = false
            while (i < lines.size && lines[i].second) {
                val theirs = Letters.of(lines[i++].first)
                if (theirs != null && theirs.script != own.script && theirs.count * 2 >= own.count) copy = true
            }
            if (copy) copied++
        }
        return copied >= 3 && copied * 2 >= sung
    }

    /** The script most of a line's letters are in, and how many letters it has; null under two letters. */
    private class Letters(val script: Character.UnicodeScript, val count: Int) {
        companion object {
            fun of(text: String): Letters? {
                val counts = HashMap<Character.UnicodeScript, Int>()
                var i = 0
                while (i < text.length) {
                    val cp = text.codePointAt(i)
                    i += Character.charCount(cp)
                    if (!Character.isLetter(cp)) continue
                    val script = when (val s = Character.UnicodeScript.of(cp)) {
                        Character.UnicodeScript.COMMON, Character.UnicodeScript.INHERITED, Character.UnicodeScript.UNKNOWN -> continue
                        // Japanese mixes kanji and both kana in one line.
                        Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA -> Character.UnicodeScript.HAN
                        else -> s
                    }
                    counts[script] = (counts[script] ?: 0) + 1
                }
                val total = counts.values.sum()
                if (total < 2) return null
                return Letters(counts.maxBy { it.value }.key, total)
            }
        }
    }
}
