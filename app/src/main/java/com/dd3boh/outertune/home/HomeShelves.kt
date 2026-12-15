/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.home

import com.dd3boh.outertune.constants.QuickPicksSource
import com.dd3boh.outertune.db.entities.LocalItem
import com.dd3boh.outertune.db.entities.Song
import com.dd3boh.outertune.engine.BuiltRow
import com.dd3boh.outertune.engine.EngineParams
import com.dd3boh.outertune.engine.HeardSet
import com.dd3boh.outertune.engine.Lean
import com.dd3boh.outertune.engine.Weights
import com.dd3boh.outertune.engine.versionKey
import com.dd3boh.outertune.models.SimilarRecommendation
import com.dd3boh.outertune.utils.QuickPicksShelf
import com.zionhuang.innertube.models.PlaylistItem
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.pages.ExplorePage
import com.zionhuang.innertube.pages.HomePage

/*
 * Home's shelves for the runner (Unreleased.HOME_PIPELINE, step 2 of HOME-PATHS.md's "one pipeline"): what each one
 * asks, which trigger asks it, and Quick picks' four sources put together as today's load put them. Today's code does
 * the asking (HomeViewModel's [HomeSources]); the rules shared with today's load are here, plain Kotlin, so the JVM
 * tests can hold both paths to the same rows.
 */

/** YouTube's home feed as one load reads it: its first answer and up to three continuations, and the Quick picks shelf chosen over all of them. */
class FeedAnswer(val page: HomePage, val lift: QuickPicksShelf.Lift?)

/**
 * The feed's rows: the feed's page with YouTube's shelf still in place ([lift], taken out or renamed as Quick picks
 * stands when the rows are drawn: [FeedLift.rows]), or a mood chip's page ([chip]). Equal by what they hold, so rows
 * tidied again to the same are not drawn again.
 */
data class FeedRows(val page: HomePage, val lift: QuickPicksShelf.Lift?, val chip: Boolean)

/**
 * YouTube's Quick picks shelf as the pool its row is drawn from: the shelf's own songs, the feed's other song shelves'
 * songs, then the songs related to the shelf from earlier pulls, no song twice; [tier] 0, 1 or 2 by id, [shelf] the
 * shelf's own songs (the related songs' seeds).
 */
data class YtShelf(val pool: List<SongItem>, val tier: Map<String, Int>, val shelf: List<SongItem>)

/**
 * The engine's build behind a row, carried with the row to the screen: what its RowBuild and impressions are recorded
 * with, never a build made since and not shown (his visit hold, a finger down). [lean] the lean chosen when it was
 * built, [chip] the engine's chip it was built under, [heard] what the listener knew then, read for Discover's rule.
 */
class EngineBuild(val row: BuiltRow, val weights: Weights, val lean: Lean, val chip: Int, val heard: HeardSet?)

/** The engine's row and pool as songs, and the build they are; no songs when there was not enough to build from. */
class EngineAnswer(val songs: List<Song>, val build: EngineBuild?)

/**
 * Quick picks as one shelf. As fetched: [yt] YouTube's pool when its shelf is the row or stands in for the engine, and
 * [local] the library's, the engine's or Try both's pool. As tidied, what the screen draws (HomeScreen's QuickPicksFill):
 * [yt] YouTube's row when it is the one drawn, else null and [local] the row; [local] is the library's row tidied either
 * way, as today's pass left it, for the shuffle button.
 */
data class QuickPicksRow(
    val yt: List<SongItem>?,
    val local: List<Song>,
    /** With the engine as the source: 0 its row, 1 the library's standing in, 2 YouTube's shelf. */
    val engineFallback: Int,
    /** What its builds are recorded under (quickPicksRowKey): 0 the library's songs, 1 YouTube's, 2 the engine's, 3 Try both. */
    val shownSource: Int = 0,
    val build: EngineBuild? = null,
    /** Try both: the team each card came from, 1 the engine, 2 the library, 3 YouTube's shelf. */
    val teams: Map<String, Int> = emptyMap(),
    /**
     * YouTube's shelf is the row's (today's ytShelfWanted): the source, Try both's, or the engine's stand-in. It is then
     * lifted out of the feed's rows, and a pull asks for the songs related to it.
     */
    val shelfWanted: Boolean = false,
) {
    val ids: List<String> get() = yt?.map { it.id } ?: local.map { it.id }
}

