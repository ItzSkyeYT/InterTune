/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * What went wrong with a song can be read wherever the player's title can.
 *
 * It stands on the player's own background, in the cover's place, and chose its colour by itself:
 * white in the light theme, where that background is whitened. Without a cover it was white on
 * white, Retry and Report with it, and a song YouTube removed has no cover left to load.
 */
class PlaybackErrorColourTest {

    private fun source(name: String) = File("src/main/java/com/dd3boh/outertune/ui/player/$name").readText()

    @Test
    fun `the error has the colour of the player's other words`() {
        assertTrue("the title and the controls", "val onBackgroundColor = onPlayerBackground(playerBackground, useDarkTheme)" in source("Player.kt"))
        val error = source("ThumbnailPlaybackError.kt")
        assertTrue("the error", "val textColor = onPlayerBackground(playerBackground, useDarkTheme)" in error)
        assertFalse("white, on what the light theme whitens", "onPrimary" in error)
    }
}
