/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** The transform against the sum it stands for, and what it filters against the taps it saves. */
class EarConvolverTest {

    private val size = EarConvolver.SIZE
    private val random = Random(1)
    private fun hiss(n: Int) = FloatArray(n) { (0.3 * random.nextGaussian()).toFloat() }

    /** What [taps] make of the signal that starts at [from] in [x], at frame [n] of it. */
    private fun byTaps(x: FloatArray, from: Int, taps: FloatArray, n: Int): Double {
        var sum = 0.0
        for (t in taps.indices) sum += x[from + n - t].toDouble() * taps[t]
        return sum
    }

    @Test
    fun `there and back again is where it began`() {
        val re = hiss(size)
        val im = hiss(size)
        val a = re.copyOf()
        val b = im.copyOf()
        EarConvolver.there(a, b)
        EarConvolver.back(a, b)
        for (n in 0 until size) {
            assertEquals(re[n], a[n] / size, 1e-6f)
            assertEquals(im[n], b[n] / size, 1e-6f)
        }
    }

    @Test
    fun `there is the frequencies, each where it is looked for`() {
        val re = hiss(size)
        val im = hiss(size)
        val a = re.copyOf()
        val b = im.copyOf()
        EarConvolver.there(a, b)
        for (k in 0 until size) {
            var x = 0.0
            var y = 0.0
            for (n in 0 until size) {
                val w = -2 * PI * k * n / size
                x += re[n] * cos(w) - im[n] * sin(w)
                y += re[n] * sin(w) + im[n] * cos(w)
            }
            // Three digits in eights, read backwards.
            val at = (k % 8) * 64 + (k / 8 % 8) * 8 + k / 64
            assertEquals("frequency $k", x, a[at].toDouble(), 1e-4)
            assertEquals("frequency $k", y, b[at].toDouble(), 1e-4)
        }
    }

    @Test
    fun `two signals reach two ears through four filters, as tap by tap`() {
        // As long as the renderer's own: a hundred and sixty taps, and the sixty three of the tone on top.
        val (nearOne, farOne, nearTwo, farTwo) = List(4) { hiss(222) }
        val one = hiss(size + 40)
        val two = hiss(size + 40)
        val ears = EarConvolver()
        ears.start()
        ears.add(one, 40, two, 7, EarConvolver.filter(nearOne, farOne, nearTwo, farTwo))
        ears.finish()
        for (n in 221 until size) {
            assertEquals("left ear at $n", byTaps(one, 40, nearOne, n) + byTaps(two, 7, nearTwo, n), ears.left[n].toDouble(), 1e-5)
            assertEquals("right ear at $n", byTaps(one, 40, farOne, n) + byTaps(two, 7, farTwo, n), ears.right[n].toDouble(), 1e-5)
        }
    }

    @Test
    fun `what is added is heard together, and one signal may come alone`() {
        val (a, b, c, d) = List(4) { hiss(160) }
        val (e, f) = List(2) { hiss(160) }
        val none = FloatArray(160)
        val one = hiss(size)
        val two = hiss(size)
        val three = hiss(size)
        val ears = EarConvolver()
        repeat(2) {
            // Twice, since nothing of the first time may be left in the second.
            ears.start()
            ears.add(one, 0, two, 0, EarConvolver.filter(a, b, c, d))
            ears.add(three, 0, null, 0, EarConvolver.filter(e, f, none, none))
            ears.finish()
        }
        for (n in 159 until size) {
            assertEquals(byTaps(one, 0, a, n) + byTaps(two, 0, c, n) + byTaps(three, 0, e, n), ears.left[n].toDouble(), 1e-5)
            assertEquals(byTaps(one, 0, b, n) + byTaps(two, 0, d, n) + byTaps(three, 0, f, n), ears.right[n].toDouble(), 1e-5)
        }
    }

    @Test
    fun `silence stays silence, to the last digit`() {
        val ears = EarConvolver()
        ears.start()
        ears.add(FloatArray(size), 0, FloatArray(size), 0, EarConvolver.filter(hiss(222), hiss(222), hiss(222), hiss(222)))
        ears.finish()
        assertTrue(ears.left.all { abs(it) == 0f } && ears.right.all { abs(it) == 0f })
    }
}
