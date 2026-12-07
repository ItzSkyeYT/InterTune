/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * #331 (0.12.11 from F-Droid, a Sony Xperia Z5 compact on Android 16, 1 Dec 2026): a browser asked for a list 50 at a
 * time and was handed all 525 of its songs. Media3 refuses an answer longer than the page asked for
 * (MediaLibrarySessionImpl.verifyResultItems, retraced with 0.12.11's map) and threw on the main thread, "Invalid
 * size=525, pageSize=50", and the app was gone. Search results were already paged (CarSearch.page); every list is now.
 * Android Auto names no page and is handed it all, as before; the app's own car screens ask for 200 (AutoCar's
 * MOST_ASKED) and get the first 200, where a longer list threw for them too.
 */
class BrowsePagesTest {
    private val songs = (0 until 525).map { "s$it" }

    @Test
    fun `a list is handed over a page at a time, as the browser asks`() {
        assertEquals(songs.take(50), CarSearch.page(songs, 0, 50))
        assertEquals(songs.subList(500, 525), CarSearch.page(songs, 10, 50))
        assertEquals(emptyList<String>(), CarSearch.page(songs, 11, 50))
        assertEquals("the app's own car screens", songs.take(200), CarSearch.page(songs, 0, 200))
        assertEquals("Android Auto, which names no page", songs, CarSearch.page(songs, 0, Int.MAX_VALUE))
        // Every page of 50 together is the list, once.
        assertEquals(songs, (0..10).flatMap { CarSearch.page(songs, it, 50) })
    }

    @Test
    fun `every list of the tree goes through the page, the row of what is playing included`() {
        val callback = File("src/main/java/com/dd3boh/outertune/playback/MediaLibrarySessionCallback.kt").readText()
        val children = callback.substringAfter("override fun onGetChildren(").substringBefore("override fun onSubscribe(")
        assertTrue(children, "CarSearch.page(bar + when (parentId) {" in children)
        assertTrue(children, "}, page, pageSize),\n            params\n        )" in children)
        assertEquals("one answer, paged", 1, Regex("""LibraryResult\.ofItemList\(""").findAll(children).count())
    }
}
