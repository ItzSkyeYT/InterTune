/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear

import dev.skye.intertune.wear.sample.SampleData
import dev.skye.intertune.wear.sample.SamplePhone
import dev.skye.intertune.wearlink.ControlAction
import dev.skye.intertune.wearlink.Origin
import dev.skye.intertune.wearlink.PAGE_SIZE
import dev.skye.intertune.wearlink.Ref
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The made-up phone answers the way the real one will, so the screens can be tried for real. */
class SamplePhoneTest {

    private var now = 1_000L
    private val phone = SamplePhone(clock = { now })

    @Test
    fun `it opens on the pictures' song, 1 42 into Glass Harbour, song 3 of Morning run`() {
        val playing = phone.nowPlaying!!
        assertEquals("Glass Harbour", playing.song!!.title)
        assertEquals(102_000, playing.positionAt(0))
        assertEquals(2, playing.queueIndex)
        assertEquals(34, playing.queueSize)
    }

    @Test
    fun `a pause keeps the place the clock had reached`() {
        now += 5_000
        phone.control(ControlAction.PAUSE)
        val paused = phone.nowPlaying!!
        assertFalse(paused.playing)
        // Paused, the clock stands still however long the watch waits.
        assertEquals(107_000, paused.positionAt(60_000))
    }

    @Test
    fun `a song tapped in a playlist plays the playlist from there`() {
        val morningRun = SampleData.morningRun.ref
        val page = phone.list(morningRun)!!
        phone.play(morningRun, startIndex = 4, startSongId = page.items[4].ref.id, origin = Origin.PLAYLIST)
        val playing = phone.nowPlaying!!
        assertEquals("Velvet Engine", playing.song!!.title)
        assertEquals(4, playing.queueIndex)
        assertEquals("Morning run", playing.queueTitle)
    }

    @Test
    fun `a quick pick starts a radio from it`() {
        phone.play(SampleData.slowSatellites.ref, origin = Origin.QUICK_PICKS, slot = 0)
        assertEquals(SampleData.slowSatellites, phone.nowPlaying!!.song)
        assertEquals(0, phone.nowPlaying!!.queueIndex)
        // A new song brings its own colours, as the phone would send them.
        assertTrue(phone.nowPlaying!!.colors != SampleData.teal)
    }

    @Test
    fun `a long list comes a page at a time`() {
        val morningRun = SampleData.morningRun.ref
        assertEquals(PAGE_SIZE, phone.list(morningRun)!!.items.size)
        phone.loadMore(morningRun)
        assertEquals(34, phone.list(morningRun)!!.items.size)
        phone.loadMore(morningRun)
        assertEquals(34, phone.list(morningRun)!!.items.size)
    }

    @Test
    fun `the queue starts at the song playing`() {
        val queue = phone.list(Ref(Ref.Kind.QUEUE))!!
        assertEquals(2, queue.from)
        assertEquals("Glass Harbour", queue.items.first().title)
        phone.playQueueItem(3)
        assertEquals("Small Hours", phone.nowPlaying!!.song!!.title)
    }

    @Test
    fun `the volume stays within the phone's range`() {
        phone.volume(100)
        assertEquals(15, phone.nowPlaying!!.volume)
        phone.volume(-100)
        assertEquals(0, phone.nowPlaying!!.volume)
    }
}
