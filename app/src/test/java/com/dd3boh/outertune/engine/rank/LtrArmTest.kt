/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine.rank

import com.dd3boh.outertune.engine.AutoRows
import com.dd3boh.outertune.engine.ContextChip
import com.dd3boh.outertune.engine.Lane
import com.dd3boh.outertune.engine.LearnedOrder
import com.dd3boh.outertune.engine.PoolSources
import com.dd3boh.outertune.engine.Signals
import com.dd3boh.outertune.engine.VersionGroups
import com.dd3boh.outertune.engine.currentSessionId
import com.dd3boh.outertune.recs.rank.RankFeatures
import com.dd3boh.outertune.recs.rank.TreeEnsemble
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The learned ranker's row (track B, STEP-LTR.md) on AutoRows' worlds, with a model made here (the trained one is held to
 * LightGBM by the :recs parity test): what the row may hold whatever the model says.
 */
class LtrArmTest {
    private fun hex(v: Double) = v.toRawBits().toULong().toString(16).padStart(16, '0')

    /** A model that likes a song by how often it was played and, among new ones, by step 4's vote. */
    private val model = TreeEnsemble.parse(buildString {
        append("rank-trees 1\nfeatures ${RankFeatures.NAMES.size}\n")
        RankFeatures.NAMES.forEach { append("f $it\n") }
        val plays = RankFeatures.NAMES.indexOf("s_plays"); val vote = RankFeatures.NAMES.indexOf("r_vote")
        append("trees 2\n")
        append("tree 3\ns $plays ${hex(1.0)} 0 1 -3\ns $plays ${hex(0.5)} 0 -1 -2\nl ${hex(0.0)}\nl ${hex(1.0)}\nl ${hex(2.0)}\n")
        append("tree 2\ns $vote ${hex(0.2)} 0 -1 -2\nl ${hex(0.0)}\nl ${hex(0.5)}\n")
    })

    @Test
    fun `the learned row keeps every rule a row keeps, from the pool, with the new Auto's number of new cards`() {
        var rows = 0
        AutoRows.lines { input, _, _, _, neverPlayed, random, _ ->
            if (neverPlayed || input.chip != ContextChip.AUTO) return@lines com.dd3boh.outertune.engine.EngineRow.build(input, random = random)
            val pool = PoolSources.pool(input, LtrArm.params)
            val c = LearnedOrder.candidates(input, pool, LtrArm.params)
            for (name in listOf("LTR", "LTR+sample", "LTR+apart", "LTR+serve=30.10.5.5.5/30.10.10.5")) {
                val row = LtrArm.build(name, input, pool, kotlin.random.Random(rows.toLong()), model = model)
                rows++
                val groups = VersionGroups(input.songs.values, input.versionLinks)
                val heardWell = LearnedOrder.rankInput(input, pool, LtrArm.params).played.mapTo(HashSet()) { it.songId }
                val heardGroups = heardWell.mapTo(HashSet()) { groups.groupOf(it) }
                assertEquals("$name: never two versions of a song", row.cards.size, row.cards.map { groups.groupOf(it.songId) }.toSet().size)
                // The big library has songs enough for a full row under every rule; the small one may not.
                if (input.songs.size > 100) assertEquals("$name: a full row", 20, row.cards.size) else assertTrue("$name: a row", row.cards.size in 1..20)
                val session = currentSessionId(input.listens)
                for (card in row.cards) {
                    assertTrue("$name: ${card.songId} from the pool, with its origins", card.songId in pool && card.origins == pool[card.songId]!!.origins)
                    val g = groups.groupOf(card.songId)
                    if (card.lane == Lane.AGAIN) assertTrue("$name: familiar ${card.songId} was heard well", card.songId in heardWell)
                    else assertTrue("$name: new ${card.songId} never heard well", g !in heardGroups)
                    // Nothing of the session under way, nothing heard well in the last hour.
                    for (l in input.listens) if (groups.groupOf(l.songId) == g) {
                        assertTrue("$name: ${card.songId} is of the session under way", !(l.sessionId == session && input.now - l.endedAt <= LtrArm.params.sessionGapMs))
                        assertTrue("$name: ${card.songId} was heard well within the hour",
                            !(l.startedAt >= input.now - LtrArm.params.engineFreshHours * 3_600_000.0 && Signals.engagement(l, input.songs[l.songId]?.likedAt, LtrArm.params) >= 0.5))
                    }
                }
                val artists = row.cards.groupingBy { it.songId.let { id -> input.songs[id]?.artistId } to ("apart" in name && it.lane != Lane.AGAIN) }.eachCount()
                assertTrue("$name: at most three cards an artist: $artists", artists.filterKeys { it.first != null }.values.all { it <= 3 })
                val newCards = row.cards.count { it.lane != Lane.AGAIN }
                val newOnes = c.isNew.count { it }; val familiar = c.isNew.count { !it }
                if (newOnes >= 3 * c.newCards && familiar >= 3 * (20 - c.newCards)) assertEquals("$name: new cards", c.newCards, newCards)
                // The first column is the familiar songs' as far as they may fill it: on the big library all four, on the small
                // one (three artists, one a column) the familiar cards first and a new one after.
                val first = row.cards.take(4).map { it.lane == Lane.AGAIN }
                assertEquals("$name: the first column, familiar cards first: $first", first.sortedDescending(), first)
                if (input.songs.size > 100) assertTrue("$name: the first column is familiar", first.all { it })
            }
            com.dd3boh.outertune.engine.EngineRow.build(input, random = random)
        }
        assertTrue("built $rows learned rows", rows >= 40)
    }

    @Test
    fun `the candidates' features are RankFeatures of the same input, and every song the pool holds that a row may hold is one`() {
        AutoRows.lines { input, _, _, _, neverPlayed, random, _ ->
            if (!neverPlayed && input.chip == ContextChip.AUTO) {
                val pool = PoolSources.pool(input, LtrArm.params)
                val c = LearnedOrder.candidates(input, pool, LtrArm.params)
                val f = RankFeatures(LearnedOrder.rankInput(input, pool, LtrArm.params))
                for ((i, id) in c.ids.withIndex()) assertTrue(id, c.rows[i].contentEquals(f.of(pool[id]!!, c.isNew[i])))
                assertTrue(c.ids.isNotEmpty() && c.isNew.any { it } && c.isNew.any { !it })
            }
            com.dd3boh.outertune.engine.EngineRow.build(input, random = random)
        }
    }
}
