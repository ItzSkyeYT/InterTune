/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * What a build of Home's rows reads is every song and every link the phone has ever seen: 29 MB for a library used for
 * months (66,000 songs, 140,000 links, 15,838 plays). On phones that give an app 128 MB the app ran out of memory (#463,
 * #493 to #495, 16 to 20 Dec 2026): it was kept for as long as Home was, read again with the old one still there, and
 * nearly half of it was copies of ids and artists' names.
 */
class EngineInputMemoryTest {

    private fun row(id: String, artist: String) = EngineSongRow(
        id = id, title = "Song $id", artistId = fresh("UC$artist"), artistName = fresh("Artist $artist"),
        liked = false, likedDate = null, inLibrary = null, isLocal = false, localPath = null,
    )

    /** The same text in a string of its own, as every row of a query brings it. */
    private fun fresh(text: String) = String(text.toCharArray())

    @Test
    fun `the links are kept with the songs' own ids, and the songs of an artist with one name`() {
        val names = EngineLoader.OneCopy()
        val songs = listOf(row("a", "x"), row("b", "x"), row("c", "y")).associate { it.id to EngineLoader.songRow(it, emptySet(), names::of) }
        assertSame(songs.getValue("a").artistId, songs.getValue("b").artistId)
        assertSame(songs.getValue("a").artistName, songs.getValue("b").artistName)
        assertEquals("UCy" to "Artist y", songs.getValue("c").let { it.artistId to it.artistName })

        val edges = EngineLoader.edgesOn(songs, listOf(EngineEdgeRow(fresh("a"), fresh("b"), 1), EngineEdgeRow(fresh("c"), fresh("gone"), 3)))
        assertSame(songs.getValue("a").id, edges[0].seedId)
        assertSame(songs.getValue("b").id, edges[0].songId)
        // They say what they said, a song the table no longer has included.
        assertEquals(listOf(Edge("a", "b", 1), Edge("c", "gone", 3)), edges)
    }

    @Test
    fun `it goes when it is too old for a build, and before it is read again`() {
        val home = File("src/main/java/com/dd3boh/outertune/viewmodels/HomeViewModel.kt").readText()
        val read = home.substringAfter("private suspend fun engineInput(now: Long").substringBefore("\n    }\n")
        assertTrue(read, read.indexOf("engineInputCache = null") in 0 until read.indexOf("EngineLoader.load("))
        assertTrue(read, "letGoOfInputLater(now)" in read)
        val letGo = home.substringAfter("private fun letGoOfInputLater(at: Long) {").substringBefore("\n    }\n")
        assertTrue(letGo, letGo.indexOf("delay(ENGINE_INPUT_TTL_MS)") in 0 until letGo.indexOf("if (engineInputCache?.first == at) engineInputCache = null"))
        // Above the init block that reads it in the background: set again to null by its own declaration, it would let go of nothing.
        assertTrue(home.indexOf("private var inputLetGo: Job? = null") in 0 until home.indexOf("engineInput(System.currentTimeMillis())"))
        val loader = File("src/main/java/com/dd3boh/outertune/engine/EngineLoader.kt").readText()
        assertTrue("songs[r.id] = songRow(r, gone, names::of)" in loader && "}.let { edgesOn(songs, it) }" in loader)
    }
}