/** Discover's songs from the engine, and ListenBrainz's picks for the end of its row (Unreleased.LB_RECS). */
data class DiscoverPools(val songs: List<Song>, val listenBrainz: List<Song>)

/** A shelf that had nothing to be made from: its source failed, and said so where it failed. */
class NotAnswered(what: String) : Exception(what)

/** Home's shelves, top to bottom as Home draws them, the sources Home does not draw before the first that reads them. */
object HomeKeys {
    val FEED = ShelfKey<FeedAnswer?>("Feed")
    val YT_SHELF = ShelfKey<YtShelf?>("YouTube's shelf")
    val QUICK_PICKS = ShelfKey<QuickPicksRow>("Quick picks")
    val RELATED = ShelfKey<Unit>("Related to the shelf")
    val DISCOVER = ShelfKey<DiscoverPools>("Discover")
    val FORGOTTEN = ShelfKey<List<Song>>("Forgotten favourites")
    val KEEP_LISTENING = ShelfKey<List<LocalItem>>("Keep listening")
    val PLAYLISTS = ShelfKey<List<PlaylistItem>?>("Your playlists")
    val SIMILAR = ShelfKey<List<SimilarRecommendation>>("Similar to")
    val FEED_ROWS = ShelfKey<FeedRows>("Feed rows")
    val EXPLORE = ShelfKey<ExplorePage>("Explore")
}

/** Where each shelf's answer comes from: today's code for it (HomeViewModel). */
interface HomeSources {
    /** YouTube's feed, its continuations merged and the shelf chosen; null when YouTube did not answer (reported there). */
    suspend fun feed(): FeedAnswer?

    /** The feed for a mood chip's params. Throws when YouTube does not answer. */
    suspend fun chipPage(params: String): HomePage

    /** Your library's picks: the query's strongest sixty, shuffled. */
    suspend fun libraryPicks(): List<Song>

    /** The engine's row and pool, built or kept as Battery use has it, built anew when [fresh]. Never throws. */
    suspend fun engineRow(fresh: Boolean): EngineAnswer

    /** The engine's chip is Discover: nothing stands in for an empty row then. */
    fun discoverChip(): Boolean

    /** Rank with your listening and what was shown lately at the back (today's rankPools): the library's pool and YouTube's. */
    suspend fun ranked(local: List<Song>, yt: YtShelf?): Pair<List<Song>, List<SongItem>?>

    /** Try both's other half and its team: YouTube's shelf's first forty as library songs (3), else the library's (2). */
    suspend fun tryBothOther(shelf: List<SongItem>?, build: EngineBuild?): Pair<List<Song>, Int>

    /** The engine's row nobody sees, beside another source's (How it's doing). */
    fun shadowBuild()

    /** The songs related to the shelf that earlier pulls brought. */
    fun relatedSoFar(): List<SongItem>

    /** A pull's songs related to two of the shelf's songs not used yet, for the next pull's pool. */
    suspend fun fetchRelated(shelf: YtShelf)

    /** Discover's row and ListenBrainz's picks, built or kept; built anew for a [pull]. */
    suspend fun discover(pull: Boolean): DiscoverPools

    suspend fun forgotten(): List<Song>
    suspend fun keepListening(): List<LocalItem>

    /** Your playlists, every page; null signed out. Throws when YouTube does not answer (reported there). */
    suspend fun playlists(): List<PlaylistItem>?

    suspend fun similar(): List<SimilarRecommendation>

    /** Explore's page. Throws when YouTube does not answer (reported there). */
    suspend fun explore(): ExplorePage

