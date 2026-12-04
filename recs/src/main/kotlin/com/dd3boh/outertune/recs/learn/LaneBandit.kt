/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recs.learn

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random

/*
 * The row's lanes, learned for each listener on the phone (the 0.14 engine's track C, 4 Dec 2026;
 * experiments/features/recs-engine-014/STEP-LEARN.md).
 *
 * Every card the row shows is a small trial of its lane: was it played within a day? The phone keeps that already, in the
 * impression log (a card's lane and its grade). From those trials each lane gets a belief, a Beta distribution over its
 * chance of a play, that starts at what the crowd's listeners showed and moves with what this listener does. Each build
 * draws one chance per lane from its belief (Thompson sampling) and shares the row out by how each lane's draw compares
 * with the crowd's: a lane this listener plays more than most gets more places, one they pass over gets fewer. A lane
 * little is known about draws widely, so it keeps getting places now and then; old days count for less, so a lane once
 * given up on comes back as its evidence fades.
 *
 * Nothing leaves the phone and nothing new is stored: the belief is the impression log folded, a few numbers a lane.
 */

/** A card shown, as the belief reads it: its lane's index, the day it was shown on, and whether it was played within a day. */
class Shown(val lane: Int, val day: Long, val played: Boolean)

/**
 * What the crowd's listeners show of a lane before anything is known of this one: a card's chance of being played within a
 * day ([rate]), and how many plays' worth of evidence that belief counts as ([plays]), the Beta's first parameter. A
 * small [plays] means listeners differ a lot in this lane, so a little of this listener's evidence moves it far.
 */
class LanePrior(val rate: Double, val plays: Double) {
    init {
        require(rate > 0.0 && rate < 1.0) { "a rate between 0 and 1: $rate" }
        require(plays > 0.0) { "a positive weight: $plays" }
    }

    val alpha: Double get() = plays
    val beta: Double get() = plays * (1 - rate) / rate
}

/**
 * One listener's belief about each lane: the cards of it shown and played, each day's evidence counting for half after
 * [halfLifeDays] days with a row shown (days without one do not age it, so a week away keeps what came before), on top of
 * the crowd's [priors]. Kept as two numbers a lane and the day of the last card, or worked out at once from the log
 * ([of]), which gives the same numbers.
 */
class LaneBelief(private val priors: List<LanePrior>, val halfLifeDays: Double) {
    private val shownW = DoubleArray(priors.size)
    private val playedW = DoubleArray(priors.size)
    private var lastDay = Long.MIN_VALUE
    private val keep = 0.5.pow(1.0 / halfLifeDays)

    /** How many numbers the belief keeps: two a lane and the last day. */
    val numbers: Int get() = 2 * priors.size + 1

    val lanes: Int get() = priors.size

    /** One card of [lane] shown on [day], played within a day or not. Days come in order. */
    fun add(lane: Int, day: Long, played: Boolean) {
        require(day >= lastDay || lastDay == Long.MIN_VALUE) { "days in order: $day after $lastDay" }
        if (day > lastDay) {
            if (lastDay != Long.MIN_VALUE) for (i in shownW.indices) { shownW[i] *= keep; playedW[i] *= keep }
            lastDay = day
        }
        shownW[lane] += 1.0
        if (played) playedW[lane] += 1.0
    }

    /** The cards of [lane] shown and played, as the belief weighs them now. */
    fun shown(lane: Int): Double = shownW[lane]
    fun played(lane: Int): Double = playedW[lane]

    fun alpha(lane: Int): Double = priors[lane].alpha + playedW[lane]
    fun beta(lane: Int): Double = priors[lane].beta + shownW[lane] - playedW[lane]

    /** The chance of a play the belief expects of a card of [lane]. */
    fun mean(lane: Int): Double = alpha(lane).let { a -> a / (a + beta(lane)) }

    /**
     * Each lane's chance of a play over the crowd's: drawn from the belief with [random] (Thompson sampling, as a build
     * does), or the belief's mean with none.
     */
    fun ratios(random: Random?): DoubleArray = DoubleArray(priors.size) { l ->
        (if (random == null) mean(l) else Beta.draw(alpha(l), beta(l), random)) / priors[l].rate
    }

