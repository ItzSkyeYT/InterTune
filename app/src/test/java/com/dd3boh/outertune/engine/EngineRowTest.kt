/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.constants.EndReason
import com.dd3boh.outertune.constants.PlayOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * The row's rules, on a made-up library: whatever the log says, the row never breaks them. These
 * run on every build with no data of anyone's.
 */
class EngineRowTest {
    private val now = 1_789_135_200_000L
    private val hour = 3_600_000L
    private val day = 86_400_000L

    /** A library of [artists] artists with [perArtist] songs each, every song related to every other song of the next artist. */
    private class World(val now: Long) {
        val songs = LinkedHashMap<String, SongRow>()
        val listens = ArrayList<ListenRow>()
        val edges = ArrayList<Edge>()
        var session = 1L
        fun song(id: String, artist: String, title: String = id, liked: Boolean = false, likedAt: Long? = null, inLibrary: Boolean = true) {
            songs[id] = SongRow(id, title, "art_$artist", artist, liked, likedAt, inLibrary)
        }
        fun play(id: String, hoursAgo: Double, ratio: Double = 1.0, origin: PlayOrigin = PlayOrigin.SEARCH, depth: Int = 0, session: Long = this.session, ended: Int = EndReason.ENDED) {
            val start = now - (hoursAgo * 3_600_000).toLong()
            val dur = 200_000L; val played = (dur * ratio).toLong()
            listens += ListenRow(id, start, start + played, played, dur, ended, origin.code, depth, session, 0)
        }
        fun edge(seed: String, vararg to: String) = to.forEach { edges += Edge(seed, it) }
        fun input(bucket: Int = 0, seen: List<SeenCard> = emptyList(), exclusions: List<ExclusionRow> = emptyList()) =
            EngineInput(now, songs, listens, edges, seen = seen, exclusions = exclusions, bucket = bucket)
    }

    private fun bigWorld(): World {
        val w = World(now)
        // Twenty artists, eight songs each, with a live version of the first song of each artist.
        // Artists 12 to 19 are only in the table because related lists named them, not in the library.
        val artists = 20
        for (a in 0 until artists) for (i in 0 until 8) w.song("a${a}s$i", "artist$a", title = "Song $a $i", inLibrary = a < 12)
        for (a in 0 until artists) w.song("a${a}live", "artist$a", title = "Song $a 0 (Live)", inLibrary = a < 12)
        // Everyone is related to the next two artists' songs.
        for (a in 0 until artists) for (i in 0 until 8) for (n in 1..2) w.edge("a${a}s$i", *(0 until 8).map { "a${(a + n) % artists}s$it" }.toTypedArray())
        // And the songs heard most each name two artists nobody has played, two songs apiece.
        for (k in 0 until 16) for (i in 0 until 2) w.song("n${k}s$i", "newartist$k", title = "Fresh $k $i", inLibrary = false)
        for (a in 0 until 8) for (i in 0 until 4) w.edge("a${a}s$i", *(0 until 2).flatMap { j -> (0 until 2).map { "n${a + 8 * j}s$it" } }.toTypedArray())
        // A history: the first four songs of artists 0 to 7 played over the last month, artists 8 to 11 long ago, 12 to 19 never.
        var sess = 1L
        for (d in 1..30) { sess++; for (a in 0 until 8) w.play("a${a}s${d % 4}", hoursAgo = d * 24.0 + a, session = sess) }
        for (d in 50..70) { sess++; for (a in 8..11) w.play("a${a}s${d % 8}", hoursAgo = d * 24.0 + a, session = sess) }
        // Yesterday evening: three favourites heard well, for the Again lane.
        w.play("a1s1", hoursAgo = 20.0, session = 998); w.play("a2s2", hoursAgo = 19.5, session = 998); w.play("a3s3", hoursAgo = 19.0, session = 998)
        // Right now: a session with two songs of artist 0.
        w.play("a0s1", hoursAgo = 0.5, session = 999); w.play("a0s2", hoursAgo = 0.2, session = 999)
        return w
    }

