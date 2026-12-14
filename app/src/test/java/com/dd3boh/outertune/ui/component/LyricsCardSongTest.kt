/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.component

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A card of picked lyrics carries the song those lines are from (VicRattlehead in #general, 10 Dec 2026): the next song
 * starts before its lyrics come, the last song's lines stay up meanwhile, and a card shared in that moment had the next
 * song's title and cover over the last one's lines.
 */
class LyricsCardSongTest {
    private val lyrics = File("src/main/java/com/dd3boh/outertune/ui/component/Lyrics.kt").readText()

    @Test
    fun `the lyrics' own song is kept while it plays`() {
        val kept = lyrics.substringAfter("var lyricsSongDetails by remember { mutableStateOf<MediaMetadata?>(null) }").substringBefore("\n    }\n")
        assertTrue(kept, "LaunchedEffect(mediaMetadata, lyricsSong) {" in kept)
        assertTrue(kept, "if (mediaMetadata != null && mediaMetadata?.id == lyricsSong) lyricsSongDetails = mediaMetadata" in kept)
    }

    @Test
    fun `share takes that song, and the playing one only for lyrics of no song`() {
        val share = lyrics.substringAfter("onShare = {").substringBefore("},")
        assertTrue(share, "cardSong = lyricsSongDetails?.takeIf { it.id == lyricsSong } ?: mediaMetadata" in share)
    }
}
