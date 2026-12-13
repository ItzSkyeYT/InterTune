/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recs.rank

import com.dd3boh.outertune.recs.CandidatePool
import com.dd3boh.outertune.recs.Origin
import com.dd3boh.outertune.recs.RecentReferrers
import com.dd3boh.outertune.recs.SourceList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ln1p

class RankFeaturesTest {
    private val hour = 3_600_000L
    private val day = 24 * hour

    /**
     * Three sessions a day apart, each a few songs three minutes apart, the build an hour after the last:
     * session 0 (day 0): a, b, c; session 1 (day 1): a, b, d; session 2 (day 2): b, e. Artists: a, b by x; c, d by y; e by z.
     * Related lists: a names n1 (first) and d; e names n1 (second) and n2; n3 only by artist x's songs.
     */
    private val artist = mapOf("a" to "x", "b" to "x", "c" to "y", "d" to "y", "e" to "z", "n1" to "w", "n2" to "y", "n3" to "x")
    private fun play(id: String, d: Int, k: Int, s: Long) = Played(id, d * day + k * 180_000L, d * day + k * 180_000L + 170_000L, s)
    private val played = listOf(
        play("a", 0, 0, 0), play("b", 0, 1, 0), play("c", 0, 2, 0),
        play("a", 1, 0, 1), play("b", 1, 1, 1), play("d", 1, 2, 1),
        play("b", 2, 0, 2), play("e", 2, 1, 2),
    )
    private val now = 2 * day + 180_000L + 170_000L + hour
    private val pool = CandidatePool.gather(listOf(
        SourceList(Origin.YOUTUBE_RELATED, "a", listOf("n1", "d")),
        SourceList(Origin.YOUTUBE_RELATED, "e", listOf("b", "n1", "n2")),
        SourceList(Origin.HEARD, null, listOf("e", "b", "d", "a", "c")),
        SourceList(Origin.ARTIST_SONGS, "x", listOf("a", "b", "n3")),
    ))
    private val input = RankInput(now, 0, played, { artist[it] }, pool)
    private val features = RankFeatures(input)
    private fun x(id: String, isNew: Boolean) = features.of(pool[id]!!, isNew)
    private fun v(row: DoubleArray, name: String) = row[RankFeatures.NAMES.indexOf(name).also { require(it >= 0) { "no feature $name" } }]

    @Test
    fun `every feature has a name, and every value is finite and kept at a float's precision`() {
        assertEquals(RankFeatures.NAMES.size, RankFeatures.NAMES.toSet().size)
        for (id in listOf("a", "b", "c", "d", "e")) for (row in listOf(x(id, false))) {
            assertEquals(RankFeatures.NAMES.size, row.size)
            for ((i, f) in row.withIndex()) {
                assertTrue("${RankFeatures.NAMES[i]} of $id is $f", f.isFinite())
                assertEquals("${RankFeatures.NAMES[i]} of $id", f.toFloat().toDouble(), f, 0.0)
            }
        }
        for (id in listOf("n1", "n2", "n3")) x(id, true).forEach { assertTrue(it.isFinite()) }
    }

    @Test
    fun `a song's own listening`() {
        val b = x("b", false)
        assertEquals(0.0, v(b, "k_new"), 0.0)
        assertEquals(ln1p(3.0).toFloat().toDouble(), v(b, "s_plays"), 0.0)
        assertEquals(ln1p(3.0).toFloat().toDouble(), v(b, "s_sessions"), 0.0)
        // b opened the last session only.
        assertEquals(ln1p(1.0).toFloat().toDouble(), v(b, "s_opens"), 0.0)
        assertEquals(0.0, v(b, "s_open_ago"), 0.0)
        assertEquals(1.0 / 3, v(b, "s_open_share"), 1e-6)
        // e was heard after b, so one song since; b is in the last session, second from its end.
        assertEquals(ln1p(1.0).toFloat().toDouble(), v(b, "s_since"), 0.0)
        assertEquals(1.0, v(b, "s_in_last"), 0.0)
        assertEquals(1.0, v(b, "s_last_pos"), 0.0)
        // a opened sessions 0 and 1, the last two sessions ago.
        val a = x("a", false)
        assertEquals(ln1p(2.0).toFloat().toDouble(), v(a, "s_opens"), 0.0)
        assertEquals(ln1p(1.0).toFloat().toDouble(), v(a, "s_open_ago"), 0.0)
        assertEquals(0.0, v(a, "s_in_last"), 0.0)
        assertEquals(-1.0, v(a, "s_last_pos"), 0.0)
        // c never opened a session.
        assertEquals(-1.0, v(x("c", false), "s_open_ago"), 0.0)
    }

    @Test
    fun `what came after what`() {
        // The last song heard is e; nothing ever came after e inside a session, so nothing follows from it.
        assertEquals(0.0, v(x("b", false), "s_next"), 0.0)
        // The last session's songs are e (weight 1) and b (a half); after b came c, d and e once each, after e nothing.
        assertEquals(1.0 / 3, v(x("c", false), "s_after_sess"), 1e-6)
        assertEquals(1.0 / 3, v(x("d", false), "s_after_sess"), 1e-6)
        // Sessions holding b (0 and 1) were followed by sessions opened by a and b: b's share of what came next, a half each.
        assertEquals(0.5, v(x("a", false), "s_next_sess"), 1e-6)
        assertEquals(0.5, v(x("b", false), "s_next_sess"), 1e-6)
        // The last session was opened by b, which opened no earlier session: nothing to say about what opens next.
        assertEquals(0.0, v(x("a", false), "s_open_after_open"), 0.0)
    }

