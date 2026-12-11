/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.settings.fragments

import androidx.compose.ui.unit.dp
import com.dd3boh.outertune.playback.MediaControlButton.LIKE
import com.dd3boh.outertune.playback.MediaControlButton.RADIO
import com.dd3boh.outertune.playback.MediaControlButton.REPEAT
import com.dd3boh.outertune.playback.MediaControlButton.SHUFFLE
import com.dd3boh.outertune.playback.NotificationLayout
import com.dd3boh.outertune.playback.NotificationLayouts
import com.dd3boh.outertune.playback.RowButton
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Media control buttons' dialog (pull request #366, redone the player buttons editor's way): the notification's row in
 * its own order and the buttons it does not show, moved by a drag, a tap or TalkBack's actions, in the theme's colours
 * and the app's words, and saved only on OK, as the two picked whenever they can say the row.
 */
class NotificationButtonsEditorTest {
    private val folder = File("src/main/java/com/dd3boh/outertune")
    private val dialog = File(folder, "ui/screens/settings/fragments/MediaControlButtonsFrag.kt").readText()
    private val editor = File(folder, "ui/screens/settings/fragments/NotificationButtonsEditor.kt").readText()
    private val liked = NotificationLayout(back = LIKE, end = listOf(SHUFFLE, REPEAT))

    @Test
    fun `a tap offers where a button can go, and each move does what it says`() {
        val row = NotificationLayouts.DEFAULT
        val like = RowButton.Of(LIKE)
        assertEquals(listOf(RowMove.INSTEAD_OF_PREVIOUS, RowMove.INSTEAD_OF_NEXT, RowMove.AT_THE_END), RowMoves.of(row, like))
        assertEquals(liked, RowMoves.apply(row, like, RowMove.INSTEAD_OF_PREVIOUS))
        assertEquals(NotificationLayout(forward = LIKE, end = listOf(SHUFFLE, REPEAT)), RowMoves.apply(row, like, RowMove.INSTEAD_OF_NEXT))
        // Both places after next taken: offered, greyed, and never taken.
        assertFalse(RowMoves.open(row, RowMove.AT_THE_END))
        assertEquals(row, RowMoves.apply(row, like, RowMove.AT_THE_END))
        val one = NotificationLayout(end = listOf(SHUFFLE))
        assertTrue(RowMoves.open(one, RowMove.AT_THE_END))
        assertEquals(NotificationLayout(end = listOf(SHUFFLE, LIKE)), RowMoves.apply(one, like, RowMove.AT_THE_END))
        // In the row: the places it is not in, and Remove.
        assertEquals(listOf(RowMove.INSTEAD_OF_NEXT, RowMove.AT_THE_END, RowMove.REMOVE), RowMoves.of(liked, like))
        assertEquals(listOf(RowMove.INSTEAD_OF_PREVIOUS, RowMove.INSTEAD_OF_NEXT, RowMove.REMOVE), RowMoves.of(row, RowButton.Of(SHUFFLE)))
        assertEquals(row, RowMoves.apply(liked, like, RowMove.REMOVE))
    }

    @Test
    fun `previous and next are only put back, and only once a button took their place`() {
        assertEquals(emptyList<RowMove>(), RowMoves.of(NotificationLayouts.DEFAULT, RowButton.Previous))
        assertEquals(emptyList<RowMove>(), RowMoves.of(NotificationLayouts.DEFAULT, RowButton.Next))
        assertEquals(listOf(RowMove.PUT_BACK), RowMoves.of(liked, RowButton.Previous))
        assertEquals(NotificationLayouts.DEFAULT, RowMoves.apply(liked, RowButton.Previous, RowMove.PUT_BACK))
        val radio = NotificationLayout(forward = RADIO)
        assertEquals(NotificationLayout(), RowMoves.apply(radio, RowButton.Next, RowMove.PUT_BACK))
    }

    @Test
    fun `the dialog saves nothing before OK, the trash and Reset included, and the two picked when they can say the row`() {
        // Every move, Remove too, changes the dialog's own copy only.
        assertTrue("onLayoutChange = { row = it }," in dialog)
        assertTrue("onReset = { row = NotificationLayouts.DEFAULT }," in dialog)
        assertTrue("var row by remember { mutableStateOf(ownRow ?: NotificationLayouts.of(chosen)) }" in dialog)
        // Written in one place, OK's, in one edit.
        assertEquals("its import and OK's write", 2, Regex("""editOrSay""").findAll(dialog).count())
        val ok = dialog.substringAfter("onConfirm = {").substringBefore("onReset = ")
        assertTrue(ok, "context.editOrSay {" in ok)
        assertTrue(ok, "it[MediaControlButtonsKey] = MediaControlButtons.serialize(picked)" in ok)
        assertTrue(ok, "it.remove(MediaControlLayoutKey)" in ok)
        assertTrue(ok, "it[MediaControlLayoutKey] = written" in ok)
        assertTrue(ok, "val picked = row.pick" in ok)
        // The editor never touches a setting.
        for (setting in listOf("MediaControlButtonsKey", "MediaControlLayoutKey", "dataStore", "editOrSay", "rememberPreference")) {
            assertFalse(setting, setting in editor)
        }
        // Read through the app's preference helper, never a flow made anew in the composable (lint's FlowOperatorInvokedInComposition).
        assertTrue("val savedRow by rememberPreference(MediaControlLayoutKey, defaultValue = \"\")" in dialog)
        assertTrue("val ownRow = remember(savedRow) { NotificationLayouts.read(savedRow) }" in dialog)
        assertFalse(".collectAsState(" in dialog)
        assertFalse("dataStore.data" in dialog)
    }

