/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.recs.CandidatePool
import com.dd3boh.outertune.recs.Origin
import com.dd3boh.outertune.recs.SourceList

/**
 * The 0.14 engine's step 2 (experiments/features/recs-engine-014/PLAN-1203.md): what an [EngineInput] holds, as the
 * candidate pool's lists, each tagged with where it came from. Nothing in the app builds a row from it yet. The judges
 * (EngineCrowdTrial, EngineReplayTest) measure with [com.dd3boh.outertune.recs.PoolRecall] how often the song played
 * next was in the pool at all, and which sources had offered it, before step 3 turns today's lanes into views on it.
 *
 * Every lane of [EngineRow] draws on these lists: related and explore on the related lists, artist on the songs of
 * artists the listener plays, again and rediscover on the listen log, explore's library songs on the library. So the
 * pool holds every card today's rows hold (PoolSourcesTest). Only the rules every surface shares ([PoolDoor]) stand at
 * its door; what one build sets aside (its seeds, the session under way, what was just heard well) is that build's.
 *
 * Since step 3 every card a build places, and every card of its pool, carries its song's origins (Card.origins), by
 * the rules below, one song at a time ([SongOrigins]): the cards and the pool never disagree (CardOriginsTest).
 */
object PoolSources {
    /**
     * Provenance's bits on an edge, and the origin each one is: ListenBrainz's lists carry their own (8) since 3 Dec 2026,
     * the played-together lists theirs (512) since 20 Dec.
     */
    private val RELATED = listOf(
        Provenance.YOUTUBE to Origin.YOUTUBE_RELATED,
        Provenance.LASTFM to Origin.LASTFM_SIMILAR,
        Provenance.LISTENBRAINZ to Origin.LISTENBRAINZ_SIMILAR,
        Provenance.TOGETHER to Origin.PLAYED_TOGETHER,
    )

    /**
     * The lists an edge puts its song in, as Provenance bits: its own, and YouTube's for an edge with none, which today's
     * lanes take as a candidate all the same (YouTube's is the first source).
     */
    fun listBits(edgeSources: Int): Int = (edgeSources and Provenance.LISTS).let { if (it == 0) Provenance.YOUTUBE else it }

    /** The origins of the related lists named in [listBits]. */
    fun relatedOrigins(listBits: Int): Int {
        var bits = 0
        for ((bit, origin) in RELATED) if (listBits and bit != 0) bits = bits or origin.bit
        return bits
    }

    /** The library's songs: liked, saved, downloaded, or a file on the phone. */
    fun inLibrary(s: SongRow): Boolean = s.liked || s.inLibrary || s.downloaded || s.isLocal

    /** An artist the listener plays, whose songs are a list of their own: some strength, from listens or likes, as the artist lane picks them. */
    fun playedArtist(stats: LibraryStats, artistId: String?): Boolean = artistId != null && (stats.artists[artistId]?.strength ?: 0.0) > 0

    /**
     * Every list [input] holds, in a fixed order: each seed's related lists (YouTube's, Last.fm's, ListenBrainz's), the library,
     * the listen log (newest first), then the songs of each artist the listener plays (strongest first).
     */
    fun lists(input: EngineInput, stats: LibraryStats, bySeed: Map<String, List<Edge>>? = null): List<SourceList> {
        val out = ArrayList<SourceList>()
        // A build's own (EdgeIndex.bySeed) when it has one: the same seeds in the same order.
        val seeds = bySeed ?: LinkedHashMap<String, MutableList<Edge>>().also { m -> for (e in input.edges) m.getOrPut(e.seedId) { ArrayList() } += e }
        for ((seed, edges) in seeds) {
            // Only the sources the seed has lists from are gone through: one pass for most seeds, not three.
            var bits = 0
            for (e in edges) bits = bits or listBits(e.sources)
            for ((bit, origin) in RELATED) {
                if (bits and bit == 0) continue
                val ids = ArrayList<String>()
                for (e in edges) if (listBits(e.sources) and bit != 0) ids += e.songId
                out += SourceList(origin, seed, ids)
            }
        }
        val library = input.songs.values.filter { inLibrary(it) }.map { it.id }
        if (library.isNotEmpty()) out += SourceList(Origin.LIBRARY, null, library)
        val heard = LinkedHashSet<String>()
        for (l in input.listens.sortedByDescending { it.startedAt }) heard += l.songId
        if (heard.isNotEmpty()) out += SourceList(Origin.HEARD, null, heard.toList())
        val played = stats.artists.entries.filter { playedArtist(stats, it.key) }
            .sortedWith(compareByDescending<Map.Entry<String, ArtistStats>> { it.value.strength }.thenBy { it.key })
        if (played.isNotEmpty()) {
            val songsOf = HashMap<String, MutableList<String>>()
            for (s in input.songs.values) s.artistId?.let { songsOf.getOrPut(it) { ArrayList() } += s.id }
            for ((artist, _) in played) songsOf[artist]?.let { out += SourceList(Origin.ARTIST_SONGS, artist, it) }
        }
        return out
    }

