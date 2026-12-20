/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.component

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A tablet's mini player floats in the middle of the page (Landscape.floatingMini, his B of 20 Dec 2026), and the player
 * opens out of it: from the panel's place and size to the whole window (experiments/features/tablet-player/floating-panel/
 * DESIGN.md). Worked out in the window's pixels on his Tab S4 on its side: 2560 x 1600 at 2.25 a dp, the panel 440dp
 * wide from 388.9dp, over a 15dp gesture bar and an 8dp gap.
 */
class TabletPlayerGrowsTest {
    private val d = 2.25f
    private val w = 2560f
    private val h = 1600f
    private val spanLeft = 388.9f * d
    private val spanWidth = 440f * d
    private val below = (15f + 8f) * d
    private val panelHeight = 64f * d
    private val sheetRadius = 16f * d

    /** The tablet's own panel: the whole box, 16dp corners. */
    private val panel = floatArrayOf(0f, 0f, 16f * d)

    /** The glass or the plain pane: 8dp in, 2dp from top and foot, 24dp corners. */
    private val glass = floatArrayOf(8f * d, 2f * d, 24f * d)

    /** Where the sheet's top is at [progress]: from the panel's top to the window's. */
    private fun sheetTop(progress: Float) = (h - below - panelHeight) * (1f - progress)

    private fun at(progress: Float, pane: FloatArray = panel, expanded: Boolean = false, top: Float = sheetTop(progress.coerceAtLeast(0f))) =
        growingBounds(
            progress = progress, expanded = expanded, windowWidth = w, windowHeight = h, sheetTop = top, spanLeft = spanLeft,
            spanWidth = spanWidth, below = below, insetX = pane[0], insetY = pane[1], radius = pane[2], sheetRadius = sheetRadius,
        )

    @Test
    fun `at rest it is the panel itself, or the glass pane in it`() {
        val p = at(0f)
        assertEquals(spanLeft, p.left, 0.01f)
        assertEquals(spanLeft + spanWidth, p.right, 0.01f)
        assertEquals(h - below - panelHeight, p.top, 0.01f)
        assertEquals(h - below, p.bottom, 0.01f)
        assertEquals(16f * d, p.topRadius, 0.01f)
        assertEquals(16f * d, p.bottomRadius, 0.01f)
        val g = at(0f, glass)
        assertEquals(spanLeft + 8f * d, g.left, 0.01f)
        assertEquals(spanLeft + spanWidth - 8f * d, g.right, 0.01f)
        assertEquals(h - below - panelHeight + 2f * d, g.top, 0.01f)
        assertEquals(h - below - 2f * d, g.bottom, 0.01f)
        assertEquals(24f * d, g.topRadius, 0.01f)
        assertEquals(24f * d, g.bottomRadius, 0.01f)
    }

    @Test
    fun `from 40 percent of the way it is the whole window, its lower corners square and its top ones the sheet's`() {
        for (progress in listOf(FloatingGrownBy, 0.5f, 0.8f, 0.99f)) {
            for (pane in listOf(panel, glass)) {
                val b = at(progress, pane)
                assertEquals("$progress", 0f, b.left, 0.01f)
                assertEquals("$progress", w, b.right, 0.01f)
                assertEquals("$progress", sheetTop(progress), b.top, 0.01f)
                assertEquals("$progress", h, b.bottom, 0.01f)
                assertEquals("$progress", sheetRadius, b.topRadius, 0.01f)
                assertEquals("$progress", 0f, b.bottomRadius, 0.01f)
            }
        }
        // Open, square all round, as the player has always been.
        val open = at(1f, expanded = true)
        assertEquals(0f, open.topRadius)
        assertEquals(0f, open.bottomRadius)
        assertEquals(0f, open.top, 0.01f)
    }

    @Test
    fun `it only ever grows on the way up, and pulled down to go it stays the panel`() {
        var before = at(0f)
        var progress = 0.01f
        while (progress <= 1f) {
            val now = at(progress)
            assertTrue("$progress", now.left <= before.left + 0.001f)
            assertTrue("$progress", now.right >= before.right - 0.001f)
            assertTrue("$progress", now.bottom >= before.bottom - 0.001f)
            assertTrue("$progress", now.top <= before.top + 0.001f)
            assertTrue("$progress", now.bottomRadius <= before.bottomRadius + 0.001f)
            before = now
            progress += 0.01f
        }
        // Pulled down below its place (swiped away): the panel's size, wherever the sheet's top is.
        val going = at(-0.2f, top = h - below - panelHeight + 40f)
        assertEquals(spanLeft, going.left, 0.01f)
        assertEquals(spanLeft + spanWidth, going.right, 0.01f)
        assertEquals(h - below - panelHeight + 40f, going.top, 0.01f)
    }

