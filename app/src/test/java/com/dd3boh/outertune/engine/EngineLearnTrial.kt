/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.constants.EndReason
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.PrintWriter
import java.io.RandomAccessFile
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

/**
 * Per-listener learning of the row's lanes, simulated on the crowd (the 0.14 engine's track C, 4 Dec 2026;
 * experiments/features/recs-engine-014/STEP-LEARN.md). Gated on `ENGINE_LEARN=<the crowd's folder>`, as EngineCrowdTrial
 * reads it (experiments/features/recs-crowd/make_crowd.py); public data only.
 *
 * Each listener's starts are replayed in time order, as a phone would see them: at each one the new Auto's row is built
 * from the plays before it (EngineCrowdTrial's input, the same dice), and every arm builds its own row from the same
 * lanes with its own quotas ([LaneSnapshot]: assembled again where that is exact, built where not). A row is scored at
 * once, before anything learns from it; an arm learns from a row only once the day after it is over, and only what the
 * listener did in that day with the cards that row showed (each card played within a day or not), never what another arm
 * or the scoring saw. So nothing is learned from a start before that start is scored, and nothing from the future.
 *
 * `ENGINE_LEARN_MODE=sessions` (the default): the listener's sessions in turn, from the [FROM]th (`ENGINE_LEARN_FROM`, 5:
 * the bake-off's first start) for `ENGINE_LEARN_STARTS` (200) of them, a row at every session's start, as on a phone
 * opened at each: the learning curve. `events`: the bake-off's starts only (EngineCrowdTrial's, up to 100 a listener), the
 * ten the judges score marked; the learner sees rows only there, like a phone opened every week or so.
 *
 * `ENGINE_LEARN_ARMS` names the arms beside the new Auto ([LearnArm.of]); `ENGINE_LEARN_PRIOR` the crowd's priors for the
 * learners; `ENGINE_LEARN_USERS` all, a number spread over the list, or mod4=0 / mod4!=0 (every fourth listener of
 * index.tsv, or the rest); `ENGINE_LEARN_THREADS` (4) listeners at once; `ENGINE_LEARN_OUT` one line per start and arm:
 * EngineCrowdTrial's ten columns first (listener, t, new, arm, rank, lane of the hit, new cards, cards, new cards played
 * within a week, familiar ones played again within a week), so pair.py and winloss.py read it as they are, then the
 * start's place in the listener's run, whether it is one of the judges' ten, each of [LEARN_LANES]' cards and how many
 * were played within a day, the row's quotas in that order, and whether the row was assembled again or built.
 * `ENGINE_LEARN_VERIFY` (25): at every so many starts, every arm's row assembled again is built too and must be the same.
 * `ENGINE_CROWD_EXTRA` and `ENGINE_CROWD_EXTRA_MODE` add ListenBrainz's lists as EngineCrowdTrial does.
 */
class EngineLearnTrial {
    private class Event(val t: Long, val target: Int)

    /** A start to score: the index of its first play, and whether it is one of the judges' ten. */
    private class Start(val k: Int, val std: Boolean)

    /** A row an arm showed and has not learned from yet: when, and its cards' songs and lanes. */
    private class Pending(val t: Long, val songs: IntArray, val lanes: List<Lane>)

    private class Tally {
        var starts = 0L; var hits = 0L; var newTargets = 0L; var newHits = 0L; var cards = 0L; var newCards = 0L
        var newWeek = 0L; var famWeek = 0L; var again = 0L
        val laneCards = LongArray(LEARN_LANES.size); val lanePlayed = LongArray(LEARN_LANES.size); val laneEmpty = LongArray(LEARN_LANES.size)
        /** Hits and starts by where the start sits in the listener's run: [BUCKETS]. */
        val bucketHits = LongArray(BUCKETS.size); val bucketStarts = LongArray(BUCKETS.size); val bucketNewHits = LongArray(BUCKETS.size)

