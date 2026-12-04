/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recs.embed

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

/**
 * Track A's vectors (STEP-EMB.md): the graph says what was played together, the vectors keep that, and the same data
 * always gives the same vectors.
 */
class SongVectorsTest {
    @Test
    fun `a session links plays up to the window apart, never across sessions nor a song with itself`() {
        // a b c d a: one apart a-b, b-c, c-d, d-a; two apart a-c, b-d, c-a.
        val g = CoListening.Builder(window = 2).session(listOf("a", "b", "c", "d", "a")).session(listOf("x", "y")).build()
        fun w(a: String, b: String) = g.weight(g.indexOf(a), g.indexOf(b))
        assertEquals(1.0, w("a", "b"), 0.0)
        assertEquals(2.0, w("a", "c"), 0.0)          // met twice
        assertEquals(1.0, w("a", "d"), 0.0)
        assertEquals(1.0, w("b", "d"), 0.0)
        assertEquals(1.0, w("c", "d"), 0.0)
        assertEquals(0.0, w("b", "x"), 0.0)          // another session
        assertEquals(1.0, w("x", "y"), 0.0)
        assertEquals(w("a", "c"), w("c", "a"), 0.0)
        assertEquals(0.0, w("a", "a"), 0.0)
        assertEquals(7, g.pairs)
    }

    @Test
    fun `a related list links its song to each of its songs once, at its weight, and meetings add up`() {
        val g = CoListening.Builder(window = 1, listWeight = 0.5)
            .list("s", listOf("r1", "r2", "r1")).session(listOf("s", "r1")).build()
        assertEquals(1.5, g.weight(g.indexOf("s"), g.indexOf("r1")), 1e-12)
        assertEquals(0.5, g.weight(g.indexOf("s"), g.indexOf("r2")), 1e-12)
        assertEquals(0.0, g.weight(g.indexOf("r1"), g.indexOf("r2")), 0.0)
        assertEquals(3, g.size)
        assertEquals(2, g.pairs)
    }

    @Test
    fun `jacobi finds a symmetric matrix's eigenvalues and orthonormal eigenvectors`() {
        val random = Random(7)
        val n = 9
        val a = Array(n) { DoubleArray(n) }
        for (i in 0 until n) for (j in i until n) { val x = random.nextDouble() * 2 - 1; a[i][j] = x; a[j][i] = x }
        val (w, v) = Eigen.jacobi(a)
        for (c in 0 until n) {
            // A v = w v, column by column.
            for (i in 0 until n) {
                var s = 0.0
                for (k in 0 until n) s += a[i][k] * v[k][c]
                assertEquals(w[c] * v[i][c], s, 1e-9)
            }
            for (d in 0 until n) {
                var dot = 0.0
                for (k in 0 until n) dot += v[k][c] * v[k][d]
                assertEquals(if (c == d) 1.0 else 0.0, dot, 1e-9)
            }
        }
    }

    @Test
    fun `subspace iteration finds the largest eigenvalues of a sparse symmetric operator`() {
        // A diagonal operator with known values, spread: the top four are 50, 40, 30, 20.
        val diag = DoubleArray(200) { if (it < 4) 50.0 - 10 * it else 1.0 + (it % 7) * 0.1 }
        val op = object : SymmetricOperator {
            override fun times(x: Array<DoubleArray>, out: Array<DoubleArray>) {
                for (c in x.indices) for (i in diag.indices) out[c][i] = diag[i] * x[c][i]
            }
        }
        val (w, _) = Eigen.topSymmetric(op, 200, 12, 4, Random(3))
        for ((k, want) in listOf(50.0, 40.0, 30.0, 20.0).withIndex()) assertEquals(want, w[k], 1e-6)
    }

    /** Two groups of songs, each played together, and one weak link between them. */
    private fun twoGroups(): CoListening {
        val b = CoListening.Builder(window = 2)
        val left = (1..12).map { "L$it" }
        val right = (1..12).map { "R$it" }
        val random = Random(11)
        repeat(40) { b.session(List(6) { left[random.nextInt(left.size)] }) }
        repeat(40) { b.session(List(6) { right[random.nextInt(right.size)] }) }
        b.session(listOf("L1", "R1"))
        b.list("L2", listOf("L3", "L4", "N1"))
        b.list("R2", listOf("R3", "R4", "N2"))
        return b.build()
    }