    @Test
    fun `the player's colours fill it from the first frames, and nothing at rest`() {
        assertEquals(0f, floatingFill(0f))
        assertEquals(0f, floatingFill(-0.3f))
        assertEquals(0.5f, floatingFill(FloatingFilledBy / 2), 0.0001f)
        assertEquals(1f, floatingFill(FloatingFilledBy))
        assertEquals(1f, floatingFill(0.5f))
        assertEquals(0.06f, FloatingFilledBy)
    }

    @Test
    fun `the player's controls come in once it is nearly as wide as the window, and it is by the time they are all there`() {
        val sheet = File("src/main/java/com/dd3boh/outertune/ui/component/BottomSheet.kt").readText()
        // The player's own content: from 15% to 40% of the way, as before.
        assertTrue("alpha = ((state.progress - 0.15f) * 4).coerceIn(0f, 1f)" in sheet)
        assertEquals(0.4f, FloatingGrownBy)
        assertEquals(1f, floatingGrowth(0.4f), 0.0001f)
        // At 15% it has more than half of the way to the window's sides behind it.
        assertTrue(floatingGrowth(0.15f) > 0.5f)
    }

    @Test
    fun `the sheet draws it in the drawing pass from where it is, and only for a floating panel`() {
        val sheet = File("src/main/java/com/dd3boh/outertune/ui/component/BottomSheet.kt").readText()
        assertTrue("floatingPane: FloatingPane? = null," in sheet)
        // The player's colours under it: clipped to it and filling it, the page around it not dimmed.
        val background = sheet.substringAfter("if (floatingPane != null && collapsedSpan != null) {").substringBefore("} else {")
        assertTrue(background, "alpha = floatingFill(state.progress)" in background)
        assertTrue(background, "shape = GrowingShape(growing(this, state, collapsedSpan, floatingPane), dy = 0f)" in background)
        assertTrue(background, "clip = true" in background)
        // The sheet itself: the sheet's own top corners at rest, the growing player once it moves, in its place.
        val own = sheet.substringAfter("} else if (floatingPane != null && collapsedSpan != null) Modifier.graphicsLayer {").substringBefore("} else Modifier.clip(")
        assertTrue(own, "shape = if (state.isCollapsed) TopCorners" in own)
        assertTrue(own, "else GrowingShape(growing(this, state, collapsedSpan, floatingPane), dy = sheetTop(this, state))" in own)
        assertTrue("private val TopCorners = RoundedCornerShape(topStart = SheetCorner, topEnd = SheetCorner)" in sheet)
        assertTrue("(state.expandedBound - state.value).roundToPx().coerceAtLeast(0)" in sheet)
        // Without a floating panel the background fades over the whole window and the sheet clips as they always have.
        assertTrue("alpha = (1.4f * (state.progress.coerceAtLeast(0.1f) - 0.1f).pow(0.5f)).coerceIn(0f, 1f)" in sheet)
        assertTrue("topStart = if (!state.isExpanded) 16.dp else 0.dp," in sheet)
    }

    @Test
    fun `a tap on the floating panel ripples in the panel's shape, not down into the clear gap under it`() {
        val sheet = File("src/main/java/com/dd3boh/outertune/ui/component/BottomSheet.kt").readText()
        // The whole box still takes the touch, with no ripple of its own; the pane draws the press, clipped to its corners.
        assertTrue("if (floatingPane != null && collapsedSpan != null) Modifier.clickable(press, indication = null, onClick = state::expandSoft)" in sheet)
        val pane = sheet.substringAfter("collapsedContent()\n").substringBefore("\n            }")
        assertTrue(pane, ".padding(horizontal = floatingPane.insetX, vertical = floatingPane.insetY)" in pane)
        assertTrue(pane, ".height(MiniPlayerHeight - floatingPane.insetY * 2)" in pane)
        assertTrue(pane, ".clip(RoundedCornerShape(floatingPane.radius))" in pane)
        assertTrue(pane, ".indication(press, LocalIndication.current)" in pane)
        // Anywhere else the box ripples as it always has.
        assertTrue("else Modifier.clickable(\n                            onClick = state::expandSoft\n                        )" in sheet)
    }
}
