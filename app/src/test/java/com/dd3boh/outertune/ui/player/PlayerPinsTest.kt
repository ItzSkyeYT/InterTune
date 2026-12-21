/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.player

import com.dd3boh.outertune.ui.player.PlayerPin.CAST
import com.dd3boh.outertune.ui.player.PlayerPin.LIKE
import com.dd3boh.outertune.ui.player.PlayerPin.LYRICS
import com.dd3boh.outertune.ui.player.PlayerPin.SHARE
import com.dd3boh.outertune.ui.player.PlayerPin.TIMER
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The player's pinned buttons chosen per place (issue #27): nothing moves for anybody who never
 * chooses, a button added goes further out from the menu, and a place can be left with the menu
 * alone.
 */
class PlayerPinsTest {

    @Test
    fun `never chosen, every place pins its defaults, Connected's row and Classic without the sleep timer since 0_13`() {
        val pins = PlayerPins.read("")
        // His pick of 20 Nov 2026: Classic as Connected, the timer in the menu; an install set up before keeps it (PinsBefore013Test).
        // The cast button by the title in both since 0.13, at the far end (CastPinTest).
        assertEquals(listOf(CAST, LIKE), pins[PinPlace.CLASSIC])
        assertEquals(listOf(CAST, SHARE, LIKE), pins[PinPlace.CONNECTED_TITLE])
        // His word of 19 Nov 2026: the sleep timer is in the menu by default; an install set up before keeps it (PinsBefore013Test).
        assertEquals(listOf(LYRICS), pins[PinPlace.CONNECTED_ROW])
    }

    @Test
    fun `a button added goes further out, so the ones beside the menu stay where they were`() {
        val pins = PlayerPins.toggle(PlayerPins.read("CLASSIC=TIMER+LIKE"), PinPlace.CLASSIC, SHARE)
        assertEquals(listOf(SHARE, TIMER, LIKE), pins[PinPlace.CLASSIC])
        val row = PlayerPins.toggle(PlayerPins.read("CONNECTED_ROW=LYRICS+TIMER"), PinPlace.CONNECTED_ROW, LIKE)
        assertEquals("like joins the row in front of lyrics and the timer", listOf(LIKE, LYRICS, TIMER), row[PinPlace.CONNECTED_ROW])
    }

    @Test
    fun `none pinned is the menu alone, and it is kept as chosen`() {
        var pins = PlayerPins.read("")
        pins = PlayerPins.toggle(pins, PinPlace.CLASSIC, LIKE)
        pins = PlayerPins.toggle(pins, PinPlace.CLASSIC, CAST)
        assertEquals(emptyList<PlayerPin>(), pins[PinPlace.CLASSIC])
        val again = PlayerPins.read(PlayerPins.write(pins))
        assertEquals("an empty place stays empty, not back to its defaults", emptyList<PlayerPin>(), again[PinPlace.CLASSIC])
        assertEquals(listOf(CAST, SHARE, LIKE), again[PinPlace.CONNECTED_TITLE])
    }

    @Test
    fun `a full place takes no more, and Classic has one fewer beside the queue's circle`() {
        val full = PlayerPins.toggle(PlayerPins.read("CLASSIC=TIMER+LIKE"), PinPlace.CLASSIC, SHARE)
        assertEquals(full, PlayerPins.toggle(full, PinPlace.CLASSIC, LYRICS))
        val withQueue = PlayerPins.toggle(PlayerPins.read("CLASSIC=TIMER+LIKE"), PinPlace.CLASSIC, SHARE, most = PlayerPins.classicMost(queueCircle = true))
        assertEquals(listOf(TIMER, LIKE), withQueue[PinPlace.CLASSIC])
        val pair = PlayerPins.toggle(PlayerPins.read(""), PinPlace.CONNECTED_TITLE, TIMER)
        assertEquals("the pair by the title stays a pair, the cast button beside it", listOf(CAST, SHARE, LIKE), pair[PinPlace.CONNECTED_TITLE])
    }

