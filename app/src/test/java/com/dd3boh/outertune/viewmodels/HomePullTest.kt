/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.viewmodels

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A pull to refresh on Home (8 Dec 2026, his "the spinner spins, goes away and then 5s later the new things appear"),
 * read from the view model and the screen as written, as Home's other guards are (KeptQuickPicksScreenTest).
 *
 * The kept row let go of the screen only once the whole load had ended, after the Similar to lookups (up to 20 s) and
 * Explore, so the circle stopped over the kept row and the pulled row came seconds later.
 */
class HomePullTest {
    private fun code(path: String) = File("src/main/java/com/dd3boh/outertune/$path").readText()
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.substringBefore("//").trim() }

    private val model = code("viewmodels/HomeViewModel.kt")
    private val screen = code("ui/screens/HomeScreen.kt")
    private val load = model.substringAfter("private suspend fun load(force: Boolean, localOnly: Boolean = false) {")
        .substringBefore("\nprivate ")
    private val refresh = model.substringAfter("fun refresh(force: Boolean = false, localOnly: Boolean = false) {")

    private fun at(text: String, what: String): Int = text.indexOf(what).also { assertTrue("not found: $what", it >= 0) }

    @Test
    fun `the kept row lets go where the pulled row settles, just before the circle stops`() {
        val lines = load.lines().filter { it.isNotBlank() }
        val circleOff = lines.indices.filter { lines[it] == "if (!pendingRefresh) refreshIndicator.value = false" }
        // Both places a pass's row settles: opening as left or backing off, and once the feed is in.
        assertEquals(2, circleOff.size)
        for (i in circleOff) assertEquals("if (keptRowGoesThisPass) letKeptRowGoNow()", lines[i - 1])
        // Before the rows further down that nobody waits on: the Similar to lookups and Explore.
        assertTrue(load.lastIndexOf("if (keptRowGoesThisPass) letKeptRowGoNow()") < at(load, "similarPool = withTimeoutOrNull(SIMILAR_WAIT_MS) {"))
        assertTrue(at(load, "similarPool = withTimeoutOrNull(SIMILAR_WAIT_MS) {") < at(load, "explorePage.value = "))
    }

    @Test
    fun `only a row asked for before a pass began is let in by that pass, and nothing else lets the kept row go`() {
        // Snapshotted as each pass starts: a pull landing while a start's pass runs waits for the pass that follows, so
        // the row let in is the one it asked for, never the start's.
        val loop = refresh.substringAfter("do {").substringBefore("} while (pendingRefresh)")
        assertTrue(at(loop, "pendingRefresh = false") < at(loop, "keptRowGoesThisPass = keptRowGoesAfterLoad"))
        assertTrue(at(loop, "keptRowGoesThisPass = keptRowGoesAfterLoad") < at(loop, "load(nextForce, passLocal)"))
        // The end of the load is only the backstop for a pass that never settled (it threw).
        val backstop = refresh.substringAfter("} finally {").substringBefore("\n}\n}")
        assertTrue(backstop.contains("if (keptRowGoesThisPass) letKeptRowGoNow()"))
        val goes = model.substringAfter("private fun letKeptRowGoNow() {").substringBefore("\n}")
        for (step in listOf("keptRowGoesAfterLoad = false", "keptRowGoesThisPass = false", "keptRowLetGo = true", "keptRowHeld.value = false")) {
            assertTrue(step, goes.contains(step))
        }
        assertEquals(1, Regex(Regex.escape("keptRowHeld.value = false")).findAll(model).count())
    }

    @Test
    fun `the pull's circle ends with its row on screen, not before`() {
        // The view model stops it once the row is settled; a different row may still wait for the finger to leave Home.
        assertTrue(screen.contains("val circle = KeptQuickPicks.circleTurns(isRefreshing, pulled, fill?.ids, liveFill?.ids)"))
        assertTrue(at(screen, "val fill = ") < at(screen, "val circle = "))
        assertTrue(screen.contains("onRefresh = { pulled = true; viewModel.pullToRefresh() },"))
        assertTrue(screen.contains("LaunchedEffect(circle) { if (!circle) pulled = false }"))
        // The box and its indicator both follow it.
        assertEquals(2, Regex(Regex.escape("isRefreshing = circle,")).findAll(screen).count())
    }
}
