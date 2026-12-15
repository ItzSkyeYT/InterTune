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
import com.dd3boh.outertune.engine.Lane
import com.dd3boh.outertune.engine.LeanRow
import com.dd3boh.outertune.engine.PlayedSong
import com.dd3boh.outertune.engine.TidyPass
import com.dd3boh.outertune.engine.versionKey
import com.dd3boh.outertune.listenbrainz.LbRecs
import com.dd3boh.outertune.models.AiFilter
import com.dd3boh.outertune.models.ContentFilter
import com.dd3boh.outertune.models.SimilarRecommendation
import com.dd3boh.outertune.viewmodels.ytRowOnScreenFor
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.models.YTItem
import com.zionhuang.innertube.pages.HomePage

/*
 * Home's rows tidied by today's rules, one row at a time (engine/Tidy.kt): nothing just played in Quick picks and
 * Discover, no song twice down the page, no version beside its original, the bans, the switches under Library and content
 * and the AI filter. Without Unreleased.HOME_PIPELINE, HomeViewModel.tidyRowsNow runs these rows in screen order with one
 * pass; with it, Home's runner tidies one shelf at a time against what the rows above it show and took (HomeRowsTidy),
 * step 3 of HOME-PATHS.md's "one pipeline" (experiments/features/speed-1203/STEP3.md). One copy of the rules for both.
 */

/**
 * The rules every row of Home is tidied by, read once for a pass: [on] the tidy pass's switch (TidyHomeRowsKey; off,
 * each row is only filtered and takes nothing from the others), the switches that hide songs ([hidden]), the AI filter,
 * the just-played list, the songs and artists turned down, and the songs gone from YouTube ([goneIds], left out by their
 * id alone: as a ban they would take the upload that could stand in for them too).
 */
