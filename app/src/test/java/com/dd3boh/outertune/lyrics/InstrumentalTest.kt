/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics

import android.content.Context
import com.dd3boh.lrclib.models.Track
import com.dd3boh.outertune.db.entities.LyricsEntity
import com.dd3boh.outertune.db.entities.LyricsEntity.Companion.LYRICS_INSTRUMENTAL
import com.dd3boh.outertune.db.entities.LyricsEntity.Companion.LYRICS_NOT_FOUND
import com.dd3boh.outertune.db.entities.LyricsEntity.Companion.instrumentalLyric
import com.dd3boh.outertune.db.entities.LyricsEntity.Companion.uninitializedLyric
import com.zionhuang.kugou.KuGou
import com.zionhuang.kugou.models.SearchLyricsResponse
import com.zionhuang.kugou.models.SearchSongResponse
import kotlinx.coroutines.runBlocking
import org.akanework.gramophone.logic.utils.SemanticLyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A song a source says has no words: LRCLIB's entry for it marked instrumental, or KuGou's note in
 * place of lyrics. Words from any source still win; with none, the lookup says so, and the lyrics
 * view says the song is instrumental (Unreleased.INSTRUMENTAL_LINE) where it said "Lyrics not found".
 */
class InstrumentalTest {

    private fun query(title: String, vararg artists: String, duration: Int) =
        LyricsQuery(id = "x", title = title, artists = artists.toList(), duration = duration)

    // As LRCLIB lists Strobe: no words, marked instrumental.
    private val strobe = Track(id = 1, trackName = "Strobe", artistName = "deadmau5", duration = 634.0, instrumental = true)

    @Test
    fun `LRCLIB's entry for the song marked instrumental says it has no words`() = runBlocking {
        val q = query("Strobe", "deadmau5", duration = 634)
        assertTrue(LyricsMatch.saysInstrumental(listOf(strobe), q))
        val found = LrcLibLyricsProvider.lookUp(q, exact = { _, _, _ -> strobe }, search = { _, _ -> listOf(strobe) })
        assertTrue(found.exceptionOrNull().toString(), found.exceptionOrNull() is LyricsLookup.Instrumental)
    }

    @Test
    fun `an instrumental entry of another song, artist or length says nothing`() {
        assertFalse(LyricsMatch.saysInstrumental(listOf(strobe.copy(trackName = "Ghosts 'n' Stuff")), query("Strobe", "deadmau5", duration = 634)))
        assertFalse(LyricsMatch.saysInstrumental(listOf(strobe.copy(artistName = "Someone Else")), query("Strobe", "deadmau5", duration = 634)))
        // The radio edit is 216 s: an entry of the long one is not about it.
        assertFalse(LyricsMatch.saysInstrumental(listOf(strobe), query("Strobe (Radio Edit)", "deadmau5", duration = 216)))
        // An instrumental version is not the song.
        assertFalse(LyricsMatch.saysInstrumental(listOf(strobe.copy(trackName = "Song (Instrumental)", duration = 200.0)), query("Song", "deadmau5", duration = 200)))
    }

    @Test
    fun `words from LRCLIB win over its instrumental mark`() = runBlocking {
        val q = query("Strobe", "deadmau5", duration = 634)
        val words = Track(id = 2, trackName = "Strobe", artistName = "deadmau5", duration = 633.0, syncedLyrics = "[00:01.00]words", plainLyrics = "words")
        val found = LrcLibLyricsProvider.lookUp(q, exact = { _, _, _ -> strobe }, search = { _, _ -> listOf(strobe, words) })
        assertEquals("[00:01.00]words", found.getOrNull())
    }

    @Test
    fun `KuGou's note is told from lyrics, in both its forms`() {
        assertTrue(KuGou.isInstrumentalNote("[00:01.58]纯音乐，请欣赏"))
        // What KuGou had for Darude's Sandstorm, shown as its lyrics until now.
        assertTrue(KuGou.isInstrumentalNote("[00:02.19]DJ音乐，请欣赏"))
        assertFalse(KuGou.isInstrumentalNote("[00:01.00]故事的小黄花\n[00:05.00]从出生那年就飘着"))
    }

    /** KuGou listing one song, whose lyrics are [text]. */
    private class OneSong(private val text: String) : KuGouLyricsProvider.Requests {
        override suspend fun songs(title: String, artist: String) =
            listOf(SearchSongResponse.Data.Info(duration = 228, hash = "h0", songname = "Sandstorm", singername = "Darude"))
        override suspend fun candidatesForHash(hash: String) =
            listOf(SearchLyricsResponse.Candidate(id = 1, productFrom = "", duration = 228_000, accesskey = "", song = "Sandstorm", singer = "Darude"))
        override suspend fun candidatesForKeyword(title: String, artist: String, duration: Int) = emptyList<SearchLyricsResponse.Candidate>()
        override suspend fun download(candidate: SearchLyricsResponse.Candidate) = text
    }

