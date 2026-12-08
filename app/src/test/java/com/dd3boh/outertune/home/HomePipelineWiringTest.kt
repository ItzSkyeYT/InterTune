/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * With Unreleased.HOME_PIPELINE every way into Home goes through the runner (HomeViewModel, HomeScreen), and the row on
 * screen is recorded with its own build; read from the sources as written, as the other wiring tests read theirs, since
 * the JVM cannot make a view model with its database and YouTube. Without the flag nothing of today's changed: the guards
 * of today's code (KeptQuickPicksScreenTest, RecorderWiringTest and the rest) still hold.
 */
class HomePipelineWiringTest {
    private val sources = File("src/main/java/com/dd3boh/outertune")

    /** The text without its comments, each line trimmed. */
    private fun code(path: String) = File(sources, path).readText()
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.substringBefore("//").trim() }

    private val model = code("viewmodels/HomeViewModel.kt")
    private val screen = code("ui/screens/HomeScreen.kt")

    private val nextFunction = Regex("""\n(?:(?:private|internal|override) )*(?:suspend )?fun """)

    /** The body of the view model's function that starts with [head], up to the next function. */
    private fun body(head: String): String {
        val from = model.indexOf(head)
        assertTrue("$head is not in HomeViewModel", from >= 0)
        val rest = model.substring(from + head.length)
        return nextFunction.find(rest)?.let { rest.substring(0, it.range.first) } ?: rest
    }

    @Test
    fun `with the flag every way into Home goes through the runner`() {
        // A start, a pull, the engine's chip and a seed turned down, a song turned down, a return, a mood chip, the note's Retry.
        assertTrue("if (Unreleased.HOME_PIPELINE) startHome() else viewModelScope.launch(syncCoroutine) {" in model)
        assertTrue("homeAsk(Trigger.PULL)" in body("fun pullToRefresh("))
        assertTrue("forcedLoad(Trigger.Topic.ENGINE)" in body("fun chipChanged("))
        assertTrue("forcedLoad(Trigger.Topic.ENGINE)" in body("fun rejectSeed("))
        val exclude = body("fun exclude(")
        assertTrue("homeRetidy()" in exclude && "homeAsk(Trigger.change(fresh = false, topic = Trigger.Topic.EXCLUSION))" in exclude)
        val back = body("fun applyTidy(")
        assertTrue("homeAsk(Trigger(Trigger.Why.RETURN, topic = Trigger.Topic.PLAYING_NOW))" in back && "else homeRetidy()" in back)
        val chip = body("fun toggleChip(")
        assertTrue("homeAsk(Trigger.chip(null))" in chip && "homeAsk(Trigger.chip(chip.endpoint?.params))" in chip)
        assertTrue("homeAsk(Trigger.change(fresh = force))" in body("fun refresh("))
        assertTrue("homeMore(continuation, nextSections)" in body("fun loadMoreYouTubeItems("))
        // Another account, source, language or country, or the app's own language: a new runner with its own kept copies.
        assertEquals(2, Regex("""if \(Unreleased\.HOME_PIPELINE\) restartHome\(\) else refresh\(force = true\)""").findAll(model).count())
        // The engine's graph (where similar songs come from, a service caught up), the lean, Discover's switch and picks.
        assertEquals(2, Regex("""forcedLoad\(Trigger\.Topic\.GRAPH\)""").findAll(model).count())
        assertTrue("lastEngineBuildAt = 0L; forcedLoad(Trigger.Topic.ENGINE) }" in model)
        assertTrue(".collect { discoverAgain() }" in model && "if (discover.value.isNullOrEmpty()) discoverAgain()" in model)
        // A setting that hides songs: every row tidied again, nothing asked.
        assertEquals(2, Regex("""collect \{ if \(Unreleased\.HOME_PIPELINE\) homeRetidy\(\) else tidyRows\(\) }""").findAll(model).count())
    }

    @Test
    fun `the screen draws Quick picks from the runner's shelf and tells it of a finger on Home`() {
        assertTrue("val homeQuickPicks by viewModel.homeQuickPicks.collectWhileShown()" in screen)
        assertTrue("Unreleased.HOME_PIPELINE -> pipelineFill" in screen)
        assertTrue(".collect { viewModel.holdHome(it) }" in screen)
        // The runner has waited for the finger already: the screen does not wait a second time.
        assertTrue("if (!Unreleased.HOME_PIPELINE && !KeptQuickPicks.swapsNow(heldFill?.ids, next?.ids, held = true)) {" in screen)
    }

    @Test
    fun `the row on screen is recorded with its own build, and its impressions are written against it`() {
        val shown = body("fun quickPicksShown(")
        assertTrue("val shown = if (Unreleased.HOME_PIPELINE) homeQuickPicks.value?.shown?.takeIf { it.ids == ids } else null" in shown)
        assertTrue("val engineRow = (if (Unreleased.HOME_PIPELINE) shown?.build?.row else lastEngineRow)?.takeIf { source == 2 || source == 3 }" in shown)
        assertTrue("recordedQuickPicks = shown" in shown)
        assertTrue("(if (Unreleased.HOME_PIPELINE) recorded?.build?.row else lastEngineRow)" in body("private fun impression("))
        // The runner holds the kept row and writes it; the screen's own hold and writer step aside under the flag.
        assertTrue("if (Unreleased.HOME_PIPELINE) return" in body("private fun holdKeptRow("))
        assertTrue("if (Unreleased.HOME_PIPELINE) return" in body("private fun keepShown("))
        assertTrue("keepPicks = { row -> if (run.source != QuickPicksSource.OFF) writeKept(run.source, row.shownSource, row.ids, row.yt, row.engineFallback) }," in model)
        assertTrue("keptStaysForVisit = Unreleased.KEPT_QUICK_PICKS" in model)
    }

    @Test
    fun `the runner's shelves keep today's code for their answers and today's pass for their rows`() {
        val pass = model.substringAfter("private suspend fun pass() {").substringBefore("private fun rowOf(")
        assertTrue(pass, "tidyRows()" in pass)
        // One draft, one pool, one fallback, one ranking, for both ways of loading.
        assertTrue("val draft = TryBoth.draft(enginePoolForCompare, other, otherTeam)" in model)
        assertTrue("val row = YouTubeRow.pool(ytShelfSongs, ytShelfExtras, ytRelated)" in model)
        assertTrue("val (pool, fallback) = QuickPicksRules.engineFallback(engine, libraryPicks, discover)" in model)
        assertTrue("val (ranked, shelf) = rankedPools(quickPicksPool, if (includeShelf) ytQuickPicksPool else null, ytTier)" in model)
        assertTrue("rankedPools(local, yt?.pool, yt?.tier.orEmpty())" in model)
        assertTrue("private suspend fun fetchRelatedToShelf() = relatedTo(ytShelfSongs, ytShelfSongs + ytShelfExtras)" in model)
        assertTrue("override suspend fun fetchRelated(shelf: YtShelf) = relatedTo(shelf.shelf, shelf.pool)" in model)
    }
}
