/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.constants.EndReason
import com.dd3boh.outertune.recs.Origin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The 0.14 engine's step 2 (experiments/features/recs-engine-014/PLAN-1203.md): what the phone holds, as the candidate
 * pool's tagged lists ([PoolSources]), behind the rules every surface shares ([PoolDoor]). Nothing in the app reads the
 * pool yet, so what is held here is that it is right and that it loses nothing: every card today's rows place, under
 * every lean, is in it, and from a source its lane draws on.
 */
class PoolSourcesTest {
    private val now = 1_789_135_200_000L
    private val day = 86_400_000L

    private fun song(id: String, artist: String? = "art_a", title: String = id, liked: Boolean = false, inLibrary: Boolean = false,
        isLocal: Boolean = false, playable: Boolean = true, downloaded: Boolean = false) =
        id to SongRow(id, title, artist, artist?.removePrefix("art_"), liked, if (liked) now - 30 * day else null, inLibrary, isLocal, playable, downloaded)

    private fun listen(id: String, daysAgo: Int, session: Long) =
        ListenRow(id, now - daysAgo * day, now - daysAgo * day + 200_000L, 200_000L, 200_000L, EndReason.ENDED, 0, 0, session, 0)

    @Test
    fun `each kind of song comes in tagged with its source, a related list's by its Provenance bits`() {
        val songs = linkedMapOf(
            song("seed"), song("yt", "art_b"), song("lfm", "art_c"), song("both", "art_d"), song("nobit", "art_e"),
            song("lib", "art_f", inLibrary = true), song("liked", "art_g", liked = true), song("dl", "art_h", downloaded = true),
            song("file", "art_i", isLocal = true), song("sameArtist"), song("nothing", "art_z"), song("lb", "art_j"),
        )
        val input = EngineInput(
            now, songs, listOf(listen("seed", 2, 1)),
            listOf(Edge("seed", "yt", Provenance.YOUTUBE), Edge("seed", "lfm", Provenance.LASTFM), Edge("seed", "both", Provenance.SOURCES),
                Edge("seed", "nobit", 0), Edge("seed", "lb", Provenance.LISTENBRAINZ)),
        )
        val pool = PoolSources.pool(input)
        fun origins(id: String) = Origin.of(checkNotNull(pool[id]) { "$id is not in the pool" }.origins)
        assertEquals(listOf(Origin.YOUTUBE_RELATED), origins("yt"))
        assertEquals(listOf(Origin.LASTFM_SIMILAR), origins("lfm"))
        assertEquals(listOf(Origin.YOUTUBE_RELATED, Origin.LASTFM_SIMILAR), origins("both"))
        // An edge without a source's bit is still a candidate, as in today's lanes: YouTube's, the app's first source.
        assertEquals(listOf(Origin.YOUTUBE_RELATED), origins("nobit"))
        // ListenBrainz's lists carry their own bit since 3 Dec 2026, and are never taken for YouTube's or Last.fm's.
        assertEquals(listOf(Origin.LISTENBRAINZ_SIMILAR), origins("lb"))
        for (id in listOf("lib", "dl", "file")) assertEquals(id, listOf(Origin.LIBRARY), origins(id))
        // A like makes its artist one the listener plays, as it does for today's artist lane (LibraryStats' strength).
        assertEquals(listOf(Origin.LIBRARY, Origin.ARTIST_SONGS), origins("liked"))
        assertEquals(listOf(Origin.HEARD, Origin.ARTIST_SONGS), origins("seed"))
        assertEquals(listOf(Origin.ARTIST_SONGS), origins("sameArtist"))
        assertNull("a song no list names stays out", pool["nothing"])
        // Each place keeps the list it came from and its rank there.
        assertEquals(listOf("seed"), pool["both"]!!.vias(Origin.LASTFM_SIMILAR))
        assertEquals(1, pool["both"]!!.bestRank(Origin.YOUTUBE_RELATED))
        assertEquals(2, pool["nobit"]!!.bestRank(Origin.YOUTUBE_RELATED))
        assertEquals(listOf("art_a"), pool["sameArtist"]!!.vias(Origin.ARTIST_SONGS))
    }

