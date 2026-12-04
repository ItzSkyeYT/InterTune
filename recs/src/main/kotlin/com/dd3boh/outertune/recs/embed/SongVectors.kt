/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recs.embed

import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * A vector for every song of a [CoListening] graph, so that songs played in the same company sit close together (the
 * 0.14 engine's track A, 4 Dec 2026, experiments/features/recs-engine-014/STEP-EMB.md).
 *
 * How: the graph's pointwise mutual information, PMI(a, b) = ln(w(a, b) * total / (w(a) * w(b))), kept where positive,
 * factorised to its [dim] strongest directions; a song's vector is its row of those directions, each scaled by the
 * square root of its strength, then set to length one. This is implicit matrix factorisation: skip-gram with negative
 * sampling, word2vec's way and item2vec's, converges to the same matrix (Levy and Goldberg 2014; for graphs, Qiu et al.
 * 2018), but here it is computed straight, with no learning rate, no epochs and no luck: the same graph and [seed] give
 * the same vectors, and the cost is known before it starts (a few passes over the links, see [learn]).
 *
 * Plain Kotlin and no dependency: the factorisation is randomized subspace iteration (Halko, Martinsson and Tropp
 * 2011), with Gram-Schmidt for the bases and Jacobi's method for the small matrix at the end.
 */
class SongVectors private constructor(
    /** The songs, by their number. */
    val ids: List<String>,
    val dim: Int,
    /** Song i's vector at [dim] * i until [dim] * (i + 1), as factorised (not set to length one). */
    private val data: FloatArray,
) {
    val size: Int get() = ids.size

    private val index: Map<String, Int> = HashMap<String, Int>(ids.size * 2).also { m -> ids.forEachIndexed { i, id -> m[id] = i } }

    /** Each song's length, for the cosines. */
    private val norm = FloatArray(ids.size) { i ->
        var s = 0.0
        for (k in 0 until dim) s += data[dim * i + k].toDouble() * data[dim * i + k]
        sqrt(s).toFloat()
    }

    operator fun contains(id: String): Boolean = id in index

    /** The vector of [id] set to length one, or null when it has none. */
    fun vector(id: String): FloatArray? = index[id]?.let { i ->
        FloatArray(dim) { k -> if (norm[i] > 0) data[dim * i + k] / norm[i] else 0f }
    }

    /** The cosine of the vectors of [a] and [b], or null when either has none. */
    fun cosine(a: String, b: String): Double? {
        val i = index[a] ?: return null
        val j = index[b] ?: return null
        if (norm[i] == 0f || norm[j] == 0f) return 0.0
        var s = 0.0
        for (k in 0 until dim) s += data[dim * i + k].toDouble() * data[dim * j + k]
        return s / (norm[i].toDouble() * norm[j])
    }

    /** How a song's closeness to the songs of a context is measured. */
    enum class Measure {
        /** The cosine: songs in the same company, whatever how much is known of each (in [-1, 1]). */
        COSINE,

        /** The factorised mutual information itself: how much more often than by chance the two go together. */
        PMI,
    }

    /**
     * What the listener is on: [recent] (a song and its weight, the latest songs heard), a song's closeness to it the
     * weighted mean of its closeness to each of them by [measure]. A song with no vector is left out, and the weights are
     * of the songs kept. Null when none has one.
     */
    fun context(recent: List<Pair<String, Double>>, measure: Measure = Measure.COSINE): Context? {
        val q = DoubleArray(dim)
        var total = 0.0
        for ((id, w) in recent) {
            val i = index[id] ?: continue
            if (w <= 0) continue
            val scale = if (measure == Measure.COSINE) (if (norm[i] > 0) 1.0 / norm[i] else 0.0) else 1.0
            for (k in 0 until dim) q[k] += w * scale * data[dim * i + k]
            total += w
        }
        if (total <= 0) return null
        for (k in 0 until dim) q[k] /= total
        return Context(q, measure)
    }

    /** A [context], as a [Closeness]. */
    inner class Context internal constructor(private val q: DoubleArray, private val measure: Measure) : Closeness {
        private fun at(i: Int): Double {
            var s = 0.0
            for (k in 0 until dim) s += q[k] * data[dim * i + k]
            return if (measure == Measure.COSINE) (if (norm[i] > 0) s / norm[i] else 0.0) else s
        }

        override fun of(songId: String): Double? = index[songId]?.let(::at)

        /** The [k] songs [keep] accepts closest to it, closest first, ties by number, so the same vectors give the same list. */
        override fun nearest(k: Int, keep: (String) -> Boolean): List<String> = nearestScored(k, keep).map { it.first }

        fun nearestScored(k: Int, keep: (String) -> Boolean): List<Pair<String, Double>> {
            if (k <= 0) return emptyList()
            val scored = ArrayList<Pair<Int, Double>>()
            for (i in ids.indices) if (keep(ids[i])) scored += i to at(i)
            scored.sortWith(compareByDescending<Pair<Int, Double>> { it.second }.thenBy { it.first })
            return scored.take(k).map { ids[it.first] to it.second }
        }
    }

    companion object {
        /**
         * The vectors of every song of [graph]: [dim] directions (fewer for a graph too small to hold them), found by
         * [iterations] rounds of subspace iteration on [dim] + [extra] random starting directions drawn from [seed]. The
         * cost is about (iterations + 2) times (links * (dim + extra) + songs * (dim + extra)^2) multiplications: on a
         * phone's graph of 10,000 songs and 30,000 links at 32 + 16 directions and 3 rounds, about 0.1 billion.
         */
        fun learn(graph: CoListening, dim: Int = 32, extra: Int = 16, iterations: Int = 3, seed: Long = 1, alpha: Double = 0.75): SongVectors {
            val n = graph.size
            val m = Pmi.of(graph, alpha)
            val r = minOf(dim + extra, n)
            val (values, vectors) = Eigen.topSymmetric(m, n, r, iterations, Random(seed))
            // The strongest directions with something in them: a PMI matrix is not positive definite, and its negative
            // directions say what is apart, not what goes together.
            val keep = values.indices.filter { values[it] > 1e-9 }.take(dim)
            val d = keep.size
            val data = FloatArray(n * d)
            for ((c, j) in keep.withIndex()) {
                val s = sqrt(values[j])
                val v = vectors[j]
                for (i in 0 until n) data[d * i + c] = (v[i] * s).toFloat()
            }
            return SongVectors(graph.ids, d, data)
        }

        /** Vectors already made elsewhere (a table trained on other listeners): [data] holds [dim] numbers a song. */
        fun of(ids: List<String>, dim: Int, data: FloatArray): SongVectors {
            require(data.size == ids.size * dim) { "${ids.size} songs of $dim need ${ids.size * dim} numbers, not ${data.size}" }
            return SongVectors(ids, dim, data.copyOf())
        }
    }
}

/** The positive pointwise mutual information of a [CoListening] graph, as a sparse symmetric matrix in the graph's layout. */
internal class Pmi private constructor(val rowStart: IntArray, val col: IntArray, val value: DoubleArray) : SymmetricOperator {
    override fun times(x: Array<DoubleArray>, out: Array<DoubleArray>) {
        val n = rowStart.size - 1
        for (c in x.indices) {
            val xc = x[c]; val oc = out[c]
            for (i in 0 until n) {
                var s = 0.0
                for (k in rowStart[i] until rowStart[i + 1]) s += value[k] * xc[col[k]]
                oc[i] = s
            }
        }
    }

    companion object {
        /**
         * [alpha] smooths each song's frequency to that power on both sides, as word2vec does on its context side (0.75):
         * PMI(a, b) = ln(w(a, b) / W * S^2 / (w(a)^alpha * w(b)^alpha)), S the sum of every w^alpha; 1 is plain PMI, which
         * lifts the pairs of rare songs most.
         */
        fun of(g: CoListening, alpha: Double = 1.0): Pmi {
            val n = g.size
            val degree = DoubleArray(n)
            for (i in 0 until n) for (k in g.rowStart[i] until g.rowStart[i + 1]) degree[i] += g.weight[k]
            var total = 0.0
            for (d in degree) total += d
            val smoothed = DoubleArray(n) { if (alpha == 1.0) degree[it] else degree[it].pow(alpha) }
            var s = 0.0
            for (d in smoothed) s += d
            val scale = s * s / total
            val value = DoubleArray(g.col.size)
            for (i in 0 until n) for (k in g.rowStart[i] until g.rowStart[i + 1]) {
                val j = g.col[k]
                value[k] = max(0.0, ln(g.weight[k] * scale / (smoothed[i] * smoothed[j])))
            }
            return Pmi(g.rowStart, g.col, value)
        }
    }
}

/** A symmetric matrix as an operator: [out] = M times [x], both given column by column. */
internal interface SymmetricOperator {
    fun times(x: Array<DoubleArray>, out: Array<DoubleArray>)
}

/** The few eigenpairs of a big symmetric operator that matter, and the small dense solver they end in. */
internal object Eigen {
    /**
     * The [r] largest eigenvalues (algebraically) of [m], an n by n symmetric operator, and their eigenvectors (each of
     * length n), by randomized subspace iteration with [iterations] rounds: the Rayleigh-Ritz values of the subspace the
     * rounds converge to, largest first.
     */
    fun topSymmetric(m: SymmetricOperator, n: Int, r: Int, iterations: Int, random: Random): Pair<DoubleArray, Array<DoubleArray>> {
        if (n == 0 || r == 0) return DoubleArray(0) to emptyArray()
        var q = Array(r) { DoubleArray(n) { random.nextDouble() * 2 - 1 } }
        val y = Array(r) { DoubleArray(n) }
        orthonormalize(q)
        repeat(iterations) {
            m.times(q, y)
            for (c in 0 until r) y[c].copyInto(q[c])
            orthonormalize(q)
        }
        m.times(q, y)
        // The small matrix T = Q^T M Q.
        val t = Array(r) { DoubleArray(r) }
        for (a in 0 until r) for (b in a until r) {
            var s = 0.0
            val qa = q[a]; val yb = y[b]
            for (i in 0 until n) s += qa[i] * yb[i]
            t[a][b] = s
        }
        for (a in 0 until r) for (b in 0 until a) t[a][b] = t[b][a]
        val (w, v) = jacobi(t)
        val order = w.indices.sortedByDescending { w[it] }
        val values = DoubleArray(r) { w[order[it]] }
        val vectors = Array(r) { c ->
            val out = DoubleArray(n)
            val vc = order[c]
            for (a in 0 until r) {
                val coef = v[a][vc]
                if (coef == 0.0) continue
                val qa = q[a]
                for (i in 0 until n) out[i] += coef * qa[i]
            }
            out
        }
        return values to vectors
    }

    /**
     * Modified Gram-Schmidt, twice over for accuracy, in place: the columns of [q] become orthonormal; a column that
     * depends on the earlier ones becomes zero.
     */
    fun orthonormalize(q: Array<DoubleArray>) {
        repeat(2) {
            for (c in q.indices) {
                val qc = q[c]
                for (p in 0 until c) {
                    val qp = q[p]
                    var dot = 0.0
                    for (i in qc.indices) dot += qc[i] * qp[i]
                    if (dot != 0.0) for (i in qc.indices) qc[i] -= dot * qp[i]
                }
                var norm = 0.0
                for (x in qc) norm += x * x
                norm = sqrt(norm)
                if (norm > 1e-12) for (i in qc.indices) qc[i] /= norm else qc.fill(0.0)
            }
        }
    }

    /**
     * The eigenvalues and eigenvectors of a small symmetric matrix [a] by cyclic Jacobi rotations: the values, and the
     * vectors as the columns of the matrix returned (v[row][column]).
     */
    fun jacobi(a: Array<DoubleArray>, sweeps: Int = 60): Pair<DoubleArray, Array<DoubleArray>> {
        val n = a.size
        val m = Array(n) { a[it].copyOf() }
        val v = Array(n) { i -> DoubleArray(n).also { it[i] = 1.0 } }
        repeat(sweeps) {
            var off = 0.0
            for (p in 0 until n) for (q in p + 1 until n) off += m[p][q] * m[p][q]
            if (off < 1e-22) return DoubleArray(n) { m[it][it] } to v
            for (p in 0 until n) for (q in p + 1 until n) {
                val apq = m[p][q]
                if (kotlin.math.abs(apq) < 1e-300) continue
                val theta = (m[q][q] - m[p][p]) / (2 * apq)
                val t = (if (theta >= 0) 1.0 else -1.0) / (kotlin.math.abs(theta) + sqrt(theta * theta + 1))
                val c = 1 / sqrt(t * t + 1)
                val s = t * c
                for (k in 0 until n) {
                    val mkp = m[k][p]; val mkq = m[k][q]
                    m[k][p] = c * mkp - s * mkq
                    m[k][q] = s * mkp + c * mkq
                }
                for (k in 0 until n) {
                    val mpk = m[p][k]; val mqk = m[q][k]
                    m[p][k] = c * mpk - s * mqk
                    m[q][k] = s * mpk + c * mqk
                }
                for (k in 0 until n) {
                    val vkp = v[k][p]; val vkq = v[k][q]
                    v[k][p] = c * vkp - s * vkq
                    v[k][q] = s * vkp + c * vkq
                }
            }
        }
        return DoubleArray(n) { m[it][it] } to v
    }
}