    /** YouTube is refusing this connection (Throttle): a start leaves it alone. */
    fun blocked(): Boolean
}

/**
 * Home's shelves for Quick picks' [source], fixed for the runner's life: another source, account or language is a new
 * runner. [keptPicks] reads the row Quick picks showed last (KeptQuickPicks), [keepPicks] keeps one for the next start.
 */
class HomeShelves(
    private val source: QuickPicksSource,
    private val sources: HomeSources,
    private val keptPicks: suspend () -> QuickPicksRow? = { null },
    private val keepPicks: suspend (QuickPicksRow) -> Unit = {},
) {
    /** Whether YouTube's shelf can be Quick picks' row on this source, as the row or a stand-in. */
    private val shelfCanShow = source == QuickPicksSource.YOUTUBE || source == QuickPicksSource.ENGINE || source == QuickPicksSource.COMPARE

    // Each row on screen compares its cards (sameAs), so a different answer waits for no finger on Home as Quick picks'
    // does (step 3); the sources Home does not draw take every answer at once.
    val shelves: List<Shelf<*>> = buildList<Shelf<*>> {
        add(Of(HomeKeys.FEED, answersTo = { network(it) }, sameAs = NOT_DRAWN) { sources.feed() })
        if (shelfCanShow) add(Of(HomeKeys.YT_SHELF, dependsOn = setOf(HomeKeys.FEED), answersTo = { false }, sameAs = NOT_DRAWN) { input -> ytShelf(input) })
        add(
            Of(
                HomeKeys.QUICK_PICKS,
                waitsOn = if (shelfCanShow) setOf(HomeKeys.YT_SHELF) else emptySet(),
                answersTo = { quickPicksAnswers(it) },
                keptCopy = keptPicks,
                keepIt = keepPicks,
                sameAs = { a, b -> a.ids == b.ids },
            ) { input -> quickPicks(input) },
        )
        if (shelfCanShow) add(
            Of(HomeKeys.RELATED, dependsOn = setOf(HomeKeys.YT_SHELF), waitsOn = setOf(HomeKeys.QUICK_PICKS), answersTo = { false }, sameAs = NOT_DRAWN) { input -> related(input) },
        )
        add(Of(HomeKeys.DISCOVER, answersTo = { discoverAnswers(it) }, sameAs = { a, b -> a.songs.ids() == b.songs.ids() }) { input -> sources.discover(pull = input.trigger.why == Trigger.Why.PULL) })
        add(Of(HomeKeys.FORGOTTEN, answersTo = { local(it) }, sameAs = { a, b -> a.ids() == b.ids() }) { sources.forgotten() })
        add(Of(HomeKeys.KEEP_LISTENING, answersTo = { local(it) }, sameAs = { a, b -> a.map { itemKey(it) } == b.map { itemKey(it) } }) { sources.keepListening() })
        add(Of(HomeKeys.PLAYLISTS, answersTo = { playlistsAnswers(it) }, sameAs = { a, b -> a?.map { it.id } == b?.map { it.id } }) { sources.playlists() })
        add(Of(HomeKeys.SIMILAR, answersTo = { network(it) }, sameAs = { a, b -> a.map { similarKey(it) } == b.map { similarKey(it) } }) { sources.similar() })
        add(
            Of(
                HomeKeys.FEED_ROWS,
                dependsOn = setOf(HomeKeys.FEED),
                answersTo = { it.why == Trigger.Why.CHIP },
                sameAs = { a, b -> a.chip == b.chip && sectionKeys(a.page) == sectionKeys(b.page) },
                // A page scrolled in adds rows under the ones on screen and moves none of them.
                extendsTo = { a, b -> a.chip == b.chip && sectionKeys(b.page).let { next -> sectionKeys(a.page).let { now -> next.size > now.size && next.subList(0, now.size) == now } } },
            ) { input -> feedRows(input) },
        )
        add(Of(HomeKeys.EXPLORE, answersTo = { network(it) }, sameAs = { a, b -> a == b }) { sources.explore() })
    }

    // ---- Which trigger asks which shelf. The table is in STEP2.md beside HOME-PATHS.md.

    /** YouTube's feed, Similar to, Explore: at a start unless it comes back as left or YouTube refuses us, at a pull, and at a change of everything. */
    private fun network(t: Trigger): Boolean = when (t.why) {
        Trigger.Why.START -> t.topic != Trigger.Topic.AS_LEFT && !sources.blocked()
        Trigger.Why.PULL -> true
        Trigger.Why.CHANGE -> t.topic == null
        Trigger.Why.RETURN, Trigger.Why.CHIP -> false
    }

    /** Your playlists: as the network, but at every start, as today's load asked them before it stopped for the back-off. */
    private fun playlistsAnswers(t: Trigger): Boolean = when (t.why) {
        Trigger.Why.START, Trigger.Why.PULL -> true
        Trigger.Why.CHANGE -> t.topic == null
        Trigger.Why.RETURN, Trigger.Why.CHIP -> false
    }

    /** Forgotten favourites, Keep listening: read again at each load, a start, a pull, a change of everything. */
    private fun local(t: Trigger): Boolean = when (t.why) {
        Trigger.Why.START, Trigger.Why.PULL -> true
        Trigger.Why.CHANGE -> t.topic == null
        Trigger.Why.RETURN, Trigger.Why.CHIP -> false
    }

    /** Quick picks: at each load, Playing now's return, and a change of the engine's, a song turned down or the graph. */
    private fun quickPicksAnswers(t: Trigger): Boolean = when (t.why) {
        Trigger.Why.START, Trigger.Why.PULL -> true
        Trigger.Why.RETURN -> t.topic == Trigger.Topic.PLAYING_NOW
        Trigger.Why.CHIP -> false
        Trigger.Why.CHANGE -> t.topic == null || t.topic == Trigger.Topic.ENGINE || t.topic == Trigger.Topic.EXCLUSION || t.topic == Trigger.Topic.GRAPH
    }

    /** Discover: at each load, and a change of the graph, of its switch or of ListenBrainz's picks. */
    private fun discoverAnswers(t: Trigger): Boolean = when (t.why) {
        Trigger.Why.START, Trigger.Why.PULL -> true
        Trigger.Why.CHANGE -> t.topic == null || t.topic == Trigger.Topic.GRAPH || t.topic == Trigger.Topic.DISCOVER
        Trigger.Why.RETURN, Trigger.Why.CHIP -> false
    }

    // ---- What each shelf asks.

    private fun ytShelf(input: ShelfInput): YtShelf? {
        val feed = input[HomeKeys.FEED] ?: return null
        val lift = feed.lift ?: return null
        val extras = feed.page.sections.filter { it !== lift.section && QuickPicksShelf.lendsSongs(it) }.flatMap { it.items.filterIsInstance<SongItem>() }
        return YouTubeRow.pool(lift.section.items.filterIsInstance<SongItem>(), extras, sources.relatedSoFar())
    }

    /** Quick picks from its source, as today's load put it together (load, rankPools, draftCompareRow). */
    private suspend fun quickPicks(input: ShelfInput): QuickPicksRow = when (source) {
        QuickPicksSource.ENGINE, QuickPicksSource.COMPARE -> {
            val engine = sources.engineRow(fresh = input.trigger.fresh)
            val discover = sources.discoverChip()
            // Your library's picks only where they can stand in (QuickPicksRules.engineFallback): the engine with no row,
            // outside Discover. Asked before the build, they were read at every load and thrown away.
            val library = if (QuickPicksRules.libraryStandsIn(engine.songs, discover)) sources.libraryPicks() else emptyList()
            val (pool, fallback) = QuickPicksRules.engineFallback(engine.songs, library, discover)
            val compare = source == QuickPicksSource.COMPARE
            when (fallback) {
                // Try both: the engine's half and the other source's, drafted once YouTube's shelf is in or failed.
                0 -> if (compare) {
                    val shelf = input.await(HomeKeys.YT_SHELF)
                    val (other, team) = sources.tryBothOther(shelf?.pool?.take(TryBoth.OTHER_HALF), engine.build)
                    val draft = TryBoth.draft(engine.songs, other, team)
                    QuickPicksRow(yt = null, local = draft.songs, engineFallback = 0, build = engine.build, teams = draft.teams, shelfWanted = true)
                } else {
                    // The engine's own row, in the order it was built in: never ranked again.
                    QuickPicksRow(yt = null, local = pool, engineFallback = 0, build = engine.build)
                }
                1 -> QuickPicksRow(yt = null, local = sources.ranked(pool, null).first, engineFallback = 1, shelfWanted = compare)
                else -> {
                    val shelf = input.await(HomeKeys.YT_SHELF)
                    val (local, yt) = sources.ranked(pool, shelf)
                    QuickPicksRow(yt = yt, local = local, engineFallback = 2, shelfWanted = true)
                }
            }
        }
        QuickPicksSource.YOUTUBE -> {
            sources.shadowBuild()
            val library = sources.libraryPicks()
            // Signed out, or the feed without the shelf or failed: the library's row, as today.
            val shelf = input.await(HomeKeys.YT_SHELF)
            val (local, yt) = sources.ranked(library, shelf)
            QuickPicksRow(yt = yt, local = local, engineFallback = 0, shelfWanted = true)
        }
        // Your library, and the row turned off, which still takes its songs from the rows below, as today.
        QuickPicksSource.LIBRARY, QuickPicksSource.OFF -> {
            sources.shadowBuild()
            QuickPicksRow(yt = null, local = sources.ranked(sources.libraryPicks(), null).first, engineFallback = 0)
        }
    }

    /** A pull's songs related to the shelf, once the row is in and only when the shelf is the row's (PULL_ROW_FIRST). */
    private suspend fun related(input: ShelfInput) {
        if (input.trigger.why != Trigger.Why.PULL || sources.blocked()) return
        val shelf = input[HomeKeys.YT_SHELF] ?: return
        if (input.await(HomeKeys.QUICK_PICKS)?.shelfWanted != true) return
        sources.fetchRelated(shelf)
    }

    private suspend fun feedRows(input: ShelfInput): FeedRows {
        val feed = input[HomeKeys.FEED]
        val params = input.trigger.chip
        if (input.trigger.why == Trigger.Why.CHIP && params != null) {
            // The chips stay the feed's own, so the one tapped stays in its place.
            val page = sources.chipPage(params)
            return FeedRows(page.copy(chips = feed?.page?.chips ?: page.chips), lift = null, chip = true)
        }
        if (feed == null) {
            // A chip let go with no feed in (a start that stayed on the phone): no rows, as before it was tapped. Otherwise
            // a feed that failed leaves the rows as they are.
            if (input.trigger.why == Trigger.Why.CHIP) return FeedRows(HomePage(chips = null, sections = emptyList()), lift = null, chip = false)
            throw NotAnswered("no feed")
        }
        return FeedRows(feed.page, feed.lift, chip = false)
    }

    companion object {
        /** The shelves whose loading the pull's circle follows, for a trigger that turns it. */
        val ON_SCREEN: Set<ShelfKey<*>> = setOf(HomeKeys.QUICK_PICKS)

        /**
         * Whether [trigger] turns the circle until Quick picks is in, whatever is on screen: a pull, a change that asks
         * Quick picks again. A start turns it only over an empty row ([startTurnsCircle]); a return, a mood chip and
         * Discover's own changes come by quietly, as they did.
         */
        fun turnsCircle(trigger: Trigger): Boolean = when (trigger.why) {
            Trigger.Why.PULL -> true
            Trigger.Why.CHANGE -> trigger.topic != Trigger.Topic.DISCOVER
            Trigger.Why.START, Trigger.Why.RETURN, Trigger.Why.CHIP -> false
        }

        /** Whether [trigger] may turn the circle, depending on what Quick picks shows: a start that goes to YouTube. */
        fun mayTurnCircle(trigger: Trigger): Boolean = trigger.why == Trigger.Why.START && trigger.topic != Trigger.Topic.AS_LEFT

        /**
         * Whether a start turns the circle, once every kept copy is read: only while Quick picks has nothing to show and
         * is loading. A row on screen, the one kept from the last visit, is not covered by a circle at open: nothing the
         * listener asked for is loading, and a circle there read as Home refreshing by itself (12 Dec 2026).
         */
        fun startTurnsCircle(trigger: Trigger, picks: ShelfState<QuickPicksRow>): Boolean =
            mayTurnCircle(trigger) && picks.shown == null && picks.loading

        /**
         * Whether [trigger] is a load, which takes the just-played list again and asks ListenBrainz for what is due, as
         * today's load did; a return and a chip tidy against the list taken last.
         */
        fun loads(trigger: Trigger): Boolean = when (trigger.why) {
            Trigger.Why.START, Trigger.Why.PULL -> true
            Trigger.Why.CHANGE -> trigger.topic != Trigger.Topic.DISCOVER
            Trigger.Why.RETURN -> trigger.topic == Trigger.Topic.PLAYING_NOW
            Trigger.Why.CHIP -> false
        }

        /**
         * Whether YouTube's shelf is the Quick picks row of [source] at [fallback] (today's ytShelfWanted): then the feed's
         * rows lose it. What a row kept from before this start says of itself (HomeViewModel.keptQuickPicksOf).
         */
        fun shelfWanted(source: QuickPicksSource, fallback: Int): Boolean =
            source == QuickPicksSource.YOUTUBE || source == QuickPicksSource.COMPARE || (source == QuickPicksSource.ENGINE && fallback == 2)

        /** A source Home does not draw: every answer goes in at once, finger or not. */
        private val NOT_DRAWN: (Any?, Any?) -> Boolean = { _, _ -> true }

        private fun List<Song>.ids() = map { it.id }

        /** A card of Keep listening: a song, an album or an artist by its id, so two of different kinds never pass for one. */
        private fun itemKey(item: LocalItem) = "${item::class.simpleName}:${item.id}"

        private fun similarKey(row: SimilarRecommendation) = itemKey(row.title) to row.items.map { it.id }

        /** The feed's rows by their titles and their cards. */
        private fun sectionKeys(page: HomePage) = page.sections.map { it.title to it.items.map { item -> item.id } }
    }

    /**
     * A shelf made of its rules: [sameAs] says when two answers show the same cards ([Shelf.same]), [extendsTo] when one
     * only adds after the other ([Shelf.extends]).
     */
    private class Of<T>(
        override val key: ShelfKey<T>,
        override val dependsOn: Set<ShelfKey<*>> = emptySet(),
        override val waitsOn: Set<ShelfKey<*>> = emptySet(),
        private val answersTo: (Trigger) -> Boolean,
        private val keptCopy: (suspend () -> T?)? = null,
        private val keepIt: (suspend (T) -> Unit)? = null,
        private val sameAs: (T, T) -> Boolean,
        private val extendsTo: (T, T) -> Boolean = { _, _ -> false },
        private val get: suspend (ShelfInput) -> T,
    ) : Shelf<T> {
        override suspend fun kept(): T? = keptCopy?.invoke()
        override suspend fun fetch(input: ShelfInput): T = get(input)
        override fun answers(trigger: Trigger): Boolean = answersTo(trigger)
        override fun same(a: T, b: T): Boolean = sameAs(a, b)
        override fun extends(shown: T, next: T): Boolean = extendsTo(shown, next)
        override suspend fun keep(shown: T) {
            keepIt?.invoke(shown)
        }
    }
}