    @Test
    fun `a new song's related lists, votes and places`() {
        val n1 = x("n1", true)
        assertEquals(1.0, v(n1, "k_new"), 0.0)
        assertEquals(-1.0, v(n1, "s_hours"), 0.0)
        assertEquals(0.0, v(n1, "s_plays"), 0.0)
        // Named by a (heard 3 songs ago) and e (heard last): step 4's vote exactly.
        val since = RecentReferrers.since(played.asReversed().map { it.songId })
        assertEquals(RecentReferrers.vote(listOf("a", "e"), since).toFloat().toDouble(), v(n1, "r_vote"), 0.0)
        assertEquals(ln1p(2.0).toFloat().toDouble(), v(n1, "r_vias"), 0.0)
        assertEquals(0.0, v(n1, "r_since"), 0.0)          // log1p(0): the last song heard names it
        assertEquals(1.0, v(n1, "r_last_song"), 0.0)
        assertEquals(1.0, v(n1, "r_last_sess"), 0.0)     // e of the last session names it; b does not
        assertEquals(0.0, v(n1, "r_best_place"), 0.0)    // first in a's list
        assertEquals(1.0, v(n1, "r_place_newest"), 0.0)  // second in e's
        assertEquals(1.0, v(n1, "o_related"), 0.0)
        // n3: only artist x's songs offer it; nothing related, the artist strongly played.
        val n3 = x("n3", true)
        assertEquals(0.0, v(n3, "r_vote"), 0.0)
        assertEquals(-1.0, v(n3, "r_since"), 0.0)
        assertEquals(-1.0, v(n3, "r_best_place"), 0.0)
        assertEquals(1.0, v(n3, "o_artist_songs"), 0.0)
        assertEquals(ln1p(5.0).toFloat().toDouble(), v(n3, "a_plays"), 0.0)     // a twice, b three times
        assertEquals(ln1p(2.0).toFloat().toDouble(), v(n3, "a_distinct"), 0.0)
        // w, n1's artist, was never heard.
        assertEquals(-1.0, v(n1, "a_hours"), 0.0)
        assertEquals(0.0, v(n1, "a_plays"), 0.0)
    }

    @Test
    fun `the build's own context, the same for every candidate`() {
        val a = x("a", false); val n2 = x("n2", true)
        for (name in RankFeatures.NAMES.filter { it.startsWith("c_") }) assertEquals(name, v(a, name), v(n2, name), 0.0)
        assertEquals(ln1p(1.0).toFloat().toDouble(), v(a, "c_gap_h"), 1e-6)
        assertEquals(ln1p(2.0).toFloat().toDouble(), v(a, "c_last_sess_len"), 0.0)
        assertEquals(ln1p(8.0).toFloat().toDouble(), v(a, "c_plays"), 0.0)
        assertEquals(5.0 / 8, v(a, "c_new_share"), 1e-6)
    }

    @Test
    fun `the same input gives the same features`() {
        val again = RankFeatures(RankInput(now, 0, played.toList(), { artist[it] }, pool))
        for (e in pool.all) assertTrue(e.songId, features.of(e, e.songId.startsWith("n")).contentEquals(again.of(e, e.songId.startsWith("n"))))
    }

    @Test
    fun `what the prefilter reads of a song is the very number its whole row gives, for every song and both kinds`() {
        // 12 Dec 2026, his "make it FASTER": a build works out these alone for every song of the pool, and the whole row for
        // the songs kept, so the prefilter keeps the same songs.
        val random = kotlin.random.Random(5)
        for (round in 0 until 20) {
            val ids = (0 until 60).map { "s$it" }
            val artists = (0 until 8).map { "a$it" }
            val artistOf = ids.associateWith { artists[random.nextInt(artists.size)] }
            var t = 0L
            var session = 0L
            val heard = ArrayList<Played>()
            repeat(random.nextInt(0, 120)) {
                if (random.nextInt(6) == 0) session++
                t += random.nextLong(60_000L, 3 * hour)
                heard += Played(ids[random.nextInt(30)], t, t + 170_000L, session)
            }
            val lists = ArrayList<SourceList>()
            for (via in ids.shuffled(random).take(25)) {
                val origin = listOf(Origin.YOUTUBE_RELATED, Origin.LASTFM_SIMILAR, Origin.LISTENBRAINZ_SIMILAR, Origin.YOUTUBE_RADIO).random(random)
                lists += SourceList(origin, via, List(random.nextInt(1, 12)) { ids[random.nextInt(ids.size)] })
            }
            lists += SourceList(Origin.HEARD, null, heard.map { it.songId }.distinct().reversed())
            lists += SourceList(Origin.ARTIST_SONGS, artists[0], ids.filter { artistOf[it] == artists[0] })
            val pool = CandidatePool.gather(lists)
            val f = RankFeatures(RankInput(t + random.nextLong(0, 5 * day), random.nextInt(-120, 121), heard, { artistOf[it] }, pool))
            for (e in pool.all) for (isNew in listOf(true, false)) {
                val whole = f.of(e, isNew)
                val some = f.prefilterRow(e, isNew)
                val names = if (isNew) RankFeatures.PREFILTERED.second else RankFeatures.PREFILTERED.first
                for (name in names) {
                    val at = RankFeatures.NAMES.indexOf(name)
                    assertEquals("round $round, ${e.songId} new=$isNew, $name", whole[at], some[at], 0.0)
                }
            }
        }
        // And what the app's prefilter reads is what it works out.
        assertTrue(RankFeatures.PREFILTERED.first.containsAll(RankPrefilter.OF_READS.first))
        assertTrue(RankFeatures.PREFILTERED.second.containsAll(RankPrefilter.OF_READS.second))
        assertEquals(RankPrefilter.OF_READS, RankPrefilter.DUMP.reads)
    }
}
