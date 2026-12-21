/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The widget's pictures are drawn ahead for the sizes the launcher gave it, and what is drawn ahead
 * is only worth anything if it is for the sizes Glance then composes: the same ones, as whole dp.
 */
class WidgetSizesTest {
    @Test
    fun `the sizes a launcher lists are the ones drawn, in whole dp`() {
        // The Pixel 5's: upright and on its side.
        assertEquals(listOf(277 to 220, 530 to 117), sizesFrom(listOf(277.4f to 220.9f, 530.0f to 117.5f), 0, 0, 0, 0))
        assertEquals("a size listed twice is drawn once", listOf(277 to 220), sizesFrom(listOf(277.1f to 220.1f, 277.9f to 220.9f), 0, 0, 0, 0))
    }

    @Test
    fun `with no list the two sizes Glance estimates are used, upright and on its side`() {
        // min width and max height upright, max width and min height on its side
        assertEquals(listOf(277 to 220, 530 to 117), sizesFrom(null, minWidth = 277, minHeight = 117, maxWidth = 530, maxHeight = 220))
        assertEquals(listOf(277 to 220, 530 to 117), sizesFrom(emptyList(), minWidth = 277, minHeight = 117, maxWidth = 530, maxHeight = 220))
        assertEquals("a widget that never moved has one size", listOf(250 to 110), sizesFrom(null, 250, 110, 250, 110))
    }

    @Test
    fun `a launcher that has said nothing yet gives no size to draw for`() {
        assertEquals(emptyList<Pair<Int, Int>>(), sizesFrom(null, 0, 0, 0, 0))
    }

    @Test
    fun `a launcher that never gives a size has the widget drawn as it is added, not at its smallest`() {
        for (sdk in listOf(24, 30, 31, 36)) {
            assertTrue("$sdk", noSizeGiven(sdk, null, 0, 0, 0, 0))
            assertTrue("$sdk", noSizeGiven(sdk, emptyList(), 0, 0, 0, 0))
            assertFalse("$sdk", noSizeGiven(sdk, null, 277, 117, 530, 220))
        }
        assertFalse("a list is enough", noSizeGiven(31, listOf(277.4f to 220.9f), 0, 0, 0, 0))

        // What Glance falls back to, the smallest the widget may be resized to, is a bare cover of 28 dp.
        val smallest = WidgetLayout.plan(40, 40, WidgetSettings(), available = 0)
        assertEquals(WidgetShape.TILE, smallest.shape)
        assertEquals(28, smallest.coverW)
        assertFalse(smallest.play)
        val added = WidgetLayout.plan(ADDED_WIDTH_DP, ADDED_HEIGHT_DP, WidgetSettings(), available = 0)
        assertTrue("play and a cover to see", added.play && added.coverW >= 72)

        val info = File("src/main/res/xml/music_widget_info.xml").readText()
        for (size in listOf("minWidth=\"${ADDED_WIDTH_DP}dp\"", "minHeight=\"${ADDED_HEIGHT_DP}dp\"", "minResizeWidth=\"40dp\"", "minResizeHeight=\"40dp\"")) assertTrue(size, "android:$size" in info)
        // Only on a home screen: a preview and a drawing made ahead name their size and have no options.
        assertTrue("val sizeless = !quiet && noSizeIn(LocalAppWidgetOptions.current)" in File("src/main/java/com/dd3boh/outertune/widget/MusicWidget.kt").readText())
    }

    @Test
    fun `a launcher that gave one whole size draws for that one alone`() {
        assertEquals(listOf(530 to 117), sizesFrom(null, 0, 117, 530, 0))
    }

    @Test
    fun `one whole size is a size up to Android 11, and from 12 on Glance takes none of the four when one is missing`() {
        // min width, min height, max width, max height: on its side alone, upright alone, and three of the four.
        for ((minW, minH, maxW, maxH) in listOf(listOf(0, 117, 530, 0), listOf(277, 0, 0, 220), listOf(277, 0, 530, 220))) {
            val given = "$minW, $minH, $maxW, $maxH"
            assertFalse("Android 11: $given", noSizeGiven(30, null, minW, minH, maxW, maxH))
            assertTrue("there is one to draw ahead: $given", sizesFrom(null, minW, minH, maxW, maxH).isNotEmpty())
            assertTrue("Android 12: $given", noSizeGiven(31, null, minW, minH, maxW, maxH))
        }
        // Two that make no size between them, on any Android.
        for ((minW, minH, maxW, maxH) in listOf(listOf(277, 117, 0, 0), listOf(0, 0, 530, 220), listOf(277, 0, 530, 0), listOf(0, 117, 0, 220))) {
            for (sdk in listOf(30, 31)) assertTrue("$sdk: $minW, $minH, $maxW, $maxH", noSizeGiven(sdk, null, minW, minH, maxW, maxH))
        }
        assertTrue("sdk = Build.VERSION.SDK_INT," in File("src/main/java/com/dd3boh/outertune/widget/WidgetStore.kt").readText().substringAfter("internal fun noSizeIn("))
    }
}
