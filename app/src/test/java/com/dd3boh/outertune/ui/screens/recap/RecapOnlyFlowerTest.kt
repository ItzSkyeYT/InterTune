/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.recap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Only on InterTune's paper flower is posed on the spot "found" (RecapChoreography) in a year led by Auto's find or by the
 * rooms, and only the slide's own parts can give that spot a place. Tester Ti-Die's year had songs named by ear and no Auto
 * find: nothing marked the spot and the flower sat empty (22 Nov 2026). Whatever leads the slide, the flower is either on a
 * spot the slide marks or placed by the design's own coordinates, as with the tickets (3 Dec 2026).
 */
class RecapOnlyFlowerTest {
    private val slides = File("src/main/java/com/dd3boh/outertune/ui/screens/recap/RecapSlides.kt").readText()
    private fun body(name: String) = slides.substringAfter(name).substringBefore("\n}\n")
    private val slide = body("internal fun OnlySlide(")

    @Test
    fun `wherever the flower is posed on the spot found, what leads the slide marks it`() {
        val usual = Choreography.of(SlideKind.ONLY_HERE, 0).single().set.getValue(ActorId.A)
        assertEquals(Paper.FLOWER, usual.sh)
        assertEquals(Spot.FOUND, usual.at)
        assertTrue(body("fun ColumnScope.AutoFind(").contains("anchor(s, Spot.FOUND)"))
        assertTrue(body("fun ColumnScope.OnlyHero(").contains("anchor(s, Spot.FOUND)"))
        // The tickets' shapes sit where the design has them, but the burst, under the heading on the spot the slide marks.
        for (lines in listOf(listOf(OnlyLine.OWN_FILES), listOf(OnlyLine.AUTO, OnlyLine.OWN_FILES, OnlyLine.WIDGET))) {
            val set = Choreography.of(SlideKind.ONLY_HERE, 0, OnlyPlan(OnlyTop.TICKETS, emptyList(), lines)).single().set
            assertEquals(mapOf(ActorId.B to Spot.BURST), set.filterValues { it.at != null }.mapValues { it.value.at })
        }
        assertTrue(body("private fun TicketsHeading(").contains("s.stage.anchors.put(s.visit, Spot.BURST,"))
        // Each lead is drawn: the tickets, Auto's find, the rooms' huddle.
        assertTrue(slide.contains("Tickets(plan.tickets"))
        assertTrue(slide.contains("AutoFind(auto"))
        assertTrue(slide.contains("OnlyHero(s, room)"))
    }

    @Test
    fun `the rooms' huddle and its lines are one group in the middle`() {
        // Tester Ti-Die, #testers 2 Dec 2026 ("this menu is still kinda fucked"): the flower at the top and its one line at
        // the foot, half the slide empty between them. The spare room goes above the hero and below the last line instead.
        val hero = body("fun ColumnScope.OnlyHero(")
        assertTrue(hero.indexOf("Grow(room)") in 0 until hero.indexOf("Box(Modifier.fillMaxWidth()"))
        assertEquals(-1, hero.indexOf("Grow(room)", hero.indexOf("Box(Modifier.fillMaxWidth()")))
        val rooms = slide.substringAfter("OnlyHero(s, room)").substringBefore("\n            }")
        assertTrue(rooms, rooms.contains("OnlyLines(plan.lines") && rooms.trimEnd().endsWith("Grow(room)"))
    }

    @Test
    fun `the huddle leads only a year of rooms alone`() {
        val hero = body("fun ColumnScope.OnlyHero(")
        assertTrue(hero.contains("People("))
        assertTrue("no cover nor sound bars: the songs named by ear have their tickets", !hero.contains("Sticker(") && !hero.contains("GraphicEq"))
    }
}
