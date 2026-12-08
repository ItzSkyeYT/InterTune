/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What Smart Shuffle keeps in the settings (SmartShuffleMarks): each set comes back as it was written, a mark is only read
 * for the run it was made in, gone queues take their marks with them, and Not this one keeps its newest.
 */
class SmartShuffleMarksTest {

    private fun roundTrip(m: SmartShuffleMarks): SmartShuffleMarks = m.encode().let { SmartShuffleMarks.decode(it.lists, it.on, it.picks, it.notThis) }

    @Test
    fun `every set comes back as it was written`() {
        val marks = SmartShuffleMarks()
            .started(queue = 11, run = 100, list = "playlist:LP1", keepOn = false, alive = setOf(11))
            .turnedOn(11, 100)
            .picked(11, 100, listOf("a", "b"))
            .started(queue = 12, run = 200, list = "album:MPREb_x", keepOn = true, alive = setOf(11, 12))
            .dropped("playlist:LP1", "c", at = 5)
            .dropped("liked", "d", at = 6)
        val back = roundTrip(marks)
        assertEquals(marks.lists, back.lists)
        assertEquals(marks.on, back.on)
        assertEquals(marks.picks, back.picks)
        assertEquals(marks.notThis, back.notThis)
        assertEquals(mapOf(11L to "playlist:LP1", 12L to "album:MPREb_x"), back.lists)
        assertTrue(back.isOn(11, 100))
        assertTrue("a song picked while it showed keeps it on", back.isOn(12, 200))
        assertEquals(setOf("a", "b"), back.picksOf(11, 100))
        assertEquals(setOf("c"), back.notThisFor("playlist:LP1"))
        assertEquals(setOf("d"), back.notThisFor("liked"))
    }

    @Test
    fun `nothing unreadable comes back, and nothing at all is nothing`() {
        val back = SmartShuffleMarks.decode(
            lists = setOf("x=playlist:LP1", "11=", "=liked", "12=liked"),
            on = setOf("11=x", "12=300"),
            picks = setOf("12=300", "12=300=", "12=x=a", "12=300=a"),
            notThis = setOf("x=liked=a", "5=liked", "5=liked=b"),
        )
        assertEquals(mapOf(12L to "liked"), back.lists)
        assertEquals(mapOf(12L to 300L), back.on)
        assertEquals(setOf("a"), back.picksOf(12, 300))
        assertEquals(listOf(SmartShuffleMarks.NotThis(5, "liked", "b")), back.notThis)
        assertEquals(SmartShuffleMarks(), SmartShuffleMarks.decode(null, null, null, null))
    }

    @Test
    fun `a mark is read only for its own run, and a new start forgets the run before`() {
        var marks = SmartShuffleMarks()
            .started(11, 100, "playlist:LP1", keepOn = false, alive = setOf(11))
            .turnedOn(11, 100)
            .picked(11, 100, listOf("a"))
        assertFalse(marks.isOn(11, 101))
        assertEquals(emptySet<String>(), marks.picksOf(11, 101))
        // The same playlist started again: the same queue, a new run, with nothing of the old one.
        marks = marks.started(11, 101, "playlist:LP1", keepOn = false, alive = setOf(11))
        assertFalse(marks.isOn(11, 101))
        assertEquals(emptySet<String>(), marks.picksOf(11, 101))
        // A queue from no list is linked to none.
        marks = marks.started(11, 102, null, keepOn = true, alive = setOf(11))
        assertFalse(11L in marks.lists)
        assertFalse(marks.isOn(11, 102))
    }

    @Test
    fun `off keeps the songs marked until they leave, and the plus or the minus unmarks one`() {
        var marks = SmartShuffleMarks()
            .started(11, 100, "liked", keepOn = false, alive = setOf(11))
            .turnedOn(11, 100)
            .picked(11, 100, listOf("a", "b"))
            .turnedOff(11)
        assertFalse(marks.isOn(11, 100))
        assertEquals(setOf("a", "b"), marks.picksOf(11, 100))
        marks = marks.unpicked(11, listOf("a"))
        assertEquals(setOf("b"), marks.picksOf(11, 100))
        marks = marks.unpicked(11, listOf("b"))
        assertFalse(11L in marks.picks)
        // Undo of Not this one.
        marks = marks.dropped("liked", "a", at = 1).undropped("liked", "a")
        assertEquals(emptySet<String>(), marks.notThisFor("liked"))
    }

    @Test
    fun `gone queues take their marks with them, a list's Not this one stays`() {
        val marks = SmartShuffleMarks()
            .started(11, 100, "playlist:LP1", keepOn = true, alive = setOf(11))
            .picked(11, 100, listOf("a"))
            .dropped("playlist:LP1", "z", at = 1)
            .started(12, 200, "liked", keepOn = false, alive = setOf(12))
        assertEquals(mapOf(12L to "liked"), marks.lists)
        assertFalse(marks.isOn(11, 100))
        assertEquals(emptySet<String>(), marks.picksOf(11, 100))
        assertEquals(setOf("z"), marks.notThisFor("playlist:LP1"))
        assertEquals(mapOf(12L to "liked"), marks.alive(setOf(12, 13)).lists)
    }

    @Test
    fun `Not this one keeps the newest`() {
        var marks = SmartShuffleMarks()
        for (i in 1..(SmartShuffleMarks.NOT_THIS_KEPT + 20)) marks = marks.dropped("liked", "s$i", at = i.toLong())
        assertEquals(SmartShuffleMarks.NOT_THIS_KEPT, marks.notThis.size)
        assertFalse("s1" in marks.notThisFor("liked"))
        assertTrue("s${SmartShuffleMarks.NOT_THIS_KEPT + 20}" in marks.notThisFor("liked"))
        // Read back, the same.
        assertEquals(marks.notThis, roundTrip(marks).notThis)
        // The same song again is one entry, at its newest time.
        val again = marks.dropped("liked", "s30", at = 10_000)
        assertEquals(SmartShuffleMarks.NOT_THIS_KEPT, again.notThis.size)
        assertEquals(10_000L, again.notThis.last().at)
    }
}
