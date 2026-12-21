/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.component

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Lyrics of a song that began with no connection. Every source failed at once, the view said "Lyrics not found", and
 * went on saying it to the song's end, though the signal was back a moment later. They are looked for again as it comes
 * back. The view's part is read from the source, as LyricsConnectionTest reads it.
 */
class LyricsBackOnlineTest {
    @Test
    fun `only the change from offline to online is coming back`() {
        val began = BackOnline(online = true)
        assertEquals("the first look, online", false, began.isBack(true))
        assertEquals(listOf(false, false, true, false, false, true), listOf(false, false, true, true, false, true).map(began::isBack))
        assertTrue("the app opened in the tunnel", BackOnline(online = false).isBack(true))
    }

    @Test
    fun `coming back looks again for a song shown with none, and for no other`() {
        val view = File("src/main/java/com/dd3boh/outertune/ui/component/Lyrics.kt").readText()
        assertTrue("remember(playerConnection, looks) { flow { emitAll(playerConnection.currentLyrics) } }.collectAsState(initial = null)" in view)
        val effect = view.substringAfter("LaunchedEffect(online) {").substringBefore("\n    }\n")
        assertTrue(effect, effect.trimStart().startsWith("if (backOnline.isBack(online) && lyricsModel == uninitializedLyric) {"))
        // What was noted of the song while a source was out of reach goes first, or it would answer "none" once more.
        val forgotten = effect.indexOf("lyricsSong?.let { playerConnection.service.lyricsHelper.lookAgain(it) }")
        assertTrue(effect, forgotten >= 0 && forgotten < effect.indexOf("looks++"))
        val helper = File("src/main/java/com/dd3boh/outertune/lyrics/LyricsHelper.kt").readText()
        assertTrue(helper.substringAfter("fun lookAgain(id: String) {").trimStart().startsWith("noneLately.remove(id)"))
    }
}
