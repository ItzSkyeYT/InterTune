/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.viewmodels

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A pull to refresh on Home (8 Dec 2026, his "the spinner spins, goes away and then 5s later the new things appear"),
 * read from the view model and the screen as written, as Home's other guards are (KeptQuickPicksScreenTest).
 *
 * Two things were wrong. The kept row let go of the screen only once the whole load had ended, after the Similar to
 * lookups (up to 20 s) and Explore, so the circle stopped over the kept row and the pulled row came seconds later. And a
 * pull of the engine's row, signed in, waited on the engine's build, then on every page of Your playlists, then on the
 * feed's four answers, one after another, though none of them needs another.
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
        // Both places a pass's row settles: opening as left or backing off, and once the feed is in. The kept row lets
        // go, Discover's row built beside the load is waited for, then the circle stops.
        assertEquals(2, circleOff.size)
        for (i in circleOff) {
            assertEquals("discoverIn(discoverBuilt)", lines[i - 1])
            assertEquals("if (keptRowGoesThisPass) letKeptRowGoNow()", lines[i - 2])
        }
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
    fun `the circle waits for Discover's row too, built beside the load and on screen under Quick picks, never for long`() {
        // With the feed asked beside the engine's build, the circle can stop before Discover's build is done: it waits.
        assertTrue(load.contains("val discoverBuilt = refreshDiscover(force = discoverVarietyOnNextBuild)"))
        assertTrue(model.contains("private fun refreshDiscover(force: Boolean): Job? {"))
        val wait = model.substringAfter("private suspend fun discoverIn(build: Job?) {").substringBefore("\n}")
        assertTrue(wait.contains("if (build != null && refreshIndicator.value) withTimeoutOrNull(DISCOVER_WAIT_MS) { doneUnlessAskedAgain(build) }"))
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

    @Test
    fun `the feed, Your playlists and the Similar to lookups are asked as a pass starts, before the database and the engine's build`() {
        val firstFromThePhone = minOf(at(load, "val libraryPicks = database.quickPicks()"), at(load, "buildEngineRow(force)"))
        for (ask in listOf(
            "val playlistsAsked = askAccountPlaylists()",
            "val feedAsked = if (goesOut) viewModelScope.async(syncCoroutine) { askFeed() } else null",
            "val similar = if (goesOut) viewModelScope.async(syncCoroutine) { fetchSimilar(fromTimeStamp) } else null",
        )) assertTrue(ask, at(load, ask) < firstFromThePhone)
        // And each answer is taken in where it always was: the feed after the rows from the database and the gate, so
        // every row is made in the same order from the same answers.
        assertTrue(at(load, "if (source != QuickPicksSource.YOUTUBE && !waitsOnFeed) quickPicksLoading.value = false") < at(load, "feedAsked.await().onSuccess { (page, batches) ->"))
        assertTrue(at(load, "if (feedAsked == null || similar == null) {") < at(load, "feedAsked.await().onSuccess { (page, batches) ->"))
        assertTrue(at(load, "feedAsked.await().onSuccess { (page, batches) ->") < at(load, "val merged = takeQuickPicks(page)"))
        // Your playlists is no longer waited on in front of the feed: on a pass that goes out, only as the pass ends (or
        // gives way to the next pass).
        val afterGate = load.substringAfter("if (feedAsked == null || similar == null) {").substringAfter("\n}\n")
        assertFalse(afterGate.substringBefore("if (pendingRefresh) {").contains("playlistsAsked?.await()"))
        assertTrue(load.contains("playlistsAsked?.await()\nisLoading.value = false\nLoadTiming.mark(\"home load end\")"))
    }

    @Test
    fun `nothing more goes out than before, on opening as left or while backing off`() {
        // Decided as the pass starts, by the same rule as the gate it replaces.
        assertTrue(load.contains("val goesOut = !(localOnly || (!force && Throttle.isBlocked))"))
        assertTrue(at(load, "val goesOut = ") < at(load, "val feedAsked = "))
        // Nothing but Your playlists asked when it does not go out: the pass ends there.
        val gate = load.substringAfter("if (feedAsked == null || similar == null) {").substringBefore("\n}\n")
        assertTrue(gate.contains("return"))
        // Your playlists on every pass, signed in, as before; signed out, emptied at once.
        val playlists = model.substringAfter("private fun askAccountPlaylists(): Deferred<Unit>? {").substringBefore("\nprivate ")
        assertTrue(playlists.contains("if (YouTube.cookie == null) {\naccountPlaylists.value = null\nreturn null\n}"))
        assertTrue(playlists.contains("likedPlaylists().onSuccess {"))
        // Asked in one place, every page, for today's load and the runner (Unreleased.HOME_PIPELINE) alike.
        assertTrue(model.contains("private suspend fun likedPlaylists() = YouTube.library(\"FEmusic_liked_playlists\").completed()"))
        assertEquals(1, Regex(Regex.escape("YouTube.library(\"FEmusic_liked_playlists\")")).findAll(model).count())
    }

    @Test
    fun `the feed's answers still follow each other, and asking for them writes nothing`() {
        val ask = model.substringAfter("private suspend fun askFeed(): Result<Pair<HomePage, Int>> {").substringBefore("\nprivate ")
        assertTrue(ask.contains("return YouTube.home().map { page ->"))
        assertTrue(ask.contains("while (batches < HOME_REFRESH_BATCHES) {"))
        assertTrue(ask.contains("val page2 = YouTube.home(next).getOrNull() ?: break"))
        // What the load does with the feed stays in the load, in its order: the shelf lifted, the pool, the chips kept.
        for (write in listOf("takeQuickPicks(", "homePagePool", "keepChips(", "YouTubeTrouble", ".value =", "foundQuickPicksThisLoad")) {
            assertFalse(write, ask.contains(write))
        }
        assertEquals(1, Regex(Regex.escape("YouTube.home()")).findAll(model).count())
    }

    @Test
    fun `Moods and genres is asked once the feed is in, never beside the row's own answers`() {
        val asked = at(load, "val exploreAsked = viewModelScope.async(syncCoroutine) { askExplore() }")
        assertTrue(at(load, "feedAsked.await().onSuccess { (page, batches) ->") < asked)
        assertTrue(asked < at(load, "quickPicksLoading.value = false\nLoadTiming.mark(\"home quick picks settled"))
        // Asked in one place, for today's load and the runner (Unreleased.HOME_PIPELINE) alike.
        assertTrue(model.contains("private suspend fun askExplore() = YouTube.explore()"))
        assertEquals(1, Regex(Regex.escape("YouTube.explore()")).findAll(model).count())
    }

    @Test
    fun `a pass waiting behind this one gives way at once to it, the circle of a pull turning`() {
        // The Similar to wait, and the circle's for Discover, end as soon as a pass waits behind this one, which asks for
        // those rows again; the rest of this pass is left to it.
        val wait = load.substringAfter("similarPool = withTimeoutOrNull(SIMILAR_WAIT_MS) {").substringBefore("} ?: similarPool")
        assertTrue(wait.contains("if (doneUnlessAskedAgain(similar)) similar.await() else null"))
        val until = model.substringAfter("private suspend fun doneUnlessAskedAgain(job: Job): Boolean {").substringBefore("\n}")
        assertTrue(until.contains("while (!job.isCompleted && !pendingRefresh) withTimeoutOrNull(NEXT_PASS_CHECK_MS) { job.join() }"))
        assertTrue(until.contains("return job.isCompleted"))
        val after = load.substringAfter("} ?: similarPool")
        assertTrue(after.contains("similar.cancel()"))
        val givesWay = after.substringAfter("if (pendingRefresh) {").substringBefore("\n}\n")
        assertTrue(givesWay.contains("exploreAsked.cancel()"))
        assertTrue(givesWay.contains("return"))
        assertTrue(at(after, "if (pendingRefresh) {") < at(after, "exploreAsked.await()"))
    }
}
