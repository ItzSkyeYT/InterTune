/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.constants.EndReason
import com.dd3boh.outertune.constants.PlayOrigin
import com.dd3boh.outertune.engine.rank.LtrArm
import com.dd3boh.outertune.recs.rank.RankFeatures
import com.dd3boh.outertune.recs.rank.RankPrefilter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.exp
import kotlin.random.Random

/**
 * Track B wired (STEP-LTR.md, 4 Dec 2026): the new Auto's order is the learned ranker's, with the two terms the crowd could
 * not teach on top of it, and every card carries what the engine's cards carry.
 */
class LearnedOrderTest {
    private val model = LtrArm.shipped
    private val p = NewAuto.params(EngineParams.DEFAULT, Lean.AUTO, on = true, adventurousness = 50)

    private companion object {
        const val NOW = 1_789_135_200_000L
        const val HOUR = 3_600_000L
        const val DAY = 24 * HOUR
    }

    /**
     * A library where no rule but the order decides: sixty songs heard, each by its own artist, three a session over two
     * months, the last session two hours ago; forty songs never heard, by artists never heard, four on each heard song's
     * related list. [seen]: cards shown and passed over; [liked]: songs liked a hundred days ago, far from any listen.
     */
    private fun world(seen: List<SeenCard> = emptyList(), liked: Set<String> = emptySet()): EngineInput {
        val songs = LinkedHashMap<String, SongRow>()
        for (i in 0 until 60) songs["f$i"] = SongRow("f$i", "Song $i", "af$i", "Artist $i", liked = "f$i" in liked, likedAt = if ("f$i" in liked) NOW - 100 * DAY else null)
        for (j in 0 until 40) songs["n$j"] = SongRow("n$j", "New $j", "an$j", "New artist $j")
        val listens = ArrayList<ListenRow>()
        var id = 1L
        for (s in 0 until 120) {
            val start = NOW - 2 * HOUR - s * 12 * HOUR
            for (k in 0 until 3) {
                val t = start + k * 200_000L
                listens += ListenRow("f${(s * 7 + k * 13) % 60}", t, t + 200_000L, 200_000L, 200_000L, EndReason.ENDED, PlayOrigin.SEARCH.code, 0, s.toLong(), 0, id = id++)
            }
        }
        val edges = ArrayList<Edge>()
        for (i in 0 until 60) for (j in 0 until 4) edges += Edge("f$i", "n${(i * 3 + j) % 40}")
        return EngineInput(NOW, songs, listens, edges, seen = seen, bucket = dayPartBucket(NOW, 0), tzOffsetMin = 0)
    }

    private fun build(input: EngineInput, weights: Weights = Weights.PRIORS, terms: Boolean = true) =
        checkNotNull(LearnedOrder.build(input, weights, p, 0.5, Random(7), model, options = LearnedOrder.Options(terms = terms)))

    /** Every card and pool card's score by song. */
    private fun scores(row: BuiltRow) = (row.cards + row.pool).associate { it.songId to it.z }

    @Test
    fun `a card passed over drops by exactly the engine's passed-over term, and the last familiar card leaves the row`() {
        val before = build(world())
        val familiar = before.cards.filter { it.lane == Lane.AGAIN }
        val last = familiar.last()
        // The best familiar song the row left out, and how far the last one placed stands above it.
        val margin = last.z - before.pool.filter { it.lane == Lane.AGAIN }.maxOf { it.z }
        assertTrue("the last familiar card placed stands above every one left out: $margin", margin > 0)
        // Passed over often enough for the priors' penalty to pass that margin, or at the strongest penalty the loop may learn.
        val imp = Features.names[Features.IMP]
        val weights = if (margin < 0.9) Weights.PRIORS else Weights(mapOf(imp to Features.priors.getValue(imp).lo))
        val n = (1..60).first { k -> -weights[imp] * (1 - exp(-k / p.impressionScale)) > margin }
        val after = build(world(seen = (1..n).map { SeenCard(last.songId, NOW - it * HOUR) }), weights)
        val term = weights[imp] * (1 - exp(-n / p.impressionScale))
        // Its score is the trees' (which never see the cards shown) plus the term, nothing else.
        val trees = build(world(), weights)
        assertEquals("its score, the trees' plus the term", scores(trees).getValue(last.songId) + term, scores(after).getValue(last.songId), 1e-9)
        assertFalse("the card passed over $n times is still in the row", after.cards.any { it.songId == last.songId })
        assertEquals("one familiar card gave way to another", familiar.size, after.cards.count { it.lane == Lane.AGAIN })
        // Every other song's score is the same: only the card passed over moved.
        for ((id, z) in scores(trees)) if (id != last.songId && id in scores(after)) assertEquals(id, z, scores(after).getValue(id), 0.0)
    }

