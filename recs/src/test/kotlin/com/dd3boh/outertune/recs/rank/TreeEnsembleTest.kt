/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recs.rank

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class TreeEnsembleTest {
    private fun hex(v: Double) = v.toRawBits().toULong().toString(16).padStart(16, '0')

    /**
     * Two trees over three features. The first: x0 <= 0.5 ? (x1 <= 2 ? 1.0 : 2.0) : 3.0. The second, with a missing
     * value rule: x2 is NaN-missing going left, so NaN -> 10, else x2 <= -1 ? 10 : 20. A third, a single leaf, 0.25.
     */
    private val text = """
        rank-trees 1
        # made by hand for the test
        features 3
        f x0
        f x1
        f x2
        trees 3
        tree 3
        s 0 ${hex(0.5)} 0 1 -3
        s 1 ${hex(2.0)} 0 -1 -2
        l ${hex(1.0)}
        l ${hex(2.0)}
        l ${hex(3.0)}
        tree 2
        s 2 ${hex(-1.0)} 10 -1 -2
        l ${hex(10.0)}
        l ${hex(20.0)}
        tree 1
        l ${hex(0.25)}
    """.trimIndent()

    @Test
    fun `a model reads its features and adds its trees' leaves in order`() {
        val m = TreeEnsemble.parse(text)
        assertEquals(listOf("x0", "x1", "x2"), m.featureNames)
        assertEquals(3, m.trees)
        assertEquals(1.0 + 10.0 + 0.25, m.score(doubleArrayOf(0.5, 2.0, -1.0)), 0.0)    // equal to a threshold goes left
        assertEquals(2.0 + 20.0 + 0.25, m.score(doubleArrayOf(0.0, 2.5, 0.0)), 0.0)
        assertEquals(3.0 + 20.0 + 0.25, m.score(doubleArrayOf(0.75, -9.0, 5.0)), 0.0)
        // NaN: the first tree has no missing rule, so NaN is taken as 0 there; the second sends NaN to its default, left.
        assertEquals(1.0 + 10.0 + 0.25, m.score(doubleArrayOf(Double.NaN, Double.NaN, Double.NaN)), 0.0)
    }

    @Test
    fun `a zero-missing split sends zero its default way and every other value by the threshold`() {
        // missing type Zero (4), default right (no 2): zero goes right whatever the threshold.
        val m = TreeEnsemble.parse("rank-trees 1\nfeatures 1\nf x\ntrees 1\ntree 2\ns 0 ${hex(1.0)} 4 -1 -2\nl ${hex(-1.0)}\nl ${hex(1.0)}")
        assertEquals(1.0, m.score(doubleArrayOf(0.0)), 0.0)
        assertEquals(1.0, m.score(doubleArrayOf(1e-36)), 0.0)
        assertEquals(-1.0, m.score(doubleArrayOf(0.5)), 0.0)
        assertEquals(1.0, m.score(doubleArrayOf(1.5)), 0.0)
        assertEquals(1.0, m.score(doubleArrayOf(Double.NaN)), 0.0)   // NaN without the NaN rule is 0, and 0 is missing here
    }

    @Test
    fun `a model it cannot evaluate exactly is refused, not guessed at`() {
        val bad = listOf(
            "rank-trees 2\nfeatures 1\nf x\ntrees 0",                                           // another version
            "rank-trees 1\nfeatures 1\nf x\ntrees 1\ntree 2\ns 0 ${hex(1.0)} 1 -1 -2\nl ${hex(0.0)}\nl ${hex(0.0)}",   // categorical
            "rank-trees 1\nfeatures 1\nf x\ntrees 1\ntree 2\ns 3 ${hex(1.0)} 0 -1 -2\nl ${hex(0.0)}\nl ${hex(0.0)}",   // no feature 3
            "rank-trees 1\nfeatures 1\nf x\ntrees 2\ntree 1\nl ${hex(0.0)}",                    // a tree short
            "rank-trees 1\nfeatures 1\nf x\ntrees 1\ntree 2\ns 0 ${hex(1.0)} 0 -1 -3\nl ${hex(0.0)}\nl ${hex(0.0)}",   // no leaf 2
        )
        for (b in bad) {
            try {
                TreeEnsemble.parse(b)
                fail("parsed a model it should refuse:\n$b")
            } catch (_: IllegalArgumentException) {
            }
        }
    }

    @Test
    fun `a row with too few features is refused`() {
        val m = TreeEnsemble.parse(text)
        try {
            m.score(doubleArrayOf(0.0, 0.0))
            fail("scored a row of two features with a model of three")
        } catch (_: IllegalArgumentException) {
        }
    }

    /**
     * The shipped ranker against the trainer: every row of the parity file (the trainer's own feature rows from the test
     * listeners, plus rows made to sit exactly on thresholds and on zero) scored by LightGBM (predict, raw score) and here,
     * equal to the bit. Its files come from experiments/features/recs-engine-014/ltr/export.py.
     */
    @Test
    fun `the exported ranker scores every parity row exactly as LightGBM did`() {
        val dir = File("src/test/resources/rank")
        val models = dir.listFiles { f -> f.name.endsWith(".trees") }.orEmpty().sortedBy { it.name }
        assertTrue("no exported model in ${dir.absolutePath}", models.isNotEmpty())
        for (modelFile in models) {
            val model = TreeEnsemble.parse(modelFile.readText())
            val parity = File(dir, modelFile.name.removeSuffix(".trees") + ".parity.tsv")
            assertTrue("no parity file for ${modelFile.name}", parity.isFile)
            var rows = 0
            for (line in parity.readLines()) {
                if (line.isBlank() || line.startsWith("#")) continue
                val f = line.split('\t')
                val expected = f[0].toDouble()
                // A trailing f marks a float written with a float's shortest digits; every other number is a double's.
                val x = DoubleArray(f.size - 1) { f[it + 1].let { v -> if (v.endsWith("f")) v.dropLast(1).toFloat().toDouble() else v.toDouble() } }
                val got = model.score(x)
                assertEquals("row $rows of ${parity.name}: LightGBM $expected, here $got", expected.toRawBits(), got.toRawBits())
                rows++
            }
            assertTrue("${parity.name} has only $rows rows", rows >= 1000)
        }
    }
}