    companion object {
        /** The belief from the log at once: [log] in any order, folded day by day as [add] would have taken it. */
        fun of(priors: List<LanePrior>, halfLifeDays: Double, log: Iterable<Shown>): LaneBelief {
            val b = LaneBelief(priors, halfLifeDays)
            for (s in log.sortedBy { it.day }) b.add(s.lane, s.day, s.played)
            return b
        }
    }
}

/**
 * How the row's places are shared, from what each lane's draw says against the crowd: between the familiar lane and the
 * new songs' lanes as a whole, and among the new songs' lanes.
 */
object LaneMix {
    /** A row's [newCards], and each new-song lane's share of them, adding up to one. */
    class Mix(val newCards: Int, val shares: DoubleArray)

    /**
     * The row before any learning holds [baseNew] new cards of [rowSize] (the new Auto's: the listener's own share of new
     * songs, MixShare), split among the new-song lanes by [baseShares]. [familiar] is the familiar lane's draw over the
     * crowd's, [newLanes] each new-song lane's. Each lane's share is multiplied by its ratio to the power [power], so ratios
     * of one give back the row unchanged, and the same ratio on every lane changes nothing either: only how this listener
     * differs from the crowd moves the row. The new cards as a whole count by their ratio under [baseShares], and their
     * number stays between [minNew] and [maxNew]. [count] and [split] turn either half off.
     */
    fun of(
        baseNew: Int,
        baseShares: DoubleArray,
        familiar: Double,
        newLanes: DoubleArray,
        rowSize: Int,
        minNew: Int,
        maxNew: Int,
        power: Double = 1.0,
        count: Boolean = true,
        split: Boolean = true,
    ): Mix {
        require(baseShares.size == newLanes.size)
        val total = baseShares.sum()
        require(total > 0.0)
        val base = DoubleArray(baseShares.size) { baseShares[it] / total }
        val shares = if (!split) base else {
            val w = DoubleArray(base.size) { base[it] * newLanes[it].pow(power) }
            val s = w.sum()
            if (s > 0.0 && s.isFinite()) DoubleArray(w.size) { w[it] / s } else base
        }
        val n = if (!count) baseNew else {
            var block = 0.0
            for (i in base.indices) block += base[i] * newLanes[i]
            val s = baseNew.toDouble() / rowSize
            val a = s * block.pow(power)
            val b = (1 - s) * familiar.pow(power)
            if (a + b > 0.0 && (a + b).isFinite()) (rowSize * a / (a + b)).roundToInt().coerceIn(minNew, maxNew) else baseNew
        }
        return Mix(n, shares)
    }
}

/** Draws from the Beta and Gamma distributions with nothing but a [Random]: Marsaglia and Tsang's method. */
object Beta {
    fun draw(a: Double, b: Double, random: Random): Double {
        val x = gamma(a, random)
        val y = gamma(b, random)
        val s = x + y
        // Two vanishing draws: the mean is the honest answer.
        return if (s > 0.0) (x / s).coerceIn(MIN, 1 - MIN) else a / (a + b)
    }

    /** A Gamma(shape, 1) draw. Below a shape of one, a draw at shape + 1 times U^(1 / shape). */
    fun gamma(shape: Double, random: Random): Double {
        require(shape > 0.0)
        if (shape < 1.0) {
            val u = 1.0 - random.nextDouble()
            return gamma(shape + 1.0, random) * u.pow(1.0 / shape)
        }
        val d = shape - 1.0 / 3.0
        val c = 1.0 / sqrt(9.0 * d)
        while (true) {
            var x = 0.0
            var v = 0.0
            do {
                x = normal(random)
                v = 1.0 + c * x
            } while (v <= 0.0)
            v = v * v * v
            val u = 1.0 - random.nextDouble()
            if (u < 1.0 - 0.0331 * x * x * x * x) return d * v
            if (ln(u) < 0.5 * x * x + d * (1.0 - v + ln(v))) return d * v
        }
    }

    /** A standard normal draw (Box and Muller). */
    fun normal(random: Random): Double {
        val u1 = 1.0 - random.nextDouble()
        val u2 = random.nextDouble()
        return sqrt(-2.0 * ln(u1)) * cos(2.0 * PI * u2)
    }

    private const val MIN = 1e-12
}
