/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.constants.EndReason
import com.dd3boh.outertune.recs.Origin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The 0.14 engine's step 3 (experiments/features/recs-engine-014/PLAN-1203.md): every card a build places, and every card
 * of its pool, says where its song came from (Card.origins), by the candidate pool's rules and behind its door, worked
 * out for the cards alone ([SongOrigins]) so no build gathers the pool. Held here: each card's origins hold a source its
 * lane draws on, and they are exactly what [PoolSources.pool] says of the same song for the same input.
 */
class CardOriginsTest {
    private val now = 1_789_135_200_000L
    private val day = 86_400_000L

    /**
     * Every card and pool card of every AutoRows build, under every lean, both of Familiar first's mixes and the ranker
     * (PoolSourcesTest's builds): its origins hold its lane's source, the Provenance bits it carries are among them, and
     * they are its song's origins in the pool of the same input.
     */
    @Test
    fun `every card's origins hold its lane's source, and are its song's in the pool`() {
        val laneSources = mapOf(
            Lane.RELATED to setOf(Origin.YOUTUBE_RELATED, Origin.LASTFM_SIMILAR, Origin.LISTENBRAINZ_SIMILAR),
            Lane.EXPLORE to setOf(Origin.YOUTUBE_RELATED, Origin.LASTFM_SIMILAR, Origin.LISTENBRAINZ_SIMILAR, Origin.LIBRARY),
            Lane.ARTIST to setOf(Origin.ARTIST_SONGS),
            Lane.AGAIN to setOf(Origin.HEARD),
            // A song liked long ago and never played has old activation from its like alone: the library's.
            Lane.REDISCOVER to setOf(Origin.HEARD, Origin.LIBRARY),
        )
        val variants: List<Pair<Lean, (EngineParams) -> EngineParams>> = Lean.entries.map { it to { p: EngineParams -> p } } + listOf(
            Lean.FAMILIAR to { p: EngineParams -> p.copy(mixLearned = true) },
            Lean.FAMILIAR to { p: EngineParams -> p.copy(mixLearned = true, mixNewFromAll = true) },
            Lean.FAMILIAR to { p: EngineParams -> p.copy(familiarRanker = true) },
        )
        var cards = 0
        val lanesSeen = HashSet<Lane>()
        var originsSeen = 0
        for ((lean, change) in variants) {
            AutoRows.lines { input, weights, p, dial, neverPlayed, random, lastFmShare ->
                val pp = change(p)
                val row = EngineRow.build(input, weights, pp, dial, neverPlayed, random, lastFmShare, lean)
                val pool = PoolSources.pool(input, pp)
                for (c in row.cards + row.pool) {
                    cards++; lanesSeen += c.lane; originsSeen = originsSeen or c.origins
                    val what = "$lean: ${c.lane} card ${c.songId}"
                    val origins = Origin.of(c.origins).toSet()
                    assertTrue("$what came from $origins", origins.any { it in laneSources.getValue(c.lane) })
                    val bits = c.sources and Provenance.LISTS
                    assertEquals("$what: Provenance bits $bits against origins $origins", bits, bits and c.origins)
                    assertEquals("$what: its origins against the pool's", pool[c.songId]?.origins ?: 0, c.origins)
                    assertEquals("$what: the contested flag is never an origin", 0, c.origins and Provenance.CONTESTED)
                }
                row
            }
        }
        assertEquals("every lane was looked at", Lane.entries.toSet(), lanesSeen)
        assertTrue("cards looked at: $cards", cards > 5_000)
        // Every origin the worlds hold was on some card: YouTube's and Last.fm's lists, the library, the log, artists' songs.
        val held = listOf(Origin.YOUTUBE_RELATED, Origin.LASTFM_SIMILAR, Origin.LIBRARY, Origin.HEARD, Origin.ARTIST_SONGS)
        assertEquals(held, Origin.of(originsSeen))
    }

    private fun song(id: String, artist: String? = "art_a", title: String = id, liked: Boolean = false, inLibrary: Boolean = false,
        isLocal: Boolean = false, playable: Boolean = true, downloaded: Boolean = false) =
        id to SongRow(id, title, artist, artist?.removePrefix("art_"), liked, if (liked) now - 30 * day else null, inLibrary, isLocal, playable, downloaded)

    private fun listen(id: String, daysAgo: Int, session: Long, ratio: Double = 1.0) =
        ListenRow(id, now - daysAgo * day, now - daysAgo * day + (200_000L * ratio).toLong(), (200_000L * ratio).toLong(), 200_000L,
            if (ratio < 1) EndReason.SKIPPED else EndReason.ENDED, 0, 0, session, 0)

