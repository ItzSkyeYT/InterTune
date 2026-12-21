/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import java.util.Arrays
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Long filters for little work: two signals in, two ears out, a few hundred frames at a time.
 *
 * Run tap by tap, a filter costs one multiplication a tap for every frame of sound. Turned into
 * their frequencies, the sound and the filter are one multiplication a frequency, and turning
 * them there and back costs a small part of what the taps did. It is the same sum added up in
 * another order and not something like it: the two differ in the last digits of a float, some
 * hundred and thirty decibels down.
 *
 * Nothing is late for it. It is always given the last [SIZE] frames of each signal with the new
 * ones at the end, and of what it gives back only the end is true: as many frames as are left
 * once the filter has reached back as far as it goes. So a buffer can be worked on whole as it
 * comes in, and what comes out for it is what the taps would have given.
 *
 * Two signals go in as the two halves of one complex one, and the two ears come out the same way,
 * so one turn there and one back do for both. That is why a [Filter] is for two signals at once.
 */
internal class EarConvolver {

    /**
     * What two ears hear of two signals, by frequency: how much of the frequency itself, and how
     * much of its mirror image, which is where the second signal hides in the first. Four numbers
     * a frequency, in the order [there] leaves the frequencies in.
     */
    class Filter internal constructor(internal val weights: FloatArray)

    /** The two ears, frame for frame beside the signals that were given to [add]. */
    val left = FloatArray(SIZE)
    val right = FloatArray(SIZE)

    private val re = FloatArray(SIZE)
    private val im = FloatArray(SIZE)

    /** Nothing heard yet. */
    fun start() {
        Arrays.fill(left, 0f)
        Arrays.fill(right, 0f)
    }

    /**
     * What the ears hear of two signals through [filter], on top of what they hear already: the
     * [SIZE] frames of [one] from [oneAt] and of [two] from [twoAt], or of [one] alone where [two] is null.
     */
    fun add(one: FloatArray, oneAt: Int, two: FloatArray?, twoAt: Int, filter: Filter) {
        System.arraycopy(one, oneAt, re, 0, SIZE)
        if (two != null) System.arraycopy(two, twoAt, im, 0, SIZE) else Arrays.fill(im, 0f)
        there(re, im)
        weigh(re, im, filter.weights, left, right)
    }

    /** Back from frequencies to frames: [left] and [right] can be read. */
    fun finish() = back(left, right)

