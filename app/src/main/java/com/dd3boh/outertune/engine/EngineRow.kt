/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.recs.RecentReferrers
import kotlin.math.ln
import kotlin.math.ceil
import kotlin.random.Random

/**
 * The session actually under way, by recency alone: the session id of the most recent listen in
 * the log, an open row (already given endedAt = now by the loader, but its startedAt is real)
 * included, whatever its engagement or whether its song has a resolvable artist. Unlike
 * [LibraryStats.latestSessionId], which only names a session once it has produced a good,
 * artist-credited listen, this always finds the session in progress, so a session made so far of
 * nothing but skips is still recognised as current.
 */
internal fun currentSessionId(listens: List<ListenRow>): Long = listens.maxByOrNull { it.startedAt }?.sessionId ?: -1L

/**
 * One build of the Quick picks row: fold the log, pick the seeds, gather four lanes of candidates,
 * score each, fill the row under the shared rules, and keep the survivors as the pool that
 * replaces a card the listener plays before the next build.
 */
object EngineRow {
    /**
     * Scores a list that came from somewhere else (YouTube's shelf, the classic query) with the
     * same features and weights the engine row uses, so "Rank with your listening" means one
     * thing everywhere. Songs the database has never seen score on novelty alone and keep their
     * source's order among themselves.
     */
    fun rank(
        input: EngineInput,
        ids: List<String>,
        weights: Weights = Weights.PRIORS,
        p: EngineParams = EngineParams.DEFAULT,
        random: Random = Random.Default,
    ): Map<String, Double> {
        if (ids.isEmpty()) return emptyMap()
        val stats = LibraryStats(input, p)
        val groups = VersionGroups(input.songs.values, input.versionLinks)
        val referrersAll = HashMap<String, MutableList<String>>()
        for (e in input.edges) referrersAll.getOrPut(e.songId) { ArrayList() }.add(e.seedId)
        val seeds = SeedSampler(input, stats, Features.Context(stats, groups, input, referrersAll, p), p, random).sample().toHashSet()
        val referrers = HashMap<String, MutableList<String>>()
        for (e in input.edges) if (e.seedId in seeds) referrers.getOrPut(e.songId) { ArrayList() }.add(e.seedId)
        val ctx = Features.Context(stats, groups, input, referrers, p)
        return ids.associateWith { Scorer.z(Features.of(it, ctx), weights) }
    }

    /**
     * The ids in an order drawn without replacement in proportion to exp(z / T): strong songs
     * near the top on average, a different order each time, so a refresh of a ranked row is a
     * refresh. Songs with no score keep their source's order at the end.
     */
    fun rankSampled(
        input: EngineInput,
        ids: List<String>,
        weights: Weights = Weights.PRIORS,
        p: EngineParams = EngineParams.DEFAULT,
        random: Random = Random.Default,
    ): List<String> {
        val z = rank(input, ids, weights, p, random)
        val remaining = ids.filter { z.containsKey(it) }.toMutableList()
        val out = ArrayList<String>(ids.size)
        while (remaining.isNotEmpty()) {
            val top = remaining.maxOf { z[it]!! }
            val scores = remaining.map { kotlin.math.exp((z[it]!! - top) / p.temperature) }
            var r = random.nextDouble() * scores.sum()
            var chosen = remaining.last()
            for (i in remaining.indices) { r -= scores[i]; if (r <= 0) { chosen = remaining[i]; break } }
            remaining.remove(chosen); out += chosen
        }
        out += ids.filter { !z.containsKey(it) }
        return out
    }

    /**
     * What a build under these settings is shaped like, before any song is looked at: the lean it
     * applies, the lane that leads, how many cards each lane gets, and how many an Auto build
     * would have given each under the same chip and dials, which is the yardstick the lead lane's
     * evidence is weighed against. Pure, so a row restored from the database gets the same
     * quotas the build had.
     */
    class Shape(
        val lean: Lean,
        /** The lean's lane; null under Auto, and wherever a chip sets the lean aside. */
        val lead: Lane?,
        val quotas: Map<Lane, Int>,
        val autoQuotas: Map<Lane, Int>,
        /**
         * Every card a song never heard, by [HeardSet]'s rule: the Discover chip and the Discover
         * something new row. The whole row is the new-to-you lane, related songs never heard fill
         * in where it runs short, and nothing the listener knows comes in at all.
         */
        val onlyNew: Boolean,
        rowSize: Int,
    ) {
        val leadWeight: Double = lead?.let { LeanWeighting.leadWeight(autoQuotas[it] ?: 0, quotas[it] ?: 0, rowSize) } ?: 1.0
    }