    /** One song at a time says what the pool says, for every song the input names and one it doesn't. */
    private fun sameAsThePool(input: EngineInput, what: String) {
        val pool = PoolSources.pool(input)
        val origins = PoolSources.songOrigins(input)
        val ids = LinkedHashSet<String>().apply {
            addAll(input.songs.keys); input.edges.forEach { add(it.seedId); add(it.songId) }; input.listens.forEach { add(it.songId) }
            add("nowhere")
        }
        for (id in ids) assertEquals("$what: $id", pool[id]?.origins ?: 0, origins.of(id))
        assertTrue("$what: ${pool.size} songs in the pool", pool.size > 0)
    }

    @Test
    fun `one song's origins are the pool's, for every song, bans, unplayable songs and songs gone from the table included`() {
        val songs = linkedMapOf(
            song("seed"), song("yt", "art_b"), song("lfm", "art_c"), song("both", "art_d"), song("nobit", "art_e"),
            song("contestedOnly", "art_e"), song("lb", "art_j"), song("lib", "art_f", inLibrary = true), song("liked", "art_g", liked = true),
            song("dl", "art_h", downloaded = true), song("file", "art_i", isLocal = true), song("sameArtist"), song("nothing", "art_z"),
            song("gone", "art_b", playable = false), song("banned", "art_b", title = "Sunflower"), song("bannedAgain", "art_b", title = "Sunflower"),
            song("otherSunflower", "art_c", title = "Sunflower"), song("byBannedArtist", "art_x"), song("passedOver", "art_b"),
            song("skippedOnly", "art_k"), song("noArtist", null, inLibrary = true), song("twoSeeds", "art_l"), song("seed2", "art_m"),
        )
        val input = EngineInput(
            now, songs,
            listOf(listen("seed", 2, 1), listen("seed2", 3, 2), listen("skippedOnly", 4, 3, ratio = 0.05), listen("goneFromTable", 5, 4)),
            listOf(
                Edge("seed", "yt", Provenance.YOUTUBE), Edge("seed", "lfm", Provenance.LASTFM), Edge("seed", "both", Provenance.SOURCES),
                Edge("seed", "nobit", 0), Edge("seed", "contestedOnly", Provenance.CONTESTED), Edge("seed", "lb", Provenance.LISTENBRAINZ),
                Edge("seed", "gone"), Edge("seed", "banned"), Edge("seed", "bannedAgain"), Edge("seed", "otherSunflower", Provenance.LASTFM),
                Edge("seed", "byBannedArtist"), Edge("seed", "passedOver"), Edge("seed", "goneFromTable"),
                // One song in two seeds' lists, by different sources, and twice in one list.
                Edge("seed", "twoSeeds", Provenance.YOUTUBE), Edge("seed2", "twoSeeds", Provenance.LISTENBRAINZ), Edge("seed2", "twoSeeds", Provenance.LISTENBRAINZ),
                Edge("seed2", "seed", Provenance.YOUTUBE),
            ),
            exclusions = listOf(ExclusionRow(1, "banned"), ExclusionRow(2, "art_x")),
            banned = setOf("passedOver"),
        )
        sameAsThePool(input, "made up")
        val origins = PoolSources.songOrigins(input)
        // What the rules say, so the two can't agree on something wrong.
        assertEquals(Origin.LISTENBRAINZ_SIMILAR.bit or Origin.YOUTUBE_RELATED.bit, origins.of("twoSeeds"))
        assertEquals(Origin.YOUTUBE_RELATED.bit, origins.of("contestedOnly"))
        assertEquals(Origin.YOUTUBE_RELATED.bit or Origin.HEARD.bit or Origin.ARTIST_SONGS.bit, origins.of("seed"))
        assertEquals(Origin.LIBRARY.bit, origins.of("noArtist"))
        for (id in listOf("gone", "banned", "bannedAgain", "byBannedArtist", "passedOver", "goneFromTable", "nothing")) assertEquals(id, 0, origins.of(id))
        // The worlds AutoRows builds over, as the builds see them.
        for (case in AutoRows.cases) AutoRows.line(case, 0) { input, weights, p, dial, neverPlayed, random, lastFmShare ->
            sameAsThePool(input, case.name)
            EngineRow.build(input, weights, p, dial, neverPlayed, random, lastFmShare)
        }
    }
}
