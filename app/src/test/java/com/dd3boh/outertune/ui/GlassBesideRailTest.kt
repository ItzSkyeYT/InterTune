/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui

import com.dd3boh.outertune.ui.utils.GlassPlaces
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
        // On the 0.14 line the rule is GlassPlaces's (GlassPlain.kt), MainActivity reads it.
        for (rail in listOf(false, true)) for (side in listOf(false, true)) {
            val places = GlassPlaces.of(liquidGlass = true, plainSwitch = false, sdk = 33, useNavRail = rail, landscape = side)
            assertTrue("rail $rail, on its side $side", places.backdropAvailable && places.navGlass)
            assertFalse("rail $rail, on its side $side", GlassPlaces.of(true, false, 32, rail, side).backdropAvailable)
        }
    }

    @Test
    fun `the rail itself stays solid`() {
        val rail = src("MainActivity.kt").substringAfter("NavigationRail(").substringBefore("header = {")
        assertTrue(rail, "containerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp)" in rail)
    }

    @Test
    fun `the settings sample is missing only below Android 13`() {
        val theme = src("ui/screens/settings/fragments/ThemeFrag.kt")
        val because = theme.substringAfter("val noSampleBecause = when {").substringBefore("\n    }")
        assertTrue(because, because.trim().endsWith("else -> R.string.player_glass_preview_needs_13"))
        assertFalse("player_glass_preview_side_navigation" in File("src/main/res/values/strings-ot.xml").readText())
    }
}
