/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.component

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A screen under the player takes Back only through ScreenBackHandler, which steps aside while the
 * player is open. A plain BackHandler on such a screen is put in place after the player's and wins:
 * one Back cleared a Library filter under the open player and left the player open (Pixel 5, 21
 * Oct 2026). The flows that fill the whole screen, with no player over them, keep their own.
 * This reads the source, as ReleasedFlagsTest does.
 */
class ScreenBackHandlerTest {

    private val screens = File("src/main/java/com/dd3boh/outertune/ui/screens")
    private val wholeScreenFlows = setOf("LoginScreen.kt", "SetupWizard.kt", "ShortSetup.kt", "TourOverlay.kt")
    private val plainBackHandler = Regex("""(?<![A-Za-z])BackHandler\s*[({]""")

    @Test
    fun noScreenUnderThePlayerTakesBackFromIt() {
        val offenders = screens.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name !in wholeScreenFlows }
            .filter { plainBackHandler.containsMatchIn(it.readText()) }
            .map { it.relativeTo(screens).path }
            .sorted()
            .toList()
        assertEquals("screens that take Back with a plain BackHandler", emptyList<String>(), offenders)
    }

    @Test
    fun theHelperStepsAsideWhileThePlayerIsOpen() {
        val text = File("src/main/java/com/dd3boh/outertune/ui/component/ScreenBackHandler.kt").readText()
        assertTrue("ScreenBackHandler does not read the player", "LocalPlayerSheet.current" in text)
        assertTrue("ScreenBackHandler does not step aside", "enabled && !playerOpen" in text)
    }

    @Test
    fun theOpenSearchStepsAsideWhileThePlayerIsOpenToo() {
        // The search bar lives in ui/component, out of the screens walked above, and took the first Back under an
        // open player: the hidden search closed and the player stayed open (11 Dec 2026, found reading for #418).
        val text = File("src/main/java/com/dd3boh/outertune/ui/component/SearchBar.kt").readText()
        assertTrue("the search bar does not read the player", "LocalPlayerSheet.current" in text)
        assertTrue("val takesBack = active && !playerOpen" in text)
        assertTrue("BackHandler(enabled = takesBack)" in text)
        assertTrue("PredictiveBackHandler(enabled = takesBack)" in text)
        assertTrue("no handler of the search keeps the old rule", "enabled = active)" !in text)
    }

    @Test
    fun aPlayerOnItsWayDownLeavesBackToWhatIsUnderIt() {
        // A player on its way down takes no Back (BottomSheet's isCollapsing, #31). Counted as open all the same, the
        // search and the screens stepped aside too, and a quick second Back reached nobody: Android sent the app away
        // (the 0.13.6 scan, 11 Dec 2026). They step aside only while the player itself takes Back.
        for (name in listOf("ScreenBackHandler.kt", "SearchBar.kt")) {
            val text = File("src/main/java/com/dd3boh/outertune/ui/component/$name").readText()
            assertTrue(name, "val playerOpen = player?.takesBack == true" in text)
            assertTrue(name, "!player.isCollapsed && !player.isDismissed" !in text)
        }
        val sheet = File("src/main/java/com/dd3boh/outertune/ui/component/BottomSheet.kt").readText()
        assertTrue("get() = !isCollapsed && !isDismissed && !isCollapsing" in sheet)
    }
}
