/*
 * Cinematic Music design language for InterTune
 *
 * Copyright (C) 2026 InterTune Cinematic UI contributors
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.theme.cinematic

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * The schemes are what every screen actually reads. The palette test proves the raw tokens match
 * the reference; this one proves the Material roles built from them stay consistent and readable,
 * including in the light adaptation the web design does not define.
 */
class CinematicSchemeTest {

    private val dark: ColorScheme = cinematicDarkColorScheme()
    private val pureBlack: ColorScheme = cinematicDarkColorScheme(pureBlack = true)
    private val light: ColorScheme = cinematicLightColorScheme()

    @Test
    fun `dark scheme roles come from the palette`() {
        assertEquals(CinematicPalette.Background, dark.background)
        assertEquals(CinematicPalette.BackgroundSecondary, dark.surface)
        assertEquals(CinematicPalette.Accent, dark.primary)
        assertEquals(CinematicPalette.OnAccent, dark.onPrimary)
        assertEquals(CinematicPalette.Text, dark.onBackground)
        assertEquals(CinematicPalette.TextMuted, dark.onSurfaceVariant)
    }

    @Test
    fun `pure black replaces the background and surface, never the accent`() {
        assertEquals(Color.Black, pureBlack.background)
        assertEquals(Color.Black, pureBlack.surface)
        assertEquals(CinematicPalette.Accent, pureBlack.primary)
        assertEquals(CinematicPalette.Text, pureBlack.onBackground)
    }

    @Test
    fun `body and label text is readable in every scheme`() {
        // WCAG AA for body text is 4.5:1; the muted tone is the darkest ink the design uses.
        for ((name, scheme) in listOf("dark" to dark, "light" to light)) {
            assertPair(name, "onBackground", scheme.onBackground, scheme.background, 4.5)
            assertPair(name, "onSurface", scheme.onSurface, scheme.surface, 4.5)
            assertPair(name, "onSurfaceVariant", scheme.onSurfaceVariant, scheme.surface, 4.5)
            assertPair(name, "onPrimaryContainer", scheme.onPrimaryContainer, scheme.primaryContainer, 4.5)
        }
    }

    @Test
    fun `accent ink stays readable on both ends of the primary gradient`() {
        assertPair("dark", "onPrimary/accent", dark.onPrimary, CinematicPalette.Accent, 4.5)
        assertPair("dark", "onPrimary/accentStrong", dark.onPrimary, CinematicPalette.AccentStrong, 4.5)
        assertPair("light", "onPrimary/accent", light.onPrimary, CinematicPalette.LightAccent, 4.5)
    }

    @Test
    fun `light scheme really is light and dark really is dark`() {
        assertTrue("light background luminance", light.background.luminance() > 0.8f)
        assertTrue("light onBackground luminance", light.onBackground.luminance() < 0.1f)
        assertTrue("dark background luminance", dark.background.luminance() < 0.05f)
        assertTrue("dark onBackground luminance", dark.onBackground.luminance() > 0.8f)
    }

    @Test
    fun `design tokens follow a foreign Material scheme`() {
        // The masthead and every empty state render in the Material You appearance too. Their
        // tokens must describe that scheme, not the Cinematic dark palette (which drew light ink
        // on a light page before this mapping existed).
        val lightTokens = cinematicColorsFor(light)
        assertEquals(light.onBackground, lightTokens.text)
        assertEquals(light.onSurfaceVariant, lightTokens.textMuted)
        assertEquals(light.primary, lightTokens.accent)
        assertEquals(light.onPrimary, lightTokens.onAccent)
        assertEquals(light.outlineVariant, lightTokens.hairline)
        assertFalse(lightTokens.isDark)

        val darkTokens = cinematicColorsFor(dark)
        assertEquals(dark.background, darkTokens.background)
        assertEquals(dark.surface, darkTokens.backgroundSecondary)
        assertTrue(darkTokens.isDark)
    }

    @Test
    fun `hairlines are theme aware rather than white`() {
        assertTrue("dark hairline is light", CinematicPalette.Hairline.luminance() > 0.5f)
        assertTrue("light hairline is dark", CinematicPalette.LightHairline.luminance() < 0.5f)
        assertNotEquals(CinematicPalette.Hairline, CinematicPalette.LightHairline)
        // Visible, but still a hairline: not so strong that it becomes a divider of its own.
        assertTrue(CinematicPalette.Hairline.alpha in 0.05f..0.35f)
        assertTrue(CinematicPalette.LightHairline.alpha in 0.05f..0.35f)
    }

    @Test
    fun `the radius scale rises from small to extra large`() {
        val radii = listOf(
            CinematicDimens.RadiusSmall,
            CinematicDimens.RadiusMedium,
            CinematicDimens.RadiusLarge,
            CinematicDimens.RadiusXLarge,
        ).map { it.value }
        assertEquals(radii.sorted(), radii)
        assertTrue(radii.distinct().size == radii.size)
        assertTrue("touch target is at least 48dp", CinematicDimens.MinTouchTarget >= 48.dp)
    }

    private fun assertPair(name: String, role: String, fg: Color, bg: Color, minimum: Double) {
        val ratio = contrastRatio(fg, bg)
        assertTrue("$name $role was ${"%.2f".format(ratio)}:1", ratio >= minimum)
    }

    private fun contrastRatio(foreground: Color, background: Color): Double {
        val a = foreground.luminance().toDouble()
        val b = background.luminance().toDouble()
        return (max(a, b) + 0.05) / (min(a, b) + 0.05)
    }
}
