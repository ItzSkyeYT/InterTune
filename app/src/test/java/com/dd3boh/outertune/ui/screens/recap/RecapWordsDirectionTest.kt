/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.recap

import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The order of the Recap's big words (Words): they are boxes one after another, so it is the row's direction that puts
 * them in order, and it was the app's. A title of another direction, and every English heading in an Arabic, Hebrew or
 * Persian app, came out with its words the other way round.
 */
class RecapWordsDirectionTest {

    private val ltr = LayoutDirection.Ltr
    private val rtl = LayoutDirection.Rtl

    @Test
    fun `a title reads its own way in any app`() {
        for (app in listOf(ltr, rtl)) {
            assertEquals(rtl, wordsDirection("أغنية طويلة عن الصيف والبحر", null, "", app))
            assertEquals(rtl, wordsDirection("שיר ארוך על הקיץ והים", null, "", app))
            assertEquals(rtl, wordsDirection("دوباره می‌سازمت وطن", null, "", app))
            assertEquals(ltr, wordsDirection("What's My Age Again?", null, "", app))
            assertEquals(ltr, wordsDirection("24K Magic", null, "", app))
            assertEquals(ltr, wordsDirection("夜に駆ける", null, "", app))
        }
    }

    @Test
    fun `an English heading reads from left to right in an Arabic app, whatever is on its strip`() {
        for (app in listOf(ltr, rtl)) {
            assertEquals(ltr, wordsDirection("Since you started on", "3 November", "", app))
            assertEquals(ltr, wordsDirection("Everything you played in", "2026", ".", app))
            assertEquals(ltr, wordsDirection("You came back to", "أغنية طويلة", "all year.", app))
            assertEquals(ltr, wordsDirection("", "أغنية طويلة", "was the one.", app))
        }
    }

    @Test
    fun `an Arabic heading reads from right to left in an English app too`() {
        assertEquals(rtl, wordsDirection("كل ما سمعته في", "2026", "", ltr))
        assertEquals(rtl, wordsDirection("", "Houdini", "هي الأغنية", ltr))
    }

    @Test
    fun `with no letter of its own the strip says it, and then the app`() {
        assertEquals(rtl, wordsDirection("", "أغنية", "", ltr))
        assertEquals(ltr, wordsDirection("1.", "Houdini", "", rtl))
        for (app in listOf(ltr, rtl)) {
            assertEquals(app, wordsDirection("2026", null, "", app))
            assertEquals(app, wordsDirection("", "", "", app))
            assertEquals(app, wordsDirection("🎧", "1 2 3", "!", app))
        }
    }

    @Test
    fun `only the order of the words follows it, not the side of the page, nor what is on the strip`() {
        val slides = File("src/main/java/com/dd3boh/outertune/ui/screens/recap/RecapSlides.kt").readText()
        val words = slides.substringAfter("internal fun Words(").substringBefore("\n}\n")
        assertTrue(words, "val app = LocalLayoutDirection.current\n    val reads = wordsDirection(text, strip, after, app)\n" in words)
        assertTrue(words, "CompositionLocalProvider(LocalLayoutDirection provides reads) {\n        FlowRow(" in words)
        // The lines stay on the app's side: the other one of the row's own when it reads the other way.
        assertTrue(words, "Arrangement.spacedBy(gap, if (reads == app) Alignment.Start else Alignment.End)" in words)
        // A date or a song's title on the strip is written the app's way, as on the rest of the page.
        assertTrue(words, "if (strip != null) CompositionLocalProvider(LocalLayoutDirection provides app) { Strip(" in words)
    }
}
