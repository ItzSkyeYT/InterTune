/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.home

import com.dd3boh.outertune.constants.EndReason
import com.dd3boh.outertune.constants.SimilarSource
import com.dd3boh.outertune.engine.BuiltRow
import com.dd3boh.outertune.engine.Edge
import com.dd3boh.outertune.engine.EngineInput
import com.dd3boh.outertune.engine.ExclusionRow
import com.dd3boh.outertune.engine.Lean
import com.dd3boh.outertune.engine.ListenRow
import com.dd3boh.outertune.engine.SongRow
import com.dd3boh.outertune.engine.VersionLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The next pull's row built ahead (NextRow, 12 Dec 2026, his pulls "TOO SLOW"): it stands only for the row on screen it
 * was built after, under the same chip, lean, Familiarity, Adventurousness, source of similar songs and seeds turned
 * down, from an input nothing was added to since (a song played or still playing ended, a like, a list, a song turned
 * down), in the same part of the day and for three hours at most; a pull with anything else builds as before.
 */
class NextRowTest {
    private fun listen(id: Long, endReason: Int = EndReason.ENDED) =
        ListenRow("s$id", startedAt = id * 1000, endedAt = id * 1000 + 500, playedMs = 500, durationMs = 1000, endReason = endReason,
            origin = 0, autoplayDepth = 0, sessionId = 1, tzOffsetMin = 60, id = id)

    private val songs = mapOf("s1" to SongRow("s1", "One", "a", "A"), "s2" to SongRow("s2", "Two", "a", "A"))
    private val edges = listOf(Edge("s1", "s2"))
    private val input = EngineInput(now = 10_000, songs = songs, listens = listOf(listen(1), listen(2, EndReason.OPEN)), edges = edges,
        versionLinks = listOf(VersionLink("s1", "s2")), exclusions = listOf(ExclusionRow(2, "x")))
    private val under = NextRow.Under(chip = 0, lean = Lean.FAMILIAR, familiarity = 25, dial = 50, mode = SimilarSource.YOUTUBE, notSeeds = emptySet())
    private val shown = BuiltRow(emptyList(), emptyList(), emptyList(), emptyMap())

    @Test
    fun `the input's stamp holds while nothing is added to it, a later clock in the same part of the day included`() {
        val stamp = NextRow.stampOf(input)
        // The same kept songs and lists, the clock on: the same stamp.
        assertEquals(stamp, NextRow.stampOf(input.copy(now = 99_000)))
        // Rebuilt but equal (a whole read again, a copy): the same.
        assertEquals(stamp, NextRow.stampOf(input.copy(songs = HashMap(songs), edges = ArrayList(edges), versionLinks = input.versionLinks.toList(),
            exclusions = input.exclusions.toList())))
        // Listens read again, the same ones: the same.
        assertEquals(stamp, NextRow.stampOf(input.copy(listens = input.listens.toList())))
    }

    @Test
    fun `a song played, the one playing ended, a like or a list, a song turned down or a version link changes it`() {
        val stamp = NextRow.stampOf(input)
        assertNotEquals(stamp, NextRow.stampOf(input.copy(listens = input.listens + listen(3))))
        assertNotEquals(stamp, NextRow.stampOf(input.copy(listens = listOf(listen(1), listen(2, EndReason.ENDED)))))
        // A like: the keeper hands another map of songs.
        assertNotEquals(stamp, NextRow.stampOf(input.copy(songs = HashMap(songs).apply { put("s1", getValue("s1").copy(liked = true)) })))
        assertNotEquals(stamp, NextRow.stampOf(input.copy(edges = edges + Edge("s2", "s1"))))
        assertNotEquals(stamp, NextRow.stampOf(input.copy(exclusions = input.exclusions + ExclusionRow(1, "s2"))))
        assertNotEquals(stamp, NextRow.stampOf(input.copy(versionLinks = emptyList())))
        // Changed in place, the same objects: changed all the same.
        val inPlaceSongs = HashMap(songs)
        val inPlaceEdges = ArrayList(edges)
        val inPlace = input.copy(songs = inPlaceSongs, edges = inPlaceEdges)
        val first = NextRow.stampOf(inPlace)
        inPlaceSongs["s2"] = inPlaceSongs.getValue("s2").copy(title = "Deux")
        val second = NextRow.stampOf(inPlace)
        assertNotEquals(first, second)
        inPlaceEdges[0] = Edge("s1", "s2", 3)
        assertNotEquals(second, NextRow.stampOf(inPlace))
        // A version link replaced by another, as many as before.
        assertNotEquals(stamp, NextRow.stampOf(input.copy(versionLinks = listOf(VersionLink("s2", "s1")))))
        // Another part of the day (the row is built for its own: Features' bucket share, the seeds), another offset.
        assertNotEquals(stamp, NextRow.stampOf(input.copy(bucket = 3)))
        assertNotEquals(stamp, NextRow.stampOf(input.copy(tzOffsetMin = 120)))
    }