    @Test
    fun `in Connected a button is in one place at a time`() {
        var pins = PlayerPins.toggle(PlayerPins.read("CONNECTED_ROW=LYRICS+TIMER"), PinPlace.CONNECTED_TITLE, LIKE)
        assertEquals(listOf(CAST, SHARE), pins[PinPlace.CONNECTED_TITLE])
        pins = PlayerPins.toggle(pins, PinPlace.CONNECTED_TITLE, TIMER)
        assertEquals(listOf(CAST, TIMER, SHARE), pins[PinPlace.CONNECTED_TITLE])
        assertEquals("the timer left the row for the title", listOf(LYRICS), pins[PinPlace.CONNECTED_ROW])
        pins = PlayerPins.toggle(pins, PinPlace.CONNECTED_ROW, CAST)
        assertEquals("the cast button left the title for the row", listOf(TIMER, SHARE), pins[PinPlace.CONNECTED_TITLE])
        assertEquals(listOf(CAST, LYRICS), pins[PinPlace.CONNECTED_ROW])
    }

    @Test
    fun `reset puts back the shown style's buttons and leaves the other style's choice alone`() {
        var pins = PlayerPins.read("")
        pins = PlayerPins.toggle(pins, PinPlace.CLASSIC, SHARE)
        pins = PlayerPins.toggle(pins, PinPlace.CONNECTED_ROW, TIMER)
        assertTrue(PlayerPins.changed(pins, listOf(PinPlace.CONNECTED_TITLE, PinPlace.CONNECTED_ROW)))
        val connectedBack = PlayerPins.reset(pins, listOf(PinPlace.CONNECTED_TITLE, PinPlace.CONNECTED_ROW))
        assertEquals("reset is today's default: the timer back in the menu", listOf(LYRICS), connectedBack[PinPlace.CONNECTED_ROW])
        assertEquals(listOf(CAST, SHARE, LIKE), connectedBack[PinPlace.CONNECTED_TITLE])
        assertEquals("Classic keeps its own choice", listOf(CAST, SHARE, LIKE), connectedBack[PinPlace.CLASSIC])
        assertFalse(PlayerPins.changed(connectedBack, listOf(PinPlace.CONNECTED_TITLE, PinPlace.CONNECTED_ROW)))
        assertEquals("written and read back, still the defaults", PlayerPins.read(""), PlayerPins.read(PlayerPins.write(PlayerPins.reset(pins, PinPlace.entries))))
    }

    @Test
    fun `almost every entry of the menu and Listen together can be pinned, further out than the four`() {
        val classic = PlayerPins.toggle(PlayerPins.read(""), PinPlace.CLASSIC, PlayerPin.RADIO)
        // Classic's default is the cast button and the heart since 20 Nov 2026: the radio goes further out than both.
        assertEquals(listOf(PlayerPin.RADIO, CAST, LIKE), classic[PinPlace.CLASSIC])
        val row = PlayerPins.toggle(PlayerPins.read(""), PinPlace.CONNECTED_ROW, PlayerPin.LISTEN_TOGETHER)
        // The timer is in the menu by default since 19 Nov 2026 (54a263bb5): Lyrics alone stands in the row.
        assertEquals(listOf(PlayerPin.LISTEN_TOGETHER, LYRICS), row[PinPlace.CONNECTED_ROW])
        // Every place can take every pin.
        PinPlace.entries.forEach { place -> assertEquals(PlayerPin.entries.toSet(), place.order.toSet()) }
    }

    @Test
    fun `the pins cover every titled entry of the player's menu, all but Don't play this song`() {
        // His word of 18 Oct 2026: "plus add the listen together button, and all the other buttons in the three dot menu".
        val menu = File("src/main/java/com/dd3boh/outertune/ui/menu/PlayerMenu.kt").readText()
        val actions = File("src/main/java/com/dd3boh/outertune/ui/player/PinActions.kt").readText()
        val titles = Regex("""title = R\.string\.(\w+)""").findAll(menu).map { it.groupValues[1] }.toSet()
        assertTrue("the menu read", titles.size >= 12)
        // Toggle lyrics is the Lyrics pin under its own short name. No artist found is View artist greyed out (#150):
        // the Artist pin is not shown then, as Album is not for a local song.
        // Play next is in a queue song's menu alone, never in the player's own, whose song is playing (QueueMenuPlayNextTest).
        val missing = titles - "toggle_lyrics" - "grp_lyrics_format" - "grp_lyrics_source" - "grp_lyrics_parser" - "no_artist_found" - "play_next"
        missing.forEach { title -> assertTrue("no pin for the menu's $title", actions.contains("R.string.$title")) }
        assertTrue("download, in both its states", actions.contains("R.string.action_download") && actions.contains("R.string.remove_download"))
        assertTrue("the sleep timer", actions.contains("R.string.sleep_timer"))
    }

