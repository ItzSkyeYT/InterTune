/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.menu

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A song's Play next from its menu says so, with the words the swipe to play next gives ("Song" plays next): it said
 * nothing at all (the 0.13.6 testers; his "yes, small", 11 Dec 2026). Read from the source, as the other guards are.
 */
class MenuPlayNextNoteTest {
    private fun source(path: String) = File("src/main/java/com/dd3boh/outertune/$path").readText()

    @Test
    fun `both song menus say what plays next`() {
        val library = source("ui/menu/SongMenu.kt")
        assertTrue(library.contains("playerConnection.enqueueNext(song.toMediaItem())\n            sayPlaysNext(appScope, context, snackbarHostState, song.song.title)"))
        val online = source("ui/menu/YouTubeSongMenu.kt")
        assertTrue(online.contains("playerConnection.enqueueNext(song.toMediaItem())\n            sayPlaysNext(appScope, context, snackbarHostState, song.title)"))
        assertTrue(online.contains("val snackbarHostState = LocalSnackbarHostState.current"))
    }

    @Test
    fun `in the swipe's words, on a scope the closing menu does not take with it`() {
        val note = source("ui/menu/PlaysNextNote.kt")
        assertTrue(note.contains("context.getString(R.string.song_added_to_queue, title)"))
        assertTrue(note.contains("internal fun sayPlaysNext(scope: CoroutineScope,"))
        assertTrue(source("ui/menu/SongMenu.kt").contains("val appScope = LocalAppScope.current"))
        assertTrue(source("ui/menu/YouTubeSongMenu.kt").contains("val appScope = LocalAppScope.current"))
        assertTrue(source("ui/component/AnchorDraggable.kt").contains("R.string.song_added_to_queue"))
    }
}
