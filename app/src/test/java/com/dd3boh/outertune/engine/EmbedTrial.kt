/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.recs.CandidatePool
import com.dd3boh.outertune.recs.embed.Closeness
import com.dd3boh.outertune.recs.embed.SongVectors
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.channels.FileChannel
import java.util.Locale

/**
 * Track A's song vectors in the crowd judge (experiments/features/recs-engine-014/STEP-EMB.md): what EngineCrowdTrial puts
 * in an arm's input when the arm reads vectors (TrialArm.vectors), worked out once a start whatever the number of arms.
 *
 * - phone: the listener's own vectors, learned at the start from what the phone holds then (their sessions heard well
 *   and the related lists of the songs heard, Embedding.graph), as a phone would learn them at idle before the session;
 *   nothing of anyone's future, nor of anyone else's listening beyond the related lists.
 * - global: a table trained on other listeners' sessions (the crowd's A half, make_global_tables.py), one a month, each
 *   from the plays before its month began; a start reads its own month's. Its closest songs not heard join the input's
 *   songs (as a phone would fetch what it shows), so its source can bring songs no list the phone holds names.
 *
 * Settings (ENGINE_CROWD_EMB, comma separated key=value), the defaults chosen on the tuning starts (STEP-EMB.md): dim
 * (32), extra (16), iter (3), ctx (5, the last songs a closeness is to), measure (cos or pmi), window (2), list (1.0, a
 * list place against a meeting in a session), alpha (0.75, the PMI's smoothing of song frequencies), knn (500, the
 * closest new songs a global start fetches at most). ENGINE_CROWD_GLOBAL is the tables' folder.
 */
internal class EmbedTrial(armNames: List<String>, private val artistOf: IntArray) {
    companion object {
        /**
         * The tuning starts (ENGINE_CROWD_STARTS=tuning): up to [per] of a listener's session starts, evenly over the ones
         * the judge never scores (it scores [evals], at i * n / evals), so nothing chosen on them is chosen on the judge's
         * own starts. The prototypes pick the same (experiments/features/recs-engine-014/emb/crowd_common.py).
         */
        fun <T> tuning(all: List<T>, evals: Int, per: Int = 12): List<T> {
            val judged = if (all.size <= evals) all.indices.toSet() else (0 until evals).map { (it.toLong() * all.size / evals).toInt() }.toSet()
            val rest = all.indices.filter { it !in judged }
            val picked = if (rest.size <= per) rest else (0 until per).map { rest[it * rest.size / per] }
            return picked.map { all[it] }
        }

        /** The listeners of part k of n ("k/n", ENGINE_CROWD_PART): every n-th from the k-th; all of them without one. */
        fun <T> part(all: List<T>, spec: String?): List<T> {
            val (k, n) = spec?.split('/')?.takeIf { it.size == 2 }?.map { it.trim().toInt() } ?: return all
            return all.filterIndexed { i, _ -> i % n == k }
        }
    }

    private val settings: Map<String, String> = System.getenv("ENGINE_CROWD_EMB").orEmpty().split(',').filter { '=' in it }
        .associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
    private val dim = settings["dim"]?.toInt() ?: 32
    private val extra = settings["extra"]?.toInt() ?: 16
    private val iterations = settings["iter"]?.toInt() ?: 3
    private val contextSongs = settings["ctx"]?.toInt() ?: 5
    private val measure = if (settings["measure"] == "pmi") SongVectors.Measure.PMI else SongVectors.Measure.COSINE
    private val window = settings["window"]?.toInt() ?: 2
    private val listWeight = settings["list"]?.toDouble() ?: 1.0
    private val globalK = settings["knn"]?.toInt() ?: 500
    private val alpha = settings["alpha"]?.toDouble() ?: 0.75

    private val phone = armNames.any { TrialArm.vectors(it) == "phone" }
    private val tables = if (armNames.any { TrialArm.vectors(it) == "global" })
        GlobalTables(File(checkNotNull(System.getenv("ENGINE_CROWD_GLOBAL")) { "global arms need ENGINE_CROWD_GLOBAL" })) else null