        fun add(o: Tally) {
            starts += o.starts; hits += o.hits; newTargets += o.newTargets; newHits += o.newHits; cards += o.cards; newCards += o.newCards
            newWeek += o.newWeek; famWeek += o.famWeek; again += o.again
            for (i in laneCards.indices) { laneCards[i] += o.laneCards[i]; lanePlayed[i] += o.lanePlayed[i]; laneEmpty[i] += o.laneEmpty[i] }
            for (i in bucketHits.indices) { bucketHits[i] += o.bucketHits[i]; bucketStarts[i] += o.bucketStarts[i]; bucketNewHits[i] += o.bucketNewHits[i] }
        }
    }

    @Test
    fun learn() {
        val dir = System.getenv("ENGINE_LEARN")?.takeIf { it.isNotBlank() }?.let(::File)
        assumeTrue("ENGINE_LEARN not set", dir != null && dir.isDirectory)
        dir!!
        val mode = System.getenv("ENGINE_LEARN_MODE")?.takeIf { it.isNotBlank() } ?: "sessions"
        require(mode == "sessions" || mode == "events") { "ENGINE_LEARN_MODE is sessions or events: $mode" }
        val from = System.getenv("ENGINE_LEARN_FROM")?.toIntOrNull() ?: FROM
        val maxStarts = System.getenv("ENGINE_LEARN_STARTS")?.toIntOrNull() ?: if (mode == "sessions") 200 else Int.MAX_VALUE
        // ENGINE_LEARN_EVENTS=<n>+<k>: in events mode only every n-th of a listener's starts, from the k-th, and never one of
        // the judges' ten: for measuring the priors on starts no judge scores.
        val eventsEvery = System.getenv("ENGINE_LEARN_EVENTS")?.takeIf { it.isNotBlank() }?.split('+')?.let { (n, k) -> n.toInt() to k.toInt() }
        val threads = System.getenv("ENGINE_LEARN_THREADS")?.toIntOrNull() ?: 4
        val verifyEvery = System.getenv("ENGINE_LEARN_VERIFY")?.toIntOrNull() ?: 25
        val priors = System.getenv("ENGINE_LEARN_PRIOR")?.takeIf { it.isNotBlank() }?.let { LearnArm.priors(it) }
        val armNames = System.getenv("ENGINE_LEARN_ARMS")?.takeIf { it.isNotBlank() }?.split(',')?.map { it.trim() }.orEmpty()
        val templates = armNames.map { LearnArm.of(it, priors) }
        val out = System.getenv("ENGINE_LEARN_OUT")?.takeIf { it.isNotBlank() }?.let { PrintWriter(File(it).bufferedWriter()) }
        val started = System.nanoTime()

        val artistOf = readInts(File(dir, "artist.bin"))
        val edgeFile = File(dir, "edges.bin")
        val nEdges = (edgeFile.length() / 20).toInt()
        val eSeed = IntArray(nEdges); val eRel = IntArray(nEdges); val eKnown = LongArray(nEdges)
        map(edgeFile).let { b -> for (i in 0 until nEdges) { eSeed[i] = b.getInt(); eRel[i] = b.getInt(); eKnown[i] = b.getLong(); b.getInt() } }
        val seedFirst = HashMap<Int, Int>()
        for (i in nEdges - 1 downTo 0) seedFirst[eSeed[i]] = i
        val extraFile = System.getenv("ENGINE_CROWD_EXTRA")?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.isFile }
        val nExtra = ((extraFile?.length() ?: 0L) / 20).toInt()
        val xSeed = IntArray(nExtra); val xRel = IntArray(nExtra)
        extraFile?.let { f -> map(f).let { b -> for (i in 0 until nExtra) { xSeed[i] = b.getInt(); xRel[i] = b.getInt(); b.getLong(); b.getInt() } } }
        val xFirst = HashMap<Int, Int>()
        for (i in nExtra - 1 downTo 0) xFirst[xSeed[i]] = i
        val mergeExtra = System.getenv("ENGINE_CROWD_EXTRA_MODE") == "merge"

