/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDateTime

/**
 * The turning wheel at the top of a playlist, an album, Liked songs or Downloaded songs cancels what is still coming down.
 * It called removeDownload for every song of the list: one tap while a single song was on its way took hundreds of finished
 * downloads away, with their files, and asked nothing.
 */
class CancelKeepsFinishedTest {
    private val landed = LocalDateTime.of(2026, 12, 1, 12, 0)
    private val main = "src/main/java/com/dd3boh/outertune"

    @Test
    fun `only the songs on their way are taken back`() {
        val downloads = mapOf(
            "finished" to landed,
            "coming" to DownloadUtil.STATE_DOWNLOADING,
            "failed" to DownloadUtil.STATE_INVALID,
        )
        assertEquals(listOf("coming"), stillOnTheirWay(listOf("finished", "coming", "failed", "never asked for", "coming"), downloads))
    }

    @Test
    fun `nothing on its way, nothing taken back`() {
        assertEquals(emptyList<String>(), stillOnTheirWay(listOf("a", "b"), mapOf("a" to landed)))
    }

    @Test
    fun `every page's wheel cancels and never removes`() {
        val pages = listOf("playlist/LocalPlaylistScreen", "playlist/AutoPlaylistScreen", "playlist/OnlinePlaylistScreen", "AlbumScreen")
        for (page in pages) {
            val wheel = File("$main/ui/screens/$page.kt").readText()
                .substringAfter("Download.STATE_DOWNLOADING -> {").substringBefore("CircularProgressIndicator(")
            assertTrue(page, "downloadUtil.cancelDownloads(" in wheel)
            assertFalse(page, "removeDownload" in wheel)
        }
    }

    @Test
    fun `so does Cancel in the menu of a list`() {
        for (menu in listOf("AlbumMenu", "YouTubeAlbumMenu", "PlaylistMenu", "YouTubePlaylistMenu", "SelectionSongsMenu")) {
            val entry = File("$main/ui/menu/$menu.kt").readText().substringAfter("DownloadGridMenu(\n").substringBefore("onRemoveDownload = {")
            assertTrue(menu, "onCancelDownload = { downloadUtil.cancelDownloads(" in entry)
        }
    }
}