    val active: Boolean get() = phone || tables != null

    // What learning the phone's vectors cost, per start.
    private var phoneStarts = 0; private var phoneNanos = 0L; private var phoneSongs = 0L; private var phoneLinks = 0L
    private var phoneMaxSongs = 0; private var phoneMaxLinks = 0; private var phoneMaxNanos = 0L; private var phoneDims = 0L
    private val phoneTimes = ArrayList<Long>()
    // The global source: how often the new song played was among the K closest new songs, and in the pool or among them.
    private val ks = intArrayOf(20, 50, 100, 200, 500)
    private var newStarts = 0; private var newInPool = 0
    private val newInKnn = IntArray(ks.size); private val newInEither = IntArray(ks.size)
    private var globalStarts = 0; private var globalNoContext = 0; private var globalTargetKnown = 0

    /** What one start's arms read. */
    inner class Start(private val input: EngineInput, private val phoneCloseness: Closeness?, private val global: GlobalStart?) {
        /**
         * The input the arm [name] builds its row from: [input] itself for an arm that reads no vectors. A global arm's
         * input holds the songs its own number of closest new songs (embCards) adds, and no more, so the other lanes see
         * only what the arm's source fetched.
         */
        fun input(name: String): EngineInput = when (TrialArm.vectors(name)) {
            "phone" -> input.copy(closeness = phoneCloseness)
            "global" -> global?.let { g -> input.copy(songs = g.songs(TrialArm.params(name).embCards), closeness = g.closeness) } ?: input
            else -> input
        }
    }

    /** The global table's part of a start: its closest new songs, closest first, and its closeness. */
    inner class GlobalStart(private val input: EngineInput, private val near: List<Int>, val closeness: Closeness) {
        /** The input's songs and the first [k] of the closest new songs, each a song row as the crowd's are. */
        fun songs(k: Int): Map<String, SongRow> {
            if (k <= 0) return input.songs
            val out = HashMap(input.songs)
            for (id in near.take(k)) {
                val key = "s$id"
                if (key !in out) {
                    val artist = artistOf.getOrNull(id)?.takeIf { it >= 0 }?.let { "a$it" }
                    out[key] = SongRow(key, key, artist, artist)
                }
            }
            return out
        }
    }

    /**
     * One start: [input] as the judge built it, at [t], whose session began with [target] ([isNew] when never heard);
     * [pool] is the start's candidate pool, for the global source's recall.
     */
    fun start(input: EngineInput, t: Long, target: String, isNew: Boolean, pool: CandidatePool): Start {
        val heard = Embedding.heardWell(input)
        val recent = Embedding.recent(heard, contextSongs)
        val phoneCloseness = if (phone) learnPhone(input, heard, recent) else null
        val global = tables?.let { globalStart(it, input, t, target, isNew, pool, recent) }
        return Start(input, phoneCloseness, global)
    }

    /**
     * The phone's own vectors for [input] and their closeness to its last songs heard, timed: what a phone would learn at
     * idle before the session. The fair replay calls it too, for a phone arm on his history.
     */
    fun learnPhone(input: EngineInput, heard: List<ListenRow> = Embedding.heardWell(input),
                   recent: List<Pair<String, Double>> = Embedding.recent(heard, contextSongs)): Closeness? {
        val t0 = System.nanoTime()
        val graph = Embedding.graph(input, window = window, listWeight = listWeight, heard = heard)
        val vectors = SongVectors.learn(graph, dim, extra, iterations, alpha = alpha)
        val closeness = vectors.context(recent, measure)
        val dt = System.nanoTime() - t0
        phoneStarts++; phoneNanos += dt; phoneSongs += graph.size; phoneLinks += graph.pairs; phoneDims += vectors.dim
        phoneTimes += dt
        if (graph.size > phoneMaxSongs) phoneMaxSongs = graph.size
        if (graph.pairs > phoneMaxLinks) phoneMaxLinks = graph.pairs
        if (dt > phoneMaxNanos) phoneMaxNanos = dt
        return closeness
    }

