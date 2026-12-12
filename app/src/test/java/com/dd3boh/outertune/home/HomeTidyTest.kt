/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.home

import com.dd3boh.outertune.constants.QuickPicksSource
import com.dd3boh.outertune.db.entities.Album
import com.dd3boh.outertune.db.entities.AlbumEntity
import com.dd3boh.outertune.db.entities.ArtistEntity
import com.dd3boh.outertune.db.entities.LocalItem
import com.dd3boh.outertune.db.entities.Song
import com.dd3boh.outertune.db.entities.SongEntity
import com.dd3boh.outertune.engine.BuiltRow
import com.dd3boh.outertune.engine.Card
import com.dd3boh.outertune.engine.ContextChip
import com.dd3boh.outertune.engine.Lane
import com.dd3boh.outertune.engine.Lean
import com.dd3boh.outertune.engine.PlayedSong
import com.dd3boh.outertune.engine.Weights
import com.dd3boh.outertune.models.AiFilter
import com.dd3boh.outertune.models.ContentFilter
import com.dd3boh.outertune.models.SimilarRecommendation
import com.dd3boh.outertune.utils.QuickPicksShelf
import com.zionhuang.innertube.models.AlbumItem
import com.zionhuang.innertube.models.Artist
import com.zionhuang.innertube.models.PlaylistItem
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.models.YTItem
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
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Home's rows tidied one shelf at a time (HomeRowsTidy on the runner, Unreleased.HOME_PIPELINE, step 3 of HOME-PATHS.md's
 * "one pipeline") against today's whole pass (HomeTidy's rows in screen order with one pass, what tidyRowsNow runs): the
 * same rows whatever order the answers come in, Quick picks tidied with the build that came with its pool, and the feed's
 * rows following the Quick picks row on screen.
 */
class HomeTidyTest {

    private fun song(id: String, title: String = "Song $id", artist: String = "Artist $id") =
        Song(SongEntity(id = id, title = title, localPath = null), artists = listOf(ArtistEntity(id = "UC$artist", name = artist)))

    private fun yt(id: String, title: String = "Song $id", artist: String = "Artist $id") =
        SongItem(id = id, title = title, artists = listOf(Artist(artist, "UC$artist")), album = null, duration = 200, thumbnail = "https://lh3.example/$id")

    private fun section(title: String, items: List<YTItem>) =
        HomePage.Section(title = title, label = null, thumbnail = null, endpoint = null, items = items, itemsPerColumn = 4)

    private val album = AlbumItem(browseId = "MPREb_a", playlistId = "OLAK_a", title = "An album", artists = null, year = null, thumbnail = "t")

    /** Just played, turned down, an artist blocked, a song gone from YouTube. */
    private fun rules(on: Boolean = true) = HomeTidy(
        on = on,
        hidden = ContentFilter(),
        ai = AiFilter(),
        played = listOf(PlayedSong("p0", "Played", "Somebody")),
        bannedSongs = listOf(PlayedSong("b0", "Banned", "Nobody")),
        bannedArtists = setOf("blocked one"),
        goneIds = setOf("e7"),
    )

    // Quick picks, the engine's row: two of Toto and a third the artist cap leaves out, one just played, one turned down, one
    // of a blocked artist, one gone, and twenty-three more, so it shows twenty and takes twenty-five.
    private val picksPool = listOf(
        song("e1", "Africa", "Toto"), song("e2", "Rosanna", "Toto"), song("e3", "Hold the Line", "Toto"),
        song("e4", "Played", "Somebody"), song("e5", "Banned", "Nobody"), song("e6", "Something", "Blocked one"), song("e7"),
    ) + (8..30).map { song("e$it") }

    // Discover: a version of Africa, Hold the Line (not taken: the cap left it out of Quick picks), a song of Quick picks'
    // pool past its twenty, three more, and ListenBrainz's picks, one of them a song already in.
    private val discoverPools = DiscoverPools(
        listOf(song("d1", "Africa (Live)", "Toto"), song("d2", "Hold the Line", "Toto"), song("d3", "Song e28", "Artist e28"), song("d4"), song("d5"), song("d6")),
        listOf(song("lb1"), song("lb2", "Song d4", "Artist d4")),
    )

    // Forgotten favourites: a song of Quick picks' pool, the song just played (not a fresh row: it stays), a blocked
    // artist's, a version of Discover's, and five more.
    private val forgottenPool = listOf(
        song("f1", "Song e29", "Artist e29"), song("f2", "Played", "Somebody"), song("f3", "Other", "Blocked one"), song("f4", "Song d5 (Remastered)", "Artist d5"),
    ) + (5..9).map { song("f$it") }