    @Test
    fun `a card passed over at the learning loop's strongest penalty drops from the top of the row too`() {
        val before = build(world())
        val top = before.cards.filter { it.lane == Lane.AGAIN }.maxBy { it.z }
        val strongest = Weights(mapOf(Features.names[Features.IMP] to Features.priors.getValue(Features.names[Features.IMP]).lo))
        val after = build(world(seen = (1..30).map { SeenCard(top.songId, NOW - it * HOUR) }), strongest)
        val beforeOrder = before.cards.filter { it.lane == Lane.AGAIN }.sortedByDescending { it.z }.map { it.songId }
        val afterOrder = (after.cards + after.pool).filter { it.lane == Lane.AGAIN }.sortedByDescending { it.z }.map { it.songId }
        assertEquals(0, beforeOrder.indexOf(top.songId))
        assertTrue("the favourite passed over thirty times ranks ${afterOrder.indexOf(top.songId)}", afterOrder.indexOf(top.songId) > 0 || top.songId !in afterOrder)
    }

    @Test
    fun `a liked song rises by exactly the engine's like term, and the best familiar song left out comes in`() {
        val left = build(world()).pool.filter { it.lane == Lane.AGAIN }.maxBy { it.z }
        val input = world(liked = setOf(left.songId))
        val without = build(input, terms = false)
        // How far the liked song stands below the last familiar card placed without the term (the like itself puts it in the
        // library, one more source among its features, so the margin is taken on the liked input).
        val margin = without.cards.filter { it.lane == Lane.AGAIN }.minOf { it.z } - scores(without).getValue(left.songId)
        val like = Features.names[Features.LIKE]
        val weights = if (margin < Weights.PRIORS[like]) Weights.PRIORS else Weights(mapOf(like to Features.priors.getValue(like).hi))
        assertTrue("the like weighs more than the margin $margin", weights[like] > margin)
        val with = build(input, weights)
        val bare = build(input, weights, terms = false)
        assertEquals("the like term on top of the trees", scores(bare).getValue(left.songId) + weights[like], scores(with).getValue(left.songId), 1e-9)
        assertTrue("the liked song is in the row", with.cards.any { it.songId == left.songId })
        assertFalse("and without the term it is not", bare.cards.any { it.songId == left.songId })
    }

    @Test
    fun `with nothing passed over and nothing liked the terms add nothing`() {
        val input = world()
        val with = build(input); val without = build(input, terms = false)
        assertEquals(without.cards.map { it.songId }, with.cards.map { it.songId })
        assertEquals(scores(without), scores(with))
    }

