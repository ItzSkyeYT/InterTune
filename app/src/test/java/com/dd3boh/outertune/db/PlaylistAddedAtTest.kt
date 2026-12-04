/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db

import com.dd3boh.outertune.db.entities.PlaylistSongMap
import org.junit.Assert.assertEquals
import org.junit.Test

/** When each song of a synced playlist went into it, through a sync that writes the playlist anew (0.13.5). */
class PlaylistAddedAtTest {
    private val now = 1_800_000_000_000L
    private var nextId = 1

    private fun row(song: String, entry: String?, addedAt: Long?) =
        PlaylistSongMap(id = nextId++, playlistId = "LP", songId = song, position = nextId, setVideoId = entry, addedAt = addedAt)

    @Test
    fun `a playlist's first sync says nothing of when its songs went in`() {
        assertEquals(listOf(null, null), PlaylistAddedAt.of(emptyList(), listOf("a" to "e1", "b" to "e2"), now))
    }

    @Test
    fun `an entry that was there keeps its date, and one new to the playlist came with this sync`() {
        val before = listOf(row("a", "e1", 100), row("b", "e2", 200), row("c", "e3", null))
        // b was moved to the front, a song new on YouTube went in between, c is still there with no date, a left.
        val got = PlaylistAddedAt.of(before, listOf("b" to "e2", "d" to "e9", "c" to "e3"), now)
        assertEquals(listOf(200L, now, null), got)
    }

    @Test
    fun `the same song twice is two entries, each with its own date`() {
        val before = listOf(row("a", "e1", 100), row("a", "e2", 300))
        assertEquals(listOf(300L, 100L), PlaylistAddedAt.of(before, listOf("a" to "e2", "a" to "e1"), now))
        // A third copy of it is new.
        assertEquals(listOf(100L, 300L, now), PlaylistAddedAt.of(before, listOf("a" to "e1", "a" to "e2", "a" to "e3"), now))
    }

    @Test
    fun `with no entry id, an entry is found by its song, one row for one entry`() {
        val before = listOf(row("a", null, 100), row("a", null, 200), row("b", null, 300))
        assertEquals(listOf(300L, 100L, 200L, now), PlaylistAddedAt.of(before, listOf("b" to null, "a" to null, "a" to null, "a" to null), now))
        // And an entry id YouTube gives now for a row kept without one finds it by its song.
        assertEquals(listOf(100L), PlaylistAddedAt.of(listOf(row("a", null, 100)), listOf("a" to "e7"), now))
    }
}