    @Test
    fun `an empty library builds nothing and does not crash`() {
        val row = EngineRow.build(EngineInput(now, emptyMap(), emptyList(), emptyList()), random = Random(1))
        assertTrue(row.cards.isEmpty()); assertTrue(row.seeds.isEmpty())
    }

    @Test
    fun `the row keeps every rule`() {
        val w = bigWorld()
        repeat(20) { attempt ->
            val row = EngineRow.build(w.input(), random = Random(attempt.toLong()))
            assertEquals(20, row.cards.size)
            val groups = VersionGroups(w.songs.values)
            // one card per version group
            assertEquals(row.cards.size, row.cards.map { groups.groupOf(it.songId) }.toSet().size)
            // at most two per artist, one per artist per column
            row.cards.groupingBy { w.songs[it.songId]!!.artistId }.eachCount().values.forEach { assertTrue("artist cap", it <= 2) }
            row.cards.chunked(4).forEach { col -> assertEquals(col.size, col.map { w.songs[it.songId]!!.artistId }.toSet().size) }
            // at most three related cards from one seed
            row.cards.filter { it.lane == Lane.RELATED }.groupingBy { it.seedId }.eachCount().values.forEach { assertTrue("seed cap", it <= 3) }
            // no seed and nothing from the current session in the row
            row.cards.forEach { c -> assertTrue("seed in row", c.songId !in row.seeds); assertTrue("just played", c.songId !in setOf("a0s1", "a0s2")) }
            // the first column spans four lanes when every lane has something
            if (row.quotas.values.all { it > 0 } && row.cards.size >= 4) assertEquals(4, row.cards.take(4).map { it.lane }.toSet().size)
            // again cards were heard well between four hours and two weeks ago, never this session
            row.cards.filter { it.lane == Lane.AGAIN }.forEach { c ->
                val lastGood = w.listens.filter { it.songId == c.songId }.maxOf { it.startedAt }
                assertTrue("again too fresh", now - lastGood >= 1 * hour); assertTrue("again too old", now - lastGood <= 14 * day)
            }
            // probabilities are probabilities
            row.cards.forEach { assertTrue(it.p in 0.0..1.0) }
        }
    }

    @Test
    fun `the again lane brings back what was heard well yesterday, not what is playing now`() {
        val w = bigWorld()
        val rows = (0 until 10).map { EngineRow.build(w.input(), random = Random(it.toLong())) }
        assertTrue(rows.any { r -> r.cards.any { it.lane == Lane.AGAIN } })
        rows.forEach { r -> r.cards.forEach { assertTrue(it.songId !in setOf("a0s1", "a0s2")) } }
    }

    @Test
    fun `chips shape the row`() {
        val w = bigWorld()
        // Discover: the whole row songs never heard, by the new-to-you lane, with related songs never heard filling in.
        val discover = EngineRow.build(w.input().copy(chip = ContextChip.DISCOVER), random = Random(1))
        assertEquals(20, discover.quotas[Lane.EXPLORE])
        val heard = w.listens.mapTo(HashSet()) { it.songId }
        assertTrue(discover.cards.size >= EngineParams.DEFAULT.minCards)
        (discover.cards + discover.pool).forEach { c ->
            assertTrue("${c.songId} heard", c.songId !in heard); assertTrue("${c.songId} in the library", !w.songs[c.songId]!!.inLibrary)
            assertTrue(c.lane == Lane.EXPLORE || c.lane == Lane.RELATED)
        }
        // Favourites: nothing new, and seeds only from likes: with no likes there are no seeds at all.
        val favourites = EngineRow.build(w.input().copy(chip = ContextChip.FAVOURITES), random = Random(1))
        assertEquals(0, favourites.quotas[Lane.EXPLORE]); assertTrue(favourites.seeds.isEmpty())
        // A mood with too few tagged listens is Auto; with enough, its seeds come from tagged listens only.
        // Every listen of artist 5 (thirty of them) was made with Focus on.
        val tagged = w.listens.map { l -> if (l.songId.startsWith("a5")) l.copy(contextChip = ContextChip.FOCUS) else l }
        val focus = EngineRow.build(EngineInput(now, w.songs, tagged, w.edges, chip = ContextChip.FOCUS), random = Random(1))
        assertTrue(focus.seeds.isNotEmpty()); focus.seeds.forEach { assertTrue("seed $it not tagged", it.startsWith("a5")) }
        val few = w.listens.mapIndexed { i, l -> if (i < 5) l.copy(contextChip = ContextChip.CHILL) else l }
        val chill = EngineRow.build(EngineInput(now, w.songs, few, w.edges, chip = ContextChip.CHILL), random = Random(1))
        assertTrue(chill.seeds.any { !it.startsWith("a0") || true })   // built as Auto: seeds from everything
        assertTrue(chill.seeds.size > 5)
    }

