/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A switch in Look and feel hides Android's status bar while the player is open (dvd in #testers, his "Sure" of
 * 10 Dec 2026, for 0.14): off by default, for testers first, latched like the landscape mode so the bar never comes
 * back under the finger, and the bars always shown again when the player goes.
 */
class HideStatusBarTest {
    private fun src(path: String) = File("src/main/java/com/dd3boh/outertune/$path").readText()
    private val player = src("ui/player/Player.kt")

    @Test
    fun `the flag is the testers' and the switch is off by default`() {
        assertTrue("val PLAYER_HIDE_STATUS_BAR = BuildConfig.PREVIEW_FEATURES" in src("constants/Unreleased.kt"))
        val frag = src("ui/screens/settings/fragments/PlayerStatusBarFrag.kt")
        assertTrue("rememberPreference(PlayerHideStatusBarKey, defaultValue = false)" in frag)
        assertTrue("val hideStatusBar by rememberPreference(PlayerHideStatusBarKey, defaultValue = false)" in player)
        // In Settings only: ThemePlayerFrag is in the setup wizard too.
        assertTrue("if (Unreleased.PLAYER_HIDE_STATUS_BAR) PlayerStatusBarFrag()" in src("ui/screens/settings/LookAndFeelSettings.kt"))
        assertFalse("PlayerStatusBarFrag" in src("ui/screens/settings/fragments/ThemeFrag.kt"))
    }

    @Test
    fun `only the status bar goes, only while the player is fully open, held mid-drag`() {
        assertTrue("val statusBarHidden = Unreleased.PLAYER_HIDE_STATUS_BAR && hideStatusBar && openFully && !immersiveLandscape" in player)
        val latch = player.substringAfter("var openFully by remember { mutableStateOf(false) }").substringBefore("val statusBarHidden")
        assertTrue(latch, "state.isExpanded -> true" in latch)
        assertTrue(latch, "state.isCollapsed || state.isDismissed -> false" in latch)
        assertTrue(latch, "else -> openFully // mid-drag, hold" in latch)
        // A tablet keeps its bars (hideBars, the tablet branch's answer of 3 Dec 2026): the effect follows it.
        val effect = player.substringAfter("DisposableEffect(hideBars, statusBarHidden) {").substringBefore("\n    }\n")
        val hidden = effect.substringAfter("statusBarHidden -> {").substringBefore("}")
        assertTrue(hidden, "controller?.hide(WindowInsetsCompat.Type.statusBars())" in hidden)
        assertFalse(hidden, "Type.systemBars()" in hidden)
        assertTrue(effect, "onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }" in effect)
    }

    @Test
    fun `the switch has its words in English and French`() {
        for (path in listOf("src/main/res/values/strings-ot.xml", "src/main/res/values-fr/strings-ot.xml")) {
            val text = File(path).readText()
            assertTrue(path, "<string name=\"player_hide_status_bar\">" in text)
            assertTrue(path, "<string name=\"player_hide_status_bar_description\">" in text)
        }
    }
}