    @Test
    fun `every card carries the engine's thirteen features, its reasons, its chance and its seed, as EngineRow's cards do`() {
        var cards = 0
        for (input in listOf(world(), world(seen = listOf(SeenCard("f3", NOW - DAY)), liked = setOf("f5", "f8")))) {
            for (weights in listOf(Weights.PRIORS, Weights(mapOf("x_act" to 1.6, "x_like" to 1.1, "x_imp" to -2.0, "x_seed" to 0.4)))) {
                val row = checkNotNull(LearnedOrder.build(input, weights, p, 0.5, Random(11), model))
                // The build's seeds give x_seed its meaning, as in EngineRow: the referrers among them.
                val stats = LibraryStats(input, p)
                val groups = VersionGroups(input.songs.values, input.versionLinks)
                val referrers = HashMap<String, MutableList<String>>()
                for (seed in row.seeds) for (e in input.edges) if (e.seedId == seed) referrers.getOrPut(e.songId) { ArrayList() }.add(seed)
                val ctx = Features.Context(stats, groups, input, referrers, p)
                assertTrue("seeds drawn", row.seeds.isNotEmpty())
                for ((slot, c) in row.cards.withIndex()) {
                    cards++
                    assertEquals(Features.COUNT, c.features.size)
                    assertArrayEquals(c.songId, Features.of(c.songId, ctx), c.features, 0.0)
                    assertEquals(c.songId, Scorer.reasons(c.features, weights), c.reasons)
                    assertEquals(c.songId, Scorer.p(c.features, weights, c.lane, slot, p.columns), c.p, 0.0)
                    if (c.lane == Lane.AGAIN) assertNull(c.seedId) else {
                        assertNotNull("${c.songId}'s caption names a song", c.seedId)
                        assertTrue("${c.songId}'s seed names it", input.edges.any { it.seedId == c.seedId && it.songId == c.songId })
                    }
                    // Its impression is written as any engine card's.
                    val shown = CardImpressions.shown(1L, c.songId, slot, 0, NOW, c)
                    assertEquals(Features.COUNT, shown.features!!.split(',').size)
                    assertEquals(c.lane.ordinal + 1, shown.lane)
                }
                assertEquals(Lean.FAMILIAR, row.lean)
                assertNotNull(row.mixShare)
                assertTrue("a pool to replace played cards from", row.pool.isNotEmpty() && row.pool.none { q -> row.cards.any { it.songId == q.songId } })
            }
        }
        assertTrue(cards >= 80)
    }

    @Test
    fun `under the flag and with the shipped model Auto is the learned row, the judges' LTR+apart, and without it, or off, EngineRow's`() {
        var learned = 0; var notApplied = 0
        AutoRows.lines { input, weights, base, dial, neverPlayed, random, lastFmShare ->
            val seed = random.nextLong()
            val on = NewAuto.params(base, Lean.AUTO, on = true, adventurousness = 50)
            val lean = NewAuto.lean(Lean.AUTO, on = true)
            val wired = EngineRow.build(input, weights, on, dial, neverPlayed, Random(seed), lastFmShare, lean, learned = model)
            val engines = EngineRow.build(input, weights, on, dial, neverPlayed, Random(seed), lastFmShare, lean)
            if (LearnedOrder.applies(input, on, Lean.applied(lean, input.chip, neverPlayed), neverPlayed)) {
                val direct = LearnedOrder.build(input, weights, on, dial, Random(seed), model)
                if (direct != null) {
                    learned++
                    assertEquals(direct.cards.map { it.songId to it.lane }, wired.cards.map { it.songId to it.lane })
                    assertEquals(direct.pool.map { it.songId }, wired.pool.map { it.songId })
                    // The judges' arm is this row: built by LtrArm from the same input, it is the same cards.
                    if (weights === Weights.PRIORS && dial == 0.5 && lastFmShare == null) {
                        val arm = LtrArm.build("LTR+apart", input, null, Random(seed), model = model)
                        assertEquals(wired.cards.map { it.songId }, arm.cards.map { it.songId })
                    }
                } else {
                    // A learned row too short to show is EngineRow's, from the dice the learned build left.
                    val r = Random(seed)
                    LearnedOrder.build(input, weights, on, dial, r, model)
                    assertEquals(EngineRow.build(input, weights, on, dial, neverPlayed, r, lastFmShare, lean).cards.map { it.songId }, wired.cards.map { it.songId })
                }
            } else {
                notApplied++
                assertEquals("a chip, Discover or a picked lean keeps EngineRow's row", engines.cards.map { it.songId }, wired.cards.map { it.songId })
            }
            engines
        }
        assertTrue("learned rows $learned, others $notApplied", learned >= 20 && notApplied >= 20)
    }

