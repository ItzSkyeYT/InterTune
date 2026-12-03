/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics

import com.dd3boh.outertune.constants.Unreleased
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The order the lyrics sources are asked in (Unreleased.LYRICS_SOURCES). */
class LyricsSourcesTest {

    /** NetEase Cloud Music, where its flag has it: the debug build these tests run in (Unreleased.LYRICS_NETEASE). */
    private val netEase = listOfNotNull("netease".takeIf { Unreleased.LYRICS_NETEASE })

    /** Unison, where its flag has it: the debug build these tests run in (Unreleased.LYRICS_UNISON). */
    private val unison = listOfNotNull("unison".takeIf { Unreleased.LYRICS_UNISON })

    @Test
    fun `nothing set is Better Lyrics first, then the order they were always asked in`() {
        val always = listOf("better_lyrics") + netEase + unison + listOf("youtube_captions", "lrclib", "kugou", "youtube_music")
        assertEquals(always, LyricsSources.order(null))
        assertEquals(always, LyricsSources.order(""))
    }

    @Test
    fun `a set order is kept`() {
        val mine = listOf("lrclib", "kugou", "youtube_music", "better_lyrics", "youtube_captions") + netEase + unison
        assertEquals(mine, LyricsSources.order(LyricsSources.encode(mine)))
    }

    @Test
    fun `a source the setting does not name takes its default place at the end`() {
        // A store from a version with fewer sources, or one written by hand.
        assertEquals(listOf("kugou", "lrclib", "better_lyrics") + netEase + unison + listOf("youtube_captions", "youtube_music"), LyricsSources.order("kugou,lrclib"))
    }

    @Test
    fun `unknown and repeated ids are left out`() {
        assertEquals(listOf("lrclib", "better_lyrics") + netEase + unison + listOf("youtube_captions", "kugou", "youtube_music"), LyricsSources.order("musixmatch, lrclib,lrclib ,"))
    }

    @Test
    fun `NetEase is asked right after Better Lyrics where its flag is on, and is in no order where it is off`() {
        // Right after it, before the sources timed by line: NetEase is only taken for words timed one by one.
        assertEquals(Unreleased.LYRICS_NETEASE, LyricsSources.NETEASE in LyricsSources.DEFAULT)
        if (Unreleased.LYRICS_NETEASE) assertEquals(1, LyricsSources.DEFAULT.indexOf(LyricsSources.NETEASE))
        // A saved order naming it, from a debug build, drops it in a build without it.
        assertEquals(Unreleased.LYRICS_NETEASE, LyricsSources.NETEASE in LyricsSources.order("netease,lrclib"))
    }

    @Test
    fun `Unison is asked right after Better Lyrics and NetEase where its flag is on, and is in no order where it is off`() {
        assertEquals(Unreleased.LYRICS_UNISON, UnisonLyricsProvider.ID in LyricsSources.DEFAULT)
        // Right after Better Lyrics, or after NetEase where its flag has it there too: NetEase is only taken for words
        // timed one by one, so before Unison it never keeps Unison's lines from a song, and Unison's never keep
        // NetEase's word timing from one.
        if (Unreleased.LYRICS_UNISON) assertEquals(LyricsSources.DEFAULT.indexOf(LyricsSources.BETTER_LYRICS) + 1 + netEase.size, LyricsSources.DEFAULT.indexOf(UnisonLyricsProvider.ID))
        // A saved order naming it, from a debug build, drops it in a build without it.
        assertEquals(Unreleased.LYRICS_UNISON, UnisonLyricsProvider.ID in LyricsSources.order("unison,lrclib"))
    }

    @Test
    fun `the lookup and the lyrics search both ask in the set order`() {
        val helper = File("src/main/java/com/dd3boh/outertune/lyrics/LyricsHelper.kt").readText()
        assertTrue("LyricsSources.order(context.dataStore.get(LyricsSourceOrderKey, \"\"))" in helper)
        assertTrue("LyricsLookup.firstFound(lyricsProviders(), query" in helper)
        // The search asks them side by side, and its list keeps them in the set order.
        assertTrue("val providers = lyricsProviders()\n        val found" in helper)
        assertTrue("LyricsResult(provider.name, lyrics, rank = providers.indexOf(provider))" in helper)
        assertTrue("(it + result).sortedBy { r -> r.rank }" in File("src/main/java/com/dd3boh/outertune/viewmodels/LyricsMenuViewModel.kt").readText())
        assertFalse("no fixed list left", "listOf(YouTubeSubtitleLyricsProvider, LrcLibLyricsProvider" in helper)
    }
}