    @Test
    fun `a row built ahead stands only for the row on screen it followed, under the same choices and the same input`() {
        val stamp = NextRow.stampOf(input)
        assertTrue(NextRow.stands(shown, shown, under, under, stamp, stamp, 0))
        // Another row on screen (a chip, Playing now's return), even an equal one.
        assertFalse(NextRow.stands(shown, shown.copy(), under, under, stamp, stamp, 0))
        assertFalse(NextRow.stands(shown, null, under, under, stamp, stamp, 0))
        // Another choice.
        for (other in listOf(under.copy(chip = 1), under.copy(lean = Lean.AUTO), under.copy(familiarity = 40), under.copy(dial = 70),
            under.copy(mode = SimilarSource.BOTH), under.copy(notSeeds = setOf("s1")))) {
            assertFalse(other.toString(), NextRow.stands(shown, shown, under, other, stamp, stamp, 0))
        }
        // Another input, or a part not read yet.
        assertFalse(NextRow.stands(shown, shown, under, under, stamp, NextRow.stampOf(input.copy(listens = input.listens + listen(3))), 0))
        assertFalse(NextRow.stands(shown, shown, null, under, stamp, stamp, 0))
        assertFalse(NextRow.stands(shown, shown, under, under, null, stamp, 0))
    }

    @Test
    fun `a row built ahead stands three hours at most, and never from a clock set back`() {
        val stamp = NextRow.stampOf(input)
        assertTrue(NextRow.stands(shown, shown, under, under, stamp, stamp, NextRow.MAX_AGE_MS - 1))
        assertFalse(NextRow.stands(shown, shown, under, under, stamp, stamp, NextRow.MAX_AGE_MS))
        assertFalse(NextRow.stands(shown, shown, under, under, stamp, stamp, -1))
        assertEquals(3 * 3_600_000L, NextRow.MAX_AGE_MS)
        // A pull in the next part of the day, an hour later: its input's stamp is another.
        assertFalse(NextRow.stands(shown, shown, under, under, stamp, NextRow.stampOf(input.copy(now = input.now + 3_600_000, bucket = 1)), 3_600_000))
        assertFalse(NextRow.mayStand(shown, shown, under, under, stamp, stamp, NextRow.MAX_AGE_MS))
    }

    @Test
    fun `a build under way may still stand while what it has read so far is what the pull has`() {
        val stamp = NextRow.stampOf(input)
        assertTrue(NextRow.mayStand(shown, shown, null, under, null, stamp, 0))
        assertTrue(NextRow.mayStand(shown, shown, under, under, null, stamp, 0))
        assertFalse(NextRow.mayStand(shown, shown, under.copy(chip = 1), under, null, stamp, 0))
        assertFalse(NextRow.mayStand(shown, shown, under, under, NextRow.stampOf(input.copy(listens = emptyList())), stamp, 0))
        assertFalse(NextRow.mayStand(shown, shown.copy(), null, under, null, stamp, 0))
    }
}
