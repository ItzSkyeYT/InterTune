/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A tablet in landscape has the side rail and had no glass at all (6anjiro on Discord, 10 Dec
 * 2026). The page scrolls behind the search pill and the mini player there as on a phone on its
 * side, so they keep their glass on any width; the rail itself stays solid.
 */
class GlassBesideRailTest {
    private fun src(path: String) = File("src/main/java/com/dd3boh/outertune/$path").readText()

    @Test
    fun `glass needs Android 13 and nothing else`() {
        val line = src("MainActivity.kt").substringAfter("val backdropAvailable = ").substringBefore("\n")
        assertEquals("Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU", line.trim())
    }

    @Test
    fun `the rail itself stays solid`() {
        val rail = src("MainActivity.kt").substringAfter("NavigationRail(").substringBefore("header = {")
        assertTrue(rail, "containerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp)" in rail)
    }

    @Test
    fun `the settings sample is missing only below Android 13`() {
        val theme = src("ui/screens/settings/fragments/ThemeFrag.kt")
        assertTrue("val noSampleBecause = if (LocalAppBackdropAvailable.current) null else R.string.player_glass_preview_needs_13" in theme)
        assertFalse("player_glass_preview_side_navigation" in File("src/main/res/values/strings-ot.xml").readText())
    }
}
