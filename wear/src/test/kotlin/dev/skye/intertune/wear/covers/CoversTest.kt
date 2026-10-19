/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear.covers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** The covers kept on the watch stay under 8 MB, the oldest going first. */
class CoversTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `under the cap nothing goes`() {
        val files = (1..10).map { Covers.Companion.Kept("c$it.jpg", 20_000, it.toLong()) }
        assertTrue(Covers.overCap(files, Covers.DISK_BYTES).isEmpty())
    }

    @Test
    fun `over it, the oldest go until the rest fit`() {
        // 500 covers of 20 KB: 10 MB, two over the 8 MB.
        val files = (1..500).map { Covers.Companion.Kept("c$it.jpg", 20_000, it.toLong()) }.shuffled()
        val gone = Covers.overCap(files, Covers.DISK_BYTES)
        val left = files.sumOf { it.bytes } - gone.size * 20_000L
        assertTrue("$left bytes left", left <= Covers.DISK_BYTES)
        assertTrue(left > Covers.DISK_BYTES - 20_000)
        assertEquals((1..gone.size).map { "c$it.jpg" }, gone)
    }

    @Test
    fun `the folder itself is trimmed the same way, and nothing but covers is touched`() {
        val dir = folder.root
        for (n in 1..5) File(dir, "c$n.jpg").apply { writeBytes(ByteArray(1_000)); setLastModified(1_000_000L * n) }
        File(dir, "notes.txt").writeBytes(ByteArray(10_000))
        Covers.trim(dir, cap = 2_500)
        assertEquals(setOf("c4.jpg", "c5.jpg", "notes.txt"), dir.list()!!.toSet())
    }
}