/** Quick picks' rules shared by today's load and the runner's shelf. */
object QuickPicksRules {
    /**
     * With the engine as the source: its row, else the library's (fallback 1) when it holds a row's worth, else YouTube's
     * shelf (2). Under Discover nothing stands in: the library's row and YouTube's shelf are songs heard, so a Discover
     * row with nothing yet stays empty, the chips above it to leave by.
     */
    /** Whether the library's songs can stand in for the engine's row, which [engineFallback] reads them for: none, outside Discover. */
    fun libraryStandsIn(engine: List<Song>, discover: Boolean): Boolean = engine.isEmpty() && !discover

    fun engineFallback(engine: List<Song>, library: List<Song>, discover: Boolean, minCards: Int = EngineParams.DEFAULT.minCards): Pair<List<Song>, Int> =
        engine.ifEmpty { if (discover) emptyList() else library } to when {
            engine.isNotEmpty() || discover -> 0
            library.size >= minCards -> 1
            else -> 2
        }
}

/** YouTube's row's pool, shared by today's load (ytRowPool) and the runner's shelf. */
object YouTubeRow {
    /** Tier by tier, no song twice: the shelf's own songs (0), the feed's other song shelves' (1), the related ones (2). */
    fun pool(shelf: Collection<SongItem>, extras: Collection<SongItem>, related: Collection<SongItem>): YtShelf {
        val seen = HashSet<String>()
        val out = ArrayList<SongItem>()
        val tier = HashMap<String, Int>()
        fun add(items: Collection<SongItem>, n: Int) = items.forEach { if (seen.add(it.id)) { out += it; tier[it.id] = n } }
        add(shelf, 0); add(extras, 1); add(related, 2)
        return YtShelf(out, tier, shelf.toList())
    }
}