    fun shape(
        p: EngineParams = EngineParams.DEFAULT,
        dial: Double = 0.5,
        neverPlayed: Boolean = false,
        chip: Int = ContextChip.AUTO,
        stored: Lean = Lean.AUTO,
        /** Familiar first with the mix learned: the row's new cards (MixShare), the rest the lead lane's. */
        mixNewCards: Int? = null,
    ): Shape {
        val lean = Lean.applied(stored, chip, neverPlayed)
        // Discover is songs never heard, every card: the Discover something new row's rule.
        val onlyNew = neverPlayed || chip == ContextChip.DISCOVER
        // The chip's shape: Favourites nothing new and the lanes turned toward the familiar.
        val chipParams = when (chip) {
            ContextChip.FAVOURITES -> p.copy(exploreBase = 0.0, exploreSpan = 0.0, relatedShare = 0.20, againShare = 0.20, artistShare = 0.30, rediscoverShare = 0.30)
            else -> p
        }
        val autoQuotas = quotas(p.rowSize, dial, onlyNew, chipParams)
        val lead = lean.lane
        // A mood keeps the dial, as under Auto. With the mix learned the places left are the new
        // songs', so none of them go to Rediscover, which has nothing new to give: an empty lane
        // hands its place back to the familiar lead.
        val mix = lean == Lean.FAMILIAR && mixNewCards != null
        val now = if (lead == null) autoQuotas
            else quotas(p.rowSize, dial.coerceIn(0.0, 1.0), false, when {
                mix && p.mixNewFromAll -> p.copy(rediscoverShare = 0.0, artistShare = 0.0, exploreBase = 0.0, exploreSpan = 0.0)
                mix -> p.copy(rediscoverShare = 0.0)
                else -> p
            }, lean, leadCards = if (mix) p.rowSize - mixNewCards!! else p.leanCards)
        return Shape(lean, lead, now, autoQuotas, onlyNew, p.rowSize)
    }

    fun build(
        input: EngineInput,
        weights: Weights = Weights.PRIORS,
        p: EngineParams = EngineParams.DEFAULT,
        /**
         * Adventurousness in [0, 1]; the explore share follows it. The default is the slider's
         * default, the middle, two explore cards of twenty.
         */
        dial: Double = 0.5,
        /**
         * Only songs never heard, the Discover something new row: no play of any length, not
         * liked, saved, in a playlist, downloaded or a local file ([HeardSet]). The Discover chip on
         * [input] asks for the same rule by itself.
         */
        neverPlayed: Boolean = false,
        random: Random = Random.Default,
        /**
         * The share of the similar-song places Last.fm is aimed at, in Both; null draws the row
         * as it always was, which is what YouTube only and Last.fm only do.
         */
        lastFmShare: Double? = null,
        /** The stored Quick picks lean; [Lean.applied] decides whether this build follows it. */
        stored: Lean = Lean.AUTO,
        /** Told what the lanes held before the assembly, for the judges; null, as everywhere in the app, tells nobody. */
        trace: LaneTrace? = null,
    ): BuiltRow {
        val stats = LibraryStats(input, p)
        val groups = VersionGroups(input.songs.values, input.versionLinks)
        val heard = heardOf(input)
        val share = if (p.mixLearned && stored == Lean.FAMILIAR) MixShare.of(input, groups, p) else null
        val mixNew = share?.let { MixShare.newCards(it, p) }
        val shape = shape(p, dial, neverPlayed, input.chip, stored, mixNew)
        // No lean to follow: the ordinary row, from the caller's dice as they come.
        if (shape.lean == Lean.AUTO) return checkNotNull(row(input, stats, groups, heard, weights, p, shape, random, lastFmShare, trace))

        // A lean never leaves the listener with less than Auto would. When its lane has nothing to
        // give, the row is Auto's, whole: built from the same dice, so it is the very row a build
        // with no lean would have been, and the heading's "the usual mix for now" is true. When the
        // leaned row comes out too short to be shown and Auto's does not, Auto's is the row as well.
        // A leaned row long enough to show stands, even where Auto's would have been longer.
        val dice = RememberedDice(random)
        val leaned = row(input, stats, groups, heard, weights, p, shape, dice, lastFmShare, trace)
        if (leaned != null && leaned.cards.size >= p.minCards) return if (share != null && leaned.lean == Lean.FAMILIAR) leaned.copy(mixShare = share) else leaned
        val auto = checkNotNull(row(input, stats, groups, heard, weights, p, shape(p, dial, neverPlayed, input.chip), dice.again(), lastFmShare, trace))
        return when {
            leaned == null -> auto.copy(gaveWay = LeanGaveWay(shape.lean, nothing = true))
            auto.cards.size >= p.minCards -> auto.copy(gaveWay = LeanGaveWay(shape.lean, nothing = leaned.cards.isEmpty()))
            else -> leaned
        }
    }

