/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import com.dd3boh.outertune.playback.MediaControlButton.DISLIKE
import com.dd3boh.outertune.playback.MediaControlButton.LIBRARY
import com.dd3boh.outertune.playback.MediaControlButton.LIKE
import com.dd3boh.outertune.playback.MediaControlButton.RADIO
import com.dd3boh.outertune.playback.MediaControlButton.REPEAT
import com.dd3boh.outertune.playback.MediaControlButton.SHUFFLE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The notification's row as the listener lays it out (pull request #366): previous's place, next's, then two after next.
 * Previous and next go only in their own places, any other button anywhere and once, and a row the two picked can say is
 * saved as them, so nobody who never lays one out leaves today's way of sending the buttons.
 */
class NotificationLayoutsTest {
    private val all = MediaControlButton.entries.toList()
    private val previous = RowButton.Previous
    private val next = RowButton.Next
    private fun of(button: MediaControlButton) = RowButton.Of(button)

    @Test
    fun `the default row is today's, and the two picked always make a row they can say`() {
        assertEquals(NotificationLayout(end = listOf(SHUFFLE, REPEAT)), NotificationLayouts.DEFAULT)
        assertEquals(MediaControlButtons.DEFAULT, NotificationLayouts.DEFAULT.pick)
        for (first in all) for (second in all) {
            if (first == second) continue
            val pick = listOf(first, second)
            assertEquals(pick, NotificationLayouts.of(pick).pick)
        }
    }

    @Test
    fun `only previous, next and two more is a pick, anything else is a row of one's own`() {
        assertNull(NotificationLayout(back = LIKE, end = listOf(SHUFFLE, REPEAT)).pick)
        assertNull(NotificationLayout(forward = LIKE, end = listOf(SHUFFLE, REPEAT)).pick)
        assertNull("one after next", NotificationLayout(end = listOf(LIKE)).pick)
        assertNull("none after next", NotificationLayout().pick)
        assertEquals(listOf(RADIO, LIKE), NotificationLayout(end = listOf(RADIO, LIKE)).pick)
    }

    @Test
    fun `nothing saved reads as no row of one's own`() {
        assertNull(NotificationLayouts.read(null))
        assertNull(NotificationLayouts.read(""))
        assertNull(NotificationLayouts.read("  "))
    }

    @Test
    fun `a row survives being written and read back, in the notification's order`() {
        val rows = listOf(
            NotificationLayout(),
            NotificationLayout(end = listOf(LIKE)),
            NotificationLayout(back = LIKE, end = listOf(SHUFFLE)),
            NotificationLayout(back = LIKE, forward = RADIO, end = listOf(SHUFFLE, REPEAT)),
            NotificationLayout(forward = LIBRARY, end = listOf(REPEAT, LIKE)),
        )
        for (row in rows) assertEquals(row, NotificationLayouts.read(NotificationLayouts.write(row), all))
        assertEquals("PREVIOUS,NEXT,LIKE,SHUFFLE", NotificationLayouts.write(NotificationLayout(end = listOf(LIKE, SHUFFLE))))
        assertEquals("LIKE,NEXT", NotificationLayouts.write(NotificationLayout(back = LIKE)))
    }

    @Test
    fun `a name it cannot read leaves its place as it is by default, and no button stands twice`() {
        val offered = listOf(LIKE, RADIO, SHUFFLE, REPEAT, LIBRARY)
        // A name from a later version, or a backup edited by hand.
        assertEquals(NotificationLayout(end = listOf(LIKE)), NotificationLayouts.read("SOMETHING,NEXT,LIKE,ELSE", offered))
        assertEquals(NotificationLayout(back = LIKE), NotificationLayouts.read("LIKE,LIKE,LIKE", offered))
        assertEquals(NotificationLayout(back = LIKE, end = listOf(SHUFFLE)), NotificationLayouts.read(" LIKE , NEXT , SHUFFLE , SHUFFLE ", offered))
        assertEquals(NotificationLayout(end = listOf(LIKE, RADIO)), NotificationLayouts.read("PREVIOUS,NEXT,LIKE,RADIO,SHUFFLE", offered))
        // Dislike only where this build offers it: without its flag, its place is as by default.
        assertEquals(NotificationLayout(end = listOf(SHUFFLE)), NotificationLayouts.read("DISLIKE,NEXT,SHUFFLE", offered))
        assertEquals(NotificationLayout(back = DISLIKE, end = listOf(SHUFFLE)), NotificationLayouts.read("DISLIKE,NEXT,SHUFFLE", all))
        // Previous and next are names of places, never buttons: written anywhere else they are nothing.
        assertEquals(NotificationLayout(end = listOf(LIKE)), NotificationLayouts.read("NEXT,PREVIOUS,PREVIOUS,LIKE", offered))
    }

    @Test
    fun `previous and next stand only in their own places, any other button anywhere`() {
        for (place in RowPlace.entries) {
            assertEquals(place == RowPlace.BACK, NotificationLayouts.fits(previous, place))
            assertEquals(place == RowPlace.FORWARD, NotificationLayouts.fits(next, place))
            for (button in all) assertTrue(NotificationLayouts.fits(of(button), place))
        }
        val row = NotificationLayouts.DEFAULT
        for (place in listOf(RowPlace.FORWARD, RowPlace.END_1, RowPlace.END_2)) assertNull(NotificationLayouts.put(row, previous, place))
        for (place in listOf(RowPlace.BACK, RowPlace.END_1, RowPlace.END_2)) assertNull(NotificationLayouts.drop(row, next, place))
    }

