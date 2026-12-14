/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.recs.Origin
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

/**
 * A build's one pass over the edges (EdgeIndex, 12 Dec 2026, his "make it FASTER") gives what each of its passes gave on
 * its own before: the edges by seed in the order groupBy gives them, each song's seeds in the edges' order, each seed's
 * lists' bits; and the pool's lists made from it are the lists made without it.
 */
class EdgeIndexTest {
    private fun edges(random: Random): List<Edge> = List(random.nextInt(0, 400)) {
        Edge("s${random.nextInt(30)}", "t${random.nextInt(80)}", listOf(0, 1, 2, 3, 8, 9, Provenance.CONTESTED or 1).random(random))
    }

    @Test
    fun `the one pass gives what each pass gave`() {
        val random = Random(3)
        repeat(50) { round ->
            val edges = edges(random)
            val index = EdgeIndex(edges)
            val bySeed = edges.groupBy { it.seedId }
            assertEquals("round $round: by seed", bySeed, index.bySeed)
            assertEquals("round $round: the seeds' order", bySeed.keys.toList(), index.bySeed.keys.toList())
            val referrers = HashMap<String, MutableList<String>>()
            for (e in edges) referrers.getOrPut(e.songId) { ArrayList() }.add(e.seedId)
            assertEquals("round $round: referrers", referrers, index.referrers)
            val lists = HashMap<String, Int>()
            for (e in edges) lists[e.seedId] = (lists[e.seedId] ?: 0) or (e.sources and Provenance.LISTS)
            assertEquals("round $round: lists", lists, index.lists)
        }
    }

    @Test
    fun `the pool's lists made from a build's index are the lists made without it`() {
        val random = Random(9)
        repeat(30) { round ->
            val edges = edges(random)
            val songs = (edges.flatMap { listOf(it.seedId, it.songId) } + "x").distinct().associateWith { id ->
                SongRow(id, "Title $id", "a${id.length % 3}", "A", liked = random.nextInt(5) == 0, likedAt = 1_000L, inLibrary = random.nextInt(7) == 0)
            }
            val listens = songs.keys.take(20).mapIndexed { i, id -> ListenRow(id, 1_000_000L + i * 1_000L, 1_000_500L + i * 1_000L, 500, 600, 0, 0, 0, 1, 0, id = i + 1L) }
            val input = EngineInput(2_000_000L, songs, listens, edges)
            val stats = LibraryStats(input)
            val plain = PoolSources.lists(input, stats)
            val shared = PoolSources.lists(input, stats, EdgeIndex(edges).bySeed)
            assertEquals("round $round", plain.map { Triple(it.origin, it.via, it.songIds) }, shared.map { Triple(it.origin, it.via, it.songIds) })
            // The related lists as they were made before (546fb84ee): three filters over each seed's edges, one a source.
            val related = listOf(Provenance.YOUTUBE to Origin.YOUTUBE_RELATED, Provenance.LASTFM to Origin.LASTFM_SIMILAR, Provenance.LISTENBRAINZ to Origin.LISTENBRAINZ_SIMILAR)
            val before = ArrayList<Triple<Origin, String?, List<String>>>()
            for ((seed, seedEdges) in edges.groupBy { it.seedId }) for ((bit, origin) in related) {
                val ids = seedEdges.filter { e -> PoolSources.listBits(e.sources) and bit != 0 }.map { it.songId }
                if (ids.isNotEmpty()) before += Triple(origin, seed, ids)
            }
            assertEquals("round $round: as before", before, plain.filter { it.origin in related.map { r -> r.second } }.map { Triple(it.origin, it.via, it.songIds) })
            assertEquals("round $round: the pool", PoolSources.pool(input).all.map { it.songId to it.places }, PoolSources.pool(input, stats = stats, bySeed = EdgeIndex(edges).bySeed).all.map { it.songId to it.places })
        }
    }
}