    /** The lanes whose songs may be new to the listener: where step 4's lift ([EngineParams.newRecent]) applies. */
    private val NEW_SONG_LANES = setOf(Lane.RELATED, Lane.ARTIST, Lane.EXPLORE)

    /**
     * What a build's lanes held just before the assembly, each lane's candidates in the order the assembly reads them,
     * with the build's seeds: for the judges' look at why a song was placed or not (the 0.14 engine's step 4). A build
     * whose lean gives way builds twice and tells both.
     */
    fun interface LaneTrace {
        fun lanes(seeds: List<String>, lanes: Map<Lane, List<Candidate>>)
    }

    /**
     * The fewest cards Quick picks shows the engine's row with. Under Discover, any: the row is
     * songs never heard or nothing, and the library's row or YouTube's shelf, which stand in for a
     * short row anywhere else, are songs heard. Otherwise [EngineParams.minCards].
     */
    fun fewestShown(chip: Int, p: EngineParams = EngineParams.DEFAULT): Int = if (chip == ContextChip.DISCOVER) 1 else p.minCards

    /**
     * Every song the listener knows: the set the database gave this build ([EngineInput.known]),
     * and what the engine's own input says, any listen, a like, the library, a download or a local
     * file, so a build given no set from the database keeps to the rule all the same, playlists
     * aside. A listen whose song the table no longer holds is known by its id.
     */
    internal fun heardOf(input: EngineInput): HeardSet {
        val listened = HashSet<String>()
        for (l in input.listens) listened += l.songId
        val more = ArrayList<KnownSong>()
        for (s in input.songs.values) if (s.liked || s.inLibrary || s.isLocal || s.downloaded || s.id in listened) more += KnownSong(s.id, s.title, s.artistName)
        for (id in listened) if (id !in input.songs) more += KnownSong(id, null, null)
        return input.known.plus(more)
    }

    /**
     * Dice that remember every throw, so that a second row can be built from the very same ones.
     * The engine only ever asks its dice for a double.
     */
    private class RememberedDice(private val from: Random, private val first: List<Double> = emptyList()) : Random() {
        private val thrown = ArrayList<Double>()
        private var at = 0
        override fun nextBits(bitCount: Int): Int = from.nextBits(bitCount)
        override fun nextDouble(): Double = (if (at < first.size) first[at++] else from.nextDouble()).also { thrown += it }

        /** The throws so far once more from the first, and then on from where the dice stand. */
        fun again() = RememberedDice(from, thrown.toList())
    }

