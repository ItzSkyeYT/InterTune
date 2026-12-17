/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** A card passed over on three visits sits out the next build, until it is played or its showings age out (Rotation). */
class RotationTest {

    private val hour = 3_600_000L
    private val now = 1_800_000_000_000L
    private fun groupOf(id: String) = id.substringBefore('~')   // "a~live" is a version of "a"

    @Test
    fun `shown on three visits with no play since, a song sits out`() {
        val seen = listOf(SeenCard("a", now - 5 * hour), SeenCard("a", now - 3 * hour), SeenCard("a", now - hour), SeenCard("b", now - hour))
        assertEquals(setOf("a"), Rotation.sittingOut(seen, emptyList(), ::groupOf, now))
        // Versions count together: two showings of one, one of the other.
        val versions = listOf(SeenCard("c", now - 3 * hour), SeenCard("c~live", now - 2 * hour), SeenCard("c", now - hour))
        assertEquals(setOf("c"), Rotation.sittingOut(versions, emptyList(), ::groupOf, now))
    }

    @Test
    fun `a play since puts it back, and showings older than the window no longer count`() {
        val seen = listOf(SeenCard("a", now - 5 * hour), SeenCard("a", now - 3 * hour), SeenCard("a", now - hour))
        assertTrue("played after its second showing", Rotation.sittingOut(seen, listOf("a" to now - 2 * hour), ::groupOf, now).isEmpty())
        assertTrue("a version played", Rotation.sittingOut(seen, listOf("a~live" to now - 2 * hour), ::groupOf, now).isEmpty())
        val old = listOf(SeenCard("a", now - Rotation.WINDOW_MS - hour), SeenCard("a", now - 3 * hour), SeenCard("a", now - hour))
        assertTrue("one showing too old: two left", Rotation.sittingOut(old, emptyList(), ::groupOf, now).isEmpty())
    }

    @Test
    fun `the learned row leaves out what sits a build out`() {
        val learned = File("src/main/java/com/dd3boh/outertune/engine/LearnedOrder.kt").readText()
        assertTrue(learned.contains("Rotation.sittingOut(input.seen, input.listens.map { it.songId to it.startedAt }, groups::groupOf, input.now)"))
        assertTrue(learned.contains("if (g in excluded || g in sittingOut) continue"))
    }
}