    private fun globalStart(tables: GlobalTables, input: EngineInput, t: Long, target: String, isNew: Boolean, pool: CandidatePool,
                            recent: List<Pair<String, Double>>): GlobalStart? {
        globalStarts++
        // The crowd's songs are s<number>: the table is keyed by the number.
        val heardNumbers = HashSet<Int>()
        for (l in input.listens) heardNumbers += l.songId.substring(1).toInt()
        if (isNew) { newStarts++; if (target in pool) newInPool++ }
        val table = tables.at(t)
        val ctx = table?.context(recent, measure)
        if (table == null || ctx == null) {
            // No closest songs at this start: the pool alone, for every K.
            globalNoContext++
            if (isNew && target in pool) for (i in ks.indices) newInEither[i]++
            return null
        }
        if (isNew && table.contains(target)) globalTargetKnown++
        val near = ctx.nearestNumbers(globalK) { it !in heardNumbers }
        if (isNew) {
            val at = near.indexOf(target.substring(1).toInt())
            for ((i, k) in ks.withIndex()) {
                val inKnn = at in 0 until k
                if (inKnn) newInKnn[i]++
                if (inKnn || target in pool) newInEither[i]++
            }
        }
        val nearIds = near.map { "s$it" }
        return GlobalStart(input, near, object : Closeness {
            override fun of(songId: String): Double? = ctx.of(songId)
            override fun nearest(k: Int, keep: (String) -> Boolean): List<String> = nearIds.asSequence().filter(keep).take(k).toList()
        })
    }

    /** A few lines for the run's log: what the phone's vectors cost, and the global source's recall. */
    fun report(): String = buildString {
        if (phoneStarts > 0) {
            val sorted = phoneTimes.sorted()
            fun ms(n: Long) = n / 1e6
            append(String.format(Locale.ROOT, "  phone vectors: %d starts, mean %.0f songs and %.0f links a graph (most %d and %d), %.1f directions; learned in %.1f ms a start (median %.1f, 90th %.1f, most %.0f); settings dim %d extra %d iter %d ctx %d %s window %d list %.2f alpha %.2f\n",
                phoneStarts, phoneSongs.toDouble() / phoneStarts, phoneLinks.toDouble() / phoneStarts, phoneMaxSongs, phoneMaxLinks,
                phoneDims.toDouble() / phoneStarts, ms(phoneNanos) / phoneStarts, ms(sorted[sorted.size / 2]), ms(sorted[sorted.size * 9 / 10]), ms(phoneMaxNanos),
                dim, extra, iterations, contextSongs, measure.name.lowercase(), window, listWeight, alpha))
            // What learning holds in memory at once, at the most and on average: the two n x (dim + extra) bases of
            // doubles, the links both ways (a column number, a weight and a PMI value each), the vectors as floats.
            fun mb(songs: Double, links: Double) = (16.0 * (dim + extra) * songs + 2 * 20.0 * links + 4.0 * dim * songs) / 1e6
            append(String.format(Locale.ROOT, "    working memory about %.0f MB for the biggest graph, %.1f MB on average; the vectors kept, %.1f MB at the most (%.2f MB on average) as floats\n",
                mb(phoneMaxSongs.toDouble(), phoneMaxLinks.toDouble()), mb(phoneSongs.toDouble() / phoneStarts, phoneLinks.toDouble() / phoneStarts),
                4.0 * dim * phoneMaxSongs / 1e6, 4.0 * dim * phoneSongs / phoneStarts / 1e6))
        }
        if (tables != null) {
            append(String.format(Locale.ROOT, "  global table: %d starts, %d with no song of the context in their month's table; tables loaded %d times\n",
                globalStarts, globalNoContext, tables.loads))
            if (newStarts > 0) {
                append(String.format(Locale.ROOT, "    new songs: %d starts, in the pool %.1f%%, in their month's table %.1f%%\n",
                    newStarts, 100.0 * newInPool / newStarts, 100.0 * globalTargetKnown / newStarts))
                for ((i, k) in ks.withIndex()) append(String.format(Locale.ROOT, "    the %d closest new songs: %.1f%%; in the pool or among them %.1f%%\n",
                    k, 100.0 * newInKnn[i] / newStarts, 100.0 * newInEither[i] / newStarts))
            }
        }
    }
}