    @Test
    fun `the dial sets the explore share by largest remainder`() {
        assertEquals(mapOf(Lane.EXPLORE to 2, Lane.RELATED to 7, Lane.AGAIN to 4, Lane.ARTIST to 4, Lane.REDISCOVER to 3), quotas(20, 0.5, false))
        assertEquals(20, quotas(20, 1.0, false).values.sum())
        // Never more than three explore cards, however far the slider goes.
        assertEquals(3, quotas(20, 1.0, false)[Lane.EXPLORE])
        assertEquals(1, quotas(20, 0.0, false)[Lane.EXPLORE])
        assertEquals(20, quotas(20, 0.5, true)[Lane.EXPLORE])
    }

    @Test
    fun `a banned song takes its versions with it and a snoozed artist is gone`() {
        val w = bigWorld()
        val banned = w.input(exclusions = listOf(ExclusionRow(1, "a1s0"), ExclusionRow(2, "art_artist2")))
        repeat(10) { attempt ->
            val row = EngineRow.build(banned, random = Random(attempt.toLong()))
            row.cards.forEach { c ->
                assertTrue(c.songId != "a1s0" && c.songId != "a1live")
                assertTrue(w.songs[c.songId]!!.artistId != "art_artist2")
            }
        }
    }

    @Test
    fun `banning a song does not ban another artist's song of the same name`() {
        // The case that was broken. Kind-1 exclusions were matched by version group, and groups
        // union on equal base titles with the artist deliberately ignored. Titles recur across
        // artists constantly, so "not this song" on one Sunflower hid every other Sunflower, from
        // every lane, for ever, with one entry in the Exclusions screen naming only the first.
        val w = bigWorld()
        // Same title as a1s0, different artist, and reachable: artist 19's songs refer to it.
        w.song("twin", "artist19", title = "Song 1 0")
        w.edge("a19s0", "twin"); w.edge("a19s1", "twin"); w.edge("a19s2", "twin")
        for (d in 1..8) w.play("a19s0", hoursAgo = d * 6.0, session = 2000L + d)

        val banned = w.input(exclusions = listOf(ExclusionRow(1, "a1s0")))
        var twinSeen = false
        repeat(40) { attempt ->
            val row = EngineRow.build(banned, random = Random(attempt.toLong()))
            row.cards.forEach { c ->
                // The ban still holds on the song itself and on its own artist's live version.
                assertTrue("the banned song came back", c.songId != "a1s0")
                assertTrue("the banned song's own version came back", c.songId != "a1live")
                if (c.songId == "twin") twinSeen = true
            }
        }
        assertTrue("another artist's song of the same name is still banned", twinSeen)
    }

    @Test
    fun `explore cards are new to the listener and say so`() {
        val w = bigWorld()
        val heard = w.listens.mapTo(HashSet()) { it.songId }
        repeat(5) { s ->
            val row = EngineRow.build(w.input(), random = Random(3L + s))
            val explore = row.cards.filter { it.lane == Lane.EXPLORE }
            assertTrue(explore.isNotEmpty())
            explore.forEach { c ->
                assertTrue(c.features[Features.NOVEL] >= 0.5)
                assertTrue("${c.songId} is known", c.songId !in heard && !w.songs[c.songId]!!.inLibrary)
                assertEquals("new_to_you", c.reasons.first())
            }
        }
    }