    @Test
    fun `songs played together sit closer than songs of another group, and a list's new song near its seed's group`() {
        val v = SongVectors.learn(twoGroups(), dim = 4, extra = 8, iterations = 4, seed = 1)
        val within = listOf("L1" to "L5", "L6" to "L9", "R1" to "R5", "R6" to "R9").map { (a, b) -> v.cosine(a, b)!! }
        val across = listOf("L5" to "R5", "L6" to "R9", "L9" to "R6").map { (a, b) -> v.cosine(a, b)!! }
        assertTrue("within $within, across $across", within.min() > across.max())
        // N1 is only on L2's list: close to what was just played when L2 was, closer than N2 (on R2's list), and the other
        // way round, by either measure. (Not to any left song: in four directions the left group can split in two, and
        // N1 then follows L2's half, which is right.)
        for (m in SongVectors.Measure.entries) {
            val left = v.context(listOf("L2" to 1.0, "L7" to 0.5), m)!!
            val right = v.context(listOf("R2" to 1.0, "R7" to 0.5), m)!!
            assertTrue("$m: N1 ${left.of("N1")} against N2 ${left.of("N2")} on the left", left.of("N1")!! > left.of("N2")!!)
            assertTrue("$m: N2 ${right.of("N2")} against N1 ${right.of("N1")} on the right", right.of("N2")!! > right.of("N1")!!)
        }
        // Vectors are unit length, so a song's closeness to its own context of one song is 1.
        assertEquals(1.0, v.context(listOf("L5" to 2.0))!!.of("L5")!!, 1e-6)
    }

    @Test
    fun `the same graph and seed give the same vectors, and nearest keeps only what it is told to`() {
        val a = SongVectors.learn(twoGroups(), dim = 4, extra = 8, iterations = 3, seed = 5)
        val b = SongVectors.learn(twoGroups(), dim = 4, extra = 8, iterations = 3, seed = 5)
        for (id in a.ids) assertArrayEquals(a.vector(id), b.vector(id), 0f)
        val ctx = a.context(listOf("L5" to 1.0))!!
        val near = ctx.nearestScored(5) { it.startsWith("R") || it == "N1" }
        assertEquals(5, near.size)
        assertTrue(near.all { it.first.startsWith("R") || it.first == "N1" })
        assertTrue("closest first: $near", near.zipWithNext().all { (x, y) -> x.second >= y.second })
        assertEquals(near.map { it.first }, ctx.nearest(5) { it.startsWith("R") || it == "N1" })
        for ((id, s) in near) assertEquals(s, ctx.of(id)!!, 1e-12)
        assertNull(a.context(listOf("nobody" to 1.0)))
        assertNull(ctx.of("nobody"))
        assertNotNull(ctx.of("N2"))
    }

    @Test
    fun `a graph smaller than the directions asked for still gets unit vectors`() {
        val g = CoListening.Builder().session(listOf("a", "b", "c")).build()
        val v = SongVectors.learn(g, dim = 32, extra = 16, iterations = 3)
        assertTrue(v.dim in 1..3)
        for (id in g.ids) {
            val x = v.vector(id)!!
            var n = 0.0
            for (f in x) n += f.toDouble() * f
            assertTrue("$id has length ${kotlin.math.sqrt(n)}", abs(n - 1.0) < 1e-4)
        }
    }

    @Test
    fun `vectors made elsewhere are set to length one`() {
        val v = SongVectors.of(listOf("a", "b"), 2, floatArrayOf(3f, 4f, 0f, 2f))
        assertArrayEquals(floatArrayOf(0.6f, 0.8f), v.vector("a"), 1e-6f)
        assertEquals(0.8, v.cosine("a", "b")!!, 1e-6)
    }
}
