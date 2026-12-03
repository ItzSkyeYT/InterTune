/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The player's long title and artists scroll once to show the rest of themselves, and only while the player is in
 * sight. Measured on the Pixel 5 (3 Dec 2026): with the queue opened over a paused player, the hidden title's one
 * scroll kept the whole window redrawing at 90 frames a second for 26 s, 454 frames in every 5 s, against 0 once it
 * was done. Reads the source, as the player's other layout tests do.
 */
class MarqueeInSightTest {
    private val main = File("src/main/java")
    private val player = File(main, "com/dd3boh/outertune/ui/player/Player.kt").readText()

    @Test
    fun `the scroll runs only with the player open and nothing over it`() {
        assertTrue(player.contains("val marqueeRuns = state.isExpanded && !queueCovers"))
        assertTrue(player.contains("val queueCovers by remember(queueSheetState) { derivedStateOf { queueSheetState.progress >= 0.5f } }"))
        assertTrue(player.contains("if (runs) basicMarquee(iterations = 1, initialDelayMillis = delayMillis) else this"))
    }

    @Test
    fun `the title and every artist ask for it, each with its own wait`() {
        assertTrue(player.contains(".scrollOnceInSight(marqueeRuns, delayMillis = 3000)"))
        assertTrue(player.contains(".scrollOnceInSight(marqueeRuns, delayMillis = 5000)"))
    }

    @Test
    fun `no marquee anywhere in the app scrolls without asking whether it is seen`() {
        val calls = main.walkTopDown().filter { it.extension == "kt" }
            .sumOf { f -> Regex("""\bbasicMarquee\(""").findAll(f.readText()).count() }
        assertEquals("basicMarquee is called once, inside scrollOnceInSight", 1, calls)
    }
}
