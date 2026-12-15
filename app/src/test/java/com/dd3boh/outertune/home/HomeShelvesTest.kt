/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.home

import com.dd3boh.outertune.constants.QuickPicksSource
import com.dd3boh.outertune.db.entities.ArtistEntity
import com.dd3boh.outertune.db.entities.LocalItem
import com.dd3boh.outertune.db.entities.Song
import com.dd3boh.outertune.db.entities.SongEntity
import com.dd3boh.outertune.engine.BuiltRow
import com.dd3boh.outertune.engine.ContextChip
import com.dd3boh.outertune.engine.EngineParams
import com.dd3boh.outertune.engine.Lean
import com.dd3boh.outertune.engine.Weights
import com.dd3boh.outertune.models.SimilarRecommendation
import com.dd3boh.outertune.utils.QuickPicksShelf
import com.dd3boh.outertune.viewmodels.ytRowOnScreenFor
import com.zionhuang.innertube.models.AlbumItem
import com.zionhuang.innertube.models.Artist
import com.zionhuang.innertube.models.PlaylistItem
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.models.YTItem
import com.zionhuang.innertube.pages.ExplorePage
import com.zionhuang.innertube.pages.HomePage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Home's shelves on the runner (HomeShelves, Unreleased.HOME_PIPELINE, step 2 of HOME-PATHS.md's "one pipeline"): which
 * trigger asks which source, the kept row first, and Quick picks' four sources and Try both's draft giving the rows
 * today's load gives for the same answers. The sources are fakes that log what was asked; the rows' tidy pass is
 * today's, after these, and the same on both paths.
 */
class HomeShelvesTest {

    private fun song(id: String, title: String = id, artist: String = "Artist $id") =
        Song(SongEntity(id = id, title = title, localPath = null), artists = listOf(ArtistEntity(id = "UC$artist", name = artist)))

    private fun yt(id: String, title: String = id, artist: String = "YT $id") =
        SongItem(id = id, title = title, artists = listOf(Artist(artist, "UC$artist")), album = null, duration = 200, thumbnail = "https://lh3.example/$id")

    /** YouTube's feed: its Quick picks shelf, a shelf of songs that lends its songs to the row, and one of albums. */
    private val shelfSongs = (1..12).map { yt("s$it") }
    private val lentSongs = (1..6).map { yt("x$it") } + yt("s3")
    private val albums = listOf(AlbumItem(browseId = "MPREb_a", playlistId = "OLAK_a", title = "An album", artists = null, year = null, thumbnail = "t"))
    private fun section(title: String, items: List<YTItem>, perColumn: Int? = 4) =
        HomePage.Section(title = title, label = null, thumbnail = null, endpoint = null, items = items, itemsPerColumn = perColumn)

    private val page = HomePage(
        chips = listOf(HomePage.Chip("Energize", null, null)),
        sections = listOf(section("New releases", albums, perColumn = null), section("Quick picks", shelfSongs), section("Songs for you", lentSongs)),
        continuation = "c1",
    )
    private val feed = FeedAnswer(page, QuickPicksShelf.choose(page, "Quick picks"))

    private val library = (1..30).map { song("l$it") }
    private val engineSongs = (1..25).map { song("e$it") }
    private val build = EngineBuild(BuiltRow(emptyList(), emptyList(), emptyList(), emptyMap()), Weights.PRIORS, Lean.AUTO, ContextChip.AUTO, null)

