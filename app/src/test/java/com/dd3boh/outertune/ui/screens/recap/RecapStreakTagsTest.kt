/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.recap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The streak's two labels, "Day 1" and "Day N", under the Recap's calendar: with a short streak they
 * covered each other, and with three days "Day 1" was gone. They stay apart and inside the
 * calendar's width, and where a long streak already kept them apart they haven't moved.
 */
class RecapStreakTagsTest {
    // A 400 dp wide calendar at two pixels a dp: 53 weeks of about 15 px, the labels 20 dp left of their weeks.
    private val width = 800
    private val gap = 20
    private val first = 120
    private val last = 140

    private fun at(week: Int) = week * 15 - 40

    private fun places(firstWeek: Int, lastWeek: Int) = StreakTags.places(at(firstWeek), at(lastWeek), first, last, width, gap)

    @Test
    fun `a long streak's labels stay where they were`() {
        assertEquals(at(10) to at(40), places(10, 40))
        assertEquals("from the first week", 0 to at(30), places(0, 30))
        assertEquals("to the last week", at(20) to width - last, places(20, 52))
        // With exactly the gap between them, nothing moves either.
        assertEquals(100 to 240, StreakTags.places(100, 240, first, last, width, gap))
    }

    @Test
    fun `33 days in a full year go side by side, each moved as far as the other`() {
        // Weeks 24 to 28: wanted at 320 and 380, where 80 px are missing.
        assertEquals(280 to 420, places(24, 28))
    }

    @Test
    fun `two or three days go side by side, around their week`() {
        // Both wanted at 260.
        assertEquals("in one week", 190 to 330, places(20, 20))
        // Wanted at 260 and 275: an odd number of pixels is missing, the gap is whole all the same.
        assertEquals("over a Sunday", 198 to 338, places(20, 21))
    }

    @Test
    fun `at the calendar's very start and very end both move together`() {
        assertEquals(0 to first + gap, places(0, 0))
        assertEquals(width - last - gap - first to width - last, places(52, 52))
    }

    @Test
    fun `without room for both, only the last day's is shown`() {
        assertEquals(null to 0, StreakTags.places(-40, -40, first, last, first + gap + last - 1, gap))
        assertEquals(null to 60, StreakTags.places(300, 300, first, last, 200, gap))
        assertEquals("both just fit", 0 to first + gap, StreakTags.places(300, 300, first, last, first + gap + last, gap))
        // Even one wider than the calendar starts at its left edge.
        assertEquals(null to 0, StreakTags.places(50, 50, 300, 320, 280, gap))
    }

    @Test
    fun `whatever the weeks, the width and the labels, they stay apart and inside`() {
        for (width in 280..900 step 31) for (first in listOf(60, 118, 171, 240)) for (last in listOf(70, 133, 190, 261)) for (gap in listOf(10, 25)) {
            for (from in 0..52) for (to in from..52) {
                val case = "weeks $from to $to of $width px, labels $first and $last, gap $gap"
                val (a, b) = StreakTags.places(from * width / 53 - 40, to * width / 53 - 40, first, last, width, gap)
                assertTrue("$case: Day N at $b", b >= 0 && b + last <= width)
                assertEquals("$case: Day 1 shown", first + gap + last <= width, a != null)
                if (a != null) assertTrue("$case: at $a and $b", a >= 0 && a + first + gap <= b)
            }
        }
    }

    @Test
    fun `the calendar places its labels with it, and nothing mirrors them`() {
        val slides = File("src/main/java/com/dd3boh/outertune/ui/screens/recap/RecapSlides.kt").readText()
        val calendar = slides.substringAfter("private fun Calendar(").substringBefore("// ---- 5: your artists")
        assertTrue(calendar.contains("StreakTags.places("))
        assertFalse(calendar.contains(".offset(x"))
        assertFalse(calendar.contains(".placeRelative("))
    }
}