class HomeTidy(
    val on: Boolean,
    val hidden: ContentFilter,
    val ai: AiFilter,
    private val played: Collection<PlayedSong> = emptyList(),
    private val bannedSongs: Collection<PlayedSong> = emptyList(),
    private val bannedArtists: Set<String> = emptySet(),
    private val goneIds: Set<String> = emptySet(),
) {
    /** A pass down the rows: what one row keeps, no row after it shows. */
    fun pass(): TidyPass = TidyPass(played, bannedSongs, bannedArtists)

    /** Quick picks' two lists: YouTube's ([yt]) and the library's or the engine's ([local]), whichever is drawn tidied. */
    class Picks(val yt: List<SongItem>?, val local: List<Song>)

    /**
     * Quick picks from [pool] (the library's, the engine's or Try both's) and YouTube's [ytPool], as Home draws them:
     * whichever row is on screen goes first and is fresh (nothing just played), two cards an artist; the other is not shown
     * and takes no song from the rows below. [engine] is the engine's own build behind [pool] when that is the row
     * (its lanes, a lean's lead cards kept in place by LeanRow.compose); [again] its Again lane, which the just-played
     * rule leaves alone.
     */
    fun quickPicks(
        pass: TidyPass,
        source: QuickPicksSource,
        pool: List<Song>,
        ytPool: List<SongItem>?,
        fallback: Int,
        engine: BuiltRow?,
        again: Set<String>,
    ): Picks {
        val local = hidden.blocked.library(pool)
        val ytOff = ytPool?.let(hidden::apply)?.let(ai::recommendations)?.take(ROW)
        if (!on) return Picks(ytOff, ai.recommendedSongs(local).take(ROW))
        if (ytRowOnScreenFor(source, fallback, !ytPool.isNullOrEmpty())) {
            val yt = ytPool?.let { ytRow(pass, it, fresh = true, maxPerArtist = PER_ARTIST).filterIsInstance<SongItem>().take(ROW) }
            // Drawn in its place when the AI filter has left YouTube's row empty, so filtered too.
            return Picks(yt, ai.recommendedSongs(local).take(ROW))
        }
        val laneOf = lanes(engine)
        // The engine's own row under a lean: its lead cards keep their places and the first column through the pass
        // (LeanRow.compose). Never Try both, whose row is a drafted mix.
        val leanRow = engine?.takeIf { source == QuickPicksSource.ENGINE && it.lean.lane != null }
        val lead = leanRow?.lean?.lane ?: return Picks(ytOff, songRow(pass, local, again, fresh = true, maxPerArtist = PER_ARTIST).take(ROW))
        val tidied = songRow(pass, local, again, fresh = true, maxPerArtist = PER_ARTIST,
            capOf = { s -> if (laneOf[s.id] == lead) maxOf(PER_ARTIST, leanRow.leadArtistCap) else PER_ARTIST })
        val cardIds = leanRow.cards.mapTo(HashSet()) { it.songId }
        return Picks(ytOff, LeanRow.compose(local.filter { it.id in cardIds && !ai.hidesInRecommendations(it) }, tidied, lead, ROW, EngineParams.DEFAULT.columns,
            { it.id }, { laneOf[it.id] }, { it.artists.firstOrNull()?.name }))
    }

    /**
     * Discover something new under Quick picks, fresh like it, two cards an artist, ListenBrainz's picks after the
     * engine's own (LbRecs.intoDiscover); null when the row is off ([wanted] false). With the pass off, the engine's songs
     * only, filtered.
     */
    fun discover(pass: TidyPass, songs: List<Song>, listenBrainz: List<Song>, wanted: Boolean, again: Set<String>): List<Song>? {
        val block = hidden.blocked
        if (!on) return ai.recommendedSongs(block.library(songs)).take(ROW).takeIf { wanted }
        return if (wanted) LbRecs.intoDiscover(
            songRow(pass, block.library(songs), again, fresh = true, maxPerArtist = PER_ARTIST),
            songRow(pass, block.library(listenBrainz), again, fresh = true, maxPerArtist = PER_ARTIST),
        ) else null
    }

    /** Forgotten favourites: twenty of its pool; the whole pool it keeps leaves the rows below. */
    fun forgotten(pass: TidyPass, pool: List<Song>, again: Set<String>): List<Song> {
        val kept = hidden.blocked.library(pool)
        return if (!on) ai.recommendedSongs(kept).take(ROW) else songRow(pass, kept, again).take(ROW)
    }

    /** Keep listening: its songs, albums and artists, the songs tidied. */
    fun keepListening(pass: TidyPass, pool: List<LocalItem>): List<LocalItem> {
        val items = hidden.blocked.library(pool)
        if (!on) return items.filterNot { it is Song && ai.hidesInRecommendations(it) }
        return pass.row(
            items.filter { (it as? Song)?.song?.id !in goneIds && (it as? Song)?.let(ai::hidesInRecommendations) != true },
            false, { (it as? Song)?.song?.id }, { (it as? Song)?.song?.title }, { (it as? Song)?.artists?.firstOrNull()?.name },
            { (it as? Song)?.artists?.firstOrNull()?.id },
        )
    }

    /** Similar to: never a row "Similar to" a blocked artist, or a song of theirs, which would show their face. */
    fun similar(pass: TidyPass, pool: List<SimilarRecommendation>?): List<SimilarRecommendation>? {
        val block = hidden.blocked
        return pool?.filterNot { block.hides(it.title) }
            ?.map { it.copy(items = if (on) ytRow(pass, it.items) else ai.recommendations(hidden.apply(it.items))) }
            ?.filter { it.items.isNotEmpty() }
    }

    /** YouTube's feed rows, each tidied; a row left with nothing goes. */
    fun feed(pass: TidyPass, page: HomePage?): HomePage? {
        if (!on) return page?.let(hidden::home)?.let(ai::home)
        return page?.let { p -> p.copy(sections = p.sections.map { it.copy(items = ytRow(pass, it.items)) }.filter { it.items.isNotEmpty() }) }
    }

    /** What a row shown from before this start takes from the rows below it: the versions of its own songs. */
    fun shown(pass: TidyPass, songs: List<Song>) =
        pass.take(songs.map { versionKey(it.song.title, it.artists.firstOrNull()?.name) })

    /** The same for YouTube's songs; anything not a song takes nothing. */
    fun shownYt(pass: TidyPass, items: List<YTItem>) =
        pass.take(items.filterIsInstance<SongItem>().map { versionKey(it.title, it.artists.firstOrNull()?.name) })

    private fun songRow(
        pass: TidyPass,
        items: List<Song>,
        again: Set<String>,
        fresh: Boolean = false,
        maxPerArtist: Int = Int.MAX_VALUE,
        capOf: ((Song) -> Int)? = null,
    ) = pass.row(
        items.filter { it.song.id !in goneIds && !ai.hidesInRecommendations(it) }, fresh, { it.song.id }, { it.song.title },
        { it.artists.firstOrNull()?.name }, { it.artists.firstOrNull()?.id }, { it.song.id in again }, maxPerArtist, capOf,
    )

    private fun ytRow(pass: TidyPass, items: List<YTItem>, fresh: Boolean = false, maxPerArtist: Int = Int.MAX_VALUE) = pass.row(
        items.filter { (it as? SongItem)?.id !in goneIds && !hidden.hides(it) && !ai.hidesInRecommendations(it) }, fresh,
        { (it as? SongItem)?.id }, { (it as? SongItem)?.title }, { (it as? SongItem)?.artists?.firstOrNull()?.name },
        { (it as? SongItem)?.artists?.firstOrNull()?.id }, { false }, maxPerArtist,
    )

    companion object {
        /** A row's cards on screen. */
        const val ROW = 20

        /**
         * Cards one artist may hold in Quick picks and Discover.
         *
         * Two, because a row of twenty that is half one artist is not a selection, it is a playlist nobody asked for. It
         * is a proxy: the engine reads treatments, not genres, so it cannot know that a run is all phonk. What it can see
         * is that such a run arrives from a handful of artists at once, and capping them breaks it up.
         */
        const val PER_ARTIST = 2

        /** Each card's lane in [engine]'s build, its pool's included. */
        fun lanes(engine: BuiltRow?): Map<String, Lane> = engine?.let { r -> (r.cards + r.pool).associate { it.songId to it.lane } }.orEmpty()

        /**
         * The Again lane of [build]: songs heard well lately and due again, which the just-played rule leaves alone, as that
         * is the whole point of the lane (TidyPass.row).
         */
        fun again(build: BuiltRow?): Set<String> = build?.cards.orEmpty().filter { it.lane == Lane.AGAIN }.mapTo(HashSet()) { it.songId }
    }
}