    @Test
    fun `the shipped model is the app's asset, the one the parity test holds to LightGBM, and it names the features`() {
        val asset = File("src/main/assets/${LearnedOrder.ASSET}").takeIf { it.isFile } ?: File("app/src/main/assets/${LearnedOrder.ASSET}")
        val parity = File("../recs/src/test/resources/rank/ltr.trees").takeIf { it.isFile } ?: File("recs/src/test/resources/rank/ltr.trees")
        assertTrue("${parity.path} is there", parity.isFile)
        assertArrayEquals("the asset is the parity-tested model, byte for byte", parity.readBytes(), asset.readBytes())
        val m = LearnedOrder.read(asset.readText())
        assertNotNull(m)
        assertEquals(RankFeatures.NAMES, m!!.featureNames)
        assertEquals(200, m.trees)
        assertNull("a model that names other features is refused", LearnedOrder.read(asset.readText().replaceFirst("f c_gap_h", "f c_gap")))
    }

    /** Each field of two rows, each card's features by value. */
    private fun assertSameRow(why: String, expected: BuiltRow, actual: BuiltRow) {
        fun cards(c: List<Card>) = c.map { listOf(it.songId, it.lane, it.z, it.p, it.features.toList(), it.reasons, it.seedId, it.sampled, it.sources, it.origins) }
        assertEquals("$why: the cards", cards(expected.cards), cards(actual.cards))
        assertEquals("$why: the pool", cards(expected.pool), cards(actual.pool))
        assertEquals("$why: the rest", listOf(expected.seeds, expected.quotas, expected.lean, expected.leanPlaced, expected.leadArtistCap, expected.leadWeight, expected.mixShare),
            listOf(actual.seeds, actual.quotas, actual.lean, actual.leanPlaced, actual.leadArtistCap, actual.leadWeight, actual.mixShare))
    }

    @Test
    fun `the app's build, with every feature of the kept songs alone, is the very row of the build with every song's`() {
        // 12 Dec 2026, his "make it FASTER": the pool's songs get only what the prefilter reads, and the songs it keeps the
        // rest; the judges' build, with every feature of every song, must give the same row, to the bit. A library larger
        // than the prefilter keeps: 700 songs heard, 2,500 never heard on their lists, some liked, some cards passed over.
        val random = Random(17)
        val songs = LinkedHashMap<String, SongRow>()
        for (i in 0 until 700) songs["h$i"] = SongRow("h$i", "Heard ${i % 350}", "ah${i % 150}", "Artist ${i % 150}", liked = i % 41 == 0, likedAt = if (i % 41 == 0) NOW - (i % 90) * DAY else null)
        for (j in 0 until 2_500) songs["n$j"] = SongRow("n$j", "New $j", "an${j % 400}", "New artist ${j % 400}")
        val listens = ArrayList<ListenRow>()
        var id = 1L
        var t = NOW - 120 * DAY
        for (s in 0 until 600) {
            t += random.nextLong(2 * HOUR, 9 * HOUR)
            repeat(random.nextInt(1, 6)) {
                val song = "h${random.nextInt(700)}"
                listens += ListenRow(song, t, t + 190_000L, 190_000L, 200_000L, EndReason.ENDED, PlayOrigin.SEARCH.code, 0, s.toLong(), 60, id = id++)
                t += 200_000L
            }
        }
        val edges = ArrayList<Edge>()
        for (i in 0 until 700) repeat(random.nextInt(0, 14)) { edges += Edge("h$i", if (random.nextInt(5) == 0) "h${random.nextInt(700)}" else "n${random.nextInt(2_500)}", if (random.nextInt(4) == 0) 3 else 1) }
        val seen = (0 until 80).map { SeenCard("h${random.nextInt(700)}", NOW - random.nextLong(1, 10 * DAY)) }
        val input = EngineInput(NOW, songs, listens.filter { it.startedAt < NOW }, edges, seen = seen, bucket = dayPartBucket(NOW, 60), tzOffsetMin = 60)
        val weights = Weights(mapOf(Features.names[Features.IMP] to -1.6, Features.names[Features.LIKE] to 0.7))
        val pool = PoolSources.pool(input, p)
        val all = LearnedOrder.candidates(input, pool, p)
        val kept = RankPrefilter.DUMP.keep(all.rows, all.isNew)
        assertTrue("the prefilter leaves songs out here: ${kept.count { it }} of ${kept.size}", kept.count { it } < kept.size)
        for (seed in 1..4) {
            val judges = checkNotNull(LearnedOrder.build(input, weights, p, 0.5, Random(seed), model, pool = pool, candidates = all))
            val app = checkNotNull(LearnedOrder.build(input, weights, p, 0.5, Random(seed), model))
            assertSameRow("dice $seed", judges, app)
        }
        // The kept songs' rows are their whole rows; the others hold the prefilter's numbers and nothing else.
        val sparse = LearnedOrder.candidates(input, pool, p, prefilter = RankPrefilter.DUMP)
        assertEquals(kept.toList(), sparse.kept!!.toList())
        for (i in all.ids.indices) if (kept[i]) {
            assertArrayEquals(all.ids[i], all.rows[i], sparse.rows[i], 0.0)
            assertEquals(all.ids[i], all.latest[i], sparse.latest[i])
        }
    }

