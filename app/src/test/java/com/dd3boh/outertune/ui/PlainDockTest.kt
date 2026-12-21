/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui

import com.dd3boh.outertune.ui.utils.GlassPlaces
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Liquid glass below Android 13 (Mesh Raj's ask of 7 Nov 2026, a Galaxy M30s on Android 11): no
 * glass can be drawn there, but the tab bar and the mini player still float as a dock with a plain
 * fill, and only there: Android 13 and up keep their glass, the switch off keeps the classic bar.
 * The one way to it on a newer phone is the switch under Liquid glass that draws it without the
 * glass (Unreleased.GLASS_LAYOUT_PLAIN, GlassPlainTest), which is off here.
 */
class PlainDockTest {
    private fun src(path: String) = File("src/main/java/com/dd3boh/outertune/$path").readText()

    @Test
    fun `the plain dock is only below Android 13 with Liquid glass on, and never on the rail`() {
        // Worked out with the other places of Liquid glass's panels (GlassPlaces), the switch under it off.
        fun plainDock(liquidGlass: Boolean, sdk: Int, rail: Boolean, side: Boolean) =
            GlassPlaces.of(liquidGlass, plainSwitch = false, sdk = sdk, useNavRail = rail, landscape = side).plainDock
        for (sdk in listOf(30, 32)) {
            assertTrue(plainDock(liquidGlass = true, sdk = sdk, rail = false, side = false))
            assertFalse("Liquid glass off", plainDock(liquidGlass = false, sdk = sdk, rail = false, side = false))
            assertFalse("a tablet's rail", plainDock(liquidGlass = true, sdk = sdk, rail = true, side = false))
            assertFalse("a phone on its side has the rail", plainDock(liquidGlass = true, sdk = sdk, rail = true, side = true))
        }
        for (sdk in listOf(33, 37)) for (rail in listOf(false, true)) for (side in listOf(false, true)) {
            assertFalse("Android $sdk keeps its glass", plainDock(liquidGlass = true, sdk = sdk, rail = rail, side = side))
        }
        val main = src("MainActivity.kt")
        assertTrue("val plainDock = glassPlaces.plainDock" in main)
        assertTrue("LocalPlainDock provides plainDock," in main)
        assertTrue("containerColor = if (navGlass || plainDock) Color.Transparent" in main)
        // No switch left in that would draw it as Android 11 on a newer phone.
        assertTrue("pictureAsAndroid11" !in main)
    }

    @Test
    fun `the mini player floats with it, over a clear sheet`() {
        assertTrue("val plain = !glassOn && LocalPlainDock.current" in src("ui/player/MiniPlayer.kt"))
        // A tablet's floating panel (Landscape.floatingMini) is over a clear sheet too, with the plain dock or without it.
        assertTrue("collapsedBackgroundColor = if ((liquidGlass && LocalAppBackdrop.current != null) || LocalPlainDock.current || landscapeWindow.floatingMini) Color.Transparent" in src("ui/player/Player.kt"))
    }

    @Test
    fun `the switch says what it gives below Android 13`() {
        val en = File("src/main/res/values/strings-ot.xml").readText().substringAfter("name=\"player_liquid_glass_description_legacy\">").substringBefore("</string>")
        val fr = File("src/main/res/values-fr/strings-ot.xml").readText().substringAfter("name=\"player_liquid_glass_description_legacy\">").substringBefore("</string>")
        assertTrue(en, "dock" in en)
        assertTrue(fr, "dock" in fr)
    }
}
