/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.watch

import com.dd3boh.outertune.playback.AutoArt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A watch is only ever sent a cover of a song, an album, a playlist or an artist, named as the phone names them. */
class WatchArtTest {

    @Test
    fun `the four kinds of cover are served`() {
        assertEquals("song" to "dQw4w9WgXcQ", WatchArt.parse("song/dQw4w9WgXcQ"))
        assertEquals("album" to "MPREb_abc", WatchArt.parse("album/MPREb_abc"))
        assertEquals("playlist" to "LP_LIKED", WatchArt.parse("playlist/LP_LIKED"))
        assertEquals("artist" to "UCabc", WatchArt.parse("artist/UCabc"))
        assertEquals("song/abc", WatchArt.id(WatchArt.SONG, "abc"))
    }

    @Test
    fun `the kinds are the car's, so both find covers the same way`() {
        assertEquals(setOf(AutoArt.SONG, AutoArt.ALBUM, AutoArt.PLAYLIST, AutoArt.ARTIST), setOf(WatchArt.SONG, WatchArt.ALBUM, WatchArt.PLAYLIST, WatchArt.ARTIST))
    }

    @Test
    fun `anything else is refused`() {
        for (refused in listOf("", "song", "song/", "file/x", "../song/x", "song/a/b", "song/../../etc", "Song/x", "song/a\u0000b", "song/" + "x".repeat(300))) {
            assertNull(refused, WatchArt.parse(refused))
        }
    }

    @Test
    fun `a row's cover is small, a screen's is under 20 KB and never over 256 px`() {
        assertEquals(64 to 4_000, WatchArt.limits(64))
        assertEquals(64 to 4_000, WatchArt.limits(32))
        assertEquals(192 to 20_000, WatchArt.limits(192))
        assertEquals(256 to 20_000, WatchArt.limits(1024))
    }
}
