/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.recs.Origin
import com.dd3boh.outertune.recs.together.ArrayBytes
import com.dd3boh.outertune.recs.together.TogetherKey
import com.dd3boh.outertune.recs.together.TogetherLists
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The played-together lists as edges of the engine's input (Unreleased.PLAYED_TOGETHER, PlayedTogetherEdges), over
 * together-sample.itpt (four seeds and their neighbours from the 14 days of 20 Dec 2026; together-sample.txt says it in
 * words), read through the mapped reader the app uses.
 */
class PlayedTogetherEdgesTest {
    private val sample = File("src/test/resources/engine/together-sample.itpt")
    private val lists: TogetherLists = TogetherLists.open(MappedListsBytes.map(sample)!!)!!

    /** Bohemian Rhapsody's neighbours in the sample, in order, as keys. */
    private val bohemian: List<String> = File("src/test/resources/engine/together-sample.txt").readLines()
        .first { it.startsWith("queen — bohemian rhapsody\t") }.split('\t').drop(1).filter { it.isNotEmpty() }
        .map { it.substring(0, it.lastIndexOf(" (")) }

    private fun row(id: String, title: String, artist: String) = SongRow(id, title, "a-$artist", artist)

    /** Songs as YouTube names them; the seed, two of its neighbours, one song the file never names. */
    private val songs = listOf(
        row("seed", "Queen – Bohemian Rhapsody (Official Video Remastered)", "Queen"),
        row("company", "Good Company (Remastered 2011)", "Queen"),
        row("lady", "Queen - Sweet Lady (Official Lyric Video)", "Queen"),
        row("prophet", "The Prophet's Song", "Queen"),
        row("other", "A Song Nobody Plays", "Queen"),
    )

    @Test
    fun `the mapped reader reads the file as an array does`() {
        val array = TogetherLists.open(ArrayBytes(sample.readBytes()))!!
        assertEquals(array.rows, lists.rows)
        for (r in 0 until lists.rows) {
            assertEquals(array.hashOf(r), lists.hashOf(r))
            assertEquals(array.neighbours(r).toList(), lists.neighbours(r).toList())
            assertEquals(array.weights(r).toList(), lists.weights(r).toList())
            assertEquals(array.name(r), lists.name(r))
        }
    }

    @Test
    fun `a seed's neighbours on the phone join its edges, after them, in the lists' order, each pair once`() {
        val stored = listOf(Edge("seed", "lady"), Edge("seed", "other"), Edge("other", "seed"))
        val together = PlayedTogetherEdges(lists).also { it.reset(songs) }
        val merged = together.merge(stored)
        // YouTube's own edges first, as stored; the one the lists name too gains their bit.
        assertEquals(Edge("seed", "lady", Provenance.YOUTUBE or Provenance.TOGETHER), merged[0])
        assertEquals(Edge("seed", "other"), merged[1])
        // Then the lists' neighbours the phone holds and the seed's list did not have, in the lists' order.
        val keyOf = songs.associate { it.id to TogetherKey.key(it.title, it.artistName) }
        val want = bohemian.mapNotNull { k -> songs.firstOrNull { keyOf[it.id] == k }?.id }.filter { it != "lady" }
        assertEquals(listOf("company", "prophet").sorted(), want.sorted())
        assertEquals(want.map { Edge("seed", it, Provenance.TOGETHER) }, merged.subList(2, 2 + want.size))
        // A seed the file does not know keeps its edges as they were.
        assertEquals(Edge("other", "seed"), merged.last())
        assertEquals(stored.size + want.size, merged.size)
        assertEquals(merged.size, merged.map { it.seedId to it.songId }.toSet().size)
    }

    @Test
    fun `without an index nothing changes, and songs added later are found`() {
        val stored = listOf(Edge("seed", "lady"))
        val together = PlayedTogetherEdges(lists)
        assertEquals(stored, together.merge(stored))
        together.reset(songs.filter { it.id != "prophet" })
        assertTrue(together.merge(stored).none { it.songId == "prophet" })
        together.add(listOf(songs.first { it.id == "prophet" }))
        assertTrue(together.merge(stored).any { it.songId == "prophet" && it.sources == Provenance.TOGETHER })
        // A kept input restored from a snapshot builds it from the table once, and never again.
        val fresh = PlayedTogetherEdges(lists)
        var reads = 0
        fresh.ensure { reads++; songs }
        fresh.ensure { reads++; songs }
        assertEquals(1, reads)
        assertTrue(fresh.merge(stored).size > 1)
    }

    @Test
    fun `the pool and the cards tell the lists' songs by their own origin`() {
        val together = PlayedTogetherEdges(lists).also { it.reset(songs) }
        val edges = together.merge(listOf(Edge("seed", "lady")))
        val input = EngineInput(now = 1_000_000L, songs = songs.associateBy { it.id }, listens = emptyList(), edges = edges)
        val pool = PoolSources.pool(input)
        assertEquals(Origin.PLAYED_TOGETHER.bit, pool["company"]!!.origins)
        assertEquals(Origin.YOUTUBE_RELATED.bit or Origin.PLAYED_TOGETHER.bit, pool["lady"]!!.origins)
        assertEquals(Provenance.TOGETHER, PoolSources.listBits(Provenance.TOGETHER))
        assertEquals(Provenance.YOUTUBE or Provenance.TOGETHER, PoolSources.listBits(Provenance.YOUTUBE or Provenance.TOGETHER))
        // One song at a time, as a build tags its cards, the same.
        val origins = PoolSources.songOrigins(input)
        for (id in listOf("company", "lady", "prophet")) assertEquals(id, pool[id]!!.origins, origins.of(id))
        // Never the second source: the split and the evidence see none of it.
        assertEquals(0, Provenance.TOGETHER and Provenance.SPLIT)
        assertEquals(false, Provenance.isEvidence(Provenance.TOGETHER or Provenance.CONTESTED))
        assertEquals(false, Provenance.both(Provenance.YOUTUBE or Provenance.TOGETHER))
    }

    @Test
    fun `the pinned file is the one the release folder holds`() {
        val sums = File("../../../experiments/features/recs-model/release/together-lists-1/SHA256SUMS")
        if (!sums.isFile) return // the release folder is the project's, outside the repository: checked where it is
        val lines = sums.readLines().associate { it.substringAfter("  ") to it.substringBefore("  ") }
        assertEquals(PlayedTogetherFile.SHA256, lines[PlayedTogetherFile.NAME])
        assertEquals(PlayedTogetherFile.GZ_SHA256, lines[PlayedTogetherFile.NAME + ".gz"])
        assertNotNull(PlayedTogetherFile.URL.takeIf { it.endsWith("/${PlayedTogetherFile.TAG}/${PlayedTogetherFile.NAME}.gz") })
    }
}
