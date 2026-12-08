/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics

import android.content.Context
import kotlinx.coroutines.runBlocking
import org.akanework.gramophone.logic.utils.SemanticLyrics
import org.akanework.gramophone.logic.utils.parseTtml
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.kxml2.io.KXmlParser
import java.io.File

/**
 * Lyrics whose lines each carry a second copy in another script as backing vocals, as Unison's
 * answer for "First Love" had a Korean phonetic copy under its Japanese lines (23 Nov 2026), are
 * passed over by the automatic lookup. Real backing vocals are not. The lines here are made up.
 */
class LineCopiesTest {

    /**
     * TTML shaped like Unison's (a title and one lead voice in its head), with one line per pair,
     * its second half as backing vocals when there is one. Its times are written the standard's
     * way, which the app's parser reads with no Apple namespace.
     */
    private fun ttml(vararg lines: Pair<String, String?>) =
        """<tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" xml:lang="en">""" +
            """<head><metadata><ttm:title>Someone - Paper Boats</ttm:title><ttm:agent xml:id="v1" type="person"><ttm:name>Lead</ttm:name></ttm:agent></metadata></head>""" +
            """<body dur="00:03:00.000"><div>""" +
            lines.mapIndexed { i, (sung, backing) ->
                val at = 10 + i * 5
                val bg = backing?.let { """<span ttm:role="x-bg"><span begin="00:00:$at.000" end="00:00:${at + 2}.000">$it</span></span>""" }.orEmpty()
                """<p begin="00:00:$at.000" end="00:00:${at + 4}.000" ttm:agent="v1">$sung$bg</p>"""
            }.joinToString("") +
            "</div></body></tt>"

    private fun read(text: String): SemanticLyrics = parseTtml(null, text, KXmlParser())!!

    private val copied = ttml(
        "紙の船が流れる" to "카미노 후네가 나가레루",
        "雨の日の約束" to "아메노 히노 야쿠소쿠",
        "You and me tonight" to null,
        "小さな窓の灯り" to "치이사나 마도노 아카리",
        "夜明けまで歌おう" to "요아케마데 우타오오",
    )

    @Test
    fun `a copy of each line in another script is told`() {
        val lyrics = read(copied)
        // As the lyrics view gets them: each copy a backing line of its own, under its line.
        assertTrue(lyrics.unsyncedText.any { it.second?.isBackground == true && it.first.contains("카미노") })
        assertTrue(LineCopies.doubled(lyrics))
    }

    @Test
    fun `real backing vocals are not copies`() {
        // Backing lines in the song's own script, and two in another one among many lines, as
        // KALYANI has a hum and two Malayalam lines among its 80 Hindi ones.
        val echoes = ttml(
            "Paper boats along the gutter" to "along the gutter",
            "Rain on the window" to null,
            "Paper boats along the gutter" to "along the gutter",
            "Rain on the window" to "on the window",
        )
        assertFalse(LineCopies.doubled(read(echoes)))
        val mixed = ttml(
            "काग़ज़ की नाव चली" to "Mm",
            "बारिश की बूंदें" to null,
            "काग़ज़ की नाव चली" to "കടലാസു തോണി പോയി",
            "बारिश की बूंदें" to null,
            "खिड़की पे रात" to "മഴ പെയ്യുന്നു",
            "काग़ज़ की नाव चली" to null,
            "बारिश की बूंदें" to null,
            "खिड़की पे रात" to null,
        )
        assertFalse(LineCopies.doubled(read(mixed)))
        // Short ad-libs in another script under every line are not copies of it either.
        val adLibs = ttml(
            "종이배가 흘러가네" to "oh",
            "비 오는 창가에서" to "ah",
            "종이배가 흘러가네" to "oh",
            "비 오는 창가에서" to "ah",
            "작은 창문 불빛" to "oh",
        )
        assertFalse(LineCopies.doubled(read(adLibs)))
    }

    private class Fake(override val name: String, val text: String) : LyricsProvider {
        override fun isEnabled(context: Context) = true
        override suspend fun getLyrics(query: LyricsQuery) = Result.success(text)
    }

    @Test
    fun `the lookup passes them over for the next source, and counts them as an answer`() = runBlocking {
        val q = LyricsQuery(id = "x", title = "Paper Boats", artists = listOf("Someone"), duration = 180)
        val failures = mutableListOf<String>()
        val found = LyricsLookup.firstFound(
            listOf(Fake("doubled", copied), Fake("next", "[00:10.00]紙の船が流れる")), q,
            doubled = { LyricsMatch.isTtml(it) && LineCopies.doubled(read(it)) },
        ) { p, _ -> failures += p.name }
        assertEquals("[00:10.00]紙の船が流れる", found.lyrics)
        assertTrue(found.answered)
        assertEquals(listOf("doubled"), failures)
    }

    @Test
    fun `every TTML answer of the automatic lookup is checked, and the lyrics search is not`() {
        val helper = File("src/main/java/com/dd3boh/outertune/lyrics/LyricsHelper.kt").readText()
        val lookup = helper.substringAfter("private suspend fun findRemoteLyrics(").substringBefore("\n    }\n")
        assertTrue(lookup, lookup.contains("doubled = { LyricsMatch.isTtml(it) && readTtml(it)?.let(LineCopies::doubled) == true },"))
        val search = helper.substringAfter("suspend fun getAllLyrics(").substringBefore("\n    }\n")
        assertFalse(search, search.contains("LineCopies"))
    }
}
