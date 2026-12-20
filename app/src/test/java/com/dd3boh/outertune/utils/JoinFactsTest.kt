/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The line under an album's or a playlist's title on its page under its big cover (#289): "2013 • Electronic • 13 songs
 * • 1 h 14 min", which may wrap at a large text size or in French, and then breaks only between two facts.
 */
class JoinFactsTest {

    /** The no-break space, the figure space and the narrow no-break space: no line breaks at one. */
    private val holding = setOf('\u00A0', '\u2007', '\u202F')

    /** Where a line may break: after a space that is not a no-break one, and after a hyphen with no word joiner. */
    private fun breaks(line: String): List<Int> = line.indices.filter { i ->
        val c = line[i]
        (c.isWhitespace() && c !in holding) || (c == '-' && line.getOrNull(i + 1) != '\u2060')
    }.map { it + 1 }

    /** The line as it reads, with its no-break spaces and word joiners shown as plain spaces and nothing. */
    private fun read(line: String) = line.replace('\u00A0', ' ').replace("\u2060", "")

    @Test
    fun `the facts are joined in the order given, the empty ones left out`() {
        val line = joinFacts("2013", null, "Electronic", "", "  ", "13 songs", "1 h 14 min")
        assertEquals("2013 • Electronic • 13 songs • 1 h 14 min", read(line))
        assertEquals(read(joinByBullet("2013", null, "Electronic", "", "13 songs", "1 h 14 min")), read(line))
    }

    @Test
    fun `no fact can break inside`() {
        val line = joinFacts("5 / 13 songs", "1 h 14 min", "Hip-Hop", "Drum and Bass")
        for (fact in listOf("5 / 13 songs", "1 h 14 min", "Hip-Hop", "Drum and Bass")) {
            assertTrue("$fact is not whole in ${read(line)}", read(line).contains(fact))
        }
        // Each break lies just after a bullet and its space, never inside a fact.
        val at = breaks(line)
        assertEquals(3, at.size)
        for (i in at) assertEquals("a break at $i of ${read(line)}", "• ", line.substring(i - 2, i))
    }

    @Test
    fun `a bullet stays at the end of the fact before it`() {
        val line = joinFacts("2013", "13 songs")
        assertEquals("2013\u00A0• 13\u00A0songs", line)
        assertFalse(line.contains(" •"))
    }

    @Test
    fun `French numbers keep their narrow spaces`() {
        val line = joinFacts("1\u202F234 titres", "2 h")
        assertEquals("1\u202F234\u00A0titres\u00A0• 2\u00A0h", line)
    }

    @Test
    fun `one fact is the fact alone, and no facts are nothing`() {
        assertEquals("13\u00A0songs", joinFacts("13 songs"))
        assertEquals("", joinFacts())
        assertEquals("", joinFacts(null, "", " "))
    }
}