    /** Today's sources, faked: each logs what it was asked; the ranking puts songs in order of their ids, as a stand-in. */
    private inner class Sources : HomeSources {
        val asked = mutableListOf<String>()
        var feedAnswer: FeedAnswer? = feed
        var engine = EngineAnswer(engineSongs, build)
        var libraryAnswer = library
        var discoverChipOn = false
        var blockedNow = false
        var forgottenAnswer = listOf(song("f1"))
        val related = listOf(yt("r1"), yt("s2"), yt("r2"))
        val tryBothLibrary = (1..40).map { song("t$it") }

        /** Holds the engine's build back until the test opens it, as a large library's build would. */
        var engineGate: CompletableDeferred<Unit>? = null

        /** Holds back only a build not asked fresh (a start's), with its own row, so a pull's can be told from it. */
        var startGate: CompletableDeferred<Unit>? = null
        var startEngine: EngineAnswer? = null

        /** Holds YouTube's feed back, as a slow network would. */
        var feedGate: CompletableDeferred<Unit>? = null

        override suspend fun feed(): FeedAnswer? {
            asked += "feed"
            feedGate?.await()
            return feedAnswer
        }
        override suspend fun chipPage(params: String): HomePage {
            asked += "chip $params"
            return HomePage(chips = null, sections = listOf(section("Energize mix", listOf(yt("m1")), perColumn = null)))
        }

        override suspend fun libraryPicks(): List<Song> = libraryAnswer.also { asked += "library" }
        override suspend fun engineRow(fresh: Boolean): EngineAnswer {
            asked += "engine fresh=$fresh"
            engineGate?.await()
            if (!fresh) startGate?.let { it.await(); return startEngine ?: engine }
            return engine
        }

        override fun discoverChip() = discoverChipOn
        override suspend fun ranked(local: List<Song>, yt: YtShelf?): Pair<List<Song>, List<SongItem>?> {
            asked += "ranked${if (yt != null) " with the shelf" else ""}"
            return rank(local) to yt?.let { rankYt(it) }
        }

        override suspend fun tryBothOther(shelf: List<SongItem>?, build: EngineBuild?): Pair<List<Song>, Int> {
            asked += "try both's other half"
            return if (!shelf.isNullOrEmpty()) shelf.map { song(it.id, it.title, it.artists.first().name) } to 3 else tryBothLibrary to 2
        }

        override fun shadowBuild() {
            asked += "shadow build"
        }

        override fun relatedSoFar(): List<SongItem> = related
        override suspend fun fetchRelated(shelf: YtShelf) {
            asked += "related to ${shelf.shelf.size} songs"
        }

        override suspend fun discover(pull: Boolean): DiscoverPools = DiscoverPools(listOf(song("d1")), emptyList()).also { asked += "discover pull=$pull" }
        override suspend fun forgotten(): List<Song> = forgottenAnswer.also { asked += "forgotten" }
        override suspend fun keepListening(): List<LocalItem> = listOf(song("k1")).also { asked += "keep listening" }
        override suspend fun playlists(): List<PlaylistItem>? = null.also { asked += "playlists" }
        override suspend fun similar(): List<SimilarRecommendation> = emptyList<SimilarRecommendation>().also { asked += "similar" }
        override suspend fun explore(): ExplorePage = ExplorePage(newReleaseAlbums = emptyList(), moodAndGenres = emptyList()).also { asked += "explore" }
        override fun blocked() = blockedNow
    }

    private fun rank(songs: List<Song>) = songs.sortedBy { it.id }
    private fun rankYt(shelf: YtShelf) = shelf.pool.sortedWith(compareBy({ shelf.tier[it.id] ?: 9 }, { it.id }))

