/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Lyrics the listener chose stay, and only over their own song. The lookup asks its sources one after another, a minute
 * and more on a bad connection. Lyrics picked in Search meanwhile were written over once it ended, on screen and in the
 * database, with "Lyrics not found" too. And a refetch, or an edit finished after the next song had begun, put the last
 * song's lines over the one playing. Read from the source, as RefetchKeepsLyricsTest reads it.
 */
class LyricsChosenStayTest {
    private val src = File("src/main/java/com/dd3boh/outertune")
    private val view = File(src, "ui/component/Lyrics.kt").readText()

    @Test
    fun `what the lookup finds never takes the place of a row written while it asked`() {
        val helper = File(src, "lyrics/LyricsHelper.kt").readText()
        val lookup = helper.substringAfter("private suspend fun resolveLyrics(").substringBefore("\n    }\n")
        assertFalse("every row the lookup writes goes in with insertIfNone: $lookup", "upsert(" in lookup)
        assertTrue(Regex("""\binsertIfNone\(""").findAll(lookup).count() >= 3)
        val dao = File(src, "db/DatabaseDao.kt").readText()
        assertTrue("@Insert(onConflict = OnConflictStrategy.IGNORE)\n    fun insertIfNone(lyrics: LyricsEntity)" in dao)
        // A pick, an edit and a refetch are the listener's word, and do.
        val menu = File(src, "ui/menu/LyricsMenu.kt").readText()
        assertEquals(2, Regex("""\bupsert\(""").findAll(menu).count())
        assertTrue("upsert(" in helper.substringAfter("suspend fun refetch(").substringBefore("\n    }\n"))
    }

    @Test
    fun `nor on screen, until another song's lyrics come`() {
        val taken = view.substringAfter("    LaunchedEffect(playerLyrics) {").substringBefore("\n    }\n")
        val kept = taken.indexOf("if (playerLyrics != null && playerLyrics?.first == chosenFor) return@LaunchedEffect")
        assertTrue(taken, kept >= 0 && kept < taken.indexOf("chosenFor = null"))
        assertTrue(taken, taken.indexOf("chosenFor = null") < taken.indexOf("lyricsModel = playerLyrics?.second"))
    }

    @Test
    fun `lyrics that come once the next song plays stay off its lines`() {
        val shown = view.substringAfter("onRefreshRequest = {").substringBefore("onDismiss = menuState::dismiss")
        val same = shown.indexOf("if (mediaMetadata.id == playerConnection.mediaMetadata.value?.id) {")
        assertTrue(shown, same >= 0)
        for (set in listOf("chosenFor = mediaMetadata.id", "lyricsModel = it ?: LyricsEntity.uninitializedLyric", "lyricsSong = mediaMetadata.id")) {
            assertTrue("$set: $shown", shown.indexOf(set) > same)
        }
    }
}