    @Test
    fun `KuGou's note is never taken for lyrics, and says the song has no words`() = runBlocking {
        val q = query("Sandstorm (Radio Edit)", "Darude", duration = 228)
        val found = KuGouLyricsProvider.lookUp(q, OneSong("[00:02.19]DJ音乐，请欣赏"))
        assertNull(found.getOrNull())
        assertTrue(found.exceptionOrNull().toString(), found.exceptionOrNull() is LyricsLookup.Instrumental)
        assertEquals("[00:01.00]du du du", KuGouLyricsProvider.lookUp(q, OneSong("[00:01.00]du du du")).getOrNull())
    }

    private class Fake(override val name: String, val answer: Result<String>) : LyricsProvider {
        override fun isEnabled(context: Context) = true
        override suspend fun getLyrics(query: LyricsQuery) = answer
    }

    private val noWords = Result.failure<String>(LyricsLookup.Instrumental("no words"))
    private val nothing = Result.failure<String>(IllegalStateException("Lyrics unavailable"))

    @Test
    fun `the lookup says instrumental only when no source has words`() = runBlocking {
        val q = query("Strobe", "deadmau5", duration = 634)
        val none = LyricsLookup.firstFound(listOf(Fake("a", nothing), Fake("b", noWords), Fake("c", nothing)), q) { _, _ -> }
        assertEquals(LyricsLookup.Outcome(lyrics = null, answered = true, instrumental = true), none)
        val timed = LyricsLookup.firstFound(listOf(Fake("a", noWords), Fake("b", Result.success("[00:01.00]words"))), q) { _, _ -> }
        assertEquals(LyricsLookup.Outcome("[00:01.00]words", answered = true, instrumental = false), timed)
        val plain = LyricsLookup.firstFound(listOf(Fake("a", Result.success("plain words")), Fake("b", noWords)), q) { _, _ -> }
        assertEquals(LyricsLookup.Outcome("plain words", answered = true, instrumental = false), plain)
        val unsaid = LyricsLookup.firstFound(listOf(Fake("a", nothing)), q) { _, _ -> }
        assertFalse(unsaid.instrumental)
    }

    @Test
    fun `the kept mark reads back as no lyrics, never as a line of words`() {
        assertEquals(instrumentalLyric, readKeptLyrics(LYRICS_INSTRUMENTAL, true, true))
        assertEquals(uninitializedLyric, readKeptLyrics(LYRICS_NOT_FOUND, true, true))
        assertTrue(LyricsEntity.isNoLyrics(instrumentalLyric))
        assertTrue(LyricsEntity.isNoLyrics(uninitializedLyric))
        assertFalse(LyricsEntity.isNoLyrics(SemanticLyrics.UnsyncedLyrics(listOf("Paper boats" to null))))
        for (kept in listOf(null, LYRICS_NOT_FOUND, LYRICS_INSTRUMENTAL)) assertTrue(kept.toString(), LyricsEntity.holdsNoLyrics(kept))
        assertFalse(LyricsEntity.holdsNoLyrics("[00:01.00]Paper boats"))
    }

    /** The source without its comments. */
    private fun code(path: String) = File("src/main/java/com/dd3boh/outertune/$path").readText()
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("""(^|\s)//.*$""", RegexOption.MULTILINE), "$1")

    @Test
    fun `the line is held behind its flag, in English and French`() {
        // Held back from a release; the testers' line has it in the Tester app too (his word of 15 Dec 2026).
        assertTrue(code("constants/Unreleased.kt").contains("val INSTRUMENTAL_LINE = BuildConfig.PREVIEW_FEATURES\n"))
        val english = File("src/main/res/values/strings-ot.xml").readText()
        val french = File("src/main/res/values-fr/strings-ot.xml").readText()
        assertTrue(english.contains("<string name=\"lyrics_instrumental\">No lyrics, this one\\'s instrumental</string>"))
        assertTrue(french.contains("<string name=\"lyrics_instrumental\">Pas de paroles, c\\'est un instrumental</string>"))
        assertTrue(code("ui/component/Lyrics.kt").contains(
            "if (lyricsModel == instrumentalLyric && Unreleased.INSTRUMENTAL_LINE) R.string.lyrics_instrumental else R.string.lyrics_not_found"
        ))
        // Without the flag the song is kept as not found, as before.
        val helper = code("lyrics/LyricsHelper.kt")
        assertTrue(helper.contains("val instrumental = remote.instrumental && Unreleased.INSTRUMENTAL_LINE"))
        assertTrue(helper.contains("lyrics = if (instrumental) LYRICS_INSTRUMENTAL else LYRICS_NOT_FOUND"))
    }

    @Test
    fun `nothing that shows lyrics takes the instrumental mark for words`() {
        // Every check for "no lyrics" asks isNoLyrics, which knows both marks; one comparing with
        // the not-found mark alone would draw the instrumental one as a line of lyrics.
        for (path in listOf("ui/component/Lyrics.kt", "ui/menu/LyricsMenu.kt")) {
            val source = code(path)
            assertFalse(path, Regex("""[!=]= uninitializedLyric\b""").containsMatchIn(source))
            assertTrue(path, source.contains("isNoLyrics("))
        }
    }
}
