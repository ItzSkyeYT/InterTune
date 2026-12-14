/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A notification row of one's own (pull request #366, xanderlmk) goes out as button preferences, previous and next in it
 * as the player's own commands. The pull request's own commands for them took the skip actions off the system's session
 * (measured on the Android 17 emulator on 4 Dec 2026: actions 7340027 with today's buttons, 7339979 with its row), so a
 * watch or another app's controls lost skip, and a listening room's lock did not reach them. Everyone without a row keeps
 * today's buttons, sent exactly as before.
 */
class NotificationRowTest {
    private val folder = File("src/main/java/com/dd3boh/outertune")
    private val service = File(folder, "playback/MusicService.kt").readText()

    private fun body(text: String, head: String): String = text.substringAfter(head).substringBefore("\n    }\n")

    @Test
    fun `previous and next in a row are the player's own commands, in their own places`() {
        val skip = service.substringAfter("private fun skipButton(previous: Boolean): CommandButton =").substringBefore("\n\n")
        assertTrue(skip, ".setPlayerCommand(if (previous) Player.COMMAND_SEEK_TO_PREVIOUS else Player.COMMAND_SEEK_TO_NEXT)" in skip)
        assertTrue(skip, ".setSlots(if (previous) CommandButton.SLOT_BACK else CommandButton.SLOT_FORWARD)" in skip)
        assertFalse(skip, "setSessionCommand" in skip)
        // Named as the player names them for TalkBack, in every language it has.
        assertTrue(skip, "R.string.widget_previous else R.string.widget_next" in skip)
    }

    @Test
    fun `no command of ours skips, the pull request's two are gone from the session`() {
        val constants = File(folder, "constants/MediaSessionConstants.kt").readText()
        val callback = File(folder, "playback/MediaLibrarySessionCallback.kt").readText()
        for (text in listOf(constants, callback, service)) {
            assertFalse("ACTION_NEXT" in text)
            assertFalse("ACTION_PREVIOUS" in text)
            assertFalse("CommandActionNext" in text || "CommandActionPrevious" in text)
        }
        // Nor anything left of its first shape.
        val buttons = File(folder, "playback/MediaControlButtons.kt").readText()
        for (gone in listOf("CustomCB", "CustomMediaControlButtons", "kotlinx.serialization", "data object MediaControlButtons")) {
            assertFalse(gone, gone in buttons || gone in service)
        }
        assertFalse("COMMAND_CHANGE_LAYOUT" in service)
    }

    @Test
    fun `each button of a row stands in the place asked, shuffle and repeat the room's wherever they stand`() {
        val row = body(service, "private fun notificationRow(row: NotificationLayout): List<CommandButton> {")
        assertTrue(row, "val shown = RoomSessionCommands.buttons(listOfNotNull(row.back, row.forward) + row.end, roomLocksSession)" in row)
        assertTrue(row, "if (row.back == null) add(skipButton(previous = true))" in row)
        assertTrue(row, "else if (row.back in shown) add(mediaControlButton(row.back, CommandButton.SLOT_BACK))" in row)
        assertTrue(row, "if (row.forward == null) add(skipButton(previous = false))" in row)
        assertTrue(row, "else if (row.forward in shown) add(mediaControlButton(row.forward, CommandButton.SLOT_FORWARD))" in row)
        assertTrue(row, "row.end.filter { it in shown }.forEach { add(mediaControlButton(it, CommandButton.SLOT_OVERFLOW)) }" in row)
        // Previous and next leave with the room's lock as every player command does: media3 greys out a button whose
        // command a controller has not got, and the system's own previous and next go with the commands.
        for (command in listOf(Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_NEXT)) {
            assertTrue(command in RoomSessionCommands.LOCKED.toList())
        }
        // Today's buttons themselves, with #182's repeat looks and Dislike, only placed.
        assertTrue("if (slot != null) builder.setSlots(slot)" in service)
        assertEquals(1, Regex("""private fun mediaControlButton\(""").findAll(service).count())
    }

    @Test
    fun `a row goes out only when one is saved and no car shows the player, today's buttons as before otherwise`() {
        val update = body(service, "fun updateNotification() {")
        val row = update.indexOf("val row = notificationLayout?.takeUnless { inCar }")
        val preferences = update.indexOf("mediaSession.setMediaButtonPreferences(layout)")
        val today = update.indexOf("val buttons = RoomSessionCommands.buttons(")
        assertTrue(update, row in 0 until preferences && preferences < today)
        // Today's, word for word: the two picked first, the car's own row in a car, sent with setCustomLayout.
        assertTrue(update, "if (inCar) MediaControlButtons.CAR else MediaControlButtons.layout(mediaControlButtons), roomLocksSession," in update)
        assertTrue(update, "val layout = buttons.map(::mediaControlButton)" in update)
        assertTrue(update, update.indexOf("mediaSession.setCustomLayout(layout)") > today)
        // Back from a row (Reset, or a car): the preferences are taken back first, or media3 would keep them over it.
        val back = update.indexOf("if (sentPreferences) {\n            mediaSession.setMediaButtonPreferences(emptyList())")
        assertTrue(update, back > today && back < update.indexOf("mediaSession.setCustomLayout(layout)"))
        // Each way sends its buttons once (#206), the row's too.
        assertEquals(2, Regex("""if \(layout == sentLayout\) return""").findAll(update).count())
    }

    @Test
    fun `the row is read before the first buttons go out, then followed`() {
        val read = service.indexOf("notificationLayout = NotificationLayouts.read(dataStore[MediaControlLayoutKey])")
        val followed = service.indexOf("dataStore.data.map { NotificationLayouts.read(it[MediaControlLayoutKey]) }.distinctUntilChanged()")
        val firstSong = service.indexOf("currentSong.collect(scope) {\n            updateNotification()")
        assertTrue(read in 0 until followed && followed < firstSong)
    }

    @Test
    fun `the stored name says what it is, apart from the player's own buttons`() {
        val keys = File(folder, "constants/PreferenceKeys.kt").readText()
        assertTrue("val MediaControlLayoutKey = stringPreferencesKey(\"mediaControlLayout\")" in keys)
        assertFalse("player_button_layout" in keys)
        assertFalse("CustomButtomLayout" in keys)
    }
}
