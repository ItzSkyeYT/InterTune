/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics

import com.dd3boh.lrclib.models.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An artist written in a script that shares nothing with the song's: when the lookup may take the
 * provider's name for the song's artist, and when it may not.
 *
 * The lists are what NetEase, KuGou and QQ Music answered on 23 Nov 2026 for the measurement's
 * public songs (experiments/features/lyrics-sources/measure-1123), names, titles and lengths as
 * they gave them.
 */
class ArtistScriptTest {

    private fun query(title: String, vararg artists: String, duration: Int) =
        LyricsQuery(id = "x", title = title, artists = artists.toList(), duration = duration)

    private data class Listed(val title: String, val artist: String, val seconds: Double)

    private fun ranked(query: LyricsQuery, listed: List<Listed>) =
        LyricsMatch.ranked(listed, query, LyricsMatch.SYNCED_TOLERANCE_SEC, { it.title }, { it.artist }, { it.seconds })

    @Test
    fun `a source that names the artist the song's way is not taken at another name in another script`() {
        // NetEase's answer to "Dynamite": BTS's studio song is not in it, Mai Kuraki's DYNAMITE is,
        // half a second from it, and so is BTS, as "BTS (防弹少年团)". Her words were taken for BTS's.
        val dynamite = listOf(
            Listed("Dynamite (Live)", "BTS (防弹少年团)", 232.1),
            Listed("DYNAMITE (feat. Tanger)", "TREB, Tanger", 133.8),
            Listed("Dynamite", "Taio Cruz", 203.1),
            Listed("Dynamite", "Lana Del Rey", 177.8),
            Listed("Dynamite (You're On My Mind)", "Hidden Melodies, Hextide, Scarlett", 190.3),
            Listed("DYNAMITE", "倉木麻衣", 200.5),
            Listed("Dynamite", "Westlife", 212.6),
            Listed("I NEED U(Japanese Ver.)", "BTS (防弹少年团)", 212.2),
        )
        assertEquals(emptyList<Listed>(), ranked(query("Dynamite", "BTS", duration = 200), dynamite))
    }

    @Test
    fun `a name in another script stands in for the artist only with the very same title`() {
        // Jay Chou's 晴天 is not on NetEase; covers are, and a female cover by GYBeat a quarter of a
        // second from it was taken.
        val sunny = listOf(
            Listed("晴天 (原唱 周杰伦)", "RyaVocal", 270.7),
            Listed("晴天", "Jay", 112.4),
            Listed("晴天", "舟子", 252.8),
            Listed("晴天 (女声版))", "GYBeat", 268.75),
            Listed("晴天 (钢琴版) [原唱: 周杰伦]", "纪钧瀚 (Bryan Chi)", 238.1),
            Listed("晴天", "JustForFun", 278.4),
        )
        assertEquals(emptyList<Listed>(), ranked(query("晴天", "周杰倫", duration = 269), sunny))
        // A karaoke track has the song's length to the second, and its own title.
        val lemon = listOf(
            Listed("Lemon", "米津玄師", 256.0),
            Listed("Lemon", "米津玄師", 255.9),
            Listed("Cranberry & Pancake", "米津玄師", 210.0),
            Listed("Lemon (Kenshi Yonezu 2018)", "Flower.far, Fumito Iwai", 286.5),
            Listed("Lemon（カラオケ）[Originally Performed By 米津玄師]", "カラオケまねきねこ", 255.5),
        )
        assertEquals(listOf(256.0, 255.9), ranked(query("Lemon", "Kenshi Yonezu", duration = 258), lemon).map { it.seconds })
    }

    @Test
    fun `the names the rule was made for still pass`() {
        // KuGou knows Kenshi Yonezu and Hikaru Utada only by their Japanese names.
        val lemon = listOf(
            Listed("Lemon", "米津玄師", 255.0),
            Listed("Lemon (Live)", "米津玄師", 166.0),
            Listed("Lemon", "米津玄師", 284.0),
            Listed("打上花火", "Daoko、米津玄師", 289.0),
            Listed("Lemon (CHAMA remix)", "米津玄師", 277.0),
        )
        assertEquals(listOf(255.0), ranked(query("Lemon", "Kenshi Yonezu", duration = 258), lemon).map { it.seconds })
        // "Utada" is her name on her English records, not the song's "Hikaru Utada", and the studio
        // "First Love", three seconds off, is another recording than the one from THE FIRST TAKE.
        val firstLove = listOf(
            Listed("First Love - From THE FIRST TAKE", "宇多田ヒカル", 259.0),
            Listed("Come Back To Me", "宇多田ヒカル", 237.0),
            Listed("First Love", "宇多田ヒカル", 257.0),
            Listed("Come Back To Me", "Utada", 237.0),
        )
        val taken = ranked(query("First Love - From THE FIRST TAKE", "Hikaru Utada", duration = 260), firstLove)
        assertEquals(listOf("First Love - From THE FIRST TAKE"), taken.map { it.title })
        // QQ Music gives the reading beside the name.
        val qq = listOf(Listed("Lemon", "米津玄師 (よねづ けんし)", 256.0), Listed("Lemon (柠檬)", "Akie秋绘", 164.0))
        assertEquals(listOf(256.0), ranked(query("Lemon", "Kenshi Yonezu", duration = 258), qq).map { it.seconds })
        // And a single name still meets its other script on its own, as before.
        assertTrue(LyricsMatch.artistMatches(listOf("Kenshi Yonezu"), "米津玄師"))
    }

    @Test
    fun `LRCLIB's choice looks at every entry it gave, not only those with words`() {
        val q = query("Song", "BTS", duration = 200)
        val named = Track(id = 1, trackName = "Song", artistName = "BTS", duration = 230.0)
        val other = Track(id = 2, trackName = "Song", artistName = "倉木麻衣", duration = 200.0, syncedLyrics = "[00:01.00]her words", plainLyrics = "her words")
        assertNull(LyricsMatch.chooseLrcLib(listOf(named, other), q))
        // With nothing in the answer to say otherwise, the other name still stands in, as KuGou's
        // 米津玄師 does for Kenshi Yonezu.
        assertEquals("[00:01.00]her words", LyricsMatch.chooseLrcLib(listOf(other), q))
    }
}