    /** The pool of [input]: [lists] behind [PoolDoor]; with a build's own [stats] and edges by seed when it has them. */
    fun pool(input: EngineInput, p: EngineParams = EngineParams.DEFAULT, stats: LibraryStats = LibraryStats(input, p), bySeed: Map<String, List<Edge>>? = null): CandidatePool =
        CandidatePool.gather(lists(input, stats, bySeed), PoolDoor(input)::keeps)

    /** [SongOrigins] for [input] on its own, made as a build makes it: for the judges and the tests. */
    fun songOrigins(input: EngineInput, p: EngineParams = EngineParams.DEFAULT): SongOrigins {
        val referrers = HashMap<String, MutableList<String>>()
        for (e in input.edges) referrers.getOrPut(e.songId) { ArrayList() }.add(e.seedId)
        return SongOrigins(input, LibraryStats(input, p), PoolDoor(input), referrers, input.edges.groupBy { it.seedId })
    }
}

/**
 * One song's origins by [PoolSources.lists]' rules, behind the same [PoolDoor]: for any song, the origins
 * [PoolSources.pool] gives it, and 0 for a song the pool leaves out. Worked out a song at a time from what a build
 * already holds (its stats, its door, the edges by seed and by the song they point to), so [EngineRow] tags the cards it
 * places and its pool's without gathering the whole pool, which on a big library is tens of thousands of songs (his
 * speed rule: no build slower than today's). A song's related lists are found through the seeds whose lists name it.
 */
class SongOrigins internal constructor(
    private val input: EngineInput,
    private val stats: LibraryStats,
    private val door: PoolDoor,
    /** Every edge's seed, by the song it points to. */
    private val referrers: Map<String, List<String>>,
    private val edgesBySeed: Map<String, List<Edge>>,
) {
    /** [id]'s [Origin] bits. */
    fun of(id: String): Int {
        if (!door.keeps(id)) return 0
        val s = input.songs[id] ?: return 0
        var lists = 0
        referrers[id]?.forEach { seed -> edgesBySeed[seed]?.forEach { e -> if (e.songId == id) lists = lists or PoolSources.listBits(e.sources) } }
        var bits = PoolSources.relatedOrigins(lists)
        if (PoolSources.inLibrary(s)) bits = bits or Origin.LIBRARY.bit
        // In the listen log: LibraryStats counts every listen of the input, as the pool's list of the log holds them.
        if ((stats.songs[id]?.listens ?: 0) > 0) bits = bits or Origin.HEARD.bit
        if (PoolSources.playedArtist(stats, s.artistId)) bits = bits or Origin.ARTIST_SONGS.bit
        return bits
    }
}

/**
 * The rules every surface shares, at the candidate pool's door (PLAN-1203.md): a song the table holds, that can play,
 * whose artist is not banned, and that is not banned itself, by id or by its version key. [EngineRow] puts its own
 * build's rules on top: its seeds, the session under way, what was heard well in the last few hours.
 *
 * A permanent ban is matched by title AND artist, not by version group. A build's own exclusions are about that build,
 * and for those VersionGroups ignoring the artist is right: a false merge costs one card for one build, a false split
 * puts two versions of a song side by side. But a kind-1 exclusion is "not this song", ever, and it never expires. At
 * that lifetime a false merge costs a song the listener never banned, hidden from every lane of every future row, with
 * one entry in the Exclusions screen naming the other song and no way to tell what else went with it. Groups union on
 * equal base titles with no artist term, and titles recur across artists constantly: Alone, Home, Angel, Runaway, Faded,
 * Paradise, Sunflower. Banning one Sunflower banned the other. TidyPass has always used versionKey, which carries the
 * artist, for exactly this, so the two halves of Home disagreed about what one tap meant. They agree now.
 */
internal class PoolDoor(private val input: EngineInput) {
    val bannedArtists: Set<String> = input.exclusions.filter { it.kind == 2 }.mapTo(HashSet()) { it.targetId }

    // By id as well as by key, so a ban still holds on a song whose row has since gone.
    private val bannedIds: Set<String> = (input.exclusions.filter { it.kind == 1 }.map { it.targetId } + input.banned).toHashSet()
    private val bannedKeys: Set<String> = bannedIds.mapNotNullTo(HashSet()) { id -> input.songs[id]?.versionKey }

    // Each song's key worked out once, for the bans and for what the listener knows: the row keeps it (SongRow.versionKey),
    // from build to build.
    fun keyOf(s: SongRow): String = s.versionKey

    fun keeps(id: String): Boolean {
        val s = input.songs[id] ?: return false
        if (!s.playable) return false
        if (s.artistId != null && s.artistId in bannedArtists) return false
        return id !in bannedIds && keyOf(s) !in bannedKeys
    }
}