    /**
     * Two pins did not do what their entries in the menu do (29 Nov 2026): Start radio was not asked as a radio, so in a
     * room it was taken for a tap on the song alone, and Equalizer opened the phone's panel, which most phones lack.
     */
    @Test
    fun `a pinned Start radio and a pinned Equalizer do what the menu's entries do`() {
        val menu = File("src/main/java/com/dd3boh/outertune/ui/menu/PlayerMenu.kt").readText()
        val actions = File("src/main/java/com/dd3boh/outertune/ui/player/PinActions.kt").readText()
        assertTrue(menu.contains("playQueue(YouTubeQueue.radio(mediaMetadata), isRadio = true, radioAsked = true)"))
        assertTrue(actions.contains("playQueue(YouTubeQueue.radio(song), isRadio = true, radioAsked = true)"))
        val own = Regex("""if \(Unreleased\.EQUALIZER\) \{\s*navController\.navigate\("settings/player/equalizer"\)\s*playerBottomSheetState\.collapseSoft\(\)""")
        assertTrue("the menu's", own.containsMatchIn(menu))
        assertTrue("the pin's", own.containsMatchIn(actions))
    }

    @Test
    fun `a pinned Listen together is the room's button, never a second one beside it`() {
        val player = File("src/main/java/com/dd3boh/outertune/ui/player/Player.kt").readText()
        assertTrue(player.contains("val roomApart = inRoom && PlayerPin.LISTEN_TOGETHER !in stylePins"))
        assertFalse("the room's own button follows roomApart everywhere", Regex("""if \(inRoom\)""").containsMatchIn(player))
        // Pinned and drawn, that is: Classic beside the queue's circle has one place fewer, and the pin furthest out,
        // Listen together, gives way. Counted as pinned all the same, it left a room with no button (29 Nov 2026).
        assertTrue(player.contains("PlayerPins.fit(PinPlace.CLASSIC, pins[PinPlace.CLASSIC].orEmpty(), PlayerPins.classicMost(queueLayout.queueButton)).toSet()"))
        val three = listOf(PlayerPin.LISTEN_TOGETHER, TIMER, LIKE)
        assertTrue(PlayerPin.LISTEN_TOGETHER in PlayerPins.fit(PinPlace.CLASSIC, three, PlayerPins.classicMost(queueCircle = false)))
        assertFalse(PlayerPin.LISTEN_TOGETHER in PlayerPins.fit(PinPlace.CLASSIC, three, PlayerPins.classicMost(queueCircle = true)))
    }

    @Test
    fun `a damaged setting loses only what cannot be read`() {
        val pins = PlayerPins.read("CLASSIC=LIKE+NOPE+SHARE;WHERE=LIKE;CONNECTED_ROW=;broken")
        assertEquals(listOf(SHARE, LIKE), pins[PinPlace.CLASSIC])
        assertEquals(emptyList<PlayerPin>(), pins[PinPlace.CONNECTED_ROW])
        assertEquals(listOf(CAST, SHARE, LIKE), pins[PinPlace.CONNECTED_TITLE])
        val tooMany = PlayerPins.read("CLASSIC=SHARE+LYRICS+TIMER+LIKE")
        assertEquals("the ones beside the menu are the ones kept", listOf(LYRICS, TIMER, LIKE), tooMany[PinPlace.CLASSIC])
    }

    @Test
    fun `the player draws each place from the pins, with the menu after them`() {
        val player = File("src/main/java/com/dd3boh/outertune/ui/player/Player.kt").readText()
        assertTrue(player.contains("classicPins(queueCircle = queueLayout.queueButton).forEach { pin ->"))
        assertTrue(player.contains("val pinned = classicPins(queueCircle = true)"))
        assertTrue(player.contains("pins[PinPlace.CONNECTED_TITLE].orEmpty()"))
        assertTrue(player.contains("pins[PinPlace.CONNECTED_ROW].orEmpty()"))
        // A listening room's own button, while one is on and not pinned, sits by the title in the normal player and in a
        // small player's row, first there with ROOM_AT_FREE_END and right before the menu without it (RoomButtonStaysTest);
        // the menu stays last. The row's buttons are shaped by their place in the row, the menu's being the last unless it
        // was put at the top (MenuPlaceTest).
        assertTrue("the menu is round on its own when nothing is pinned", player.contains("connectedShape(first = index == 0, last = index == rowTotal - 1)"))
        assertFalse("no button by the title is drawn outside the pins but a room's", player.contains("shape = connectedShape(first = !canShare, last = true)"))
    }
}