/** Try both's draft, shared by today's load (draftCompareRow) and the runner's shelf. */
object TryBoth {
    /** How many of the other source's songs Try both drafts from: forty, the first of YouTube's pool or of the library's. */
    const val OTHER_HALF = 40

    /** The most cards the drafted row and its pool hold. */
    const val MOST = 60

    class Draft(val songs: List<Song>, val teams: Map<String, Int>)

    /**
     * The engine's cards (team 1) and the other source's ([otherTeam]), drawn alternately by version group, so both are on
     * screen under the same conditions and the ledger can say which get played.
     */
    fun draft(engine: List<Song>, other: List<Song>, otherTeam: Int): Draft {
        val teams = HashMap<String, Int>()
        val taken = HashSet<String>()
        val drafted = ArrayList<Song>()
        val a = engine.iterator(); val b = other.iterator()
        fun take(from: Iterator<Song>, team: Int): Boolean {
            while (from.hasNext()) {
                val song = from.next()
                val key = versionKey(song.song.title, song.artists.firstOrNull()?.name)
                if (!taken.add(key)) continue
                teams[song.id] = team; drafted += song; return true
            }
            return false
        }
        var turn = 0
        while (drafted.size < MOST) {
            val got = if (turn % 2 == 0) take(a, 1) else take(b, otherTeam)
            if (!got && !a.hasNext() && !b.hasNext()) break
            turn++
        }
        return Draft(drafted, teams)
    }
}

/** The feed's rows as Home draws them, decided again whenever Quick picks' row changes (today's takeQuickPicks). */
object FeedLift {
    /**
     * YouTube's shelf taken out of the rows when it is Quick picks' row ([shelfWanted]); otherwise left where it is,
     * renamed [renamed] when it carries Quick picks' own title, so two rows never share the heading. A mood chip's page as
     * it came.
     */
    fun rows(rows: FeedRows, shelfWanted: Boolean, renamed: String): HomePage {
        val lift = rows.lift
        if (rows.chip || lift == null) return rows.page
        if (shelfWanted) return rows.page.copy(sections = rows.page.sections - lift.section)
        if (!lift.titled) return rows.page
        return rows.page.copy(sections = rows.page.sections.map { if (it === lift.section) it.copy(title = renamed) else it })
    }
}
