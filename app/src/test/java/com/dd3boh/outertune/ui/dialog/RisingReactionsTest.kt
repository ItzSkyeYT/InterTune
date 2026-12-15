/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.dialog

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** How a room's emojis fly up its sheet (RisingReactions): from where they are tapped, up, and away. */
class RisingReactionsTest {

    private val page = Size(1080f, 2000f)
    private val button = Offset(300f, 1400f)
    private val dp = 3f

    private fun Flights.put(start: Long = 0, own: Boolean = true, from: Offset? = button, page: Size = this@RisingReactionsTest.page, still: Boolean = false) =
        add("🔥", null, start, own, from, page, dp, still)

    private fun Flights.all() = ArrayList<Flight>().also { forEach(it::add) }

    @Test
    fun `one's own flies from the button, always up, and is gone before the top`() {
        val flights = Flights(Random(1))
        repeat(60) { flights.put() }
        for (flight in flights.all()) {
            val first = flight.at(0f)
            assertEquals(button.x, first.x, 0.5f)
            assertEquals(button.y, first.y, 0.5f)
            var last = first.y
            for (step in 1..40) {
                val at = flight.at(flight.seconds * step / 40)
                assertTrue("down at $step", at.y < last)
                last = at.y
            }
            assertTrue("out over the top", last >= 0f)
            assertEquals(1f, flight.alpha(flight.seconds * 0.5f), 0f)
            assertEquals(0f, flight.alpha(flight.seconds), 0.001f)
            assertTrue(flight.seconds in 1.5f..4.1f)
        }
        assertTrue("no two alike", flights.all().map { it.at(1f).x }.distinct().size > 50)
    }

    @Test
    fun `the others' come from the bottom, across the page`() {
        val flights = Flights(Random(2))
        repeat(80) { flights.put(own = false, from = null) }
        val starts = flights.all().map { it.at(0f) }
        assertTrue(starts.all { it.y >= page.height && it.x in page.width * 0.1f..page.width * 0.9f })
        assertTrue(starts.maxOf { it.x } - starts.minOf { it.x } > page.width * 0.5f)
        assertTrue("high up", flights.all().all { it.at(it.seconds).y < page.height * 0.25f })
    }

    @Test
    fun `from a button scrolled off the page it comes in from the edge`() {
        val flights = Flights(Random(3))
        flights.put(from = Offset(300f, 9_000f))
        flights.put(from = Offset(300f, -400f))
        assertTrue(flights.all()[0].at(0f).y <= page.height + 60f)
        assertTrue(flights.all()[1].at(0f).y >= 0f)
    }

    @Test
    fun `with the sky full the others wait for nobody, and one's own still flies`() {
        val flights = Flights(Random(4))
        repeat(Flights.MOST) { assertTrue(flights.put(start = it.toLong(), own = false, from = null)) }
        assertFalse(flights.put(own = false, from = null))
        assertEquals(Flights.MOST, flights.size)
        assertTrue(flights.put(start = 999))
        assertEquals(Flights.MOST, flights.size)
        assertEquals("the oldest made room", 1L, flights.all().first().startMs)
        assertEquals(999L, flights.all().last().startMs)
        flights.land(60_000)
        assertFalse("and nothing is left drawing", flights.any)
    }

    @Test
    fun `with animations off they only show for a moment where they are`() {
        val flights = Flights(Random(5))
        flights.put(still = true)
        flights.put(own = false, from = null, still = true)
        for (flight in flights.all()) {
            assertEquals(flight.at(0f), flight.at(flight.seconds))
            assertEquals(0f, flight.tilt(0.4f), 0f)
            assertEquals(flight.scale(0f), flight.scale(1f), 0f)
            assertTrue(flight.at(0f).y in 0f..page.height)
        }
        assertTrue("over the button, not on it", flights.all()[0].at(0f).y < button.y - 100)
    }

    @Test
    fun `nothing flies over a page with no size yet`() {
        assertFalse(Flights(Random(6)).put(page = Size.Zero))
    }
}