    // Keep listening: a song of Forgotten favourites', one more, and an album.
    private val keepPool: List<LocalItem> = listOf(
        song("k1", "Song f5", "Artist f5"), song("k2"),
        Album(AlbumEntity(id = "MPREb_k", title = "Kept", songCount = 10, duration = 2_000), downloadCount = 0, artists = emptyList()),
    )

    // Similar to: a song of Quick picks', one of its own, an album; and a row whose only song is already shown above.
    private val similarPool = listOf(
        SimilarRecommendation(song("s0"), listOf(yt("s1"), yt("s2", "Song e9", "Artist e9"), album)),
        SimilarRecommendation(song("t0"), listOf(yt("t1", "Song k2", "Artist k2"))),
    )

    // The feed's rows: one keeps a song, loses one of Forgotten favourites'; one has only a song of Similar to's.
    private val feedRows = FeedRows(
        HomePage(chips = null, sections = listOf(section("Row A", listOf(yt("h1"), yt("h2", "Song f6", "Artist f6"))), section("Row B", listOf(yt("h3", "Song s1", "Artist s1"))))),
        lift = null, chip = false,
    )

    private val picksAnswer = QuickPicksRow(yt = null, local = picksPool, engineFallback = 0)

    /** What each row shows, by its cards' ids, as the tests compare them. */
    private fun ids(key: ShelfKey<*>, shown: Any?): List<String> = when (shown) {
        is QuickPicksRow -> shown.yt?.map { it.id } ?: shown.local.map { it.id }
        is DiscoverPools -> shown.songs.map { it.id }
        is FeedRows -> shown.page.sections.flatMap { s -> listOf("[${s.title}]") + s.items.map { it.id } }
        is List<*> -> shown.flatMap { item ->
            when (item) {
                is SimilarRecommendation -> listOf("[${item.title.id}]") + item.items.map { it.id }
                is LocalItem -> listOf(item.id)
                else -> emptyList()
            }
        }
        else -> emptyList()
    }.also { if (shown == null) error("$key shows nothing") }

    /** Today's whole pass over the same answers: HomeTidy's rows in screen order, one pass. */
    private fun wholePass(rules: HomeTidy): Map<ShelfKey<*>, List<String>> {
        val pass = rules.pass()
        val picks = rules.quickPicks(pass, QuickPicksSource.ENGINE, picksPool, null, 0, null, emptySet())
        return mapOf(
            HomeKeys.QUICK_PICKS to picks.local.map { it.id },
            HomeKeys.DISCOVER to rules.discover(pass, discoverPools.songs, discoverPools.listenBrainz, wanted = true, again = emptySet()).orEmpty().map { it.id },
            HomeKeys.FORGOTTEN to rules.forgotten(pass, forgottenPool, emptySet()).map { it.id },
            HomeKeys.KEEP_LISTENING to rules.keepListening(pass, keepPool).map { it.id },
            HomeKeys.SIMILAR to rules.similar(pass, similarPool).orEmpty().flatMap { r -> listOf("[${r.title.id}]") + r.items.map { it.id } },
            HomeKeys.FEED_ROWS to rules.feed(pass, feedRows.page)!!.sections.flatMap { s -> listOf("[${s.title}]") + s.items.map { it.id } },
        )
    }

    /** A shelf whose every ask waits until the test opens it, and answers [value]. */
    private class Gate<T>(override val key: ShelfKey<T>, var value: T) : Shelf<T> {
        val asks = mutableListOf<CompletableDeferred<Unit>>()

        override suspend fun kept(): T? = null

        override suspend fun fetch(input: ShelfInput): T {
            val gate = CompletableDeferred<Unit>()
            asks += gate
            gate.await()
            return value
        }

        fun open() {
            asks.last().complete(Unit)
        }
    }

    /** [tidy], with every shelf it tidies logged. Each member forwarded by hand: a `by` skips the ones with a default. */
    private class Logged(private val tidy: ShelfTidy) : ShelfTidy {
        val tidied = mutableListOf<String>()

        override suspend fun <T> tidy(key: ShelfKey<T>, answer: T, above: Above): T = tidyTaking(key, answer, above).shown

        override suspend fun <T> tidyTaking(key: ShelfKey<T>, answer: T, above: Above): Tidied<T> {
            tidied += key.name
            return tidy.tidyTaking(key, answer, above)
        }