    @Test
    fun `a button put in previous's place takes it, and previous comes back with put back or when it leaves`() {
        val row = NotificationLayouts.DEFAULT
        val liked = NotificationLayouts.put(row, of(LIKE), RowPlace.BACK)!!
        assertEquals(NotificationLayout(back = LIKE, end = listOf(SHUFFLE, REPEAT)), liked)
        // Previous is then among the buttons not shown, first.
        assertEquals(listOf(previous, of(RADIO), of(LIBRARY)), NotificationLayouts.notShown(liked, listOf(LIKE, RADIO, SHUFFLE, REPEAT, LIBRARY)))
        assertEquals(row, NotificationLayouts.put(liked, previous, RowPlace.BACK))
        assertEquals(row, NotificationLayouts.remove(liked, of(LIKE)))
        // From previous's place to next's: previous comes back, next leaves.
        assertEquals(NotificationLayout(forward = LIKE, end = listOf(SHUFFLE, REPEAT)), NotificationLayouts.put(liked, of(LIKE), RowPlace.FORWARD))
    }

    @Test
    fun `a button put after next goes to the first free place, and one put on another sends that one out`() {
        val none = NotificationLayout()
        assertEquals(NotificationLayout(end = listOf(LIKE)), NotificationLayouts.put(none, of(LIKE), RowPlace.END_2))
        val one = NotificationLayout(end = listOf(LIKE))
        assertEquals(NotificationLayout(end = listOf(LIKE, RADIO)), NotificationLayouts.put(one, of(RADIO), RowPlace.END_2))
        // Instead of what stands there, which leaves the row.
        assertEquals(NotificationLayout(end = listOf(RADIO, REPEAT)), NotificationLayouts.put(NotificationLayouts.DEFAULT, of(RADIO), RowPlace.END_1))
        // Taken out, the one after moves up, as the system draws them.
        assertEquals(NotificationLayout(end = listOf(REPEAT)), NotificationLayouts.remove(NotificationLayouts.DEFAULT, of(SHUFFLE)))
    }

    @Test
    fun `a drag onto another button of the row changes their places, so the two after next can be ordered`() {
        val row = NotificationLayouts.DEFAULT
        assertEquals(NotificationLayout(end = listOf(REPEAT, SHUFFLE)), NotificationLayouts.drop(row, of(REPEAT), RowPlace.END_1))
        val liked = NotificationLayout(back = LIKE, end = listOf(SHUFFLE, REPEAT))
        assertEquals(NotificationLayout(back = SHUFFLE, end = listOf(LIKE, REPEAT)), NotificationLayouts.drop(liked, of(LIKE), RowPlace.END_1))
        // From Not shown, or onto previous, next or a free place, a drop is a put.
        assertEquals(NotificationLayouts.put(row, of(LIKE), RowPlace.END_1), NotificationLayouts.drop(row, of(LIKE), RowPlace.END_1))
        assertEquals(NotificationLayouts.put(liked, of(SHUFFLE), RowPlace.FORWARD), NotificationLayouts.drop(liked, of(SHUFFLE), RowPlace.FORWARD))
        assertEquals(row, NotificationLayouts.drop(row, of(SHUFFLE), RowPlace.END_1))
    }

    @Test
    fun `previous and next leave only for a button put in their place`() {
        val row = NotificationLayouts.DEFAULT
        assertEquals(row, NotificationLayouts.remove(row, previous))
        assertEquals(row, NotificationLayouts.remove(row, next))
        assertEquals(row, NotificationLayouts.remove(row, of(LIKE)))
        assertFalse(previous in NotificationLayouts.notShown(row, all))
        assertTrue(next in NotificationLayouts.notShown(NotificationLayout(forward = LIKE), all))
    }

    @Test
    fun `every move keeps a row that can be, no button twice, at most two after next, written and read back the same`() {
        val buttons = listOf(previous, next) + all.map { of(it) }
        // Every row a few moves from today's, by every put, drop and remove.
        var rows = setOf(NotificationLayouts.DEFAULT, NotificationLayout())
        repeat(2) {
            rows = rows + rows.flatMap { row ->
                buttons.flatMap { button ->
                    RowPlace.entries.mapNotNull { NotificationLayouts.put(row, button, it) } +
                        RowPlace.entries.mapNotNull { NotificationLayouts.drop(row, button, it) } +
                        NotificationLayouts.remove(row, button)
                }
            }
        }
        assertTrue(rows.size > 100)
        for (row in rows) {
            val placed = listOfNotNull(row.back, row.forward) + row.end
            assertEquals("$row", placed.distinct(), placed)
            assertTrue("$row", row.end.size <= NotificationLayouts.END_PLACES)
            assertEquals("$row", row, NotificationLayouts.read(NotificationLayouts.write(row), all))
            // What the row shows and what it does not are every button once.
            val shownHere = RowPlace.entries.mapNotNull { NotificationLayouts.at(row, it) }
            assertEquals("$row", buttons.toSet(), (shownHere + NotificationLayouts.notShown(row, all)).toSet())
            assertEquals("$row", buttons.size, shownHere.size + NotificationLayouts.notShown(row, all).size)
        }
    }
}