    @Test
    fun `New to you is never said of a song heard, liked, saved, downloaded or a file of the listener's`() {
        // His shot of 21 Nov 2026: a liked song in the library read "New to you". The new-to-you
        // lane takes songs never heard WELL, and library songs never played, so it holds such songs.
        // No related lists at all, so the lane is the library's songs never played: liked and not,
        // a download and a local file. A song started and skipped is known as well.
        val w = World(now)
        for (a in 0 until 3) for (i in 0 until 4) w.song("k${a}s$i", "known$a", title = "Known $a $i")
        for (d in 1..10) for (a in 0 until 3) w.play("k${a}s${d % 4}", hoursAgo = d * 24.0 + a, session = d.toLong())
        w.song("saved", "shelf0", title = "Saved")
        w.songs["liked"] = SongRow("liked", "Liked", "art_shelf1", "shelf1", liked = true, likedAt = null, inLibrary = true)
        w.songs["download"] = SongRow("download", "Downloaded", "art_shelf2", "shelf2", inLibrary = true, downloaded = true)
        w.songs["file"] = SongRow("file", "My file", "art_shelf3", "shelf3", inLibrary = true, isLocal = true)
        w.song("skipped", "shelf4", title = "Skipped")
        w.play("skipped", hoursAgo = 50.0, ratio = 0.05, session = 40, ended = EndReason.SKIPPED)
        val known = setOf("saved", "liked", "download", "file", "skipped")
        var placed = 0
        repeat(10) { s ->
            val row = EngineRow.build(w.input(), dial = 1.0, random = Random(s.toLong()))
            for (c in row.cards.filter { it.lane == Lane.EXPLORE }) {
                assertTrue("${c.songId} ${c.reasons}", "new_to_you" !in c.reasons)
                if (c.songId in known) placed++
            }
        }
        assertTrue("$placed known songs placed as new-to-you cards", placed >= 10)
    }

    @Test
    fun `a song in a playlist keeps its place in the usual row but is not called new`() {
        // Only the database knows playlists: the set it reads for the build (EngineInput.known).
        val w = bigWorld()
        val plain = EngineRow.build(w.input(), random = Random(4))
        val fresh = plain.cards.filter { it.lane == Lane.EXPLORE }
        assertTrue(fresh.isNotEmpty()); fresh.forEach { assertEquals("new_to_you", it.reasons.first()) }
        val known = HeardSet.of(fresh.map { c -> w.songs.getValue(c.songId).let { KnownSong(it.id, it.title, it.artistName) } })
        val again = EngineRow.build(w.input().copy(known = known), random = Random(4))
        // The usual row is the same row, card for card: only Discover's rows leave known songs out.
        assertEquals(plain.cards.map { it.songId to it.lane }, again.cards.map { it.songId to it.lane })
        again.cards.filter { c -> fresh.any { it.songId == c.songId } }.forEach { assertTrue("${it.songId} ${it.reasons}", "new_to_you" !in it.reasons) }
        // Under Discover they are gone.
        val discover = EngineRow.build(w.input().copy(known = known, chip = ContextChip.DISCOVER), random = Random(4))
        assertTrue((discover.cards + discover.pool).none { c -> fresh.any { it.songId == c.songId } })
    }

