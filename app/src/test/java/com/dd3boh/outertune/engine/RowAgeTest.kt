/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A row's age is its first showing's (RowAge): every start that showed a kept row again logged it as a build of its
 * own, and the restore judged freshness by that newest build, so a row opened every few hours never aged and stood for
 * days (17 Dec 2026, his "the same cards every time").
 */
class RowAgeTest {

    private data class Build(val id: Int, val songs: List<String>?)

    private val a = listOf("s1", "s2", "s3")
    private val b = listOf("s4", "s5", "s6")

    @Test
    fun `a row shown again is as old as the build it was first shown in`() {
        // Newest first: shown at three starts since it was built (ids 5, 4, 3), and built after another row (2, 1).
        val builds = listOf(Build(5, a), Build(4, a), Build(3, a), Build(2, b), Build(1, b))
        assertEquals(3, RowAge.firstShowing(builds) { it.songs }?.id)
        assertEquals("a row built once is its own first showing", 5, RowAge.firstShowing(listOf(Build(5, a), Build(4, b))) { it.songs }?.id)
        assertEquals("all the same: the oldest looked at", 1, RowAge.firstShowing(listOf(Build(3, a), Build(2, a), Build(1, a))) { it.songs }?.id)
    }

    @Test
    fun `songs not known, or no build at all, leave it as it was`() {
        assertNull(RowAge.firstShowing(emptyList<Build>()) { it.songs })
        assertEquals("a build with no engine cards (YouTube's row): itself", 2, RowAge.firstShowing(listOf(Build(2, null), Build(1, null))) { it.songs }?.id)
        assertEquals(2, RowAge.firstShowing(listOf(Build(2, emptyList()), Build(1, emptyList()))) { it.songs }?.id)
        assertEquals("the same songs in another order are another row", 2, RowAge.firstShowing(listOf(Build(2, a), Build(1, a.reversed()))) { it.songs }?.id)
    }

    @Test
    fun `Home judges a kept row by its first showing, for Quick picks and Discover alike`() {
        val home = File("src/main/java/com/dd3boh/outertune/viewmodels/HomeViewModel.kt").readText()
        assertTrue("no restore reads only the newest build", Regex("""database\.lastBuild\((1|DISCOVER_ROW_KEY)\)""").findAll(home).none())
        assertEquals("the two restores and the kept-rows check (twice)", 4, Regex("""latestAndFirst\((1|DISCOVER_ROW_KEY)\)""").findAll(home).count())
        assertTrue(home.contains("lastEngineBuildAt = first.builtAt; lastEngineSession = first.sessionId; lastEngineBucket = first.bucket"))
        assertTrue(home.contains("lastDiscoverRow = it; lastDiscoverBuildAt = first.builtAt; lastDiscoverSession = first.sessionId"))
        assertTrue(home.contains("RowAge.firstShowing(builds)"))
    }
}
