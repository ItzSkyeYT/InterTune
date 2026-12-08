/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A page under its big cover (Unreleased.COVER_PAGES, #289) fades into the player's own background while one of its
 * songs plays, so that the player opens over the same picture: it has to be drawn with the player's numbers. Read from
 * both sources, as LyricsVideoShadeTest reads the player's for the lyrics video.
 */
class CoverPageTest {

    private fun source(path: String) = File("src/main/java/com/dd3boh/outertune/$path").readText()

    @Test
    fun `the page's playing background is drawn with the player's own numbers`() {
        val player = source("ui/player/Player.kt")
        val page = source("ui/screens/CoverPage.kt")
        for (line in listOf(
            "val glassT = if (liquidGlass) glassIntensity.coerceIn(0f, 1f) else 0f",
            "val stockOverlayAlpha = if (useDarkTheme) 0.4f else 0.55f",
            "lerp(stockOverlayAlpha, 0f, glassT)",
            "val artworkAlpha = lerp(1f, 0.5f, glassT)",
            "val gradientAlpha = lerp(0.8f, 0.4f, glassT)",
            "val blurRadius = lerp(if (useDarkTheme) 150f else 100f, 100f, glassT).dp",
            "val sigma = with(LocalDensity.current) { blurRadius.toPx() } * 0.57735f + 0.5f",
            "rememberPreference(PlayerGlassIntensityKey, defaultValue = 1f)",
            "rememberPreference(PlayerLiquidGlassKey, defaultValue = false)",
            ".background(MaterialTheme.colorScheme.surfaceColorAtElevation(NavigationBarDefaults.Elevation))",
            "tap = playerConnection.service.levelTap,",
        )) {
            assertTrue("Player.kt no longer has: $line", player.contains(line))
            assertTrue("CoverPage.kt no longer draws as the player does: $line", page.contains(line))
        }
    }

    @Test
    fun `the page decides the background as the player does`() {
        val player = source("ui/player/Player.kt")
        val page = source("ui/screens/CoverPage.kt")
        for (line in listOf(
            "if (playerBackground == PlayerBackgroundStyle.LIVING && !Unreleased.LIVING_BACKGROUND) DEFAULT_PLAYER_BACKGROUND",
            "else BatteryUse.playerBackground(playerBackground, LocalBatteryMode.current, DEFAULT_PLAYER_BACKGROUND)",
            "val effectivePlayerBackground = if (chosenPlayerBackground == PlayerBackgroundStyle.BLUR && LocalConfiguration.current.smallestScreenWidthDp >= 600) {",
        )) assertTrue("Player.kt changed how it picks its background, and drawnPlayerBackground follows it: $line", player.contains(line))
        assertTrue(page.contains("val chosen = if (stored == PlayerBackgroundStyle.LIVING && !Unreleased.LIVING_BACKGROUND) DEFAULT_PLAYER_BACKGROUND"))
        assertTrue(page.contains("else BatteryUse.playerBackground(stored, mode, DEFAULT_PLAYER_BACKGROUND)"))
        assertTrue(page.contains("return if (chosen == PlayerBackgroundStyle.BLUR && smallestScreenWidthDp >= 600) PlayerBackgroundStyle.GRADIENT else chosen"))
    }

    @Test
    fun `the theme and the background need Dynamic theme, the background a player background of the cover`() {
        val page = source("ui/screens/CoverPage.kt")
        assertTrue(page.contains("if (!dynamic || cover == null) {"))
        assertTrue(page.contains("return style.takeIf { dynamic && it != PlayerBackgroundStyle.FOLLOW_THEME }"))
    }
}