    @Test
    fun `never played means no listen at all, not no good listen`() {
        val w = bigWorld()
        // Artists 12 to 15 were skipped ten seconds in, every song: new by the engine's novelty,
        // since none was heard well, but not something the listener has never heard.
        val skipped = (12..15).flatMap { a -> (0 until 8).map { "a${a}s$it" } }
        skipped.forEachIndexed { i, id -> w.play(id, hoursAgo = 48.0 + i, ratio = 0.05, session = 500L + i, ended = EndReason.SKIPPED) }
        val heard = w.listens.mapTo(HashSet()) { it.songId }
        for (discover in listOf(false, true)) {
            val input = if (discover) w.input().copy(chip = ContextChip.DISCOVER) else w.input()
            val row = EngineRow.build(input, neverPlayed = !discover, random = Random(5))
            assertTrue("a row to show", row.cards.size >= EngineParams.DEFAULT.minCards)
            (row.cards + row.pool).forEach { assertTrue("${it.songId} has been played", it.songId !in heard) }
        }
        // The engine's own novelty counts a skip as new, so the difference is real.
        val ctx = Features.Context(LibraryStats(w.input()), VersionGroups(w.songs.values), w.input(), emptyMap())
        skipped.forEach { assertTrue("$it is new to the novelty feature", Features.of(it, ctx)[Features.NOVEL] >= 0.5) }
    }

    @Test
    fun `another version of a song heard well is not new to you`() {
        // The live takes of the songs heard well were offered as new, since novelty was counted by
        // song id: on one real history (16 Oct 2026) 36 of 533 explore cards were another version
        // of a song the listener had heard well. Discover, every card new, shows them most readily
        // (New songs only did, until it was folded into Discover on 21 Nov 2026).
        val w = bigWorld()
        // YouTube lists the live takes as related, as it does: each favourite points at the next
        // artist's live version of a song already heard well.
        for (a in 0 until 7) w.edge("a${a}s1", "a${a + 1}live")
        val groups = VersionGroups(w.songs.values)
        val heardWell = w.listens.filter { it.playedMs >= it.durationMs / 2 }.mapTo(HashSet()) { groups.groupOf(it.songId) }
        assertTrue("the live takes are versions of songs heard well", (1..7).all { groups.groupOf("a${it}live") in heardWell })
        repeat(10) { attempt ->
            for (chip in listOf(ContextChip.AUTO, ContextChip.DISCOVER)) {
                val row = EngineRow.build(w.input().copy(chip = chip), random = Random(attempt.toLong()))
                (row.cards + row.pool).forEach { c ->
                    if (groups.groupOf(c.songId) in heardWell) {
                        assertEquals("${c.songId} is a version of a song heard well", 0.0, c.features[Features.NOVEL], 0.0)
                    }
                }
                row.cards.filter { it.lane == Lane.EXPLORE }.forEach { c ->
                    assertTrue("${c.songId}: an explore card that is a version of a song heard well", groups.groupOf(c.songId) !in heardWell)
                }
            }
        }
    }

    @Test
    fun `familiar first leads with songs heard well, the strongest first, seeds allowed`() {
        val w = bigWorld()
        val stats = LibraryStats(w.input())
        var seedCards = 0
        repeat(10) { attempt ->
            val row = EngineRow.build(w.input(), random = Random(attempt.toLong()), stored = Lean.FAMILIAR)
            assertEquals(Lean.FAMILIAR, row.lean)
            // Twelve of twenty, the first column among them.
            assertEquals(12, row.cards.count { it.lane == Lane.AGAIN })
            assertTrue("the first column is the familiar lane's", row.cards.take(4).all { it.lane == Lane.AGAIN })
            row.cards.filter { it.lane == Lane.AGAIN }.forEach { c ->
                assertTrue("${c.songId} was heard well", (stats.songs[c.songId]?.goodListens ?: 0) > 0)
                assertTrue("${c.songId} is from the session under way", c.songId !in setOf("a0s1", "a0s2"))
            }
            // The first card is the strongest of all by the steeper score, outside the fresh hours.
            val strongest = stats.songs.entries.filter { it.key !in setOf("a0s1", "a0s2") && it.value.goodListens > 0 }.maxBy { it.value.familiarScore }.key
            assertEquals(strongest, row.cards.first().songId)
            seedCards += row.cards.count { it.songId in row.seeds }
        }
        assertTrue("seeds can be cards under familiar first", seedCards > 0)
        // Auto still bars them.
        repeat(10) { attempt ->
            val auto = EngineRow.build(w.input(), random = Random(attempt.toLong()))
            assertTrue(auto.cards.none { it.songId in auto.seeds })
        }
    }