    @Test
    fun `a song chosen minutes ago lifts what its list names by the run's term, and with no run nothing moves`() {
        // f0's related list names n0 to n3 (the world's edges); played ten minutes ago, it is the run.
        val base = world()
        val t = NOW - 10 * 60_000L
        val withRun = base.copy(listens = base.listens +
            ListenRow("f0", t, t + 200_000L, 200_000L, 200_000L, EndReason.ENDED, PlayOrigin.SEARCH.code, 0, 999L, 0, id = 99_999L))
        fun z(input: EngineInput, mood: Boolean) =
            scores(checkNotNull(LearnedOrder.build(input, Weights.PRIORS, p, 0.5, Random(7), model, options = LearnedOrder.Options(mood = mood))))
        val on = z(withRun, true); val off = z(withRun, false)
        val checked = listOf("n0", "n1", "n2", "n3").filter { it in on && it in off }
        assertTrue("some of f0's songs are in the row or its pool", checked.isNotEmpty())
        for (n in checked) assertEquals(n, MoodRun.WEIGHT_NEW * 0.5, on.getValue(n) - off.getValue(n), 1e-9)
        assertEquals("the last session two hours ago is no run", z(base, false), z(base, true))
    }

    @Test
    fun `a song skipped, or liked without a play, is no longer offered as new`() {
        val base = world()
        val t = NOW - 20 * DAY
        val skipped = ListenRow("n0", t, t + 5_000L, 5_000L, 200_000L, EndReason.SKIPPED, PlayOrigin.SEARCH.code, 0, 777L, 0, id = 88_888L)
        val songs = LinkedHashMap(base.songs).also { it["n1"] = it.getValue("n1").copy(liked = true, likedAt = NOW - 50 * DAY) }
        val input = base.copy(songs = songs, listens = base.listens + skipped)
        val c = LearnedOrder.candidates(input, PoolSources.pool(input, p), p)
        val newOnes = c.ids.filterIndexed { i, _ -> c.isNew[i] }.toSet()
        assertTrue("skipped once: known", "n0" !in c.ids)
        assertTrue("liked: known", "n1" !in c.ids)
        assertTrue("never heard: still new", "n2" in newOnes)
    }
}
