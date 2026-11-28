/*
 * Cinematic Music design language for InterTune
 *
 * Copyright (C) 2026 InterTune Cinematic UI contributors
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.theme.cinematic

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * The design tokens are the contract between the Cinematic Music reference and this app. These
 * tests fail if a value drifts from the reference stylesheet, or if the chosen pairings stop
 * being readable. They run on the JVM; no device or Compose runtime is needed.
 */
class CinematicPaletteTest {

    // The values documented by Cinematic Music's src/styles/global.css :root block.
    private val referenceBackground = 0xFF08090D.toInt()
    private val referenceBackgroundSecondary = 0xFF11131A.toInt()
    private val referenceSurface = 0xFF191B25.toInt()
    private val referenceText = 0xFFF4F1F8.toInt()
    private val referenceTextMuted = 0xFFA3A0AE.toInt()
    private val referenceAccent = 0xFFA78BFA.toInt()
    private val referenceAccentStrong = 0xFF7C6BFF.toInt()
    private val referenceDivider = 0xFF282936.toInt()

    @Test
    fun `palette matches the Cinematic Music reference tokens`() {
        assertEquals(referenceBackground, CinematicPalette.Background.toArgbInt())
        assertEquals(referenceBackgroundSecondary, CinematicPalette.BackgroundSecondary.toArgbInt())
        assertEquals(referenceSurface, CinematicPalette.Surface.toArgbInt())
        assertEquals(referenceText, CinematicPalette.Text.toArgbInt())
        assertEquals(referenceTextMuted, CinematicPalette.TextMuted.toArgbInt())
        assertEquals(referenceAccent, CinematicPalette.Accent.toArgbInt())
        assertEquals(referenceAccentStrong, CinematicPalette.AccentStrong.toArgbInt())
        assertEquals(referenceDivider, CinematicPalette.Divider.toArgbInt())
    }

    @Test
    fun `primary text is readable on every dark surface`() {
        for (surface in listOf(referenceBackground, referenceBackgroundSecondary, referenceSurface)) {
            val ratio = contrastRatio(referenceText, surface)
            assertTrue("text on ${surface.toHex()} was $ratio:1", ratio >= 7.0)
        }
    }

    @Test
    fun `muted text keeps the 4_5 to 1 body minimum`() {
        val ratio = contrastRatio(referenceTextMuted, referenceBackground)
        assertTrue("muted text on background was $ratio:1", ratio >= 4.5)
    }

    @Test
    fun `accent is readable as text and under the primary button's ink`() {
        val onBackground = contrastRatio(referenceAccent, referenceBackground)
        assertTrue("accent on background was $onBackground:1", onBackground >= 4.5)

        // .button--primary writes #0A0713 on the lavender gradient; check both ends of it.
        val onAccent = contrastRatio(CinematicPalette.OnAccent.toArgbInt(), referenceAccent)
        val onStrong = contrastRatio(CinematicPalette.OnAccent.toArgbInt(), referenceAccentStrong)
        assertTrue("button ink on accent was $onAccent:1", onAccent >= 4.5)
        assertTrue("button ink on accent-strong was $onStrong:1", onStrong >= 4.5)
    }

    @Test
    fun `light palette stays readable`() {
        val text = CinematicPalette.LightText.toArgbInt()
        val muted = CinematicPalette.LightTextMuted.toArgbInt()
        val background = CinematicPalette.LightBackground.toArgbInt()
        assertTrue(contrastRatio(text, background) >= 7.0)
        assertTrue(contrastRatio(muted, background) >= 4.5)
    }

    // --- helpers -------------------------------------------------------------------------

    private fun Color.toArgbInt(): Int {
        val r = (red * 255f + 0.5f).toInt().coerceIn(0, 255)
        val g = (green * 255f + 0.5f).toInt().coerceIn(0, 255)
        val b = (blue * 255f + 0.5f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun Int.toHex() = "#%08X".format(this)

    private fun contrastRatio(foreground: Int, background: Int): Double {
        val a = relativeLuminance(foreground)
        val b = relativeLuminance(background)
        return (max(a, b) + 0.05) / (min(a, b) + 0.05)
    }

    private fun relativeLuminance(argb: Int): Double {
        fun channel(shift: Int): Double {
            val c = ((argb shr shift) and 0xFF) / 255.0
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }
}