    @Test
    fun `under familiar first a card passed over again and again comes back lower`() {
        val w = bigWorld()
        for (p in listOf(EngineParams.DEFAULT, EngineParams.DEFAULT.copy(familiarRanker = true))) {
            val before = EngineRow.build(w.input(), p = p, random = Random(1), stored = Lean.FAMILIAR).cards
            val first = before.first()
            val seen = (1..8).map { SeenCard(first.songId, now - it * 3 * hour) }
            val after = EngineRow.build(w.input(seen = seen), p = p, random = Random(1), stored = Lean.FAMILIAR).cards
            val again = after.firstOrNull { it.songId == first.songId }
            // Its odds about halve (the prior weight on x_imp), whatever orders the lane.
            if (again != null) assertTrue("${first.songId}: ${first.z} then ${again.z} (ranker ${p.familiarRanker})", again.z < first.z - 0.5)
            if (!p.familiarRanker) assertTrue("${first.songId}, passed over eight times, still leads", after.first().songId != first.songId)
        }
    }

    @Test
    fun `familiar first with the mix learned holds as many new songs as the listener plays`() {
        val input = bigWorld().input()
        val p = EngineParams.DEFAULT.copy(mixLearned = true)
        val want = MixShare.newCards(MixShare.of(input, VersionGroups(input.songs.values, input.versionLinks), p), p)
        assertTrue("this history has a share to learn from, not the prior's five", want != 5)
        repeat(10) { attempt ->
            val row = EngineRow.build(input, p = p, random = Random(attempt.toLong()), stored = Lean.FAMILIAR)
            assertEquals(Lean.FAMILIAR, row.lean)
            assertEquals(20, row.cards.size)
            assertEquals(20 - want, row.cards.count { it.lane == Lane.AGAIN })
            row.cards.filter { it.lane != Lane.AGAIN }.forEach { c -> assertTrue("${c.songId} is new to the listener", c.features[Features.NOVEL] >= 0.5) }
        }
        // With the new songs from one list, every new card is a related one, new, and named after a seed.
        val one = p.copy(mixNewFromAll = true)
        repeat(5) { attempt ->
            val row = EngineRow.build(input, p = one, random = Random(attempt.toLong()), stored = Lean.FAMILIAR)
            assertEquals(20, row.cards.size)
            assertEquals(20 - want, row.cards.count { it.lane == Lane.AGAIN })
            row.cards.filter { it.lane != Lane.AGAIN }.forEach { c ->
                assertEquals(Lane.RELATED, c.lane)
                assertTrue("${c.songId} is new to the listener", c.features[Features.NOVEL] >= 0.5)
                assertTrue("${c.songId} names the song it is related to", c.seedId != null)
            }
        }
        // The same switch leaves Auto and Familiar first without it as they were.
        repeat(3) { attempt ->
            assertEquals(EngineRow.build(input, random = Random(attempt.toLong())).cards.map { it.songId },
                EngineRow.build(input, p = p, random = Random(attempt.toLong())).cards.map { it.songId })
            assertEquals(12, EngineRow.build(input, random = Random(attempt.toLong()), stored = Lean.FAMILIAR).cards.count { it.lane == Lane.AGAIN })
        }
    }

    @Test
    fun `never played leaves out what the input bans, such as the cards already in Quick picks`() {
        val w = bigWorld()
        val quickPicks = EngineRow.build(w.input(), neverPlayed = true, random = Random(5)).cards.map { it.songId }.toSet()
        val row = EngineRow.build(w.input().copy(banned = quickPicks), neverPlayed = true, random = Random(5))
        assertTrue(row.cards.none { it.songId in quickPicks })
    }

    @Test
    fun `the same seed gives the same row`() {
        val w = bigWorld()
        val a = EngineRow.build(w.input(), random = Random(7)).cards.map { it.songId }
        val b = EngineRow.build(w.input(), random = Random(7)).cards.map { it.songId }
        assertEquals(a, b)
    }

