/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Issue #351 (0.13.1, Galaxy J6+, Android 10): the search's keyboard came up and went away again by itself. Seen on an
 * Android 10 emulator with 0.13.1: with a song in the player, in 11 of 12 taps on the search field, under a second
 * after the tap; without one, in none of 4. The field lost the focus a moment after it got it, and the search stayed
 * open. The player took it, as it does when it comes up (#167), though nobody had moved it: the keyboard made the
 * bottom inset read 0 for a moment, the sheet's state was made anew with a collapsed height 48 dp lower, and it read
 * 0.08 above it until it settled there. In one build with the old rule and this one: 6 of 6 taps lost the keyboard
 * with the old, none of 8 with this one.
 */
class SheetRiseTest {

    /** The page's focus goes at each of [changes] of "the sheet is above its collapsed height", for one state. */
    private fun goes(vararg changes: Boolean): List<Boolean> {
        val rise = SheetRise()
        return changes.map { rise.up(it) }
    }

    @Test
    fun `a sheet at rest that comes up takes the focus`() {
        // Collapsed, then dragged or opened.
        assertEquals(listOf(false, true), goes(false, true))
        // Down and up again: each time.
        assertEquals(listOf(false, true, false, true), goes(false, true, false, true))
    }

    @Test
    fun `a state made anew above its collapsed height leaves the focus until it has settled`() {
        // The keyboard's case: the new state reads above its collapsed height at once, then settles there.
        assertEquals(listOf(false, false), goes(true, false))
        // Only a rise after that is the player coming up.
        assertEquals(listOf(false, false, true), goes(true, false, true))
    }

    @Test
    fun `a state made anew with the player open leaves the focus alone`() {
        // The player open when its bounds change (a field in the queue with the keyboard up, a turn of the phone):
        // nothing comes up, and a field in the open player keeps the focus it has.
        assertEquals(listOf(false), goes(true))
    }

    @Test
    fun `the player's effect asks a rise of its own state, and keeps the keys' way`() {
        val player = File("src/main/java/com/dd3boh/outertune/ui/player/Player.kt").readText()
        val effect = player.substringAfter("LaunchedEffect(state) {\n        val rise = SheetRise()").substringBefore("\n    }\n")
        assertTrue("one SheetRise per state, made inside the state's own effect", "snapshotFlow { state.progress > 0f }" in effect)
        assertTrue(effect, "if (rise.up(above) && inputModeManager.inputMode != InputMode.Keyboard) focusManager.clearFocus()" in effect)
        assertFalse("not the old rule, which took any reading above the collapsed height", "if (up && inputModeManager" in player)
    }
}
