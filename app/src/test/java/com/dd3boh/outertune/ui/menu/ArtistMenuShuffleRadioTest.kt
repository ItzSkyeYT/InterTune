/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.menu

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * An artist from the library or a search result can come without its Shuffle and Radio, and its menu showed
 * neither (found 9 Dec 2026 while fixing a playlist's Play and Shuffle). The menu now asks the artist's page for
 * them as it opens, the way the album menu asks for an album's songs.
 */
class ArtistMenuShuffleRadioTest {
    private val menu = File("src/main/java/com/dd3boh/outertune/ui/menu/YouTubeArtistMenu.kt").readText()

    @Test
    fun `missing endpoints are asked of the artist's page`() {
        assertTrue("if (artist.radioEndpoint == null || artist.shuffleEndpoint == null) {" in menu)
        assertTrue("YouTube.artist(artist.id).onSuccess { fromPage = it.artist }" in menu)
        assertTrue("val radioEndpoint = artist.radioEndpoint ?: fromPage?.radioEndpoint" in menu)
        assertTrue("val shuffleEndpoint = artist.shuffleEndpoint ?: fromPage?.shuffleEndpoint" in menu)
    }

    @Test
    fun `the grid offers what either gives`() {
        assertTrue("        radioEndpoint?.let { watchEndpoint ->" in menu)
        assertTrue("        shuffleEndpoint?.let { watchEndpoint ->" in menu)
        assertFalse("artist.radioEndpoint?.let" in menu)
        assertFalse("artist.shuffleEndpoint?.let" in menu)
    }
}
