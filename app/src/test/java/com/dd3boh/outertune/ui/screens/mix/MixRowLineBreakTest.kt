/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.mix

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 3 Dec 2026: in a tablet's header column (HeaderTop) the Mix row's words took two lines, the second "set." alone. Where
 * they take two, the two are even, as setup's account note does it (LineBreak.Heading).
 */
class MixRowLineBreakTest {

    @Test
    fun `the Mix row's words take even lines, never a last word alone`() {
        val mix = File("src/main/java/com/dd3boh/outertune/ui/screens/mix/MixPlaylist.kt").readText()
        val row = mix.substringAfter("fun MixRow(").substringBefore("fun MixPillLine(")
        assertTrue(row, "text = stringResource(MixWords.rowLine(line))," in row)
        assertTrue(row, "style = MaterialTheme.typography.bodyMedium.copy(lineBreak = LineBreak.Heading)," in row)
    }
}