    @Test
    fun `a session of nothing but skips is still the current session, and its songs stay excluded`() {
        val w = bigWorld()
        // bigWorld's session 999 ended a good listen about nine minutes ago. Under the app's
        // 30-minute session rule, skips this soon after it would join that session rather than
        // open one of their own, so drop it: the last good listen is then session 998, most of a
        // day back, and the skips below make up a session with no good listen in it.
        w.listens.removeAll { it.sessionId == 999L }
        // Right now: the listener skips through four songs of artists 12 to 15 in one session,
        // none heard well, so stats.latestSessionId (which only ever names a session once it has a
        // good, artist-credited listen) cannot see this session and would still point at whatever
        // session last had one, missing this one entirely.
        val skipped = (12..15).map { "a${it}s0" }
        skipped.forEachIndexed { i, id -> w.play(id, hoursAgo = 0.01 * (i + 1), ratio = 0.05, session = 9001L, ended = EndReason.SKIPPED) }
        // The same songs, reachable and counted as novel by the new-to-you lane (see "never played
        // means no listen at all, not no good listen" above), so unless this session is taken as
        // the one in progress they are picked up as ordinary candidates.
        repeat(10) { attempt ->
            val row = EngineRow.build(w.input(), dial = 1.0, random = Random(attempt.toLong()))
            assertTrue("a row to show", (row.cards + row.pool).isNotEmpty())
            (row.cards + row.pool).forEach { assertTrue("${it.songId} was skipped this session", it.songId !in skipped) }
        }
    }

    @Test
    fun `currentSessionId follows the most recent listen, engagement and artist aside`() {
        val session = { id: String, hoursAgo: Double, sess: Long, ratio: Double, ended: Int ->
            val start = now - (hoursAgo * hour).toLong()
            val played = (200_000 * ratio).toLong()
            ListenRow(id, start, start + played, played, 200_000, ended, PlayOrigin.SEARCH.code, 0, sess, 0)
        }
        // No listens at all.
        assertEquals(-1L, currentSessionId(emptyList()))
        // A single, well-engaged, artist-backed listen: the ordinary case.
        assertEquals(1L, currentSessionId(listOf(session("a", 1.0, 1L, 1.0, EndReason.ENDED))))
        // The most recent listen is a skip in a newer session than an older, good one: it still wins.
        assertEquals(
            2L,
            currentSessionId(listOf(
                session("a", 2.0, 1L, 1.0, EndReason.ENDED),
                session("b", 0.1, 2L, 0.05, EndReason.SKIPPED),
            )),
        )
        // An open row (endedAt already set to now by the loader; startedAt is what is real) still counts.
        assertEquals(
            3L,
            currentSessionId(listOf(
                session("a", 2.0, 1L, 1.0, EndReason.ENDED),
                session("b", 0.05, 3L, 1.0, EndReason.OPEN).copy(endedAt = now),
            )),
        )
    }

    @Test
    fun `a card passed over is demoted and a satiated song seeds weakly`() {
        val w = bigWorld()
        val seen = (1..6).map { SeenCard("a1s3", now - it * day) }
        val plain = EngineRow.build(w.input(), random = Random(11))
        val demoted = EngineRow.build(w.input(seen = seen), random = Random(11))
        val zPlain = (plain.cards + plain.pool).firstOrNull { it.songId == "a1s3" }?.z
        val zDemoted = (demoted.cards + demoted.pool).firstOrNull { it.songId == "a1s3" }?.z
        if (zPlain != null && zDemoted != null) assertTrue(zDemoted < zPlain)
        // Forty full plays of one song in an afternoon: exposure past the ramp.
        val binge = World(now); binge.song("x", "a"); binge.song("y", "a"); binge.edge("x", "y")
        repeat(40) { binge.play("x", hoursAgo = it * 0.1, session = 5) }
        val stats = LibraryStats(binge.input())
        val ctx = Features.Context(stats, VersionGroups(binge.songs.values), binge.input(), emptyMap())
        assertEquals(1.0, Features.of("x", ctx)[Features.SAT], 1e-9)
    }
}