    @Test
    fun `banned and unplayable songs never come in, and a song another artist shares a title with does`() {
        val songs = linkedMapOf(
            song("seed"), song("ok", "art_b"), song("gone", "art_b", playable = false),
            song("banned", "art_b", title = "Sunflower"), song("bannedAgain", "art_b", title = "Sunflower"), song("otherSunflower", "art_c", title = "Sunflower"),
            song("byBannedArtist", "art_x"), song("passedOver", "art_b"), song("goneFromTable", "art_b"),
        )
        songs.remove("goneFromTable")
        val input = EngineInput(
            now, songs, listOf(listen("seed", 2, 1)),
            listOf("ok", "gone", "banned", "bannedAgain", "otherSunflower", "byBannedArtist", "passedOver", "goneFromTable").map { Edge("seed", it) },
            exclusions = listOf(ExclusionRow(1, "banned"), ExclusionRow(2, "art_x")),
            banned = setOf("passedOver"),
        )
        val pool = PoolSources.pool(input)
        assertTrue("ok" in pool)
        assertTrue("the same title by someone else is another song", "otherSunflower" in pool)
        for (id in listOf("gone", "banned", "bannedAgain", "byBannedArtist", "passedOver", "goneFromTable")) assertFalse(id, id in pool)
        // The door says the same for the songs EngineRow asks it about.
        val door = PoolDoor(input)
        assertTrue(door.keeps("ok")); assertFalse(door.keeps("bannedAgain")); assertTrue(door.keeps("otherSunflower"))
        assertEquals(setOf("art_x"), door.bannedArtists)
    }

    @Test
    fun `the same input makes the same pool, in the same order`() {
        val w = AutoRows.songs(AutoRows.cases.first())
        val heard = w.keys.take(30)
        val input = EngineInput(now, w, heard.mapIndexed { i, id -> listen(id, 1 + i % 9, i / 4L) },
            heard.zipWithNext { a, b -> Edge(a, b, if (a.hashCode() % 2 == 0) Provenance.YOUTUBE else Provenance.SOURCES) })
        fun look(): List<String> = PoolSources.pool(input).all.map { e -> "${e.songId} ${e.origins} ${e.places}" }
        val first = look()
        assertTrue(first.size > 30)
        assertEquals(first, look())
    }

    /**
     * Every card and every pool card of every AutoRows build, under every lean and both of Familiar first's mixes: in the
     * pool, from a source its lane draws on, and with every Provenance bit the card carries among its origins. Step 3
     * turns the lanes into views on the pool; this is what says it can without a card going missing.
     */
    @Test
    fun `every card today's rows place is in the pool, from a source its lane draws on`() {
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
        for ((lean, change) in variants) {
            AutoRows.lines { input, weights, p, dial, neverPlayed, random, lastFmShare ->
                val pp = change(p)
                val row = EngineRow.build(input, weights, pp, dial, neverPlayed, random, lastFmShare, lean)
                val pool = PoolSources.pool(input, pp)
                for (c in row.cards + row.pool) {
                    cards++; lanesSeen += c.lane
                    val entry = pool[c.songId]
                    assertNotNull("$lean: ${c.lane} card ${c.songId} is not in the pool", entry)
                    val origins = Origin.of(entry!!.origins).toSet()
                    assertTrue("$lean: ${c.lane} card ${c.songId} came from $origins", origins.any { it in laneSources.getValue(c.lane) })
                    val bits = c.sources and Provenance.LISTS
                    assertEquals("$lean: ${c.songId}'s Provenance bits $bits against origins $origins", bits, bits and entry.origins)
                }
                row
            }
        }
        assertEquals("every lane was looked at", Lane.entries.toSet(), lanesSeen)
        assertTrue("cards looked at: $cards", cards > 5_000)
    }
}
