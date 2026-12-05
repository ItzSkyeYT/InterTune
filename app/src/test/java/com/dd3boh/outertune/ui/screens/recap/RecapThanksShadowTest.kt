/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.recap

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The thank-you title's hard shadow follows the size the title is drawn at (5 Dec 2026): at a heading's size, where the
 * slide draws it to fit large text, the design's 5 by 6 dp offset made "Merci" look printed twice.
 */
class RecapThanksShadowTest {
    private val density = Density(2f)

    @Test
    fun `at the design's size the shadow is the design's 5 dp across and 6 down`() {
        val shadow = thanksTitleShadow(THANKS_TITLE_SIZE, density)
        assertEquals(10f, shadow.offset.x, 0.001f)
        assertEquals(12f, shadow.offset.y, 0.001f)
        assertEquals(0f, shadow.blurRadius, 0.001f)
    }

    @Test
    fun `drawn smaller, the shadow is as much smaller`() {
        val half = thanksTitleShadow(42.sp, density)
        assertEquals(5f, half.offset.x, 0.001f)
        assertEquals(6f, half.offset.y, 0.001f)
        val heading = thanksTitleShadow(RecapType.h1.fontSize, density)
        assertEquals(10f * RecapType.h1.fontSize.value / 84f, heading.offset.x, 0.001f)
        assertTrue("a heading's title throws a shorter shadow than the design's", heading.offset.y < 12f)
    }

    @Test
    fun `the title narrowed to fit its line gets its shadow from the same place`() {
        val thanks = File("src/main/java/com/dd3boh/outertune/ui/screens/recap/RecapSlides.kt").readText()
            .substringAfter("internal fun ThanksSlide(").substringBefore("\n}\n")
        assertTrue(thanks.contains("fun titled(size: TextUnit) = RecapType.h1.copy(fontSize = size, lineHeight = 0.92.em, shadow = thanksTitleShadow(size, density))"))
        assertTrue(thanks.contains("style = if (wide <= roomPx) big else titled(big.fontSize * (roomPx / wide * 0.98f)),"))
        assertFalse("no fixed offset left on the title", thanks.contains("Offset(with(density) { 5.dp.toPx() }"))
    }
}