    companion object {
        /** Frames at a time. Eight times eight times eight, which is what [there] and [back] are made for. */
        const val SIZE = 512

        /**
         * The filter for two signals, from what each ear hears of each: the left and the right ear's
         * response to the first, then to the second. No longer than [SIZE], and what they are
         * longer than one tap by is what they take off the frames that come out true.
         */
        fun filter(leftOfOne: FloatArray, rightOfOne: FloatArray, leftOfTwo: FloatArray, rightOfTwo: FloatArray): Filter {
            val oneRe = leftOfOne.copyOf(SIZE)
            val oneIm = rightOfOne.copyOf(SIZE)
            val twoRe = leftOfTwo.copyOf(SIZE)
            val twoIm = rightOfTwo.copyOf(SIZE)
            there(oneRe, oneIm)
            there(twoRe, twoIm)
            // The first signal is half of a frequency and its mirror image added, the second half
            // of one less the other, turned a quarter round. And [back] gives everything back
            // SIZE times over, which is taken off here once and not from every frame.
            val half = 0.5f / SIZE
            val weights = FloatArray(4 * SIZE)
            for (k in 0 until SIZE) {
                weights[4 * k] = (oneRe[k] + twoIm[k]) * half
                weights[4 * k + 1] = (oneIm[k] - twoRe[k]) * half
                weights[4 * k + 2] = (oneRe[k] - twoIm[k]) * half
                weights[4 * k + 3] = (oneIm[k] + twoRe[k]) * half
            }
            return Filter(weights)
        }

        /** Where [there] leaves the frequency [k], and [back] looks for it: its three digits in eights, read backwards. */
        private fun placeOf(k: Int) = ((k and 7) shl 6) or (k and 56) or (k ushr 6)

        /** For each place, the place of the frequency that is its mirror image. */
        private val MIRROR = IntArray(SIZE).also { for (k in 0 until SIZE) it[placeOf(k)] = placeOf((SIZE - k) and (SIZE - 1)) }

        /** Cosine and sine of every turn [there] and [back] make: seven of each for each of 64 places. */
        private val TURNS = FloatArray(64 * 14).also {
            for (p in 0 until 64) for (r in 1..7) {
                val a = 2.0 * PI * p * r / SIZE
                it[p * 14 + (r - 1) * 2] = cos(a).toFloat()
                it[p * 14 + (r - 1) * 2 + 1] = sin(a).toFloat()
            }
        }

        /** The cosine of an eighth of a turn. */
        private const val EIGHTH = 0.70710677f

        /** What the ears hear of two signals, frequency by frequency, on top of what they hear already. */
        private fun weigh(re: FloatArray, im: FloatArray, weights: FloatArray, left: FloatArray, right: FloatArray) {
            val mirror = MIRROR
            var w = 0
            for (k in 0 until SIZE) {
                val m = mirror[k]
                val a = re[k]
                val b = im[k]
                val c = re[m]
                val d = im[m]
                val ur = weights[w]
                val ui = weights[w + 1]
                val vr = weights[w + 2]
                val vi = weights[w + 3]
                left[k] += a * ur - b * ui + c * vr + d * vi
                right[k] += a * ui + b * ur + c * vi - d * vr
                w += 4
            }
        }

        /** [SIZE] complex numbers into their frequencies, in place, each left at [placeOf] it. */
        internal fun there(re: FloatArray, im: FloatArray) {
            there64(re, im)
            there8(re, im)
            there1(re, im)
        }

        /** And back, in place, from where [there] leaves them. [SIZE] times what went in: see [filter]. */
        internal fun back(re: FloatArray, im: FloatArray) {
            // The first round has nothing to turn, and without that the way back is the way there
            // with the two halves in each other's place.
            there1(im, re)
            back8(re, im)
            back64(re, im)
        }

        private fun there64(re: FloatArray, im: FloatArray) = thereBy(re, im, 64)

        private fun there8(re: FloatArray, im: FloatArray) = thereBy(re, im, 8)

        private fun back8(re: FloatArray, im: FloatArray) = backBy(re, im, 8)

        private fun back64(re: FloatArray, im: FloatArray) = backBy(re, im, 64)

        /**
         * One of the three rounds: every eight numbers [apart] from one another become their own eight
         * frequencies, each then turned by where it stands. Inline, and called with a number and not
         * a variable, so that the compiler sees every distance as the constant it is.
         */
        @Suppress("NOTHING_TO_INLINE")
        private inline fun thereBy(re: FloatArray, im: FloatArray, apart: Int) {
            val turns = TURNS
            var block = 0
            while (block < SIZE) {
                var w = 0
                for (i in block until block + apart) {
                    val r0 = re[i] + re[i + 4 * apart]
                    val i0 = im[i] + im[i + 4 * apart]
                    val r4 = re[i] - re[i + 4 * apart]
                    val i4 = im[i] - im[i + 4 * apart]
                    val r2 = re[i + 2 * apart] + re[i + 6 * apart]
                    val i2 = im[i + 2 * apart] + im[i + 6 * apart]
                    val r6 = re[i + 2 * apart] - re[i + 6 * apart]
                    val i6 = im[i + 2 * apart] - im[i + 6 * apart]
                    val r1 = re[i + apart] + re[i + 5 * apart]
                    val i1 = im[i + apart] + im[i + 5 * apart]
                    val r5 = re[i + apart] - re[i + 5 * apart]
                    val i5 = im[i + apart] - im[i + 5 * apart]
                    val r3 = re[i + 3 * apart] + re[i + 7 * apart]
                    val i3 = im[i + 3 * apart] + im[i + 7 * apart]
                    val r7 = re[i + 3 * apart] - re[i + 7 * apart]
                    val i7 = im[i + 3 * apart] - im[i + 7 * apart]

                    val evenR = r0 + r2
                    val evenI = i0 + i2
                    val oddR = r1 + r3
                    val oddI = i1 + i3
                    re[i] = evenR + oddR
                    im[i] = evenI + oddI
                    var yr = evenR - oddR
                    var yi = evenI - oddI
                    var c = turns[w + 6]
                    var s = turns[w + 7]
                    re[i + 4 * apart] = yr * c + yi * s
                    im[i + 4 * apart] = yi * c - yr * s

                    val crossR = r0 - r2
                    val crossI = i0 - i2
                    val tiltR = r1 - r3
                    val tiltI = i1 - i3
                    yr = crossR + tiltI
                    yi = crossI - tiltR
                    c = turns[w + 2]
                    s = turns[w + 3]
                    re[i + 2 * apart] = yr * c + yi * s
                    im[i + 2 * apart] = yi * c - yr * s
                    yr = crossR - tiltI
                    yi = crossI + tiltR
                    c = turns[w + 10]
                    s = turns[w + 11]
                    re[i + 6 * apart] = yr * c + yi * s
                    im[i + 6 * apart] = yi * c - yr * s

                    val downR = r5 - r7
                    val downI = i5 - i7
                    val upR = r5 + r7
                    val upI = i5 + i7
                    val nearR = r4 + i6
                    val nearI = i4 - r6
                    val nearTurnR = EIGHTH * (downR + upI)
                    val nearTurnI = EIGHTH * (downI - upR)
                    yr = nearR + nearTurnR
                    yi = nearI + nearTurnI
                    c = turns[w]
                    s = turns[w + 1]
                    re[i + apart] = yr * c + yi * s
                    im[i + apart] = yi * c - yr * s
                    yr = nearR - nearTurnR
                    yi = nearI - nearTurnI
                    c = turns[w + 8]
                    s = turns[w + 9]
                    re[i + 5 * apart] = yr * c + yi * s
                    im[i + 5 * apart] = yi * c - yr * s

                    val farR = r4 - i6
                    val farI = i4 + r6
                    val farTurnR = EIGHTH * (upI - downR)
                    val farTurnI = EIGHTH * (-downI - upR)
                    yr = farR + farTurnR
                    yi = farI + farTurnI
                    c = turns[w + 4]
                    s = turns[w + 5]
                    re[i + 3 * apart] = yr * c + yi * s
                    im[i + 3 * apart] = yi * c - yr * s
                    yr = farR - farTurnR
                    yi = farI - farTurnI
                    c = turns[w + 12]
                    s = turns[w + 13]
                    re[i + 7 * apart] = yr * c + yi * s
                    im[i + 7 * apart] = yi * c - yr * s

                    w += 14 * 64 / apart
                }
                block += 8 * apart
            }
        }

        /** The last round of [there]: eights that lie side by side, and nothing left to turn. */
        private fun there1(re: FloatArray, im: FloatArray) {
            var i = 0
            while (i < SIZE) {
                val r0 = re[i] + re[i + 4]
                val i0 = im[i] + im[i + 4]
                val r4 = re[i] - re[i + 4]
                val i4 = im[i] - im[i + 4]
                val r2 = re[i + 2] + re[i + 6]
                val i2 = im[i + 2] + im[i + 6]
                val r6 = re[i + 2] - re[i + 6]
                val i6 = im[i + 2] - im[i + 6]
                val r1 = re[i + 1] + re[i + 5]
                val i1 = im[i + 1] + im[i + 5]
                val r5 = re[i + 1] - re[i + 5]
                val i5 = im[i + 1] - im[i + 5]
                val r3 = re[i + 3] + re[i + 7]
                val i3 = im[i + 3] + im[i + 7]
                val r7 = re[i + 3] - re[i + 7]
                val i7 = im[i + 3] - im[i + 7]

                val evenR = r0 + r2
                val evenI = i0 + i2
                val oddR = r1 + r3
                val oddI = i1 + i3
                re[i] = evenR + oddR
                im[i] = evenI + oddI
                re[i + 4] = evenR - oddR
                im[i + 4] = evenI - oddI
                val crossR = r0 - r2
                val crossI = i0 - i2
                val tiltR = r1 - r3
                val tiltI = i1 - i3
                re[i + 2] = crossR + tiltI
                im[i + 2] = crossI - tiltR
                re[i + 6] = crossR - tiltI
                im[i + 6] = crossI + tiltR

                val downR = r5 - r7
                val downI = i5 - i7
                val upR = r5 + r7
                val upI = i5 + i7
                val nearR = r4 + i6
                val nearI = i4 - r6
                val nearTurnR = EIGHTH * (downR + upI)
                val nearTurnI = EIGHTH * (downI - upR)
                re[i + 1] = nearR + nearTurnR
                im[i + 1] = nearI + nearTurnI
                re[i + 5] = nearR - nearTurnR
                im[i + 5] = nearI - nearTurnI
                val farR = r4 - i6
                val farI = i4 + r6
                val farTurnR = EIGHTH * (upI - downR)
                val farTurnI = EIGHTH * (-downI - upR)
                re[i + 3] = farR + farTurnR
                im[i + 3] = farI + farTurnI
                re[i + 7] = farR - farTurnR
                im[i + 7] = farI - farTurnI
                i += 8
            }
        }

        /** [thereBy] the other way round: each of the eight is turned back first, and then they are put together. */
        @Suppress("NOTHING_TO_INLINE")
        private inline fun backBy(re: FloatArray, im: FloatArray, apart: Int) {
            val turns = TURNS
            var block = 0
            while (block < SIZE) {
                var w = 0
                for (i in block until block + apart) {
                    val x0 = re[i]
                    val y0 = im[i]
                    var a = re[i + apart]
                    var b = im[i + apart]
                    var c = turns[w]
                    var s = turns[w + 1]
                    val x1 = a * c - b * s
                    val y1 = b * c + a * s
                    a = re[i + 2 * apart]
                    b = im[i + 2 * apart]
                    c = turns[w + 2]
                    s = turns[w + 3]
                    val x2 = a * c - b * s
                    val y2 = b * c + a * s
                    a = re[i + 3 * apart]
                    b = im[i + 3 * apart]
                    c = turns[w + 4]
                    s = turns[w + 5]
                    val x3 = a * c - b * s
                    val y3 = b * c + a * s
                    a = re[i + 4 * apart]
                    b = im[i + 4 * apart]
                    c = turns[w + 6]
                    s = turns[w + 7]
                    val x4 = a * c - b * s
                    val y4 = b * c + a * s
                    a = re[i + 5 * apart]
                    b = im[i + 5 * apart]
                    c = turns[w + 8]
                    s = turns[w + 9]
                    val x5 = a * c - b * s
                    val y5 = b * c + a * s
                    a = re[i + 6 * apart]
                    b = im[i + 6 * apart]
                    c = turns[w + 10]
                    s = turns[w + 11]
                    val x6 = a * c - b * s
                    val y6 = b * c + a * s
                    a = re[i + 7 * apart]
                    b = im[i + 7 * apart]
                    c = turns[w + 12]
                    s = turns[w + 13]
                    val x7 = a * c - b * s
                    val y7 = b * c + a * s

                    val r0 = x0 + x4
                    val i0 = y0 + y4
                    val r4 = x0 - x4
                    val i4 = y0 - y4
                    val r2 = x2 + x6
                    val i2 = y2 + y6
                    val r6 = x2 - x6
                    val i6 = y2 - y6
                    val r1 = x1 + x5
                    val i1 = y1 + y5
                    val r5 = x1 - x5
                    val i5 = y1 - y5
                    val r3 = x3 + x7
                    val i3 = y3 + y7
                    val r7 = x3 - x7
                    val i7 = y3 - y7

                    val evenR = r0 + r2
                    val evenI = i0 + i2
                    val oddR = r1 + r3
                    val oddI = i1 + i3
                    re[i] = evenR + oddR
                    im[i] = evenI + oddI
                    re[i + 4 * apart] = evenR - oddR
                    im[i + 4 * apart] = evenI - oddI
                    val crossR = r0 - r2
                    val crossI = i0 - i2
                    val tiltR = r1 - r3
                    val tiltI = i1 - i3
                    re[i + 2 * apart] = crossR - tiltI
                    im[i + 2 * apart] = crossI + tiltR
                    re[i + 6 * apart] = crossR + tiltI
                    im[i + 6 * apart] = crossI - tiltR

                    val downR = r5 - r7
                    val downI = i5 - i7
                    val upR = r5 + r7
                    val upI = i5 + i7
                    val nearR = r4 - i6
                    val nearI = i4 + r6
                    val nearTurnR = EIGHTH * (downR - upI)
                    val nearTurnI = EIGHTH * (downI + upR)
                    re[i + apart] = nearR + nearTurnR
                    im[i + apart] = nearI + nearTurnI
                    re[i + 5 * apart] = nearR - nearTurnR
                    im[i + 5 * apart] = nearI - nearTurnI
                    val farR = r4 + i6
                    val farI = i4 - r6
                    val farTurnR = EIGHTH * (-downR - upI)
                    val farTurnI = EIGHTH * (upR - downI)
                    re[i + 3 * apart] = farR + farTurnR
                    im[i + 3 * apart] = farI + farTurnI
                    re[i + 7 * apart] = farR - farTurnR
                    im[i + 7 * apart] = farI - farTurnI

                    w += 14 * 64 / apart
                }
                block += 8 * apart
            }
        }
    }
}
