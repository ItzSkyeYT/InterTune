/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The mini player's title and artist at every text size: both whole in a bar that does not grow. */
class MiniPlayerLinesTest {
    @Test
    fun `where the two lines fit, nothing changes`() {
        // A line of the theme is 24 sp: 48 dp for the two at the usual size, and Android 14 grows it less than its scale says.
        assertNull(MiniPlayerLines.of(1f, 24f).scale)
        assertNull(MiniPlayerLines.of(1.3f, 31.2f).scale)
        assertNull(MiniPlayerLines.of(1.5f, 32f).scale)
    }

    @Test
    fun `at the largest sizes they stand close and stop growing where both are whole`() {
        for ((scale, line) in listOf(1.5f to 36f, 1.8f to 40f, 2f to 40f, 2f to 48f)) {
            val drawn = MiniPlayerLines.of(scale, line).scale
            assertNotNull("$scale", drawn)
            assertTrue("never larger than asked for", drawn!! <= scale)
            assertTrue("$scale: both lines whole", (16f + 12f) * drawn * MiniPlayerLines.TIGHT <= MiniPlayerLines.ROOM + 0.01f)
        }
        // Still large: the cap is close to the largest size there is, and a smaller one is kept as it was asked for.
        assertEquals(1.845f, MiniPlayerLines.of(2f, 48f).scale!!, 0.01f)
        assertEquals(1.5f, MiniPlayerLines.of(1.5f, 36f).scale!!, 0f)
    }
}