    /**
     * The row for one [shape]. Null when the shape has a lead lane and that lane has no song to
     * give, which is found out before anything is placed; never null for a shape with no lead lane.
     */
    private fun row(
        input: EngineInput,
        stats: LibraryStats,
        groups: VersionGroups,
        heard: HeardSet,
        weights: Weights,
        p: EngineParams,
        shape: Shape,
        random: Random,
        lastFmShare: Double?,
        trace: LaneTrace?,
    ): BuiltRow? {
        val day = 86_400_000.0
        val lean = shape.lean

        // Referrers first, since seeds are scored with the same features as everything else.
        val edgesBySeed = input.edges.groupBy { it.seedId }
        val referrersAll = HashMap<String, MutableList<String>>()
        for (e in input.edges) referrersAll.getOrPut(e.songId) { ArrayList() }.add(e.seedId)
        val ctxAll = Features.Context(stats, groups, input, referrersAll, p)
        val sampler = SeedSampler(input, stats, ctxAll, p, random, lean)
        val seeds = sampler.sample()
        val nowSeeds: Set<String> = sampler.nowSeeds
        val seedSet = seeds.toHashSet()
        val lightlyPlayed = stats.songs.entries.filter { it.value.goodListens in 1..2 }.map { it.key }

        // Which lists proposed each related and explore candidate. A seed with lists from both
        // sources is where the two compete for the same places, which is the only kind of card
        // that says anything about which one the listener prefers. In YouTube only and Last.fm
        // only no seed has both, so no card is ever marked contested.
        val listsOf = HashMap<String, Int>()
        for (e in input.edges) listsOf[e.seedId] = (listsOf[e.seedId] ?: 0) or (e.sources and Provenance.LISTS)
        fun proposedBy(from: Iterable<String>): Map<String, Int> {
            val out = HashMap<String, Int>()
            for (s in from) {
                val c = if (Provenance.both(listsOf[s] ?: 0)) Provenance.CONTESTED else 0
                for (e in edgesBySeed[s].orEmpty()) out[e.songId] = (out[e.songId] ?: 0) or (e.sources and Provenance.LISTS) or c
            }
            return out
        }
        val relatedBits = proposedBy(seeds)
        val exploreBits = proposedBy(seeds + lightlyPlayed)

        // What no card may share a group with: a seed, anything started this session, anything
        // heard well in the last few hours. Beyond those hours a song heard well is what the
        // Again lane is for: what the listener comes back to, with satiation as the brake.
        val excludedGroups = HashSet<String>()
        // Seeds are a listener's strongest songs, and under Familiar first they are what the row
        // is for: barred, they were the picks no row could hold (11% of next picks on one history).
        if (lean != Lean.FAMILIAR) seeds.forEach { excludedGroups += groups.groupOf(it) }
        val justPlayedCut = input.now - p.engineFreshHours * 3_600_000.0
        val session = currentSessionId(input.listens)
        for (l in input.listens) {
            if (l.sessionId == session && input.now - l.endedAt <= p.sessionGapMs) { excludedGroups += groups.groupOf(l.songId); continue }
            if (l.startedAt >= justPlayedCut) {
                val liked = input.songs[l.songId]?.likedAt?.takeIf { l.songId !in stats.bulkLikeSongIds }
                if (Signals.engagement(l, liked, p) >= p.justPlayedEngagement) excludedGroups += groups.groupOf(l.songId)
            }
        }
        // The rules every surface shares, the candidate pool's door (bans by song, by its title and
        // artist, and by artist; songs that cannot play), then this build's own exclusions above.
        val door = PoolDoor(input)
        val bannedArtists = door.bannedArtists
        fun keyOf(s: SongRow): String = door.keyOf(s)

        fun eligible(id: String): Boolean = door.keeps(id) && groups.groupOf(id) !in excludedGroups

        /** Never heard, by [HeardSet]'s rule: no play at all, not liked, saved, in a playlist, downloaded or a local file, nor another upload of one. */
        fun neverHeard(id: String): Boolean {
            val s = input.songs[id] ?: return false
            return !heard.knowsKey(id, keyOf(s))
        }

        // Referrers restricted to this build's seeds, which is what x_seed means.
        val referrers = HashMap<String, MutableList<String>>()
        for (seed in seeds) for (e in edgesBySeed[seed].orEmpty()) referrers.getOrPut(e.songId) { ArrayList() }.add(seed)
        val ctx = Features.Context(stats, groups, input, referrers, p)
        val cache = HashMap<String, DoubleArray>()
        fun x(id: String) = cache.getOrPut(id) { Features.of(id, ctx) }

        // The 0.14 engine's step 4, on in the new Auto (NewAuto): how many songs heard well since each song heard well was
        // last heard, for the lift a new song gets from the recent songs whose related lists name it. With newRecent at 0,
        // as for every other row, nothing is worked out and every score is as it was.
        val heardSince: Map<String, Int> = if (p.newRecent == 0.0) emptyMap() else RecentReferrers.since(
            input.listens.filter { l ->
                l.learn && Signals.engagement(l, input.songs[l.songId]?.likedAt?.takeIf { l.songId !in stats.bulkLikeSongIds }, p) >= p.justPlayedEngagement
            }.sortedByDescending { it.startedAt }.map { it.songId }
        )
        // Track A (STEP-EMB.md), in trial arms only: how close each song is to the last songs heard, by song vectors, when
        // the input has them and a parameter asks for it. Off, nothing is read and every score is as it was.
        val closeness = input.closeness?.takeIf { p.embNew != 0.0 || p.embFamiliar != 0.0 || p.embCards > 0 }
        fun score(id: String, lane: Lane, f: DoubleArray): Double {
            val z = Scorer.z(f, weights)
            if (lane !in NEW_SONG_LANES || f[Features.NOVEL] < 0.5) return z
            var s = z
            if (p.newRecent != 0.0) s += p.newRecent * RecentReferrers.vote(referrersAll[id].orEmpty(), heardSince)
            if (p.embNew != 0.0 && closeness != null) s += p.embNew * (closeness.of(id) ?: 0.0)
            return s
        }

        fun candidate(id: String, lane: Lane): Candidate? {
            if (!eligible(id)) return null
            val f = x(id)
            // Under Playing now a related card names a seed from the session under way, which is
            // what its caption says and what the per-seed cap counts.
            val refs = referrers[id].orEmpty().let { r -> if (lean == Lean.SIMILAR && lane == Lane.RELATED) r.filter { it in nowSeeds } else r }
            val seed = refs.maxByOrNull { stats.seedWeight(it) }
            val sources = when (lane) {
                Lane.RELATED -> relatedBits[id] ?: 0
                Lane.EXPLORE -> exploreBits[id] ?: 0
                else -> 0
            }
            return Candidate(id, lane, f, score(id, lane, f), seed, input.songs[id]?.artistId, groups.groupOf(id), sources)
        }

        // Related: the seeds' candidates, distinct. Under Playing now only what the session under
        // way refers is related, since that is the promise.
        val relatedIds = if (lean == Lean.SIMILAR) referrers.filterValues { r -> r.any { it in nowSeeds } }.keys else referrers.keys
        // Track A's source (trial arms only): the songs new to the listener closest to the last songs heard, beside the
        // seeds' lists, after them in the order the lane sorts from.
        val nearIds = if (closeness == null || p.embCards <= 0 || lean == Lean.SIMILAR) emptyList()
            else closeness.nearest(p.embCards) { id -> id !in referrers && eligible(id) && groups.groupOf(id) !in ctx.heardWellGroups }
        val related = (if (nearIds.isEmpty()) relatedIds else relatedIds + nearIds).mapNotNull { candidate(it, Lane.RELATED) }.sortedByDescending { it.z }

        // Artist: the strongest artists, sampled by the square root of their strength, then their
        // library, liked or cached songs not heard for a while. Under Your artists only artists
        // the listener keeps coming back to: heard well in several sessions on more than one day
        // inside the context window, so one night of a single album does not make one.
        val returning: Set<String>? = if (lean == Lean.ARTIST) returningArtists(input, stats, p) else null
        val artistPool = stats.artists.entries.filter { it.value.strength > 0 && it.key !in bannedArtists && (returning == null || it.key in returning) }
            .sortedByDescending { it.value.strength }.take(p.artistLaneArtists)
            .associate { it.key to LibraryStats.sqrtWeight(it.value.strength) }.toMutableMap()
        val sampledArtists = ArrayList<String>()
        while (artistPool.isNotEmpty()) {
            val total = artistPool.values.sum(); var r = random.nextDouble() * total
            var chosen = artistPool.keys.first()
            for ((id, w) in artistPool) { r -= w; if (r <= 0) { chosen = id; break } }
            artistPool.remove(chosen); sampledArtists += chosen
        }
        val artistRank = sampledArtists.withIndex().associate { it.value to it.index }
        val quietCut = input.now - p.artistLaneQuietDays * day
        // Every song the table holds by the lane's artists, heard or not, under every lean. A clause
        // stood here that kept other leans to library and liked songs, followed by "|| true", which
        // had already set it aside; the code now says what the lane does. Unplayed songs of these
        // artists were played from their cards about twice as often as the explore lane's on one
        // real history (16 Oct 2026), so the wider source is kept.
        val artistLane = input.songs.values
            .filter { it.artistId != null && it.artistId in artistRank }
            .filter { (stats.songs[it.id]?.lastStartedAt ?: 0L) < quietCut }
            .mapNotNull { candidate(it.id, Lane.ARTIST) }
            .sortedWith(compareByDescending<Candidate> { it.z }.thenBy { artistRank[it.artistId] ?: Int.MAX_VALUE })
        // Someone who keeps coming back to only a few artists still gets the lean's cards: up to
        // [EngineParams.leanLeadArtistCapMax] apiece instead of two, still one an artist a column.
        val leadArtistCap = if (lean != Lean.ARTIST || shape.lead == null) p.maxPerArtist else leadArtistCap(artistLane.mapNotNullTo(HashSet()) { it.artistId }.size, p)

        // Again: heard well inside the window but not inside the fresh hours, strongest first.
        // Under Familiar first: every song heard well, at any age, outside the fresh hours, in the
        // order of the steeper recency score, which also stands in for the score the assembly
        // samples the lane's second half by (its log, as ACT-R's activation is a log).
        val againCut = input.now - p.againWindowDays * day
        val again = if (lean == Lean.FAMILIAR) {
            // With the ranker on, its score orders the lane and stands in for the sampling score too.
            val ranked = if (p.familiarRanker) FamiliarRanker.scores(input, p) else null
            // A card shown and passed over comes back lower, as everywhere else in the engine: the
            // penalty at its learned weight joins the order's own score. Without it a favourite
            // scrolled past held its place on every refresh; no replay can show that, having no
            // cards passed over in it.
            val passedOver = weights[Features.names[Features.IMP]]
            // Track A (trial arms only): a familiar song gains embFamiliar times its closeness to the last songs heard; a song
            // outside the ranker's pool keeps its place at the very end.
            val near = closeness?.takeIf { p.embFamiliar != 0.0 }
            fun lifted(id: String, z: Double): Double = if (near == null) z else z + p.embFamiliar * (near.of(id) ?: 0.0)
            stats.songs.entries
                .filter { it.value.goodListens > 0 && it.value.lastGoodAt <= justPlayedCut && it.value.familiarScore > 0 }
                .map { e -> e to (if (ranked != null) ranked[e.key]?.let { lifted(e.key, it) } ?: -1e9 else lifted(e.key, ln(e.value.familiarScore))) }
                .sortedByDescending { it.second }.take(200)
                .mapNotNull { (e, z) ->
                    candidate(e.key, Lane.AGAIN)?.let { c -> Candidate(c.songId, c.lane, c.x, z + passedOver * c.x[Features.IMP], c.seedId, c.artistId, c.group, c.sources) }
                }
                .sortedByDescending { it.z }
        } else stats.songs.entries
            .filter { it.value.lastGoodAt in againCut.toLong()..(justPlayedCut.toLong()) }
            .sortedByDescending { it.value.activation }.take(200)
            .mapNotNull { candidate(it.key, Lane.AGAIN) }
            .sortedByDescending { it.z }

        // Rediscover: dormant songs with something left in them, the strongest two hundred by old
        // activation. Under Forgotten the dormancy is checked before the two hundred are taken,
        // and a song must have been loved (liked, or heard well a few times), not heard well for
        // the dormancy window and not even started for a fortnight, so "forgot about" is true.
        val dormantCut = input.now - p.dormantAfterDays * day
        val forgotten = lean == Lean.FORGOTTEN
        val rediscover = stats.songs.entries.filter { it.value.oldActivation > 0 && (!forgotten || (it.value.lastGoodAt < dormantCut && it.value.lastStartedAt < quietCut)) }
            .sortedByDescending { it.value.oldActivation }.take(200)
            .mapNotNull { candidate(it.key, Lane.REDISCOVER) }
            .filter { it.x[Features.DORM] > 0 }
            .filter { !forgotten || input.songs[it.songId]?.liked == true || (stats.songs[it.songId]?.goodListens ?: 0) >= p.leanLovedListens }
            .sortedByDescending { it.z }

        // Explore: new to the listener, from the related rows of the seeds and of lightly played
        // songs, and library songs never played; topped up with new songs by known artists.
        val exploreSource = HashSet<String>()
        (seeds + lightlyPlayed).forEach { s -> edgesBySeed[s]?.forEach { exploreSource += it.songId } }
        input.songs.values.filter { it.inLibrary && stats.songs[it.id] == null }.forEach { exploreSource += it.id }
        val exploreAll = exploreSource.mapNotNull { candidate(it, Lane.EXPLORE) }
        val quotasNow = shape.quotas
        val lead = shape.lead

        // Under Discover, and in the Discover something new row, only songs never heard come in at
        // all, so the top-up below counts those: new artists first, as the explore lane always
        // did, then new songs by artists already heard while there are too few.
        fun fits(c: Candidate) = !shape.onlyNew || neverHeard(c.songId)
        var explore = exploreAll.filter { it.x[Features.NOVEL] >= 1.0 && fits(it) }.sortedByDescending { it.z }
        if (explore.size < 2 * (quotasNow[Lane.EXPLORE] ?: 0)) {
            explore = (explore + exploreAll.filter { it.x[Features.NOVEL] == 0.5 && fits(it) }.sortedByDescending { it.z })
        }

        // With the mix learned and its new songs from one list: every new song a related list
        // points to, scored by the summed Familiar first score of the songs whose lists name it, so
        // a song related to much of what someone loves lately comes first. Its seed, for the
        // caption and the three-a-seed rule, is the strongest of those songs.
        fun newFromAll(): List<Candidate> {
            val score = HashMap<String, Double>()
            val bestSeed = HashMap<String, Pair<String, Double>>()
            val bits = HashMap<String, Int>()
            for (e in input.edges) {
                val f = stats.songs[e.seedId]?.familiarScore ?: continue
                if (f <= 0) continue
                score.merge(e.songId, f, Double::plus)
                bits[e.songId] = (bits[e.songId] ?: 0) or (e.sources and Provenance.LISTS)
                if ((bestSeed[e.songId]?.second ?: 0.0) < f) bestSeed[e.songId] = e.seedId to f
            }
            // New by version group, as x_novel counts it, checked before any features are worked out.
            return score.entries.sortedByDescending { it.value }.asSequence()
                .filter { groups.groupOf(it.key) !in ctx.heardWellGroups }
                .mapNotNull { (id, s) ->
                    candidate(id, Lane.RELATED)?.let { c -> Candidate(c.songId, c.lane, c.x, ln(s), bestSeed[id]?.first, c.artistId, c.group, bits[id] ?: 0) }
                }.take(p.leanLaneTrim).toList()
        }

        // Never Again, Your artists or Rediscover there, whose songs are known by what they are:
        // related songs never heard fill in where the new-to-you lane runs short, and nothing else.
        val lanes = when {
            shape.onlyNew -> mapOf(Lane.EXPLORE to explore, Lane.RELATED to related.filter { neverHeard(it.songId) })
            // Familiar first with the mix learned: the songs heard well are the lead lane's, so the
            // other lanes give only what is new, and the row's new cards are the share it was given.
            lean == Lean.FAMILIAR && p.mixLearned && p.mixNewFromAll -> mapOf(Lane.AGAIN to again, Lane.RELATED to newFromAll(),
                Lane.ARTIST to emptyList(), Lane.REDISCOVER to emptyList(), Lane.EXPLORE to emptyList())
            lean == Lean.FAMILIAR && p.mixLearned -> mapOf(Lane.AGAIN to again, Lane.RELATED to related.filter { it.x[Features.NOVEL] >= 0.5 },
                Lane.ARTIST to artistLane.filter { it.x[Features.NOVEL] >= 0.5 }, Lane.REDISCOVER to emptyList(), Lane.EXPLORE to explore)
            else -> mapOf(Lane.RELATED to related, Lane.AGAIN to again, Lane.ARTIST to artistLane, Lane.REDISCOVER to rediscover, Lane.EXPLORE to explore)
        }.let { m -> if (lead == null) m else m + (lead to m[lead].orEmpty().take(p.leanLaneTrim)) }
        // The lean has nothing to give: the caller builds Auto's row instead.
        if (lead != null && lanes[lead].isNullOrEmpty()) return null
        trace?.lanes(seeds, lanes)
        // A graph with nothing from Last.fm, or ListenBrainz in its place, in the similar-song lanes
        // draws exactly as it would without a split: no ledger and no extra draw.
        val split = lastFmShare?.takeIf { (lanes[Lane.RELATED].orEmpty() + lanes[Lane.EXPLORE].orEmpty()).any { it.sources and Provenance.SECOND != 0 } }
        // Under Playing now a seed may refer more than three, so twelve cards can come from a short session.
        val ap = if (lean == Lean.SIMILAR && lead != null) p.copy(maxPerSeed = maxOf(p.leanSimilarMaxPerSeed, ceil((quotasNow[Lane.RELATED] ?: 0).toDouble() / maxOf(1, nowSeeds.size)).toInt())) else p
        val placed = Assembly(lanes, quotasNow, weights, ap, random, split, lead, leadArtistCap).run()
        val inRow = placed.mapTo(HashSet()) { it.first.songId }
        fun reasonsOf(c: Candidate, sampled: Boolean): List<String> {
            // A lead card says first why it is the lean's, in its own lane's words.
            val own = when (c.lane) { Lane.ARTIST -> "x_art"; Lane.REDISCOVER -> "x_dorm"; Lane.RELATED -> "x_seed"; else -> null }
            return when {
                // "New to you" only on a song never heard, by Discover's rule. The lane also holds
                // library songs never played and songs started but never heard well, and a song
                // the listener has heard, liked, saved or downloaded is never called new.
                c.lane == Lane.EXPLORE -> if (neverHeard(c.songId)) listOf("new_to_you") else Scorer.reasons(c.x, weights)
                lead != null && c.lane == lead && own != null -> listOf(own) + Scorer.reasons(c.x, weights).filter { it != own }.take(1)
                sampled -> listOf("wildcard") + Scorer.reasons(c.x, weights).take(1)
                else -> Scorer.reasons(c.x, weights)
            }
        }
        // Every card says where its song came from, by the candidate pool's rules and behind its door: worked out for
        // these cards alone from what this build already holds, so the pool itself is never gathered for a row.
        val origins = SongOrigins(input, stats, door, referrersAll, edgesBySeed)
        val cards = placed.mapIndexed { slot, (c, sampled) ->
            Card(c.songId, c.lane, c.z, Scorer.p(c.x, weights, c.lane, slot, p.columns), c.x, reasonsOf(c, sampled), c.seedId, sampled, c.sources, origins.of(c.songId))
        }
        // Survivors, best first, one per version group, for replacements between builds.
        val poolGroups = HashSet<String>(placed.map { it.first.group })
        val pool40 = lanes.values.flatten().filter { it.songId !in inRow }.sortedByDescending { it.z }
            .filter { poolGroups.add(it.group) }.take(40)
        // Under a lean, a few more of the lead lane after the forty, for the tidy pass to put in
        // place of a lead card it drops. Never pool picks: those are only ever the first forty.
        // A set of its own, since the filter above has run over every lane, not only the forty.
        val spares = if (lead == null) emptyList() else {
            val taken = HashSet<String>().apply { placed.forEach { add(it.first.group) }; pool40.forEach { add(it.group) } }
            lanes[lead].orEmpty().filter { it.songId !in inRow && taken.add(it.group) }.take(p.leanSpares)
        }
        fun poolCard(c: Candidate) = Card(c.songId, c.lane, c.z, Scorer.p(c.x, weights, c.lane, p.rowSize, p.columns), c.x,
            if (lead != null && c.lane == lead) reasonsOf(c, false) else Scorer.reasons(c.x, weights), c.seedId, false, c.sources, origins.of(c.songId))
        val pool = (pool40 + spares).map(::poolCard)
        return BuiltRow(
            cards, seeds, pool, quotasNow, split,
            lean = if (lead == null) Lean.AUTO else lean,
            leanPlaced = if (lead == null) 0 else placed.count { it.first.lane == lead },
            leadArtistCap = leadArtistCap,
            leadWeight = shape.leadWeight,
        )
    }

