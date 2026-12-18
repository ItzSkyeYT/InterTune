/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        // Another account, source, language or country, the app's own language, or another profile listening
        // (Unreleased.PROFILES): a new runner with its own kept copies.
        assertEquals(3, Regex("""if \(Unreleased\.HOME_PIPELINE\) restartHome\(\) else refresh\(force = true\)""").findAll(model).count())
        // The engine's graph (where similar songs come from, a service caught up), the lean, Discover's switch and picks.
        assertEquals(2, Regex("""forcedLoad\(Trigger\.Topic\.GRAPH\)""").findAll(model).count())
        assertTrue("lastEngineBuildAt = 0L; forcedLoad(Trigger.Topic.ENGINE) }" in model)
        // A Discover row with nothing on screen takes ListenBrainz's picks at once: the runner's row, with the flag.
        assertTrue(".collect { discoverAgain() }" in model && "if (discoverOnScreen().isNullOrEmpty()) discoverAgain()" in model)
        assertTrue("if (Unreleased.HOME_PIPELINE) homeNow?.runner?.state(HomeKeys.DISCOVER)?.value?.shown?.songs else discover.value" in model)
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
    fun `the runner's shelves keep today's code for their answers and today's rules for their rows`() {
        // Step 3: one copy of the rows' rules (home/HomeTidy.kt), today's pass running them in screen order and the runner's
        // hook one shelf at a time.
        val pass = body("private suspend fun tidyRowsNow(")
        for (row in listOf(
            "rows.quickPicks(pass, source, quickPicksPool, ytQuickPicksPool, engineFallback.value, engineRow, againIds)",
            "rows.discover(pass, discoverPool, listenBrainzPool, discoverWanted(), againIds)",
            "rows.forgotten(pass, forgottenPool, againIds)", "rows.keepListening(pass, keepListeningPool)",
            "rows.similar(pass, similarPool)", "homePage.value = rows.feed(pass, homePagePool)",
        )) assertTrue(row, row in pass)
        assertTrue("val rows = homeTidyNow()" in pass)
        // One draft, one pool, one fallback, one ranking, for both ways of loading.
        assertTrue("val draft = TryBoth.draft(enginePoolForCompare, other, otherTeam)" in model)
        assertTrue("val row = YouTubeRow.pool(ytShelfSongs, ytShelfExtras, ytRelated)" in model)
        assertTrue("val (pool, fallback) = QuickPicksRules.engineFallback(engine, libraryPicks, discover)" in model)
        assertTrue("val (ranked, shelf) = rankedPools(quickPicksPool, if (includeShelf) ytQuickPicksPool else null, ytTier)" in model)
        assertTrue("rankedPools(local, yt?.pool, yt?.tier.orEmpty())" in model)
        assertTrue("private suspend fun fetchRelatedToShelf() = relatedTo(ytShelfSongs, ytShelfSongs + ytShelfExtras)" in model)
        assertTrue("override suspend fun fetchRelated(shelf: YtShelf) = relatedTo(shelf.shelf, shelf.pool)" in model)
    }

    // ---- Step 3 (STEP3.md).

    private val tidyRules = code("home/HomeTidy.kt")

    /** The view model's runner hook, from its class to the next. */
    private val hook = model.substringAfter("private inner class HomeRun(").substringBefore("private inner class Sources")

    @Test
    fun `each shelf is tidied on its own, Quick picks with the build that came with its pool`() {
        assertTrue("private val rows = HomeRowsTidy(" in hook)
        assertTrue("rules = { rules ?: homeTidyNow().also { rules = it } }," in hook)
        // STEP2.md's risk 3: never the engine's last build, which can be one ahead of the pool; the one in the answer.
        assertFalse("lastEngineRow" in hook)
        assertFalse("lastEngineRow" in tidyRules)
        assertTrue("val engineRow = row.build?.row?.takeIf {" in tidyRules)
        assertTrue("val picks = t.quickPicks(pass, source, row.local, row.yt, row.engineFallback, engineRow, HomeTidy.again(row.build?.row))" in tidyRules)
        // And the build is the songs' own: read under the build lock, right after the build that made them.
        val engineRow = model.substringAfter("override suspend fun engineRow(fresh: Boolean): EngineAnswer = engineBuildLock.withLock {").substringBefore("override fun discoverChip()")
        assertTrue(engineRow.indexOf("val songs = orNothing { buildEngineRow(fresh) }") in 0 until engineRow.indexOf("val row = lastEngineRow"))
        // The rules are read again when a load takes the just-played list again, or a ban or a filter changes.
        assertTrue("now.run.rulesChanged()" in body("private fun homeAsk(") && "now.run.rulesChanged()" in body("private fun homeRetidy("))
        // A page scrolled in grows the feed's rows through the runner, on screen at once as it moves nothing above.
        assertTrue("now.runner.extend(HomeKeys.FEED_ROWS) { rows ->" in body("private fun homeMore("))
    }

    @Test
    fun `every row is drawn from its own shelf, and read only where that row is drawn`() {
        for ((flow, key) in listOf(
            "homeDiscover" to "DISCOVER", "homeForgotten" to "FORGOTTEN", "homeKeepListening" to "KEEP_LISTENING",
            "homePlaylists" to "PLAYLISTS", "homeSimilar" to "SIMILAR", "homeFeed" to "FEED_ROWS", "homeExplore" to "EXPLORE",
        )) assertTrue(flow, Regex("""val $flow: StateFlow<[^=]+> = homeRow\(HomeKeys\.$key\)""").containsMatchIn(model))
        for ((state, flows) in listOf(
            "discoverState" to "viewModel.homeDiscover else viewModel.discover", "forgottenState" to "viewModel.homeForgotten else viewModel.forgottenFavorites",
            "keepListeningState" to "viewModel.homeKeepListening else viewModel.keepListening", "similarState" to "viewModel.homeSimilar else viewModel.similarRecommendations",
            "playlistsState" to "viewModel.homePlaylists else viewModel.accountPlaylists", "feedState" to "viewModel.homeFeed else viewModel.homePage",
            "exploreState" to "viewModel.homeExplore else viewModel.explorePage",
        )) {
            assertTrue(state, "val $state = (if (Unreleased.HOME_PIPELINE) $flows).collectWhileShown()" in screen)
            // Its value read only in its row's own items, in what says whether the row is there, or in an effect that
            // follows it: never where reading it would redraw the whole of Home.
            val reads = screen.lines().filter { "$state.value" in it }
            assertTrue(state, reads.isNotEmpty())
            for (line in reads) assertTrue(
                "$state read outside its row: $line",
                "derivedStateOf" in line || "snapshotFlow" in line || "return@item" in line,
            )
        }
        // The list asks only whether each row is there, or how many rows it has.
        for (shape in listOf(
            "if (if (Unreleased.HOME_PIPELINE) discoverThere else !discover.isNullOrEmpty()) {",
            "if (if (Unreleased.HOME_PIPELINE) forgottenThere else !forgottenFavorites.isNullOrEmpty()) {",
            "if (if (Unreleased.HOME_PIPELINE) keepListeningThere else !keepListening.isNullOrEmpty()) {",
            "if (if (Unreleased.HOME_PIPELINE) playlistsThere else !accountPlaylists.isNullOrEmpty()) {",
            "repeat(if (Unreleased.HOME_PIPELINE) similarRowCount else similarListed?.size ?: 0) { index ->",
            "repeat(if (Unreleased.HOME_PIPELINE) feedRowCount else feedListed?.sections?.size ?: 0) { index ->",
            "if (if (Unreleased.HOME_PIPELINE) moodsThere else explorePage?.moodAndGenres != null) {",
            "visible = if (Unreleased.HOME_PIPELINE) shuffleThere else allLocalItems.isNotEmpty() || allYtItems.isNotEmpty(),",
        )) assertTrue(shape, shape in screen)
        // The effects keyed on a row's songs are today's only without the flag.
        assertTrue("} else LaunchedEffect(discover) {" in screen && "} else LaunchedEffect(discover, lifecycleOwner) {" in screen)
        assertTrue("} else LaunchedEffect(forgottenFavorites) {" in screen)
    }

    @Test
    fun `nothing moves under a finger, and what follows the rows follows what they show`() {
        val shelves = code("home/HomeShelves.kt")
        // Every row on screen compares its cards; the three sources Home does not draw take every answer at once.
        assertEquals(3, Regex("""sameAs = NOT_DRAWN""").findAll(shelves).count())
        assertEquals(11, Regex("""sameAs = """).findAll(shelves).count())
        // A finger on Home, Home moving, or one of its rows' grids moving.
        assertTrue("discoverLazyGridState.isScrollInProgress || forgottenFavoritesLazyGridState.isScrollInProgress" in screen)
        // The widget's lists, what each row showed lately, the shuffle button's songs and the chip lit: from what each
        // shelf shows, as it changes.
        val follow = body("private fun followShown(")
        assertTrue("followShown(runner, scope, run.source)" in body("private fun newHomeRunner("))
        for (what in listOf(
            "fillWidget(WidgetList.FORGOTTEN_FAVOURITES", "fillWidget(WidgetList.KEEP_LISTENING", "recentlyShown.note(\"yt\"",
            "recentlyShown.note(\"forgotten\"", "allLocalItems.value = it", "allYtItems.value = it", "selectedChip.value = homeChip",
        )) assertTrue(what, what in follow)
    }

    @Test
    fun `a pull keeps the engine's input and brings it up to date, never drops it nor reads it whole on the row's way`() {
        // 12 Dec 2026, his "refreshing to get new songs in quick picks IS TOO SLOW": every input read goes through the kept
        // one under the flag, read whole only when nothing is kept; the pull's branch drops nothing.
        val input = body("private suspend fun engineInput(now: Long, mode: SimilarSource? = null): EngineInput")
        assertTrue("if (Unreleased.HOME_PIPELINE) return@withLock keptInput(now, m)" in input)
        assertTrue(input.indexOf("keptInput(now, m)") < input.indexOf("engineInputCache?.takeIf"))
        val kept = body("private fun keptInput(")
        assertTrue("val key = EngineInputKeeper.Key(mode, LocalMatchWork.twins(context))" in kept && "inputKeeper.get(now, key)" in kept)
        assertTrue("private val keptReads by lazy { EngineLoader.KeptReads(database) }" in model)
        assertTrue("private val inputKeeper by lazy { EngineInputKeeper(keptReads) }" in model)
        val pull = body("fun pullToRefresh(")
        val pipelineBranch = pull.substringAfter("if (Unreleased.HOME_PIPELINE) {").substringBefore("}")
        assertFalse("engineInputCache" in pipelineBranch)
        assertFalse("engineInputCache" in body("private fun homeAsk("))
        // Read ahead once the row is in, never before it, and not where Battery use or Android's saver holds rows back.
        val engineRow = model.substringAfter("override suspend fun engineRow(fresh: Boolean): EngineAnswer = engineBuildLock.withLock {").substringBefore("override fun discoverChip()")
        assertTrue(engineRow.indexOf("buildEngineRow(fresh)") < engineRow.indexOf("readInputAhead()"))
        val ahead = body("private fun readInputAhead(")
        for (step in listOf("if (!Unreleased.HOME_PIPELINE || inputAhead != null) return", "if (!BatteryUse.buildsUnseenRows(context.batteryModeNow())) return",
            "if (power?.isPowerSaveMode == true) return", "engineInputLock.withLock {", "inputKeeper.whole(now, ")) assertTrue(step, step in ahead)
    }

    @Test
    fun `a build asked again gives way between its steps, and a pull is never asked again by a start that comes after it`() {
        // A pull during a start's build: the start's build lets go of the build lock after its learning run or its input,
        // not at its end (the input it read stays kept), so the pull's build starts at once.
        val build = body("private suspend fun buildEngineRow(force: Boolean): List<Song>")
        val learned = build.indexOf("LoadTiming.mark(\"engine learning done\")")
        val input = build.indexOf("val input = engineInput(now, mode)")
        assertTrue(learned in 0 until build.indexOf("ensureActive()"))
        assertTrue(build.indexOf("ensureActive()", input) in input until build.indexOf("EngineRow.build("))
        // A pull in Home's first moments, before the start was even asked: the start gives way to it.
        val start = body("private fun startHome(")
        assertTrue("val asked = homeAsked.get()" in start)
        assertTrue("if (homeNow === made && homeAsked.get() == asked) homeAsk(" in start)
        assertTrue("if (trigger.asked) homeAsked.incrementAndGet()" in body("private fun homeAsk("))
    }

    @Test
    fun `a start turns the circle only over an empty Quick picks, decided once the kept copies are read`() {
        val ask = body("private fun homeAsk(")
        assertTrue("val circle = HomeShelves.turnsCircle(trigger)" in ask)
        assertTrue("now.runner.keptRead.first { it }" in ask)
        assertTrue("if (HomeShelves.startTurnsCircle(trigger, now.runner.state(HomeKeys.QUICK_PICKS).value)) {" in ask)
        assertTrue(ask.indexOf("now.runner.keptRead.first { it }") < ask.indexOf("HomeShelves.startTurnsCircle("))
        // The circle goes when Quick picks is in, and once for each time it was turned.
        assertTrue("if (turned) now.runner.done.first { it }" in ask)
        assertTrue("if (turned && homeCircles.decrementAndGet() == 0) refreshIndicator.value = false" in ask)
        assertEquals(2, Regex(Regex.escape("homeCircles.incrementAndGet()")).findAll(ask).count())
    }

    @Test
    fun `a pull takes the row built ahead for it when it stands, and the next is built ahead once Home has settled`() {
        // Only under the flag, only for a pull (a build asked fresh), and checked against what the pull would build.
        val build = body("private suspend fun buildEngineRow(force: Boolean): List<Song>")
        assertTrue("val builtAhead = if (Unreleased.HOME_PIPELINE && force) takeAhead(standing, underNow(mode), input) else null" in build)
        assertTrue(build.indexOf("val builtAhead = ") < build.indexOf("val row = if (standing != null && !force"))
        assertTrue("else (builtAhead?.let { ahead -> lastEngineHeard = ahead.heard; weightsInUse = ahead.weights; ahead.row }" in build)
        val take = body("private suspend fun takeAhead(")
        // Its age from when its build read its input to the pull's own read (NextRow.MAX_AGE_MS).
        assertTrue("val age = input.now - a.at" in take)
        assertTrue("if (!a.building || !NextRow.mayStand(a.after, standing, a.under, under, a.stamp, stamp, age)) {" in take)
        assertTrue("NextRow.stands(a.after, standing, a.under, under, a.stamp, stamp, age)" in take)
        // Built ahead after the engine's row, once every shelf is in (or half a minute), and never where the battery is spared.
        val engineRow = model.substringAfter("override suspend fun engineRow(fresh: Boolean): EngineAnswer = engineBuildLock.withLock {").substringBefore("override fun discoverChip()")
        // After any row of the engine's, a start's included: the first pull of a visit too.
        assertTrue("if (it.songs.isNotEmpty()) buildAhead()" in engineRow)
        val ahead = body("private fun buildAhead(")
        for (step in listOf("if (!Unreleased.HOME_PIPELINE) return", "if (!BatteryUse.buildsUnseenRows(context.batteryModeNow())) return",
            "if (power?.isPowerSaveMode == true) return", "withTimeoutOrNull(AHEAD_AFTER_MS) { it.busy.first { busy -> !busy } }",
            "LeanRow.pullBanned(after.cards, after.lean, EngineParams.DEFAULT.columns)", "PastSeeds(now, after.seeds)")) assertTrue(step, step in ahead)
        assertTrue(ahead.indexOf("it.busy.first") < ahead.indexOf("made.building = true"))
        assertTrue(ahead.indexOf("made.at = System.currentTimeMillis()") < ahead.indexOf("made.building = true"))
        assertTrue("val now = made.at" in ahead)
        assertTrue(ahead.indexOf("made.building = true") < ahead.indexOf("EngineRow.build("))
    }

    @Test
    fun `Discover's build waits for the Quick picks its trigger asked for, never for long`() {
        val discover = model.substringAfter("override suspend fun discover(pull: Boolean): DiscoverPools {").substringBefore("override suspend fun forgotten()")
        val wait = "homeNow?.runner?.let { runner -> withTimeoutOrNull(QUICK_PICKS_FIRST_MS) { runner.state(HomeKeys.QUICK_PICKS).first { !it.loading } } }"
        assertTrue(wait in discover)
        assertTrue(discover.indexOf(wait) < discover.indexOf("buildDiscoverRow(pull)"))
    }

    @Test
    fun `a new process goes on from the last one's kept input and row built ahead, by the same rules`() {
        // 12 Dec 2026, his "make it FASTER". The snapshot (EngineInputSnapshot): looked for once a process, under the input's
        // lock, before its first read of the input, ahead of the row and at a build alike; written after a whole read only,
        // and not where the battery is spared.
        val kept = body("private fun keptInput(")
        assertTrue(kept.indexOf("restoreSnapshot(now, key)") in 0 until kept.indexOf("inputKeeper.get(now, "))
        assertTrue("if (inputKeeper.lastRead == EngineInputKeeper.Read.WHOLE) keepSnapshot()" in kept)
        val ahead = body("private fun readInputAhead(")
        assertTrue(ahead.indexOf("engineInputLock.withLock {") < ahead.indexOf("restoreSnapshot(now, key)"))
        assertTrue(ahead.indexOf("restoreSnapshot(now, key)") < ahead.indexOf("inputKeeper.whole(now, key)"))
        assertTrue(ahead.indexOf("inputKeeper.whole(now, key)") < ahead.lastIndexOf("keepSnapshot()"))
        val restore = body("private fun restoreSnapshot(")
        assertTrue("if (snapshotLooked || inputKeeper.state() != null) return false" in restore)
        assertTrue("snap.keeper.key != key" in restore)
        assertTrue("EngineInputSnapshot.young(snap.keeper.readAt, now)" in restore)
        assertTrue(restore.indexOf("keptReads.log.restore(snap.log)") in 0 until restore.indexOf("inputKeeper.restore(snap.keeper)"))
        assertTrue("if (!aheadAllowed()) return" in body("private fun keepSnapshot("))
        // Whose the files are: the app's version and install, its database's schema and file.
        val identity = model.substringAfter("private val keptIdentity by lazy {").substringBefore("\n}")
        for (part in listOf("lastUpdateTime", "BuildConfig.VERSION_CODE", "MUSIC_DATABASE_VERSION", "st_ino")) assertTrue(part, part in identity)
        // The row built ahead (NextRowFile): kept after its build; offered once a process, after the very row it followed;
        // taken by NextRow's rules at the pull (takeAhead, as for one built in this process); checked again once Home has
        // settled, and built anew when it no longer stands.
        val build = body("private fun buildAhead(")
        assertTrue("NextRowFile.write(engineKeptDir, NextRowFile.Saved(keptIdentity, after.cards.map { it.songId }, after.seeds, now, under, stamp, row, weights))" in build)
        assertTrue(build.indexOf("keptAhead(after)") in 0 until build.indexOf("val made = Ahead(after)"))
        assertTrue("at = kept.at; under = kept.under; stamp = kept.stamp; building = true" in build)
        assertTrue("NextRow.stands(held.after, lastEngineRow, held.under, underNow(mode), held.stamp, NextRow.stampOf(input), input.now - held.at)" in build)
        assertTrue("if (!stands && ahead === held) buildAhead()" in build)
        val keptAhead = body("private fun keptAhead(")
        assertTrue("if (keptAheadLooked) return null" in keptAhead)
        assertTrue("if (NextRowFile.followed(saved, after)) return saved" in keptAhead)
        // Taken or let go, it is used up.
        assertTrue("withContext(Dispatchers.IO) { NextRowFile.delete(engineKeptDir) }" in body("private suspend fun takeAhead("))
    }

    @Test
    fun `a pull's learning run goes on beside its input, a row built at the pull waits for it, and so does the next built ahead`() {
        // 12 Dec 2026, his "make it FASTER": a row built ahead was built with the weights it had, so its pull shows it
        // without waiting for the learning run; a pull that builds its own row waits for it, as every build did before.
        val build = body("private suspend fun buildEngineRow(force: Boolean): List<Song>")
        assertTrue("val pullLearning = if (Unreleased.HOME_PIPELINE && force) viewModelScope.async(Dispatchers.Default) {" in build)
        assertTrue("if (pullLearning != null && builtAhead == null) {" in build)
        val taken = build.indexOf("val builtAhead = ")
        val waited = build.indexOf("pullLearning.await()")
        assertTrue(taken in 0 until waited)
        assertTrue(waited < build.indexOf("EngineRow.build("))
        // Every other build learns first, as before.
        assertTrue(build.indexOf("runCatching { learning.run(now) }") < build.indexOf("ensureActive()"))
        val ahead = body("private fun buildAhead(")
        assertTrue(ahead.indexOf("learningAfterPull?.await()") in 0 until ahead.indexOf("learning.weights()"))
    }
}