/**
 * The global prior's tables, one a month (make_global_tables.py: <YYYY-MM>.ids, int32 song numbers sorted, and
 * <YYYY-MM>.vec, float32 vectors in their order), mapped from disk, so a run holds none of them on the heap.
 */
internal class GlobalTables(private val dir: File) {
    var loads = 0
        private set
    private val open = object : LinkedHashMap<String, Table?>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Table?>): Boolean = size > 12
    }

    /** The table a start at [t] reads: its own month's, made from the plays before the month began; null when none. */
    fun at(t: Long): Table? {
        val month = java.time.Instant.ofEpochMilli(t).atZone(java.time.ZoneOffset.UTC).let { String.format(Locale.ROOT, "%04d-%02d", it.year, it.monthValue) }
        return open.getOrPut(month) {
            val ids = File(dir, "$month.ids")
            val vec = File(dir, "$month.vec")
            if (!ids.isFile || !vec.isFile) null else {
                loads++
                val numbers = map(ids).asIntBuffer().let { b -> IntArray(b.remaining()).also { b.get(it) } }
                val data = map(vec).asFloatBuffer()
                Table(numbers, data, data.remaining() / maxOf(1, numbers.size))
            }
        }
    }

    private fun map(f: File) = RandomAccessFile(f, "r").use { it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length()).order(ByteOrder.LITTLE_ENDIAN) }

    /** One month's table: song numbers sorted, their vectors in that order. */
    class Table(private val ids: IntArray, private val data: FloatBuffer, val dim: Int) {
        private val norm = FloatArray(ids.size) { i ->
            var s = 0.0
            for (k in 0 until dim) { val x = data.get(dim * i + k).toDouble(); s += x * x }
            kotlin.math.sqrt(s).toFloat()
        }

        private fun indexOf(id: String): Int {
            val n = id.removePrefix("s").toIntOrNull() ?: return -1
            val i = java.util.Arrays.binarySearch(ids, n)
            return if (i >= 0) i else -1
        }

        fun contains(id: String): Boolean = indexOf(id) >= 0

        /** As SongVectors.context, on this table. */
        fun context(recent: List<Pair<String, Double>>, measure: SongVectors.Measure): Context? {
            val q = DoubleArray(dim)
            var total = 0.0
            for ((id, w) in recent) {
                val i = indexOf(id)
                if (i < 0 || w <= 0) continue
                val scale = if (measure == SongVectors.Measure.COSINE) (if (norm[i] > 0) 1.0 / norm[i] else 0.0) else 1.0
                for (k in 0 until dim) q[k] += w * scale * data.get(dim * i + k)
                total += w
            }
            if (total <= 0) return null
            for (k in 0 until dim) q[k] /= total
            return Context(q, measure)
        }

        inner class Context(private val q: DoubleArray, private val measure: SongVectors.Measure) {
            private fun at(i: Int): Double {
                var s = 0.0
                for (k in 0 until dim) s += q[k] * data.get(dim * i + k)
                return if (measure == SongVectors.Measure.COSINE) (if (norm[i] > 0) s / norm[i] else 0.0) else s
            }

            fun of(id: String): Double? = indexOf(id).takeIf { it >= 0 }?.let(::at)

            /** The [k] closest song numbers [keep] accepts, closest first, ties by number. */
            fun nearestNumbers(k: Int, keep: (Int) -> Boolean): List<Int> {
                val heap = java.util.PriorityQueue<Pair<Double, Int>>(k + 1, compareBy<Pair<Double, Int>> { it.first }.thenByDescending { it.second })
                for (i in ids.indices) {
                    if (!keep(ids[i])) continue
                    val s = at(i)
                    if (heap.size < k) heap += s to ids[i]
                    else if (s > heap.peek().first || (s == heap.peek().first && ids[i] < heap.peek().second)) { heap.poll(); heap += s to ids[i] }
                }
                return heap.sortedWith(compareByDescending<Pair<Double, Int>> { it.first }.thenBy { it.second }).map { it.second }
            }
        }
    }
}