        val index = File(dir, "index.tsv").readLines().filter { it.isNotBlank() }.map { l -> l.split('\t').let { Triple(it[0].toInt(), it[1].toLong(), it[2].toInt()) } }
        val events = File(dir, "events.tsv").readLines().filter { it.isNotBlank() }
            .map { l -> l.split('\t').let { it[0].toInt() to Event(it[1].toLong(), it[2].toInt()) } }.groupBy({ it.first }, { it.second })
        val users = System.getenv("ENGINE_LEARN_USERS")?.takeIf { it.isNotBlank() && it != "all" }
        val listeners = when {
            users == null -> index
            users == "mod4=0" -> index.filterIndexed { i, _ -> i % 4 == 0 }
            users == "mod4!=0" -> index.filterIndexed { i, _ -> i % 4 != 0 }
            else -> users.toInt().let { n -> if (n < index.size) (0 until n).map { index[(it.toLong() * index.size / n).toInt()] } else index }
        }
        val playsFile = File(dir, "plays.bin")
        val plays = map(playsFile)

        val pBase = TrialArm.params(TrialArm.NEW_AUTO)
        val leanBase = TrialArm.lean(TrialArm.NEW_AUTO)
        val armTally = (listOf(TrialArm.NEW_AUTO) + armNames).associateWith { Tally() }
        val baseMismatch = AtomicLong(); val verified = AtomicLong(); val verifyMismatch = AtomicLong(); val assembled = AtomicLong(); val built = AtomicLong()
        val buildNanos = AtomicLong(); val assembleNanos = AtomicLong(); val learnNanos = AtomicLong(); val learnCalls = AtomicLong(); val decideNanos = AtomicLong()
        val firstMismatch = StringBuffer()
        val lock = Any()

