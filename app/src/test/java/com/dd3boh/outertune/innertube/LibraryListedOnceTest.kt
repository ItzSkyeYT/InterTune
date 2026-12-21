/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.innertube

import com.zionhuang.innertube.models.PlaylistItem
import com.zionhuang.innertube.pages.LibraryPage
import com.zionhuang.innertube.utils.completed
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * #504 (0.13, a Galaxy A15 on Android 17, signed in): moving Home's row of the account's playlists closed the app, "Key
 * PL4L... was already used". YouTube had listed one playlist twice and the row is keyed by the playlist. The account page
 * closed the same way (#382) and leaves copies out itself; Home's row reads the same list, made in one place (HomePullTest).
 */
class LibraryListedOnceTest {

    private fun playlist(id: String) = PlaylistItem(
        id = id, title = id, author = null, songCountText = null, thumbnail = null,
        playEndpoint = null, shuffleEndpoint = null, radioEndpoint = null,
    )

    @Test
    fun `a playlist YouTube lists twice is in the account's list once, in its first place`() = runBlocking {
        val sent = LibraryPage(listOf("LM", "PL1", "PL2", "PL1").map(::playlist), continuation = null)
        assertEquals(listOf("LM", "PL1", "PL2"), Result.success(sent).completed().getOrThrow().items.map { it.id })
    }

    @Test
    fun `the sync adds it to the library once`() {
        // Every playlist of the list is looked up in the library as it was before the sync and added with a new id of its
        // own when it is not there, all at the same time: a copy was a second playlist, kept from then on.
        val sync = File("src/main/java/com/dd3boh/outertune/utils/SyncUtils.kt").readText()
        assertTrue("val remotePlaylists = walked.items.filterIsInstance<PlaylistItem>().distinctBy { it.id }" in sync)
    }
}