/**
 * Home's tidy hook on the runner (Unreleased.HOME_PIPELINE, step 3): each shelf's answer tidied on its own, against what
 * the rows above it show and took, by the rules [rules] reads (HomeViewModel keeps them until something they read
 * changes). Quick picks is tidied with the engine's build that came with its pool ([QuickPicksRow.build]), never one made
 * since; the rows below it with the build of the Quick picks row on screen. The sources Home does not draw, Your
 * playlists and Explore come as they are.
 */
class HomeRowsTidy(
    private val source: QuickPicksSource,
    private val rules: suspend () -> HomeTidy,
    private val discoverWanted: () -> Boolean,
    /** What YouTube's shelf is called among the feed's rows when it carries Quick picks' own title (R.string.youtube_picks). */
    private val renamed: String,
) : ShelfTidy {
    override suspend fun <T> tidy(key: ShelfKey<T>, answer: T, above: Above): T = tidyTaking(key, answer, above).shown

    override fun tidiesBelow(key: ShelfKey<*>): Boolean = key in READ_BELOW

    @Suppress("UNCHECKED_CAST")
    override suspend fun <T> tidyTaking(key: ShelfKey<T>, answer: T, above: Above): Tidied<T> {
        val shelf: ShelfKey<*> = key
        if (shelf !in TIDIED) return Tidied(answer)
        val t = rules()
        val pass = t.pass()
        // Today's one pass, in screen order: each row above has taken what it kept.
        if (t.on) for (k in above.keys) if (k in TIDIED) takenAbove(t, pass, k, above)
        val before = if (t.on) HashSet(pass.taken) else emptySet()
        val shown: Any? = when {
            shelf === HomeKeys.QUICK_PICKS -> quickPicks(t, pass, answer as QuickPicksRow)
            shelf === HomeKeys.DISCOVER -> DiscoverPools(
                t.discover(pass, (answer as DiscoverPools).songs, answer.listenBrainz, discoverWanted(), againAbove(above)).orEmpty(),
                emptyList(),
            )
            shelf === HomeKeys.FORGOTTEN -> t.forgotten(pass, answer as List<Song>, againAbove(above))
            shelf === HomeKeys.KEEP_LISTENING -> t.keepListening(pass, answer as List<LocalItem>)
            shelf === HomeKeys.SIMILAR -> t.similar(pass, answer as List<SimilarRecommendation>).orEmpty()
            else -> feedRows(t, pass, answer as FeedRows, above)
        }
        return Tidied(shown as T, if (t.on) pass.taken - before else emptySet<String>())
    }

    /** Quick picks as the screen draws it: YouTube's row when it is the one on screen, else null and [QuickPicksRow.local]. */
    private fun quickPicks(t: HomeTidy, pass: TidyPass, row: QuickPicksRow): QuickPicksRow {
        val engineRow = row.build?.row?.takeIf { (source == QuickPicksSource.ENGINE || source == QuickPicksSource.COMPARE) && row.engineFallback == 0 }
        val picks = t.quickPicks(pass, source, row.local, row.yt, row.engineFallback, engineRow, HomeTidy.again(row.build?.row))
        // As the screen tells them apart (HomeScreen's liveShownSource): YouTube's row when it is the one drawn.
        val ytShown = ytRowOnScreenFor(source, row.engineFallback, !picks.yt.isNullOrEmpty())
        return row.copy(
            yt = picks.yt?.takeIf { ytShown },
            local = picks.local,
            shownSource = when {
                ytShown -> 1
                source == QuickPicksSource.COMPARE && row.engineFallback == 0 -> 3
                source == QuickPicksSource.ENGINE && row.engineFallback == 0 -> 2
                else -> 0
            },
        )
    }

    /** The feed's rows, YouTube's shelf lifted out when it is the Quick picks row on screen, renamed when it stays. */
    private fun feedRows(t: HomeTidy, pass: TidyPass, rows: FeedRows, above: Above): FeedRows {
        val wanted = above[HomeKeys.QUICK_PICKS]?.shelfWanted ?: (source == QuickPicksSource.YOUTUBE || source == QuickPicksSource.COMPARE)
        return FeedRows(t.feed(pass, FeedLift.rows(rows, wanted, renamed)) ?: rows.page, rows.lift, rows.chip)
    }

    /** What [key]'s row above took, or for a row from before this start, what it shows. */
    @Suppress("UNCHECKED_CAST")
    private fun takenAbove(t: HomeTidy, pass: TidyPass, key: ShelfKey<*>, above: Above) {
        (above.taken(key) as? Set<String>)?.let { pass.take(it); return }
        when (val shown = above[key]) {
            is QuickPicksRow -> shown.yt?.let { t.shownYt(pass, it) } ?: t.shown(pass, shown.local)
            is DiscoverPools -> t.shown(pass, shown.songs)
            is List<*> -> {
                t.shown(pass, shown.filterIsInstance<Song>())
                t.shownYt(pass, shown.filterIsInstance<SimilarRecommendation>().flatMap { it.items })
            }
            else -> Unit
        }
    }

    /** The Again lane of the build behind the Quick picks row on screen, as today's pass read the engine's last build. */
    private fun againAbove(above: Above): Set<String> = HomeTidy.again(above[HomeKeys.QUICK_PICKS]?.build?.row)

    companion object {
        /** The shelves tidied, top to bottom: the rows of songs. */
        val TIDIED: Set<ShelfKey<*>> = setOf(
            HomeKeys.QUICK_PICKS, HomeKeys.DISCOVER, HomeKeys.FORGOTTEN, HomeKeys.KEEP_LISTENING, HomeKeys.SIMILAR, HomeKeys.FEED_ROWS,
        )

        /** The rows whose songs the rows below them must not show again; the feed's rows are the last tidied. */
        val READ_BELOW: Set<ShelfKey<*>> = TIDIED - HomeKeys.FEED_ROWS
    }
}