        fun listener(user: Int, first: Long, count: Int) {
            val ts = LongArray(count); val song = IntArray(count)
            for (i in 0 until count) {
                val at = ((first + i) * 16).toInt()
                ts[i] = plays.getLong(at); song[i] = plays.getInt(at + 8)
            }
            var session = 0L
            val listens = ArrayList<ListenRow>(count)
            val sessionStarts = ArrayList<Int>()
            for (i in 0 until count) {
                if (i > 0 && ts[i] - ts[i - 1] > GAP_MS) session++
                if (i == 0 || ts[i] - ts[i - 1] > GAP_MS) sessionStarts += i
                listens += ListenRow("s${song[i]}", ts[i], ts[i] + PLAY_MS, PLAY_MS, PLAY_MS, EndReason.ENDED, 0, 0, session, 0)
            }
            val playsOf = HashMap<Int, MutableList<Long>>()
            for (i in 0 until count) playsOf.getOrPut(song[i]) { ArrayList() } += ts[i]
            fun playedWithin(id: Int, from: Long, to: Long): Boolean {
                val times = playsOf[id] ?: return false
                val k = lowerBound(times, from)
                return k < times.size && times[k] < to
            }
            val mine = events[user].orEmpty()
            val stdTimes = (0 until minOf(STD_EVALS, mine.size)).map { mine[(it.toLong() * mine.size / minOf(STD_EVALS, mine.size)).toInt()].t }.toHashSet()
            val starts: List<Start> = if (mode == "events") mine.filterIndexed { i, ev -> eventsEvery?.let { (n, at) -> i % n == at && ev.t !in stdTimes } ?: true }.mapNotNull { ev ->
                val k = lowerBound(ts, ev.t)
                if (k == 0 || k >= count) null else Start(k, ev.t in stdTimes).also { check(song[k] == ev.target) { "listener $user at ${ev.t}: the target is not the first play" } }
            }.take(maxStarts) else sessionStarts.drop(from).take(maxStarts).map { Start(it, ts[it] in stdTimes) }

            val arms = templates.map { it.fresh() }
            val pending = arms.map { ArrayDeque<Pending>() }
            val tallies = (listOf(TrialArm.NEW_AUTO) + armNames).associateWith { Tally() }
            val lines = StringBuilder()
            for ((idx, st) in starts.withIndex()) {
                val k = st.k
                val t = ts[k]
                // What each arm may know by now: the rows whose day is over, each card played within that day or not.
                val l0 = System.nanoTime()
                for ((ai, arm) in arms.withIndex()) {
                    val q = pending[ai]
                    while (q.isNotEmpty() && q.first().t + DAY_MS <= t) {
                        val row = q.removeFirst()
                        arm.learn(Math.floorDiv(row.t, DAY_MS), row.lanes.mapIndexed { i, lane -> lane to playedWithin(row.songs[i], row.t, row.t + DAY_MS) })
                    }
                }
                learnNanos.addAndGet(System.nanoTime() - l0)

                val heard = HashSet<Int>()
                for (i in 0 until k) heard += song[i]
                val songs = HashMap<String, SongRow>(heard.size * 3)
                val edges = ArrayList<Edge>()
                fun rowOf(id: Int) = SongRow("s$id", "s$id", artistOf.getOrNull(id)?.takeIf { it >= 0 }?.let { "a$it" }, artistOf.getOrNull(id)?.takeIf { it >= 0 }?.let { "a$it" })
                fun songRow(id: Int) = songs.getOrPut("s$id") { rowOf(id) }
                for (id in heard) {
                    songRow(id)
                    val xFrom = xFirst[id]
                    if (xFrom != null) {
                        var j = xFrom
                        while (j < nExtra && xSeed[j] == id) { songRow(xRel[j]); edges += Edge("s$id", "s${xRel[j]}", Provenance.LASTFM); j++ }
                        if (!mergeExtra) continue
                    }
                    val fromEdge = seedFirst[id] ?: continue
                    var j = fromEdge
                    while (j < nEdges && eSeed[j] == id) {
                        if (eKnown[j] <= t) { songRow(eRel[j]); edges += Edge("s$id", "s${eRel[j]}") }
                        j++
                    }
                }
                val input = EngineInput(t, songs, listens.subList(0, k), edges, bucket = dayPartBucket(t, 0), tzOffsetMin = 0)
                val target = song[k]
                val isNew = target !in heard
                val seed = user * 1_000_003L + t

                val b0 = System.nanoTime()
                val snap = LaneSnapshot.build(input, pBase, leanBase, seed)
                buildNanos.addAndGet(System.nanoTime() - b0)
                val baseCards = snap.row.cards.map { LaneSnapshot.Placed(it.songId, it.lane) }
                // The shortcut's own check, at every start: the new Auto's quotas assembled again give its very row.
                snap.reassemble(pBase)?.let { again ->
                    if (again.map { it.songId to it.lane } != baseCards.map { it.songId to it.lane }) {
                        baseMismatch.incrementAndGet()
                        if (firstMismatch.isEmpty()) firstMismatch.append("listener $user at $t: the new Auto's row assembled again differs")
                    }
                }

                fun score(name: String, cards: List<LaneSnapshot.Placed>, quotas: Map<Lane, Int>, again: Boolean) {
                    val tally = tallies.getValue(name)
                    val ids = cards.map { it.songId.substring(1).toInt() }
                    val rank = ids.indexOf(target)
                    val newCards = ids.count { it !in heard }
                    val newWeek = ids.count { it !in heard && playedWithin(it, t, t + WEEK_MS) }
                    val famWeek = ids.count { it in heard && playedWithin(it, t, t + WEEK_MS) }
                    val laneCards = IntArray(LEARN_LANES.size); val lanePlayed = IntArray(LEARN_LANES.size)
                    for ((i, c) in cards.withIndex()) {
                        val li = LEARN_LANES.indexOf(c.lane)
                        if (li < 0) continue
                        laneCards[li]++
                        if (playedWithin(ids[i], t, t + DAY_MS)) lanePlayed[li]++
                    }
                    tally.starts++; tally.cards += ids.size; tally.newCards += newCards; tally.newWeek += newWeek; tally.famWeek += famWeek
                    if (again) tally.again++
                    if (isNew) tally.newTargets++
                    if (rank >= 0) { tally.hits++; if (isNew) tally.newHits++ }
                    for (i in LEARN_LANES.indices) { tally.laneCards[i] += laneCards[i]; tally.lanePlayed[i] += lanePlayed[i]; if (laneCards[i] == 0) tally.laneEmpty[i]++ }
                    val bucket = BUCKETS.indexOfFirst { idx < it }.let { if (it < 0) BUCKETS.size - 1 else it }
                    tally.bucketStarts[bucket]++
                    if (rank >= 0) { tally.bucketHits[bucket]++; if (isNew) tally.bucketNewHits[bucket]++ }
                    lines.append(user).append('\t').append(t).append('\t').append(if (isNew) 1 else 0).append('\t').append(name).append('\t').append(rank).append('\t')
                        .append(if (rank >= 0) cards[rank].lane.name else "-").append('\t').append(newCards).append('\t').append(ids.size).append('\t').append(newWeek).append('\t').append(famWeek)
                        .append('\t').append(idx).append('\t').append(if (st.std) 1 else 0)
                    for (i in LEARN_LANES.indices) lines.append('\t').append(laneCards[i]).append('\t').append(lanePlayed[i])
                    for (lane in LEARN_LANES) lines.append('\t').append(quotas[lane] ?: 0)
                    lines.append('\t').append(if (again) "r" else "b").append('\n')
                }
                score(TrialArm.NEW_AUTO, baseCards, snap.row.quotas, false)

                for ((ai, arm) in arms.withIndex()) {
                    val d0 = System.nanoTime()
                    val p = arm.params(pBase, snap.row, Random(seed * 31 + ai * 7_919L + 1), snap::share)
                    decideNanos.addAndGet(System.nanoTime() - d0)
                    val a0 = System.nanoTime()
                    val (cards, again) = snap.assemble(p)
                    assembleNanos.addAndGet(System.nanoTime() - a0)
                    if (again) assembled.incrementAndGet() else built.incrementAndGet()
                    if (again && verifyEvery > 0 && idx % verifyEvery == 0) {
                        verified.incrementAndGet()
                        val real = snap.built(p).cards.map { it.songId to it.lane }
                        if (real != cards.map { it.songId to it.lane }) {
                            verifyMismatch.incrementAndGet()
                            synchronized(firstMismatch) { if (firstMismatch.isEmpty()) firstMismatch.append("listener $user at $t, arm ${arm.name}: assembled again $cards, built $real") }
                        }
                    }
                    val quotas = EngineRow.shape(p, 0.5, false, input.chip, leanBase, MixShare.newCards(snap.share(p) ?: 0.0, p)).quotas
                    score(arm.name, cards, quotas, again)
                    pending[ai].addLast(Pending(t, IntArray(cards.size) { cards[it].songId.substring(1).toInt() }, cards.map { it.lane }))
                }
                learnCalls.incrementAndGet()
            }
            synchronized(lock) {
                out?.print(lines)
                out?.flush()
                for ((name, t) in tallies) armTally.getValue(name).add(t)
            }
        }

