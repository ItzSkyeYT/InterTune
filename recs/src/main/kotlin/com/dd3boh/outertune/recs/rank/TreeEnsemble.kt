/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recs.rank

/**
 * A learned ranker as the phone runs it: a sum of regression trees, trained offline on the crowd with LightGBM
 * (experiments/features/recs-engine-014/ltr, STEP-LTR.md) and exported to the small text format read here. Plain Kotlin,
 * nothing fetched, nothing learned on the phone: the model is a file, the score a walk down each tree.
 *
 * The score of a row of features is exactly LightGBM's raw score for it, to the bit (TreeEnsembleTest holds every row of
 * the trainer's parity file to it): every number is kept as its 64 bits, the trees are walked by LightGBM's own rule for
 * a numerical split (a value at or below the threshold goes left; a missing value, NaN or zero by the split's missing
 * type, goes the split's default way; NaN where NaN is not missing counts as zero) and the leaves are added in the
 * trainer's order, starting from zero. Categorical splits are refused when the model is read, since none is trained.
 *
 * The format, one item a line, `#` lines ignored:
 * ```
 * rank-trees 1
 * features <n>          then n lines: f <name>
 * trees <m>             then m trees, each:
 * tree <leaves>         then leaves - 1 lines: s <feature> <threshold> <decision type> <left> <right>
 *                       and leaves lines: l <value>
 * ```
 * Numbers are the 16 hex digits of a double's bits. A child at 0 or above is a split of the same tree, below 0 the leaf
 * -(child + 1), as LightGBM numbers them.
 */
class TreeEnsemble private constructor(
    val featureNames: List<String>,
    private val feature: Array<IntArray>,
    private val threshold: Array<DoubleArray>,
    private val decision: Array<IntArray>,
    private val left: Array<IntArray>,
    private val right: Array<IntArray>,
    private val leaf: Array<DoubleArray>,
) {
    /** How many trees the model adds up. */
    val trees: Int get() = leaf.size

    /** Splits and leaves in all, the model's size. */
    val nodes: Int get() = leaf.sumOf { it.size } + feature.sumOf { it.size }

    /** The model's raw score for [x], one value per feature in [featureNames]' order. */
    fun score(x: DoubleArray): Double {
        require(x.size == featureNames.size) { "a row of ${x.size} features for a model of ${featureNames.size}" }
        var sum = 0.0
        for (t in leaf.indices) sum += tree(t, x)
        return sum
    }

    private fun tree(t: Int, x: DoubleArray): Double {
        val f = feature[t]
        if (f.isEmpty()) return leaf[t][0]
        val th = threshold[t]; val d = decision[t]; val l = left[t]; val r = right[t]
        var node = 0
        while (node >= 0) {
            var v = x[f[node]]
            val missing = (d[node] shr 2) and 3
            if (v.isNaN() && missing != MISSING_NAN) v = 0.0
            node = if ((missing == MISSING_ZERO && v >= -ZERO && v <= ZERO) || (missing == MISSING_NAN && v.isNaN())) {
                if (d[node] and DEFAULT_LEFT != 0) l[node] else r[node]
            } else if (v <= th[node]) l[node] else r[node]
        }
        return leaf[t][-(node + 1)]
    }

    companion object {
        private const val CATEGORICAL = 1
        private const val DEFAULT_LEFT = 2
        private const val MISSING_ZERO = 1
        private const val MISSING_NAN = 2

        /** LightGBM's kZeroThreshold, a double made from the float 1e-35. */
        private val ZERO: Double = 1e-35f.toDouble()

        private fun bits(hex: String): Double = Double.fromBits(hex.toULong(16).toLong())

        /** Reads a model in the format above; anything it cannot evaluate exactly is refused with [IllegalArgumentException]. */
        fun parse(text: String): TreeEnsemble {
            val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.toList()
            var at = 0
            fun next(): List<String> {
                require(at < lines.size) { "the model ends early" }
                return lines[at++].split(' ').filter { it.isNotEmpty() }
            }
            require(next() == listOf("rank-trees", "1")) { "not a rank-trees 1 model" }
            val nf = next().let { require(it.size == 2 && it[0] == "features") { "no feature count" }; it[1].toInt() }
            val names = List(nf) { next().let { require(it.size == 2 && it[0] == "f") { "feature line expected" }; it[1] } }
            val nt = next().let { require(it.size == 2 && it[0] == "trees") { "no tree count" }; it[1].toInt() }
            val feature = ArrayList<IntArray>(nt); val threshold = ArrayList<DoubleArray>(nt); val decision = ArrayList<IntArray>(nt)
            val left = ArrayList<IntArray>(nt); val right = ArrayList<IntArray>(nt); val leaf = ArrayList<DoubleArray>(nt)
            repeat(nt) {
                val nl = next().let { require(it.size == 2 && it[0] == "tree") { "tree line expected" }; it[1].toInt() }
                require(nl >= 1) { "a tree with no leaf" }
                val ns = nl - 1
                val f = IntArray(ns); val th = DoubleArray(ns); val d = IntArray(ns); val l = IntArray(ns); val r = IntArray(ns)
                for (i in 0 until ns) {
                    val s = next()
                    require(s.size == 6 && s[0] == "s") { "split line expected" }
                    f[i] = s[1].toInt(); th[i] = bits(s[2]); d[i] = s[3].toInt(); l[i] = s[4].toInt(); r[i] = s[5].toInt()
                    require(f[i] in 0 until nf) { "split on feature ${f[i]} of $nf" }
                    require(d[i] and CATEGORICAL == 0) { "a categorical split" }
                    require(((d[i] shr 2) and 3) != 3) { "an unknown missing type" }
                    for (c in intArrayOf(l[i], r[i])) require(if (c >= 0) c in 0 until ns && c > i else -(c + 1) in 0 until nl) { "child $c out of the tree" }
                }
                val v = DoubleArray(nl) { next().let { s -> require(s.size == 2 && s[0] == "l") { "leaf line expected" }; bits(s[1]) } }
                feature += f; threshold += th; decision += d; left += l; right += r; leaf += v
            }
            require(at == lines.size) { "lines after the last tree" }
            return TreeEnsemble(names, feature.toTypedArray(), threshold.toTypedArray(), decision.toTypedArray(), left.toTypedArray(), right.toTypedArray(), leaf.toTypedArray())
        }
    }
}
