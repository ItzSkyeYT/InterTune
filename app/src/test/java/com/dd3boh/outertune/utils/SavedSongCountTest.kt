/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A playlist saved or synced keeps the song count its page gives, read whole: "1,234 songs" was saved as 1, the
 * first run of digits, where the liked songs' header already read it as LikedSync.parseSongCount does.
 */
class SavedSongCountTest {
    private fun src(path: String) = File("src/main/java/com/dd3boh/outertune/$path").readText()

    @Test
    fun `every place that saves a playlist reads its count whole`() {
        for (path in listOf("db/daos/PlaylistsDao.kt", "ui/menu/YouTubePlaylistMenu.kt", "utils/SyncUtils.kt")) {
            val text = src(path)
            assertFalse(path, "Regex(\"\"\"\\d+\"\"\").find(it)?.value?.toIntOrNull()" in text)
            assertTrue(path, "remoteSongCount = LikedSync.parseSongCount(" in text)
        }
    }

    @Test
    fun `counts past a thousand in three languages`() {
        assertEquals(1234, LikedSync.parseSongCount("1,234 songs"))
        assertEquals(1234, LikedSync.parseSongCount("1\u202f234 titres"))
        assertEquals(1234, LikedSync.parseSongCount("1.234 Titel"))
        assertEquals(31, LikedSync.parseSongCount("31 tracks"))
    }
}