    private fun test(block: suspend (CoroutineScope) -> Unit): Unit = runBlocking {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            block(scope)
        } finally {
            scope.cancel()
        }
    }

    private suspend fun settle() = repeat(50) { yield() }

    private class Home(val runner: HomeRunner, val keeps: MutableList<QuickPicksRow>)

    private fun home(
        scope: CoroutineScope,
        source: QuickPicksSource,
        sources: Sources,
        kept: QuickPicksRow? = null,
        held: MutableStateFlow<Boolean> = MutableStateFlow(false),
    ): Home {
        val keeps = mutableListOf<QuickPicksRow>()
        val shelves = HomeShelves(source, sources, keptPicks = { kept }, keepPicks = { keeps += it })
        return Home(HomeRunner(scope, shelves.shelves, ShelfTidy.NONE, held, keptStaysForVisit = true), keeps)
    }

    /** What [trigger] asks of today's sources, after a start whose answers are all in. */
    private fun asks(source: QuickPicksSource, trigger: Trigger, sources: Sources = Sources()): List<String> {
        var out = emptyList<String>()
        test { scope ->
            val home = home(scope, source, sources)
            home.runner.run(Trigger.START)
            settle()
            sources.asked.clear()
            home.runner.run(trigger)
            settle()
            out = sources.asked.toList()
        }
        return out
    }

    private val start = listOf(
        "feed", "engine fresh=false", "discover pull=false", "forgotten", "keep listening", "playlists", "similar", "explore",
    )

    @Test
    fun `a start asks every source at once, YouTube's beside the phone's`() = test { scope ->
        val sources = Sources()
        val home = home(scope, QuickPicksSource.ENGINE, sources)
        home.runner.run(Trigger.START)
        settle()
        assertEquals(start.sorted(), sources.asked.sorted())
        // The engine's own row is never ranked again, and a start asks for no related songs.
        assertFalse(sources.asked.any { it.startsWith("ranked") || it.startsWith("related") })
        assertEquals(engineSongs, home.runner.state(HomeKeys.QUICK_PICKS).value.shown?.local)
    }

    @Test
    fun `a start that comes back as left, or YouTube refusing us, asks nothing of YouTube but Your playlists`() {
        val phone = listOf("engine fresh=false", "discover pull=false", "forgotten", "keep listening", "playlists")
        val sources = Sources()
        test { scope ->
            home(scope, QuickPicksSource.ENGINE, sources).runner.run(Trigger(Trigger.Why.START, topic = Trigger.Topic.AS_LEFT))
            settle()
        }
        assertEquals(phone.sorted(), sources.asked.sorted())
        val refused = Sources().apply { blockedNow = true }
        test { scope ->
            home(scope, QuickPicksSource.ENGINE, refused).runner.run(Trigger.START)
            settle()
        }
        assertEquals(phone.sorted(), refused.asked.sorted())
    }

    @Test
    fun `a pull is a start that asks again, fresh, and the related songs after the row when the shelf is the row's`() {
        assertEquals(
            (start.map { if (it == "engine fresh=false") "engine fresh=true" else if (it == "discover pull=false") "discover pull=true" else it }).sorted(),
            asks(QuickPicksSource.ENGINE, Trigger.PULL).sorted(),
        )
        // YouTube's source: its row from the shelf, then the related songs, for the next pull.
        val youtube = asks(QuickPicksSource.YOUTUBE, Trigger.PULL)
        assertTrue(youtube.toString(), "related to 12 songs" in youtube)
        assertTrue(youtube.indexOf("ranked with the shelf") < youtube.indexOf("related to 12 songs"))
        // The engine with a row of its own: the shelf is not the row's, so no related lookups (his path).
        assertFalse(asks(QuickPicksSource.ENGINE, Trigger.PULL).any { it.startsWith("related") })
        // Under the back-off a pull still asks, the listener's own probe; the related songs wait.
        val refused = Sources().apply { blockedNow = true }
        val pulled = asks(QuickPicksSource.YOUTUBE, Trigger.PULL, refused)
        assertTrue("feed" in pulled)
        assertFalse(pulled.any { it.startsWith("related") })
    }

    @Test
    fun `a mood chip asks its page and nothing else, and letting it go asks nothing at all`() = test { scope ->
        val sources = Sources()
        val home = home(scope, QuickPicksSource.YOUTUBE, sources)
        home.runner.run(Trigger.START)
        settle()
        val rows = home.runner.state(HomeKeys.FEED_ROWS)
        assertFalse(rows.value.shown!!.chip)
        sources.asked.clear()
        home.runner.run(Trigger.chip("energize"))
        settle()
        assertEquals(listOf("chip energize"), sources.asked)
        val chip = rows.value.shown!!
        assertTrue(chip.chip)
        // The feed's chips stay, so the one tapped stays in its place.
        assertEquals(page.chips, chip.page.chips)
        assertEquals(listOf("Energize mix"), chip.page.sections.map { it.title })
        sources.asked.clear()
        home.runner.run(Trigger.chip(null))
        settle()
        assertEquals(emptyList<String>(), sources.asked)
        assertFalse(rows.value.shown!!.chip)
        assertEquals(page, rows.value.shown!!.page)
    }

    @Test
    fun `back to Home asks nothing, unless Playing now is due a new row, which only Quick picks answers`() {
        assertEquals(emptyList<String>(), asks(QuickPicksSource.ENGINE, Trigger.RETURN))
        assertEquals(listOf("engine fresh=false"), asks(QuickPicksSource.ENGINE, Trigger(Trigger.Why.RETURN, topic = Trigger.Topic.PLAYING_NOW)))
        // Try both drafts again from the shelf it has: nothing asked of YouTube.
        assertEquals(
            listOf("engine fresh=false", "try both's other half"),
            asks(QuickPicksSource.COMPARE, Trigger(Trigger.Why.RETURN, topic = Trigger.Topic.PLAYING_NOW)),
        )
    }

    @Test
    fun `a change asks the shelves it is about, and a change of everything asks every one`() {
        val engine = listOf("engine fresh=true")
        assertEquals(engine, asks(QuickPicksSource.ENGINE, Trigger.change(fresh = true, topic = Trigger.Topic.ENGINE)))
        assertEquals(listOf("engine fresh=false"), asks(QuickPicksSource.ENGINE, Trigger.change(fresh = false, topic = Trigger.Topic.EXCLUSION)))
        assertEquals((engine + "discover pull=false").sorted(), asks(QuickPicksSource.ENGINE, Trigger.change(fresh = true, topic = Trigger.Topic.GRAPH)).sorted())
        assertEquals(listOf("discover pull=false"), asks(QuickPicksSource.ENGINE, Trigger.change(fresh = false, topic = Trigger.Topic.DISCOVER)))
        // The note's Retry, another account, source or language: everything, YouTube's back-off or not.
        val refused = Sources().apply { blockedNow = true }
        assertEquals(
            start.map { if (it == "engine fresh=false") "engine fresh=true" else it }.sorted(),
            asks(QuickPicksSource.ENGINE, Trigger.change(fresh = true), refused).sorted(),
        )
    }

    @Test
    fun `the library's picks are read only when they can stand in for the engine's row`() {
        // His path: the engine has a row, and the library's query (every played song's list) is not read at all.
        assertFalse("library" in asks(QuickPicksSource.ENGINE, Trigger.PULL))
        // The engine with nothing: read after the build, and standing in.
        val none = asks(QuickPicksSource.ENGINE, Trigger.PULL, Sources().apply { engine = EngineAnswer(emptyList(), null) })
        assertTrue(none.indexOf("engine fresh=true") < none.indexOf("library"))
        // Under Discover nothing stands in: not read either.
        assertFalse("library" in asks(QuickPicksSource.ENGINE, Trigger.PULL, Sources().apply { engine = EngineAnswer(emptyList(), null); discoverChipOn = true }))
        assertTrue(QuickPicksRules.libraryStandsIn(emptyList(), discover = false))
        assertFalse(QuickPicksRules.libraryStandsIn(emptyList(), discover = true))
        assertFalse(QuickPicksRules.libraryStandsIn(engineSongs, discover = false))
    }

    @Test
    fun `a pull during a start's build takes over at once, its row lands and the start's never does`() = test { scope ->
        // 12 Dec 2026, his "when I open the app it immediately refreshes (spinner), blocking me from actually refreshing".
        val startRow = listOf(song("start1"), song("start2"))
        val sources = Sources().apply { startGate = CompletableDeferred(); startEngine = EngineAnswer(startRow, null) }
        val home = home(scope, QuickPicksSource.ENGINE, sources)
        val picks = home.runner.state(HomeKeys.QUICK_PICKS)
        home.runner.run(Trigger.START)
        settle()
        // The start's build still running (a large library), the skeleton on screen.
        assertEquals(null, picks.value.shown)
        assertTrue(picks.value.loading)
        home.runner.run(Trigger.PULL, HomeShelves.ON_SCREEN)
        settle()
        // The pull's row, not waiting for the start's build.
        assertEquals(engineSongs, picks.value.shown?.local)
        assertFalse(picks.value.loading)
        assertTrue(home.runner.done.value)
        // The start's build ends after it: it was asked again, its row never lands, and it is not kept for the next start.
        sources.startGate!!.complete(Unit)
        settle()
        assertEquals(engineSongs, picks.value.shown?.local)
        assertTrue(home.keeps.none { it.local == startRow })
    }

    @Test
    fun `a pull's Quick picks comes before any network shelf, and the circle waits for it alone`() = test { scope ->
        val sources = Sources()
        val home = home(scope, QuickPicksSource.ENGINE, sources)
        home.runner.run(Trigger.START)
        settle()
        sources.feedGate = CompletableDeferred()
        home.runner.run(Trigger.PULL, HomeShelves.ON_SCREEN)
        settle()
        // YouTube's feed still on its way: Quick picks (the engine's, his path) is in and the circle stops, the feed's
        // rows still loading under it.
        val picks = home.runner.state(HomeKeys.QUICK_PICKS).value
        assertEquals(engineSongs, picks.shown?.local)
        assertFalse(picks.loading)
        assertTrue(home.runner.state(HomeKeys.FEED).value.loading)
        assertTrue(home.runner.state(HomeKeys.FEED_ROWS).value.loading)
        assertTrue(home.runner.done.value)
        sources.feedGate!!.complete(Unit)
        settle()
        assertFalse(home.runner.state(HomeKeys.FEED_ROWS).value.loading)
        assertEquals(engineSongs, home.runner.state(HomeKeys.QUICK_PICKS).value.shown?.local)
    }

    @Test
    fun `a start turns the circle only over an empty Quick picks, a pull and a change of Quick picks always`() {
        val row = QuickPicksRow(yt = null, local = listOf(song("old")), engineFallback = 0, shownSource = 2)
        val kept = ShelfState(shown = row, kept = true, loading = true, failed = false)
        val empty = ShelfState<QuickPicksRow>(shown = null, kept = false, loading = true, failed = false)
        // A start never turns it by itself: only once its kept copies are read, over an empty row still loading.
        assertFalse(HomeShelves.turnsCircle(Trigger.START))
        assertTrue(HomeShelves.mayTurnCircle(Trigger.START))
        assertFalse(HomeShelves.startTurnsCircle(Trigger.START, kept))
        assertTrue(HomeShelves.startTurnsCircle(Trigger.START, empty))
        assertFalse(HomeShelves.startTurnsCircle(Trigger.START, empty.copy(loading = false, failed = true)))
        // Back as it was left: never, as before.
        val asLeft = Trigger(Trigger.Why.START, topic = Trigger.Topic.AS_LEFT)
        assertFalse(HomeShelves.mayTurnCircle(asLeft))
        assertFalse(HomeShelves.startTurnsCircle(asLeft, empty))
        // What the listener asked for turns it whatever is on screen; a return, a chip and Discover alone never.
        assertTrue(HomeShelves.turnsCircle(Trigger.PULL))
        assertTrue(HomeShelves.turnsCircle(Trigger.change(fresh = true, topic = Trigger.Topic.ENGINE)))
        assertFalse(HomeShelves.turnsCircle(Trigger.change(fresh = false, topic = Trigger.Topic.DISCOVER)))
        assertFalse(HomeShelves.turnsCircle(Trigger.RETURN))
        assertFalse(HomeShelves.turnsCircle(Trigger.chip("x")))
        for (t in listOf(Trigger.PULL, Trigger.RETURN, Trigger.chip("x"), Trigger.change(fresh = true))) assertFalse(HomeShelves.mayTurnCircle(t))
    }

    @Test
    fun `the kept row is on screen first, a start's row waits for the next start, and a pull's takes its place`() = test { scope ->
        val sources = Sources().apply { engineGate = CompletableDeferred() }
        val kept = QuickPicksRow(yt = null, local = listOf(song("old")), engineFallback = 0, shownSource = 2)
        val home = home(scope, QuickPicksSource.ENGINE, sources, kept = kept)
        val picks = home.runner.state(HomeKeys.QUICK_PICKS)
        home.runner.run(Trigger.START)
        settle()
        // The engine still building: the kept row, and every other shelf in already.
        assertEquals(ShelfState(shown = kept, kept = true, loading = true, failed = false), picks.value)
        assertFalse(home.runner.state(HomeKeys.FORGOTTEN).value.loading)
        sources.engineGate!!.complete(Unit)
        settle()
        // His pick of 4 Dec 2026: the visit keeps the kept row; the new one waits for the next start.
        assertEquals(kept, picks.value.shown)
        assertTrue(picks.value.kept)
        assertEquals(listOf(engineSongs), home.keeps.map { it.local })
        home.runner.run(Trigger.PULL)
        settle()
        assertEquals(engineSongs, picks.value.shown?.local)
        assertFalse(picks.value.kept)
    }

    @Test
    fun `every row waits for no finger on Home as Quick picks does, the same cards and the sources Home does not draw at once`() = test { scope ->
        // Step 3 (STEP3.md): every row is drawn from its shelf and none changes under a finger; in step 2 only Quick picks
        // waited and the other rows took their answers at once.
        val sources = Sources()
        val finger = MutableStateFlow(false)
        val home = home(scope, QuickPicksSource.ENGINE, sources, held = finger)
        home.runner.run(Trigger.START)
        settle()
        finger.value = true
        sources.engine = EngineAnswer(engineSongs.reversed(), build)
        sources.forgottenAnswer = listOf(song("f2"))
        home.runner.run(Trigger.PULL)
        settle()
        val forgotten = home.runner.state(HomeKeys.FORGOTTEN)
        assertEquals(listOf("f1"), forgotten.value.shown?.map { it.id })
        assertTrue(forgotten.value.loading)
        val picks = home.runner.state(HomeKeys.QUICK_PICKS)
        assertEquals(engineSongs, picks.value.shown?.local)
        assertTrue(picks.value.loading)
        // The same cards go at once (Discover, Keep listening: answers equal to what they show), and so does the feed,
        // which Home does not draw.
        assertFalse(home.runner.state(HomeKeys.DISCOVER).value.loading)
        assertFalse(home.runner.state(HomeKeys.KEEP_LISTENING).value.loading)
        assertFalse(home.runner.state(HomeKeys.FEED).value.loading)
        finger.value = false
        settle()
        assertEquals(engineSongs.reversed(), picks.value.shown?.local)
        assertEquals(listOf("f2"), forgotten.value.shown?.map { it.id })
        assertFalse(home.runner.busy.value)
    }

    // ---- Quick picks' four sources, against today's load for the same answers.

    /**
     * Quick picks as today's load() put it together, in its order (HomeViewModel): the library's picks, the engine's
     * row and its fallback, rankPools after the phone's part, the feed and its shelf lifted where ytShelfWanted, ytRowPool,
     * rankPools again with the shelf, and draftCompareRow. What the screen draws of it: YouTube's row where
     * ytRowOnScreenFor says, else the library's.
     */
    private fun today(source: QuickPicksSource, s: Sources): Pair<List<String>, Int> {
        val engineSources = source == QuickPicksSource.ENGINE || source == QuickPicksSource.COMPARE
        var pool: List<Song>
        var fallback = 0
        if (engineSources) {
            val (p, f) = QuickPicksRules.engineFallback(s.engine.songs, s.libraryAnswer, s.discoverChipOn)
            pool = p; fallback = f
        } else pool = s.libraryAnswer
        val ranks = !(engineSources && fallback == 0)
        if (ranks) pool = rank(pool)
        val wanted = source == QuickPicksSource.YOUTUBE || source == QuickPicksSource.COMPARE || (source == QuickPicksSource.ENGINE && fallback == 2)
        val lift = s.feedAnswer?.lift?.takeIf { wanted }
        var ytPool: List<SongItem>? = null
        if (lift != null) {
            val extras = s.feedAnswer!!.page.sections.filter { it !== lift.section && QuickPicksShelf.lendsSongs(it) }.flatMap { it.items.filterIsInstance<SongItem>() }
            val shelf = YouTubeRow.pool(lift.section.items.filterIsInstance<SongItem>(), extras, s.related)
            ytPool = shelf.pool
            if (ranks) {
                pool = rank(pool)
                ytPool = rankYt(shelf)
            }
        }
        if (source == QuickPicksSource.COMPARE && fallback == 0) {
            val shelf = ytPool?.take(40)
            val (other, team) = if (!shelf.isNullOrEmpty()) shelf.map { song(it.id, it.title, it.artists.first().name) } to 3 else s.tryBothLibrary to 2
            pool = TryBoth.draft(s.engine.songs, other, team).songs
            ytPool = null
        }
        val drawn = if (ytRowOnScreenFor(source, fallback, !ytPool.isNullOrEmpty())) ytPool!!.map { it.id } else pool.map { it.id }
        return drawn to fallback
    }

    /** What the runner's Quick picks draws for the same answers, after a start. */
    private fun runner(source: QuickPicksSource, s: Sources): Pair<List<String>, Int> {
        var out: Pair<List<String>, Int>? = null
        test { scope ->
            val home = home(scope, source, s)
            home.runner.run(Trigger.START)
            settle()
            val row = home.runner.state(HomeKeys.QUICK_PICKS).value.shown!!
            val drawn = if (ytRowOnScreenFor(source, row.engineFallback, !row.yt.isNullOrEmpty())) row.yt!!.map { it.id } else row.local.map { it.id }
            out = drawn to row.engineFallback
        }
        return out!!
    }

    private val allSources = QuickPicksSource.entries

    /** The answers each case gives: the engine with a row, with none and a library of a row's worth, with none and less, under Discover. */
    private fun cases(): List<Pair<String, Sources>> = listOf(
        "the engine's row" to Sources(),
        "a library standing in" to Sources().apply { engine = EngineAnswer(emptyList(), null) },
        "YouTube's shelf standing in" to Sources().apply { engine = EngineAnswer(emptyList(), null); libraryAnswer = library.take(EngineParams.DEFAULT.minCards - 1) },
        "Discover with nothing" to Sources().apply { engine = EngineAnswer(emptyList(), null); discoverChipOn = true },
        "signed out, no shelf" to Sources().apply { feedAnswer = FeedAnswer(page, null) },
        "the feed failed" to Sources().apply { feedAnswer = null },
        "the feed failed, the engine with nothing" to Sources().apply { feedAnswer = null; engine = EngineAnswer(emptyList(), null); libraryAnswer = library.take(3) },
    )

    @Test
    fun `Quick picks' four sources give the rows today's load gives for the same answers`() {
        for (source in allSources) for ((case, s) in cases()) {
            assertEquals("$source, $case", today(source, s), runner(source, s))
        }
    }

    @Test
    fun `each source's row comes from where it should`() {
        assertEquals(library.map { it.id }.sorted() to 0, runner(QuickPicksSource.LIBRARY, Sources()))
        // YouTube's shelf first, the lent songs after, then the related ones, each tier in order, no song twice.
        val youtube = runner(QuickPicksSource.YOUTUBE, Sources()).first
        assertEquals(shelfSongs.map { it.id }.sorted() + listOf("x1", "x2", "x3", "x4", "x5", "x6") + listOf("r1", "r2"), youtube)
        assertEquals(engineSongs.map { it.id } to 0, runner(QuickPicksSource.ENGINE, Sources()))
        assertEquals(library.map { it.id }.sorted() to 1, runner(QuickPicksSource.ENGINE, Sources().apply { engine = EngineAnswer(emptyList(), null) }))
        val standIn = runner(QuickPicksSource.ENGINE, Sources().apply { engine = EngineAnswer(emptyList(), null); libraryAnswer = emptyList() })
        assertEquals(2, standIn.second)
        assertEquals(youtube, standIn.first)
        // Under Discover nothing stands in.
        assertEquals(emptyList<String>() to 0, runner(QuickPicksSource.ENGINE, Sources().apply { engine = EngineAnswer(emptyList(), null); discoverChipOn = true }))
    }

    @Test
    fun `Try both drafts the engine's half with YouTube's shelf, and with the library's songs when the feed fails`() {
        // The engine's twenty-five and YouTube's pool as it stands, unranked, shelf first: twenty, then the engine's last five.
        val drafted = runner(QuickPicksSource.COMPARE, Sources()).first
        assertEquals(listOf("e1", "s1", "e2", "s2"), drafted.take(4))
        assertEquals(45, drafted.size)
        assertEquals(listOf("e19", "r1", "e20", "r2", "e21", "e22", "e23", "e24", "e25"), drafted.takeLast(9))
        // No shelf, from a feed that failed: the library's forty, as draftCompareRow had it when YouTube sent none.
        val failed = Sources().apply { feedAnswer = null }
        val withLibrary = runner(QuickPicksSource.COMPARE, failed).first
        assertEquals("t1", withLibrary[1])
        assertTrue("try both's other half" in failed.asked)
    }

    @Test
    fun `Try both's draft alternates by version group, skips a version already taken, and stops at sixty`() {
        val engine = listOf(song("a", "Africa", "Toto"), song("b", "Hold the Line", "Toto"), song("c", "Rosanna", "Toto"))
        val other = listOf(song("y1", "Africa (Live)", "Toto"), song("y2", "Kiss", "Prince"), song("y3", "Purple Rain", "Prince"))
        val draft = TryBoth.draft(engine, other, otherTeam = 3)
        // Africa (Live) is Africa's version, already in: the other half's turn goes to its next song.
        assertEquals(listOf("a", "y2", "b", "y3", "c"), draft.songs.map { it.id })
        assertEquals(mapOf("a" to 1, "y2" to 3, "b" to 1, "y3" to 3, "c" to 1), draft.teams)
        val many = TryBoth.draft((1..50).map { song("e$it") }, (1..50).map { song("o$it") }, otherTeam = 2)
        assertEquals(TryBoth.MOST, many.songs.size)
        assertEquals(30, many.teams.values.count { it == 1 })
        assertEquals(30, many.teams.values.count { it == 2 })
        // One side runs out: the other fills the rest.
        assertEquals(listOf("e1", "o1", "o2", "o3"), TryBoth.draft(listOf(song("e1")), (1..3).map { song("o$it") }, 2).songs.map { it.id })
    }

    @Test
    fun `the engine falls back to the library with a row's worth, else YouTube's shelf, and under Discover to nothing`() {
        val rows = library.take(EngineParams.DEFAULT.minCards)
        assertEquals(engineSongs to 0, QuickPicksRules.engineFallback(engineSongs, rows, discover = false))
        assertEquals(rows to 1, QuickPicksRules.engineFallback(emptyList(), rows, discover = false))
        val few = rows.dropLast(1)
        assertEquals(few to 2, QuickPicksRules.engineFallback(emptyList(), few, discover = false))
        assertEquals(emptyList<Song>() to 0, QuickPicksRules.engineFallback(emptyList(), rows, discover = true))
    }

    @Test
    fun `YouTube's pool is the shelf, then the lent songs, then the related ones, no song twice`() {
        val pool = YouTubeRow.pool(listOf(yt("a"), yt("b")), listOf(yt("b"), yt("c")), listOf(yt("c"), yt("d")))
        assertEquals(listOf("a", "b", "c", "d"), pool.pool.map { it.id })
        assertEquals(mapOf("a" to 0, "b" to 0, "c" to 1, "d" to 2), pool.tier)
        assertEquals(listOf("a", "b"), pool.shelf.map { it.id })
    }

    @Test
    fun `the feed's rows lose YouTube's shelf when it is the row's, and keep it renamed when it carries the title`() {
        val rows = FeedRows(page, feed.lift, chip = false)
        assertEquals(listOf("New releases", "Songs for you"), FeedLift.rows(rows, shelfWanted = true, renamed = "YouTube's picks").sections.map { it.title })
        assertEquals(
            listOf("New releases", "YouTube's picks", "Songs for you"),
            FeedLift.rows(rows, shelfWanted = false, renamed = "YouTube's picks").sections.map { it.title },
        )
        // Found by its songs rather than its title, it keeps its own name; a chip's page comes as it came.
        val untitled = page.copy(sections = page.sections.map { if (it.title == "Quick picks") it.copy(title = "Mixed for you") else it })
        val byContent = FeedRows(untitled, QuickPicksShelf.choose(untitled, "Quick picks"), chip = false)
        assertFalse(byContent.lift!!.titled)
        assertEquals(untitled, FeedLift.rows(byContent, shelfWanted = false, renamed = "YouTube's picks"))
        assertEquals(page, FeedLift.rows(FeedRows(page, feed.lift, chip = true), shelfWanted = true, renamed = "YouTube's picks"))
    }

    @Test
    fun `a failed feed leaves YouTube's shelf with nothing, so Quick picks goes on, and the feed's rows as they were`() = test { scope ->
        val sources = Sources()
        val home = home(scope, QuickPicksSource.YOUTUBE, sources)
        home.runner.run(Trigger.START)
        settle()
        val rows = home.runner.state(HomeKeys.FEED_ROWS)
        val before = rows.value.shown
        sources.feedAnswer = null
        home.runner.run(Trigger.PULL)
        settle()
        assertNull(home.runner.state(HomeKeys.YT_SHELF).value.shown)
        val picks = home.runner.state(HomeKeys.QUICK_PICKS).value
        assertNull(picks.shown?.yt)
        assertEquals(library.map { it.id }.sorted(), picks.shown?.local?.map { it.id })
        // The rows keep what they showed, failed, and done waits for nothing that will not come.
        assertEquals(before, rows.value.shown)
        assertTrue(rows.value.failed)
        assertTrue(home.runner.done.value)
    }
}