        val pool = Executors.newFixedThreadPool(threads)
        val failures = ArrayList<Throwable>()
        // The longest listeners first, so the threads end together.
        for ((user, first, count) in listeners.sortedByDescending { it.third }) pool.execute {
            try { listener(user, first, count) } catch (e: Throwable) { synchronized(failures) { failures += e } }
        }
        pool.shutdown()
        pool.awaitTermination(2, TimeUnit.DAYS)
        out?.close()
        failures.firstOrNull()?.let { throw it }

        val secs = (System.nanoTime() - started) / 1e9
        fun pct(a: Long, b: Long) = if (b == 0L) 0.0 else 100.0 * a / b
        println("learn: mode $mode, ${listeners.size} listeners, ${"%.0f".format(Locale.ROOT, secs)} s, $threads threads; ${armTally.getValue(TrialArm.NEW_AUTO).starts} starts" +
            (if (extraFile != null) ", ${extraFile.name} ${if (mergeExtra) "beside" else "in place of"} the crowd's lists" else ""))
        println("  priors: ${System.getenv("ENGINE_LEARN_PRIOR") ?: "none"}")
        for ((name, t) in armTally) {
            println(String.format(Locale.ROOT, "  %-46s hit@20 %.4f over %d starts, new songs found %d of %d, new cards a row %.2f, within a week %.2f%% of new cards played and %.2f%% of familiar again; assembled again %d",
                name, t.hits.toDouble() / maxOf(1L, t.starts), t.starts, t.newHits, t.newTargets, t.newCards.toDouble() / maxOf(1L, t.starts), pct(t.newWeek, t.newCards), pct(t.famWeek, t.cards - t.newCards), t.again))
            println("    played within a day, by lane: " + LEARN_LANES.indices.joinToString(", ") { String.format(Locale.ROOT, "%s %.2f%% of %d (a row without one %d)", LEARN_LANES[it].name.lowercase(), pct(t.lanePlayed[it], t.laneCards[it]), t.laneCards[it], t.laneEmpty[it]) })
            println("    hit@20 by start: " + BUCKETS.indices.joinToString(", ") { String.format(Locale.ROOT, "%s %.4f (%d new) of %d", BUCKET_NAMES[it], t.bucketHits[it].toDouble() / maxOf(1L, t.bucketStarts[it]), t.bucketNewHits[it], t.bucketStarts[it]) })
        }
        val starts = maxOf(1L, learnCalls.get())
        println(String.format(Locale.ROOT, "  cost: the new Auto's build %.1f ms a start; another arm's row %.2f ms (assembled again %d, built %d); learning from the rows whose day is over %.1f us a start for all arms; an arm's decision (draws, shares, parameters) %.1f us",
            buildNanos.get() / 1e6 / starts, assembleNanos.get() / 1e6 / maxOf(1L, assembled.get() + built.get()), assembled.get(), built.get(), learnNanos.get() / 1e3 / starts,
            decideNanos.get() / 1e3 / maxOf(1L, assembled.get() + built.get())))
        println("  checks: the new Auto's row assembled again differed at ${baseMismatch.get()} starts; rows assembled again and built too: ${verified.get()}, differing ${verifyMismatch.get()}")
        if (firstMismatch.isNotEmpty()) println("  first difference: $firstMismatch")
        assertEquals("the new Auto's rows assembled again that differ", 0L, baseMismatch.get())
        assertEquals("rows assembled again that differ from their build", 0L, verifyMismatch.get())
    }

    private fun map(f: File): MappedByteBuffer = RandomAccessFile(f, "r").use { it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length()) }.also { it.order(ByteOrder.LITTLE_ENDIAN) }

    private fun readInts(f: File): IntArray = map(f).let { b -> IntArray((f.length() / 4).toInt()) { b.getInt() } }

    /** The first index whose start is at or after [t]. */
    private fun lowerBound(ts: LongArray, t: Long): Int {
        var lo = 0; var hi = ts.size
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (ts[mid] < t) lo = mid + 1 else hi = mid }
        return lo
    }

    private fun lowerBound(ts: List<Long>, t: Long): Int {
        var lo = 0; var hi = ts.size
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (ts[mid] < t) lo = mid + 1 else hi = mid }
        return lo
    }

    private companion object {
        /** The bake-off's first start is every listener's sixth session. */
        const val FROM = 5
        /** The judges' starts a listener: EngineCrowdTrial's ENGINE_CROWD_EVALS. */
        const val STD_EVALS = 10
        /** Where a start sits in the listener's run, for the learning curve: the first 10, to 50, to 200, after. */
        val BUCKETS = longArrayOf(10, 50, 200, Long.MAX_VALUE).toList()
        val BUCKET_NAMES = listOf("1-10", "11-50", "51-200", "201+")
        const val GAP_MS = 30 * 60_000L
        const val DAY_MS = 86_400_000L
        const val WEEK_MS = 7 * DAY_MS
        /** A scrobble is a song heard well; its length is unknown, so every play is three minutes and twenty seconds, heard whole. */
        const val PLAY_MS = 200_000L
    }
}
