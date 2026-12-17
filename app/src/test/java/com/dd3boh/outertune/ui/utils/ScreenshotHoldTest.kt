/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.utils

import com.dd3boh.outertune.ui.utils.ScreenshotHold.Rules
import com.dd3boh.outertune.ui.utils.ScreenshotHold.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * What moves by itself holds still for One UI's Scroll capture (ScreenshotHold). Samsung joins its long screenshots from
 * shots of the screen, and on his S25U (16 Dec 2026) Living blur behind a playlist whose song played changed the whole
 * window between two of them: no long picture. From a screenshot of the app, Living blur, the playing bars and the mini
 * player's line hold still for 30 s, and on for as long as the screenshot's toolbar keeps the window's focus, a minute at
 * most. Android's part needs his phone; the rule and where it is read are here.
 */
class ScreenshotHoldTest {
    private val at = 1_000_000L

    @Test
    fun `nothing is held until a screenshot`() {
        assertFalse(State().held)
        assertFalse(Rules.over(State(), at, focused = true))
        assertNull(Rules.nextLook(State(), at))
    }

    @Test
    fun `a screenshot holds everything for 30 s, whatever the focus does meanwhile`() {
        val held = Rules.screenshot(at)
        assertTrue(held.held)
        // The toolbar coming and going ends nothing in the first 30 s: Scroll capture may be started at any time in them.
        assertFalse(Rules.over(held, at + 1_000, focused = true))
        assertFalse(Rules.over(held, at + 29_999, focused = true))
        assertEquals(at + 30_000, Rules.nextLook(held, at + 1_000))
        assertTrue(Rules.over(held, at + 30_000, focused = true))
    }

    @Test
    fun `past 30 s it holds while the screenshot's toolbar keeps the focus, a minute at most`() {
        val held = Rules.screenshot(at)
        assertFalse(Rules.over(held, at + 30_000, focused = false))
        assertFalse(Rules.over(held, at + 59_999, focused = false))
        assertEquals(at + 60_000, Rules.nextLook(held, at + 30_000))
        // The toolbar gone, the window has its focus back: over at once.
        assertTrue(Rules.over(held, at + 45_000, focused = true))
        assertTrue(Rules.over(held, at + 60_000, focused = false))
        assertEquals(60_000L, LongScreenshots.LONGEST_MS)
    }

    @Test
    fun `another screenshot holds from then`() {
        val again = Rules.screenshot(at + 20_000)
        assertFalse(Rules.over(again, at + 40_000, focused = true))
        assertTrue(Rules.over(again, at + 50_000, focused = true))
    }

    // ---- where it is read ----

    private val root = File("src/main/java/com/dd3boh/outertune")

    /**
     * The code without its comments, so that a sentence naming a call is not taken for one: blocks that start a line, and
     * a double slash at the start of a line or after a space (not an address's, nor a file type's star-slash in a string).
     */
    private fun code(path: String) = File(root, path).readText()
        .replace(Regex("""(?m)^\s*/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.replace(Regex("""(^|\s)//.*$"""), "") }

    @Test
    fun `Living blur stays as it is drawn while held, and goes on listening`() {
        val living = code("ui/player/LivingBackground.kt")
        assertTrue("val held = ScreenshotHold.held" in living)
        // As when the queue covers it: no frames, and back where the song is when the hold ends (LivingMotion.arrive).
        val frames = living.substringAfter("LaunchedEffect(onScreen, covered, held, playing, covers, motion, lifecycleOwner, still) {")
        assertTrue(frames.trimStart().startsWith("if (!onScreen || covered || held) {"))
        // The music is watched on: the watcher's effect does not hang on the hold.
        val watcher = living.substringAfter("LaunchedEffect(tap, onScreen, still, lifecycleOwner) {").substringBefore("Canvas(")
        assertFalse("held" in watcher)
    }

    @Test
    fun `the playing bars and the mini player's line stand where they are while held`() {
        assertTrue("snapshotFlow { hidden() || ScreenshotHold.held }" in code("ui/component/PlayingIndicator.kt"))
        val line = code("ui/player/MiniPlayer.kt").substringAfter("LinearProgressIndicator(").substringBefore("drawStopIndicator")
        assertTrue("if (!ScreenshotHold.held || lineAt[0] < 0) lineAt[0] = position()" in line)
        assertTrue("(lineAt[0].toFloat() / duration)" in line)
    }

    @Test
    fun `the activity listens once a Samsung may be pretended, and tells the hold where its focus is`() {
        val main = code("MainActivity.kt")
        val pretend = main.indexOf("AutoBlocker.pretendFrom(this)")
        assertTrue(pretend >= 0)
        assertTrue(main.indexOf("ScreenshotHold.watch(this)") > pretend)
        val focus = main.substringAfter("override fun onWindowFocusChanged(hasFocus: Boolean) {").substringBefore("}")
        assertTrue("ScreenshotHold.focus(hasFocus)" in focus)
    }

    @Test
    fun `only a Samsung phone with Android 14 or later listens, while the activity is started`() {
        val hold = code("ui/utils/ScreenshotHold.kt")
        assertTrue(
            "fun wanted(): Boolean = Unreleased.SCREENSHOT_HOLD && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && AutoBlocker.likely()" in hold
        )
        assertTrue("registerScreenCaptureCallback(" in hold.substringAfter("override fun onStart(").substringBefore("override fun onStop("))
        assertTrue("unregisterScreenCaptureCallback(" in hold.substringAfter("override fun onStop("))
    }

    @Test
    fun `a release holds it back and asks for no screenshots`() {
        val flags = code("constants/Unreleased.kt")
        assertTrue("val SCREENSHOT_HOLD = BuildConfig.BUILD_TYPE == \"debug\" || BuildConfig.BUILD_TYPE == \"preview\"" in flags)
        val main = File("src/main/AndroidManifest.xml").readText()
        assertTrue(Regex("""<uses-permission android:name="android\.permission\.DETECT_SCREEN_CAPTURE"\s*/>""").containsMatchIn(main))
        val shipped = "val SCREENSHOT_HOLD = true" in flags
        val release = File("src/release/AndroidManifest.xml").readText()
        assertEquals(!shipped, Regex("""android:name="android\.permission\.DETECT_SCREEN_CAPTURE"\s+tools:node="remove"""").containsMatchIn(release))
    }
}