    @Test
    fun `it is worked as the player buttons editor is, in the theme's colours`() {
        // Its boxes, faces and tiles, and Not shown as their drop target.
        for (part in listOf("PlaceBox(", "Face(", "Tile(", "boxBounds[NotShown]", "detectDragGesturesAfterLongPress(", "HapticFeedbackType.Reject")) {
            assertTrue(part, part in editor)
        }
        // A tap opens the moves, TalkBack has them as actions, and a move that cannot be taken is greyed, never taken.
        assertTrue(".clickable { if (lifted == null) menuOf = button }" in editor)
        assertTrue("customActions = moves.filter { it.enabled }" in editor)
        assertTrue("enabled = move.enabled," in editor)
        // No colour of its own: the theme's, as Material You and the dark battery saver have them.
        for (text in listOf(editor, dialog)) {
            assertFalse("Color(" in text)
            assertFalse("isSystemInDarkTheme" in text)
            assertFalse("Color.LightGray" in text || "Color.DarkGray" in text || "Color.Red" in text)
        }
        // Drags stay inside the app: nothing dropped from another app is read.
        for (text in listOf(editor, dialog)) {
            assertFalse("dragAndDropTarget" in text)
            assertFalse("ClipData" in text)
        }
    }

    @Test
    fun `the row stands in the notification's own order, play in the middle, and says each button to TalkBack`() {
        assertTrue("listOf(RowPlace.BACK, null, RowPlace.FORWARD, RowPlace.END_1, RowPlace.END_2)" in editor)
        assertTrue("place == null -> PlaySpot(face)" in editor)
        assertEquals(3, Regex("""semantics \{ contentDescription = label \}""").findAll(editor).count())
        // Not shown's tiles say their names under them.
        assertTrue("Tile(cell, name(button), icon(button), ghost = button == lifted)" in editor)
    }

    @Test
    fun `Not shown puts four in a row unless a word of their names would break, and keeps its height while one is held`() {
        // The dialog on a 448 dp wide phone (about 270 dp in the box), and on a 393 dp one (about 226 dp).
        assertEquals(4, TileRows.perRow(270.dp, 8.dp, 52.dp))
        // French at font 1.3 (5 Dec 2026): "précédent" and "bibliothèque" broke inside the word, four or three to a row.
        assertEquals(2, TileRows.perRow(270.dp, 8.dp, 96.dp))
        assertEquals(2, TileRows.perRow(226.dp, 8.dp, 74.dp))
        assertEquals(3, TileRows.perRow(270.dp, 8.dp, 74.dp))
        assertEquals("a word wider than half the box: one to a row", 1, TileRows.perRow(226.dp, 8.dp, 150.dp))
        assertEquals(270f, (TileRows.cell(270.dp, 4, 8.dp) * 4 + 8.dp * 3).value, 0.01f)
        assertTrue("names.flatMap { it.split(' ') }.maxOfOrNull { measurer.measure(it, style).size.width.toDp() }" in editor)
        assertTrue("rest.chunked(perRow).forEach { row ->" in editor)
        // From the row as it stands, never the drop's preview: the dialog is centred and would move under the finger.
        assertTrue("val rest = NotificationLayouts.notShown(layout, offered)" in editor)
        assertFalse("notShown(shown" in editor)
    }

    @Test
    fun `the editor scrolls inside the dialog, so every button can be reached on a phone on its side`() {
        // The 0.13.6 testers: in landscape Not shown's names were cut in half and a fifth button was out of reach.
        assertTrue(dialog.contains("modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())"))
        // Places are read in the window and taken at the lift, so a scrolled editor drops where the finger is.
        val editor = File(folder, "ui/screens/settings/fragments/NotificationButtonsEditor.kt").readText()
        assertTrue(editor.contains("boxesAtLift.putAll(boxBounds)"))
        assertTrue(editor.contains("fun inWindow(local: Offset): Offset? = editor[0]?.takeIf { it.isAttached }?.localToRoot(local)"))
    }

    @Test
    fun `no word is written in the code, each is in English and French`() {
        for (text in listOf(editor, dialog)) {
            assertFalse(Regex("""text = "[^"]""").containsMatchIn(text))
            assertFalse(Regex("""contentDescription = "[^"]""").containsMatchIn(text))
        }
        val english = File("src/main/res/values/strings-ot.xml").readText()
        val french = File("src/main/res/values-fr/strings-ot.xml").readText()
        for (name in listOf(
            "media_control_notification", "media_control_instead_of_previous", "media_control_instead_of_next",
            "media_control_at_the_end", "media_control_put_back", "media_control_own_place",
            "player_pins_not_shown", "player_pins_remove", "player_pins_full",
        )) {
            assertTrue(name, "<string name=\"$name\">" in english)
            assertTrue(name, "<string name=\"$name\">" in french)
        }
        for (name in listOf("widget_previous", "widget_next", "widget_play")) {
            assertTrue(name, Regex("""<string name="$name">""").containsMatchIn(File("src/main/res/values/strings.xml").readText() + english))
        }
    }
}
