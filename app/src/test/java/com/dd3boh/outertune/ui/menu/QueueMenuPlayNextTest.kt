/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.menu

import com.dd3boh.outertune.models.MediaMetadata
import com.dd3boh.outertune.models.MultiQueueObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Play next in the menu of a song in the queue (his report of 21 Dec 2026: "I cannot select a song to play next again,
 * when i tap the three dots"). A queue row's three dots open the player's menu, made for the song playing: it had Add to
 * queue and no Play next, which both song menus have. The screen's part is read from the source, as the other menu tests do.
 */
class QueueMenuPlayNextTest {
    private fun source(path: String) = File("src/main/java/com/dd3boh/outertune/$path").readText()

    private val menu = source("ui/menu/PlayerMenu.kt")

    /** The menu's entries, from the first to the last. */
    private val grid = menu.substringAfter("kind = MenuKind.PLAYER,").substringBefore("     * Dialogs")

    /** The entry with the condition it stands under. */
    private val entry = "        if (songHeader) {" + grid.substringAfter("        if (songHeader) {", "").substringBefore("\n        }\n")

    @Test
    fun `a queue song's menu has Play next, and the player's own menu is as it was`() {
        assertTrue(entry, "icon = Icons.AutoMirrored.Rounded.PlaylistPlay,\n                title = R.string.play_next" in entry)
        assertEquals("once, under songHeader, which only the queue's rows ask for", 1, Regex("""R\.string\.play_next""").findAll(menu).count())
        assertFalse("songHeader" in source("ui/player/Player.kt").substringAfter("PlayerMenu(").substringBefore("\n                    )"))
        assertTrue("songHeader = true," in source("ui/player/Queue.kt").substringAfter("fun showSongMenu(song: MediaMetadata) {").substringBefore("haptic."))
    }

    @Test
    fun `it goes the song menu's own way, so a guest in a room gets there what a song menu gives`() {
        // enqueueNext sends a guest's song to the room (PlayerConnection.toRoom), then the small word says what plays next.
        fun way(text: String) = Regex("""onDismiss\(\)\s+playerConnection\.enqueueNext\(\w+\.toMediaItem\(\)\)\s+sayPlaysNext\(appScope, context, snackbarHostState, [\w.]+\)""")
            .containsMatchIn(text)
        assertTrue(way(source("ui/menu/SongMenu.kt").substringAfter("title = R.string.play_next")))
        assertTrue(entry, way(entry))
        assertTrue("val appScope = LocalAppScope.current" in menu && "val snackbarHostState = LocalSnackbarHostState.current" in menu)
        assertTrue("if (toRoom(items, atEnd = false)) return" in source("playback/PlayerConnection.kt").substringAfter("fun enqueueNext(items: List<MediaItem>) {"))
    }

    @Test
    fun `it comes after every entry people know the place of, before Recentre, which comes and goes last`() {
        val at = grid.indexOf("title = R.string.play_next")
        assertTrue(at > 0)
        for (known in listOf(
            "start_radio", "add_to_queue", "add_to_playlist", "remove_from_playlist", "add_to_library", "view_artist", "view_album",
            "share", "toggle_lyrics", "details", "equalizer", "tempo_and_pitch", "signal_path", "together_title",
        )) assertTrue(known, grid.indexOf("title = R.string.$known") in 0 until at)
        for (known in listOf("DownloadGridMenu(", "SleepTimerGridMenu(", "dontPlayMenuItem(", "R.string.mix_edit_transition")) {
            assertTrue(known, grid.indexOf(known) in 0 until at)
        }
        // Only Recentre after it, there while the head is tracked, so that nothing else moves as it comes and goes.
        assertEquals(listOf("head_tracking_recentre"), Regex("""title = R\.string\.(\w+)""").findAll(grid.substring(at)).map { it.groupValues[1] }.drop(1).toList())
    }

    @Test
    fun `held and edited, the menu hides it as any other entry, and brings it back`() {
        // An entry is known by its text's name; the player's kind of menu keeps its own list (MenuChoices).
        assertEquals("play_next", MenuChoices.entryName("play_next"))
        val hidden = MenuChoices.toggle(emptySet(), MenuKind.PLAYER, "play_next")
        assertEquals(setOf("play_next"), MenuChoices.hiddenIn(hidden, MenuKind.PLAYER))
        assertEquals("a song menu keeps its own", emptySet<String>(), MenuChoices.hiddenIn(hidden, MenuKind.SONG))
        assertEquals(emptySet<String>(), MenuChoices.toggle(hidden, MenuKind.PLAYER, "play_next"))
        // The player's own menu asks for no such entry, so it says nothing of one hidden (MenuBuild.hiddenHere).
        assertTrue(entry, "GridMenuItem(" in entry)
    }

    @Test
    fun `a song further down the queue comes next as well, and its row further down stays`() {
        // As Play next does everywhere in the app (insertAtPlayIndex): added again, not moved.
        val songs = MutableList(30) { n -> MediaMetadata(id = "s$n", title = "s$n", artists = emptyList(), duration = 200, genre = null) }
        val queue = MultiQueueObject(id = 1, title = "Q", queue = songs, queuePos = 5, index = 0)
        queue.insertAtPlayIndex(queue.playNextIndex(playerIndex = 5), listOf(queue.queue[20]))
        val ids = queue.getCurrentQueueShuffled().map { it.id }
        assertEquals(31, ids.size)
        assertEquals(listOf("s5", "s20", "s6"), ids.subList(5, 8))
        assertEquals("its own row, one further down now", "s20", ids[21])
        assertEquals("the song playing stays the one playing", "s5", queue.getCurrentSong()?.id)
        assertEquals("two rows, two names", 31, queue.queue.map { it.id to it.composeUidWorkaround }.toSet().size)
    }
}