    /**
     * Artists the listener keeps coming back to: heard well in at least [EngineParams.leanReturnSessions]
     * sessions on at least [EngineParams.leanReturnDays] local days inside the context window.
     */
    fun returningArtists(input: EngineInput, stats: LibraryStats, p: EngineParams = EngineParams.DEFAULT): Set<String> {
        val cut = input.now - p.contextWindowDays * 86_400_000.0
        val sessions = HashMap<String, HashSet<Long>>()
        val days = HashMap<String, HashSet<Long>>()
        for (l in input.listens) {
            if (l.startedAt < cut || !l.learn) continue
            val artist = input.songs[l.songId]?.artistId ?: continue
            val liked = input.songs[l.songId]?.likedAt?.takeIf { l.songId !in stats.bulkLikeSongIds }
            if (Signals.engagement(l, liked, p) < p.justPlayedEngagement) continue
            sessions.getOrPut(artist) { HashSet() } += l.sessionId
            days.getOrPut(artist) { HashSet() } += Math.floorDiv(l.startedAt + l.tzOffsetMin * 60_000L, 86_400_000L)
        }
        return sessions.keys.filterTo(HashSet()) { (sessions[it]?.size ?: 0) >= p.leanReturnSessions && (days[it]?.size ?: 0) >= p.leanReturnDays }
    }

    /** Cards one returning artist may hold in the Your artists lane: enough for the lean's twelve, between two and the maximum. */
    fun leadArtistCap(artists: Int, p: EngineParams = EngineParams.DEFAULT): Int =
        if (artists <= 0) p.maxPerArtist else ceil(p.leanCards.toDouble() / artists).toInt().coerceIn(p.maxPerArtist, maxOf(p.maxPerArtist, p.leanLeadArtistCapMax))
}
