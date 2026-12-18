/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.constants.EndReason
import com.dd3boh.outertune.constants.PlayOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The run's mood lifts what it points to, softly, and only while there is a run of chosen songs (MoodRun). */
class MoodRunTest {

    private val minute = 60_000L
    private val now = 1_800_000_000_000L

    private fun song(id: String, artist: String) = SongRow(id, id, artist, artist)
    private fun heard(id: String, ago: Long, learn: Boolean = true, depth: Int = 0, origin: PlayOrigin = PlayOrigin.SEARCH,
                      played: Long = 3 * minute, session: Long = 1L) =
        ListenRow(id, now - ago, now - ago + played, played, 3 * minute, EndReason.ENDED, origin.code, depth, session, 0, learn = learn)

    private val songs = listOf("a" to "art1", "b" to "art2", "c" to "art3", "d" to "art4", "e" to "art5", "f" to "art6", "g" to "art7",
        "x" to "art1").associate { (id, artist) -> id to song(id, artist) }
    private val groups = VersionGroups(songs.values, emptyList())

    @Test
    fun `the run is what was chosen and heard in this session, never a room's song, a radio's or a skip`() {
        val input = EngineInput(now, songs, listOf(
            heard("a", 10 * minute), heard("b", 20 * minute),
            heard("c", 25 * minute, learn = false),                          // someone else's in a room
            heard("d", 30 * minute, depth = 3, origin = PlayOrigin.RADIO),   // a radio's autoplay
            heard("e", 35 * minute, played = 5_000L),                        // skipped at once
            heard("f", 40 * minute, depth = 2, origin = PlayOrigin.ALBUM),   // inside an album chosen
            heard("g", 50 * minute, session = 0L),                           // an earlier session
            heard("x", 3 * 60 * minute),                                     // too long ago
        ), emptyList())
        val run = MoodRun.of(input, groups)!!
        assertEquals(setOf("a", "b", "f"), run.songs)
        assertEquals(setOf("art1", "art2", "art6"), run.artists)
        assertNull("nothing chosen in the window: no mood, today's row", MoodRun.of(input.copy(listens = listOf(heard("x", 3 * 60 * minute))), groups))
    }

    @Test
    fun `a song its lists name twice fits fully, once by half, its artist's songs a little, the run's own nothing`() {
        val run = MoodRun.Run(setOf("a", "b"), setOf("a", "b"), setOf("art1", "art2"))
        val bySeed = mapOf("a" to listOf(Edge("a", "n1"), Edge("a", "n2"), Edge("a", "n2")), "b" to listOf(Edge("b", "n1")), "z" to listOf(Edge("z", "n3")))
        val named = MoodRun.named(run, bySeed, groups)
        assertEquals("a's list naming n2 twice counts once", mapOf("n1" to 2, "n2" to 1), named)
        assertEquals(1.0, MoodRun.fit("n1", "n1", "art9", run, named), 1e-9)
        assertEquals(0.5, MoodRun.fit("n2", "n2", "art9", run, named), 1e-9)
        assertEquals("by an artist of the run", 0.6, MoodRun.fit("x", "x", "art1", run, named), 1e-9)
        assertEquals("named only by a song outside the run", 0.0, MoodRun.fit("n3", "n3", "art9", run, named), 1e-9)
        assertEquals("a song of the run itself", 0.0, MoodRun.fit("a", "a", "art1", run, named), 1e-9)
        assertEquals(MoodRun.WEIGHT_NEW, MoodRun.lift(true, 1.0), 1e-9)
        assertEquals("familiar at half", MoodRun.WEIGHT_NEW / 2, MoodRun.lift(false, 1.0), 1e-9)
    }

    @Test
    fun `the learned row adds the lift to its score, and the judges can turn it off`() {
        val learned = File("src/main/java/com/dd3boh/outertune/engine/LearnedOrder.kt").readText()
        assertTrue(learned.contains("val run = if (options.mood) MoodRun.of(input, groups, p) else null"))
        assertTrue(learned.contains("val mood = if (run == null) 0.0 else MoodRun.lift(c.isNew[i], MoodRun.fit(id, c.group[i], c.artist[i], run, named))"))
        assertTrue(learned.contains("+ wLike * liked(id, input) + mood, c.latest[i])"))
    }
}
