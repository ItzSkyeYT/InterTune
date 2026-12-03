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
 */
object PoolSources {
    /** Provenance's bits on an edge, and the origin each one is: ListenBrainz's lists carry their own (8) since 3 Dec 2026. */
    private val RELATED = listOf(
        Provenance.YOUTUBE to Origin.YOUTUBE_RELATED,
        Provenance.LASTFM to Origin.LASTFM_SIMILAR,
        Provenance.LISTENBRAINZ to Origin.LISTENBRAINZ_SIMILAR,
    )

    /**
     * Every list [input] holds, in a fixed order: each seed's related lists (YouTube's, Last.fm's, ListenBrainz's), the library,
     * the listen log (newest first), then the songs of each artist the listener plays (strongest first).
     */
    fun lists(input: EngineInput, stats: LibraryStats): List<SourceList> {
        val out = ArrayList<SourceList>()
        val bySeed = LinkedHashMap<String, MutableList<Edge>>()
        for (e in input.edges) bySeed.getOrPut(e.seedId) { ArrayList() } += e
        for ((seed, edges) in bySeed) {
            for ((bit, origin) in RELATED) {
                // An edge with no source's bit is a candidate in today's lanes all the same: YouTube's, the first source.
                val ids = edges.filter { e -> e.sources and bit != 0 || (bit == Provenance.YOUTUBE && e.sources and Provenance.LISTS == 0) }.map { it.songId }
                if (ids.isNotEmpty()) out += SourceList(origin, seed, ids)
            }
        }
        val library = input.songs.values.filter { it.liked || it.inLibrary || it.downloaded || it.isLocal }.map { it.id }
        if (library.isNotEmpty()) out += SourceList(Origin.LIBRARY, null, library)
        val heard = LinkedHashSet<String>()
        for (l in input.listens.sortedByDescending { it.startedAt }) heard += l.songId
        if (heard.isNotEmpty()) out += SourceList(Origin.HEARD, null, heard.toList())
        // The artists the artist lane picks from: every one with some strength, from listens or likes (LibraryStats).
        val played = stats.artists.entries.filter { it.value.strength > 0 }
            .sortedWith(compareByDescending<Map.Entry<String, ArtistStats>> { it.value.strength }.thenBy { it.key })
        if (played.isNotEmpty()) {
            val songsOf = HashMap<String, MutableList<String>>()
            for (s in input.songs.values) s.artistId?.let { songsOf.getOrPut(it) { ArrayList() } += s.id }
            for ((artist, _) in played) songsOf[artist]?.let { out += SourceList(Origin.ARTIST_SONGS, artist, it) }
        }
        return out
    }

    /** The pool of [input]: [lists] behind [PoolDoor]. */
    fun pool(input: EngineInput, p: EngineParams = EngineParams.DEFAULT): CandidatePool =
        CandidatePool.gather(lists(input, LibraryStats(input, p)), PoolDoor(input)::keeps)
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
    private val bannedKeys: Set<String> = bannedIds.mapNotNullTo(HashSet()) { id -> input.songs[id]?.let { versionKey(it.title, it.artistName) } }

    // Each song's key worked out once, for the bans and for what the listener knows.
    private val keys = HashMap<String, String>()

    fun keyOf(s: SongRow): String = keys.getOrPut(s.id) { versionKey(s.title, s.artistName) }

    fun keeps(id: String): Boolean {
        val s = input.songs[id] ?: return false
        if (!s.playable) return false
        if (s.artistId != null && s.artistId in bannedArtists) return false
        return id !in bannedIds && keyOf(s) !in bannedKeys
    }
}
