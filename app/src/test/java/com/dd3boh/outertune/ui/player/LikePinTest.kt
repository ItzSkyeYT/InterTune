/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.player

import com.dd3boh.outertune.ui.player.PlayerPin.LIKE
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * #470 (korongmambu, 17 Dec 2026): an unpinned cast button moves into the player's menu, but an unpinned heart was
 * nowhere, the player's menu leaving the song's row out because "the heart is on the player beside it". Pinned nowhere
 * in the style shown, the song's own row with its heart is on top of the player's menu, as a queued song's menu has it.
 */
class LikePinTest {
    private val source = File("src/main/java/com/dd3boh/outertune")

    @Test
    fun `pinned nowhere in the style shown, the heart is in the player's menu`() {
        val classic = listOf(PinPlace.CLASSIC)
        val connected = listOf(PinPlace.CONNECTED_TITLE, PinPlace.CONNECTED_ROW)
        assertTrue(PlayerPins.pinned(PlayerPins.read(""), classic, LIKE))
        assertTrue(PlayerPins.pinned(PlayerPins.read(""), connected, LIKE))
        val offClassic = PlayerPins.toggle(PlayerPins.read(""), PinPlace.CLASSIC, LIKE)
        assertFalse(PlayerPins.pinned(offClassic, classic, LIKE))
        assertTrue("Connected keeps its own", PlayerPins.pinned(offClassic, connected, LIKE))
        val offConnected = PlayerPins.toggle(PlayerPins.read(""), PinPlace.CONNECTED_TITLE, LIKE)
        assertFalse(PlayerPins.pinned(offConnected, connected, LIKE))
        val inRow = PlayerPins.toggle(offConnected, PinPlace.CONNECTED_ROW, LIKE)
        assertTrue("moved to Connected's row, still pinned", PlayerPins.pinned(inRow, connected, LIKE))

        val menu = File(source, "ui/menu/PlayerMenu.kt").readText()
        assertTrue("val likeInMenu = !songHeader && !castOffScreen && !PlayerPins.pinned(PlayerPins.read(pinsRaw), castPlaces, PlayerPin.LIKE)" in menu)
        assertTrue("if (songHeader || likeInMenu) {" in menu)
        // The small Classic player's one row always has its heart, pinned or not.
        val player = File(source, "ui/player/Player.kt").readText()
        val row = player.substringAfter("if (classicSideColumnsFit(maxHeight)) {").substringAfter("} else {").substringBefore("menuCircle()")
        assertTrue(row, "likeCircle()" in row)
    }
}
