/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 3 Dec 2026: on a tablet on its side Home's second column ran past the screen's edge, its ⋮ cut in half at 960x600. A
 * card's width was a share of the whole window, the rail's 80dp with it, and the snap placed it by its share of the row,
 * so a fling stopped 19dp past a card's edge too. It is a share of its row now, never more than half of it with two.
 */
class HomeCardWidthTest {

    @Test
    fun `two cards to a row stay inside the row on a tablet on its side`() {
        // 960x600, the rail 80: two of 440, not 456 (32dp past the edge).
        assertEquals(440f, homeCardWidth(window = 960.dp, row = 880.dp).value, 0.01f)
        // 1536x960: 728, not 729.6 (3dp past the edge, inside the card's own padding).
        assertEquals(728f, homeCardWidth(window = 1536.dp, row = 1456.dp).value, 0.01f)
        // A phone on its side, 851dp with the rail: half its row.
        assertEquals(385.5f, homeCardWidth(window = 851.dp, row = 771.dp).value, 0.01f)
    }

    @Test
    fun `upright a card is what it was`() {
        // A tablet upright has no rail: 0.475 of the window, a sliver of the third card showing.
        assertEquals(380f, homeCardWidth(window = 800.dp, row = 800.dp).value, 0.01f)
        // A phone: 0.94 of it, a sliver of the next one showing.
        assertEquals(412f * 0.94f, homeCardWidth(window = 412.dp, row = 412.dp).value, 0.01f)
    }

    @Test
    fun `a card is measured in its row, and a fling stops with one at the row's start`() {
        val home = File("src/main/java/com/dd3boh/outertune/ui/screens/HomeScreen.kt").readText()
        assertTrue(home.contains("val horizontalLazyGridItemWidth = homeCardWidth(window = maxWidth, row = rowWidth)"))
        assertTrue(home.contains(".add(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal))"))
        // The snap's share is the card's share of the row: layoutSize * share / 2 - itemSize / 2 is then nought.
        assertTrue(home.contains("val horizontalLazyGridItemWidthFactor = horizontalLazyGridItemWidth / rowWidth"))
        assertEquals(3, Regex("""\(layoutSize \* horizontalLazyGridItemWidthFactor / 2f - itemSize / 2f\)""").findAll(home).count())
    }
}
