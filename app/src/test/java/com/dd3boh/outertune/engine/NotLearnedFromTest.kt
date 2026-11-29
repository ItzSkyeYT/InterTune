/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.constants.EndReason
import com.dd3boh.outertune.constants.PlayOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * A play not to learn from (someone else's song in a listening room, together/WhoAdded, a queue told "Don't learn from
 * this", a session forgotten) was heard, and that is all the engine makes of it.
 *
 * Its value was always 0, and it was still counted as a song heard well: a tester's host played three songs in a room,
 * 80 seconds of each, and two and a half hours later they were Quick picks ("Goes with what you play together", "A
 * wildcard from your related songs"), in three of four rows (29 Nov 2026).
 */
class NotLearnedFromTest {
    private val now = 1_789_135_200_000L
    private val songs = LinkedHashMap<String, SongRow>()

    private fun song(id: String, artist: String, title: String = "Song $id") {
        songs[id] = SongRow(id, title, "art_$artist", artist, false, null, false)
    }

    private fun play(id: String, hoursAgo: Double, learn: Boolean = true, session: Long = 1L, ratio: Double = 0.56): ListenRow {
        val start = now - (hoursAgo * 3_600_000).toLong()
        val played = (145_000 * ratio).toLong()
        return ListenRow(id, start, start + played, played, 145_000L, EndReason.SKIPPED, PlayOrigin.QUEUE.code, 0, session, 0, learn)
    }

    /** Everything the engine makes of what was heard, song by song and artist by artist, but for having been heard. */
    private fun taste(listens: List<ListenRow>): Any {
        val s = LibraryStats(EngineInput(now, songs, listens, emptyList()))
        val bySong = s.songs.mapValues { (_, st) ->
            listOf(st.activation, st.oldActivation, st.bucketActivation, st.exposure, st.goodStarts.toList(), st.lastGoodAt, st.goodListens)
        }.filterValues { it != listOf(0.0, 0.0, 0.0, 0.0, emptyList<Long>(), 0L, 0) }
        val byArtist = s.artists.mapValues { (_, a) ->
            listOf(a.strength, a.goodListens, a.positiveShort, a.positiveLong, a.goodByBucket.toList(), a.goodTagged)
        }.filterValues { it != listOf(0.0, 0, 0.0, 0.0, List(8) { 0 }, 0) }
        return listOf(
            bySong, byArtist, s.sessionArtists, s.latestSessionId, s.goodByBucket.toList(), s.goodInContextWindow,
            s.goodTaggedAll, s.goodTaggedInWindow,
        )
    }

    @Test
    fun `it was heard, and it counts for nothing else`() {
        song("theirs", "host")
        val stats = LibraryStats(EngineInput(now, songs, listOf(play("theirs", 2.5, learn = false)), emptyList()))
        val heard = stats.songs.getValue("theirs")
        assertEquals("heard once", 1, heard.listens)
        assertEquals("and lately, so the rows leave it out", now - (2.5 * 3_600_000).toLong(), heard.lastStartedAt)
        assertEquals(taste(emptyList()), taste(listOf(play("theirs", 2.5, learn = false))))
        // The same play, learned from, does count: the test can tell.
        assertFalse(taste(emptyList()) == taste(listOf(play("theirs", 2.5))))
    }

    @Test
    fun `what others play changes none of this phone's own numbers`() {
        song("mine", "a"); song("also mine", "b"); song("theirs", "host")
        val own = listOf(play("mine", 5.0), play("also mine", 4.5), play("mine", 30.0, session = 2L), play("also mine", 400.0, session = 3L))
        // In the same sessions and after them, this phone's own songs too, more often than a session counts.
        val room = List(6) { play("mine", 3.0 - it * 0.1, learn = false) } +
            listOf(play("theirs", 2.5, learn = false), play("theirs", 29.0, learn = false, session = 2L), play("also mine", 2.2, learn = false, session = 4L))
        assertEquals(taste(own), taste(own + room))
    }

    @Test
    fun `what others play does not say what the last hour sounded like`() {
        song("mine", "a", "One"); song("theirs", "host", "Two (Slowed + Reverb)"); song("theirs too", "host", "Three (Slowed)")
        fun context(learn: Boolean): TagFit.Context {
            val input = EngineInput(now, songs, listOf(play("theirs", 0.1, learn), play("theirs too", 0.2, learn), play("mine", 0.3)), emptyList())
            return Features.Context(LibraryStats(input), VersionGroups(input.songs.values, input.versionLinks), input, emptyMap()).tagContext
        }
        assertTrue("learned from, they do", context(learn = true).treatedShare > 0.5)
        assertEquals(0.0, context(learn = false).treatedShare, 1e-9)
    }

    /** The tester's evening: two songs of their own, then three of the host's in a room, and Home two and a half hours on. */
    private fun evening(learn: Boolean): EngineInput {
        songs.clear()
        val edges = ArrayList<Edge>()
        for (a in 0 until 12) for (i in 0 until 4) song("near${a}_$i", "near$a")
        for (a in 0 until 12) for (i in 0 until 4) song("far${a}_$i", "far$a")
        val theirs = listOf("stay", "respect", "age")
        song("rocking", "mine0"); song("jingle", "mine1")
        theirs.forEachIndexed { i, id -> song(id, "host$i") }
        for (seed in listOf("rocking", "jingle")) for (a in 0 until 12) for (i in 0 until 4) edges += Edge(seed, "near${a}_$i")
        for (seed in theirs) for (a in 0 until 12) for (i in 0 until 4) edges += Edge(seed, "far${a}_$i")
        val listens = listOf(play("rocking", 3.2, ratio = 0.8), play("jingle", 3.1)) + theirs.mapIndexed { i, id -> play(id, 2.9 - i * 0.03, learn) }
        return EngineInput(now, songs, listens, edges)
    }

    @Test
    fun `the songs a host played in a room are no picks of this phone's, and lead to none`() {
        val theirs = setOf("stay", "respect", "age")
        fun rows(learn: Boolean) = (1L..40L).map { EngineRow.build(evening(learn), random = Random(it)) }
        val learned = rows(learn = true)
        // Learned from, they are what the row starts from (a seed is never a card itself) and lead to others.
        assertTrue("the test can tell", learned.any { row -> row.seeds.any { it in theirs } })
        assertTrue("and can tell where they lead", learned.any { row -> row.cards.any { it.songId.startsWith("far") } })
        for (row in rows(learn = false)) {
            assertTrue("a row is built all the same", row.cards.isNotEmpty())
            // Nothing of this phone's own leads to these songs or to the ones their lists name: hearing them is the only way in.
            val picked = (row.cards + row.pool).filter { it.songId in theirs || it.songId.startsWith("far") || it.seedId in theirs }
            assertTrue(picked.joinToString { "${it.songId} (${it.lane}, ${it.reasons})" }, picked.isEmpty())
            assertTrue("seeds: ${row.seeds}", row.seeds.none { it in theirs })
        }
    }
}