        override fun tidiesBelow(key: ShelfKey<*>): Boolean = tidy.tidiesBelow(key)
    }

    private fun test(block: suspend (CoroutineScope) -> Unit): Unit = runBlocking {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            block(scope)
        } finally {
            scope.cancel()
        }
    }

    private suspend fun settle() = repeat(50) { yield() }

    private fun hook(rules: HomeTidy, source: QuickPicksSource = QuickPicksSource.ENGINE) =
        HomeRowsTidy(source, rules = { rules }, discoverWanted = { true }, renamed = "YouTube's picks")

    /** The rows the runner lays when the answers come in [order], Your playlists' (nothing to tidy) among them. */
    private fun oneByOne(rules: HomeTidy, order: List<ShelfKey<*>>): Map<ShelfKey<*>, List<String>> {
        var out: Map<ShelfKey<*>, List<String>> = emptyMap()
        test { scope ->
            val shelves = listOf(
                Gate(HomeKeys.QUICK_PICKS, picksAnswer), Gate(HomeKeys.DISCOVER, discoverPools), Gate(HomeKeys.FORGOTTEN, forgottenPool),
                Gate(HomeKeys.KEEP_LISTENING, keepPool), Gate<List<PlaylistItem>?>(HomeKeys.PLAYLISTS, null), Gate(HomeKeys.SIMILAR, similarPool),
                Gate(HomeKeys.FEED_ROWS, feedRows),
            )
            val home = HomeRunner(scope, shelves, hook(rules), MutableStateFlow(false), keptStaysForVisit = true)
            home.run(Trigger.START)
            settle()
            for (key in order) {
                shelves.first { it.key === key }.open()
                settle()
            }
            out = HomeRowsTidy.TIDIED.associateWith { key -> ids(key, home.state(key).value.shown) }
        }
        return out
    }

    private fun <T> orders(items: List<T>): List<List<T>> =
        if (items.size <= 1) listOf(items) else items.flatMap { first -> orders(items - first).map { listOf(first) + it } }

    @Test
    fun `one shelf at a time, in any order the answers come, lays the rows today's whole pass lays`() {
        val rules = rules()
        val expected = wholePass(rules)
        // What the pass does here, so the comparison is not of rows nothing happened to: Quick picks shows twenty of its
        // twenty-five and takes all of them, and every row below loses something to a row above it.
        assertEquals(listOf("e1", "e2") + (8..25).map { "e$it" }, expected[HomeKeys.QUICK_PICKS])
        assertEquals(listOf("d2", "d4", "d5", "d6", "lb1"), expected[HomeKeys.DISCOVER])
        assertEquals(listOf("f2") + (5..9).map { "f$it" }, expected[HomeKeys.FORGOTTEN])
        assertEquals(listOf("k2", "MPREb_k"), expected[HomeKeys.KEEP_LISTENING])
        assertEquals(listOf("[s0]", "s1", "MPREb_a"), expected[HomeKeys.SIMILAR])
        assertEquals(listOf("[Row A]", "h1"), expected[HomeKeys.FEED_ROWS])
        val all = orders(HomeRowsTidy.TIDIED.toList())
        assertEquals(720, all.size)
        for (order in all) assertEquals(order.joinToString(), expected, oneByOne(rules, listOf(HomeKeys.PLAYLISTS) + order))
    }

    @Test
    fun `with the tidy pass off, every row is only filtered and takes nothing from the others`() {
        val rules = rules(on = false)
        val expected = wholePass(rules)
        assertTrue("Discover keeps the version of Africa", "d1" in expected.getValue(HomeKeys.DISCOVER))
        for (order in listOf(HomeRowsTidy.TIDIED.toList(), HomeRowsTidy.TIDIED.reversed())) assertEquals(expected, oneByOne(rules, listOf(HomeKeys.PLAYLISTS) + order))
    }

    @Test
    fun `Quick picks is tidied with the build that came with its pool, and no other shelf's answer tidies it again`() = test { scope ->
        // Africa was just played. In the build that came with this pool it is in the Again lane, which the just-played rule
        // leaves alone; in the next one it is not.
        val rules = HomeTidy(on = true, hidden = ContentFilter(), ai = AiFilter(), played = listOf(PlayedSong("e1", "Africa", "Toto")))
        val pool = listOf(song("e1", "Africa", "Toto")) + (2..21).map { song("e$it") }
        fun build(lane: Lane) = EngineBuild(
            BuiltRow(cards = listOf(Card("e1", lane, 0.0, 0.0, DoubleArray(0), emptyList())), seeds = emptyList(), pool = emptyList(), quotas = emptyMap()),
            Weights.PRIORS, Lean.AUTO, ContextChip.AUTO, null,
        )
        val picks = Gate(HomeKeys.QUICK_PICKS, QuickPicksRow(yt = null, local = pool, engineFallback = 0, build = build(Lane.AGAIN)))
        val discover = Gate(HomeKeys.DISCOVER, DiscoverPools(listOf(song("d1")), emptyList()))
        val tidy = Logged(hook(rules))
        val home = HomeRunner(scope, listOf(picks, discover), tidy, MutableStateFlow(false), keptStaysForVisit = false)
        home.run(Trigger.START)
        settle()
        picks.open()
        settle()
        val row = home.state(HomeKeys.QUICK_PICKS)
        assertEquals("e1", row.value.shown!!.local.first().id)
        assertEquals(Lane.AGAIN, row.value.shown!!.build!!.row.cards.single().lane)
        // Another shelf's answer, below it, never tidies Quick picks again.
        tidy.tidied.clear()
        discover.open()
        settle()
        assertEquals(listOf("Discover"), tidy.tidied)
        // Tidied again from its own answer, its own build with it.
        home.retidy()
        settle()
        assertEquals("e1", row.value.shown!!.local.first().id)
        // The next answer brings its own build: Africa is no longer in an Again lane, and leaves the row.
        picks.value = QuickPicksRow(yt = null, local = pool, engineFallback = 0, build = build(Lane.RELATED))
        home.run(Trigger.PULL)
        settle()
        picks.open()
        settle()
        assertFalse(row.value.shown!!.local.any { it.id == "e1" })
    }

    @Test
    fun `the feed's rows lose YouTube's shelf when the Quick picks row on screen is it, and keep it renamed when it is not`() = test { scope ->
        // YouTube's shelf, of which the Quick picks row below shows half: only lifting the shelf out of the feed's rows takes
        // the other half away, as no row above takes it.
        val shelfSongs = (1..12).map { yt("q$it") }
        val page = HomePage(chips = null, sections = listOf(section("Quick picks", shelfSongs), section("Row A", listOf(yt("h1")))))
        val rows = FeedRows(page, QuickPicksShelf.choose(page, "Quick picks"), chip = false)
        val rules = rules()
        fun titles(home: HomeRunner) = home.state(HomeKeys.FEED_ROWS).value.shown!!.page.sections.map { it.title }

        // YouTube's source, nothing in Quick picks yet: the shelf is the row's, so it leaves the feed's rows.
        val ytFeed = Gate(HomeKeys.FEED_ROWS, rows)
        val youtube = HomeRunner(scope, listOf(Gate(HomeKeys.QUICK_PICKS, picksAnswer), ytFeed), hook(rules, QuickPicksSource.YOUTUBE), MutableStateFlow(false), true)
        youtube.run(Trigger.START)
        settle()
        ytFeed.open()
        settle()
        assertEquals(listOf("Row A"), titles(youtube))
        // The engine's own row on screen: the shelf stays among the feed's rows, renamed so two rows never share the title.
        val picks = Gate(HomeKeys.QUICK_PICKS, picksAnswer)
        val feed = Gate(HomeKeys.FEED_ROWS, rows)
        val engine = HomeRunner(scope, listOf(picks, feed), hook(rules), MutableStateFlow(false), true)
        engine.run(Trigger.START)
        settle()
        picks.open()
        feed.open()
        settle()
        assertEquals(listOf("YouTube's picks", "Row A"), titles(engine))
        // The engine falling back to YouTube's shelf: its row is the shelf, which leaves the feed's rows again.
        picks.value = QuickPicksRow(yt = shelfSongs.take(6), local = emptyList(), engineFallback = 2, shelfWanted = true)
        engine.run(Trigger.PULL)
        settle()
        picks.open()
        settle()
        assertEquals(listOf("Row A"), titles(engine))
        // A row kept from before this start says the same of itself, by its source and fallback.
        assertTrue(HomeShelves.shelfWanted(QuickPicksSource.YOUTUBE, 0))
        assertTrue(HomeShelves.shelfWanted(QuickPicksSource.COMPARE, 0))
        assertTrue(HomeShelves.shelfWanted(QuickPicksSource.ENGINE, 2))
        assertFalse(HomeShelves.shelfWanted(QuickPicksSource.ENGINE, 0))
        assertFalse(HomeShelves.shelfWanted(QuickPicksSource.LIBRARY, 0))
    }
}
