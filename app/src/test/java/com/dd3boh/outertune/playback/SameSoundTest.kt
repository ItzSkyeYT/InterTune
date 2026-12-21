/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The renderer works on hundreds of frames at a time through a transform, for a small part of the
 * work, and must not be heard doing it. So the same music goes through it and through the
 * renderer as it was first written ([FrameByFrameBinaural]), sample against sample: that says it
 * sounds the same, and that nothing comes out later than it did.
 */
class SameSoundTest {

    /** One renderer or the other, with the settings the app moves while a song plays. */
    private class Ears(val old: FrameByFrameBinaural?, val new: BinauralAudioProcessor?) {
        val chain: BaseAudioProcessor = old ?: new!!
        fun turn(radians: Float) { old?.headYawRadians = radians; new?.headYawRadians = radians }
        fun tilt(pose: FloatArray?) { old?.headPose = pose; new?.headPose = pose }
        fun sphere(on: Boolean) { old?.fullSphere = on; new?.fullSphere = on }
        fun third(on: Boolean) { old?.thirdOrder = on; new?.thirdOrder = on }
        fun width(degrees: Float) { old?.stageWidthDegrees = degrees; new?.stageWidthDegrees = degrees }
        fun strength(share: Float) { old?.strength = share; new?.strength = share }
        fun bass(alone: Boolean) { old?.bassDirect = alone; new?.bassDirect = alone }
        fun room(share: Float) { old?.room = share; new?.room = share }
        fun ambience(share: Float) { old?.ambience = share; new?.ambience = share }
    }

    private fun both() = listOf(
        Ears(FrameByFrameBinaural().apply { enabled = true }, null),
        Ears(null, BinauralAudioProcessor().apply { enabled = true }),
    )

    private fun format(rate: Int, channels: Int = 2, float: Boolean = true) =
        AudioProcessor.AudioFormat(rate, channels, if (float) C.ENCODING_PCM_FLOAT else C.ENCODING_PCM_16BIT)

    private fun Ears.start(format: AudioProcessor.AudioFormat) = apply {
        chain.configure(format)
        chain.flush()
    }

    /** Frames [from] to [to] of [sound], channel by channel in it, and what comes out for them: left, right, left, right. */
    private fun Ears.play(sound: List<FloatArray>, from: Int, to: Int, float: Boolean = true): FloatArray {
        val input = ByteBuffer.allocateDirect((to - from) * sound.size * if (float) 4 else 2).order(ByteOrder.nativeOrder())
        for (n in from until to) for (channel in sound) {
            if (float) input.putFloat(channel[n]) else input.putShort((channel[n] * 32767f).toInt().toShort())
        }
        input.flip()
        chain.queueInput(input)
        assertEquals("all of the buffer is taken", 0, input.remaining())
        return heard(float)
    }

    private fun Ears.heard(float: Boolean = true): FloatArray {
        val out = chain.output
        return if (float) FloatArray(out.remaining() / 4) { out.float } else FloatArray(out.remaining() / 2) { out.short / 32768f }
    }

    /**
     * What a renderer can be caught out by, one after the other: clicks, a sweep of every note
     * there is, pink noise, a full scale tone where an ear is most sensitive (and the output rounds
     * its top off), a low note, and something like a song.
     */
    private fun medley(rate: Int, seed: Long): FloatArray {
        val n = rate / 8
        val random = Random(seed)
        val clicks = FloatArray(n) { if (it % (1000 + 37 * seed.toInt()) == 0) 0.9f else 0f }
        val rise = ln(rate * 0.45 / 20.0)
        val sweep = FloatArray(n) { (0.7 * sin(2 * PI * 20.0 * n / rate / rise * (exp(rise * it / n) - 1))).toFloat() }
        val pink = DoubleArray(3)
        val noise = FloatArray(n) {
            val white = random.nextGaussian()
            pink[0] = 0.99765 * pink[0] + white * 0.0990460
            pink[1] = 0.96300 * pink[1] + white * 0.2965164
            pink[2] = 0.57000 * pink[2] + white * 1.0526913
            (0.12 * (pink.sum() + white * 0.1848)).toFloat().coerceIn(-1f, 1f)
        }
        val loud = FloatArray(n) { sin(2 * PI * 3000.0 * it / rate).toFloat() }
        val low = FloatArray(n) { (0.8 * sin(2 * PI * 55.0 * it / rate)).toFloat() }
        val song = FloatArray(n) {
            val t = it.toDouble() / rate
            val chord = listOf(220.0, 277.18, 329.63, 440.0 + seed).sumOf { hz -> sin(2 * PI * hz * t) + 0.3 * sin(4 * PI * hz * t) }
            val drum = exp(-30 * (t % 0.1)) * sin(2 * PI * 60 * (t % 0.1))
            (0.08 * chord + 0.5 * drum + 0.05 * exp(-200 * (t % 0.05)) * random.nextGaussian()).toFloat().coerceIn(-1f, 1f)
        }
        return clicks + sweep + noise + loud + low + song
    }

    /** A head that is never quite still, as one is. */
    private fun nod(k: Int): FloatArray {
        val yaw = 0.25 * sin(k * 0.6)
        val pitch = 0.15 * sin(k * 0.43)
        return floatArrayOf((cos(yaw) * cos(pitch)).toFloat(), (cos(yaw) * sin(pitch)).toFloat(), (sin(yaw) * sin(pitch)).toFloat(), (sin(yaw) * cos(pitch)).toFloat())
    }

    private fun look(k: Int) = (0.9 * sin(k * 0.7) + 0.3 * sin(k * 3.1)).toFloat()

    /** Plays [sound] through both, [size] frames at a time and [before] each time, and says how far apart they ever are. */
    private fun apart(
        sound: List<FloatArray>, rate: Int, float: Boolean = true, size: (Int) -> Int = { 960 },
        set: Ears.() -> Unit = {}, before: Ears.(Int) -> Unit = {},
    ): Double {
        val ears = both().onEach { it.set(); it.start(format(rate, sound.size, float)) }
        var worst = 0.0
        var at = 0
        var k = 0
        while (at < sound[0].size) {
            val to = min(at + size(k), sound[0].size)
            val (was, now) = ears.map { it.before(k); it.play(sound, at, to, float) }
            worst = max(worst, farthest(was, now))
            at = to
            k++
        }
        return worst
    }

    private fun farthest(was: FloatArray, now: FloatArray): Double {
        assertEquals("as much comes out", was.size, now.size)
        var worst = 0.0
        for (n in was.indices) {
            assertTrue("a number at $n", now[n].isFinite())
            worst = max(worst, abs(was[n].toDouble() - now[n]))
        }
        return worst
    }

    private fun assertSame(what: String, apart: Double, most: Double = INAUDIBLE) =
        assertTrue("$what: ${"%.1f".format(20 * log10(apart))} dB under full scale", apart <= most)

    @Test
    fun `every setting sounds as it did`() {
        val sound = listOf(medley(48000, 1), medley(48000, 2))
        assertSame("head level", apart(sound, 48000))
        assertSame("head held to the left", apart(sound, 48000) { turn(0.7f) })
        assertSame("3D, head level", apart(sound, 48000, set = { sphere(true) }))
        assertSame("first order", apart(sound, 48000, set = { third(false) }))
        assertSame("wide", apart(sound, 48000, set = { width(75f) }))
        assertSame("a room", apart(sound, 48000, set = { room(1f) }))
        assertSame("ambience", apart(sound, 48000, set = { ambience(1f) }))
        assertSame("strength", apart(sound, 48000, set = { strength(0.6f) }))
        assertSame("the bass left alone", apart(sound, 48000, set = { bass(true) }))
        assertSame("everything", apart(sound, 48000, set = { room(0.7f); ambience(0.5f); strength(0.8f); bass(true) }) { turn(look(it)) })
    }

    @Test
    fun `a head that turns is followed as it was`() {
        val sound = listOf(medley(48000, 3), medley(48000, 4))
        assertSame("turning", apart(sound, 48000) { turn(look(it)) })
        assertSame("turning, tilting", apart(sound, 48000, set = { sphere(true) }) { tilt(nod(it)) })
        // In and out of the short way round, which is only for a head at rest.
        assertSame("turning now and then", apart(sound, 48000) { if (it / 4 % 2 == 0) turn(look(it)) })
        assertSame("tracked now and then", apart(sound, 48000, set = { sphere(true) }) { tilt(if (it / 5 % 2 == 0) nod(it) else null) })
    }

    @Test
    fun `and so is everything moved while a song plays`() {
        val sound = listOf(medley(48000, 5), medley(48000, 6))
        assertSame("the width", apart(sound, 48000) { width(30f + 15f * (it / 6 % 3)) })
        assertSame("the width, with the head turned", apart(sound, 48000) { turn(0.4f); width(30f + 15f * (it / 6 % 3)) })
        assertSame("the room", apart(sound, 48000) { room(max(0.0, sin(it * 0.5)).toFloat()) })
        assertSame("ambience", apart(sound, 48000) { ambience(max(0.0, sin(it * 0.4)).toFloat()) })
        assertSame("strength and the bass", apart(sound, 48000) { strength(if (it / 5 % 2 == 0) 1f else 0.4f); bass(it / 7 % 2 == 1) })
    }

    @Test
    fun `at the rate of an AAC stream too, and others`() {
        val sound = listOf(medley(44100, 7), medley(44100, 8))
        assertSame("44100", apart(sound, 44100, size = { 1024 }))
        assertSame("44100, turning", apart(sound, 44100, size = { 1024 }) { turn(look(it)) })
        assertSame("44100, a room", apart(sound, 44100, size = { 1024 }, set = { room(1f) }))
        for (rate in listOf(22050, 96000)) {
            val other = listOf(medley(rate, 9), medley(rate, 10))
            assertSame("$rate", apart(other, rate))
            assertSame("$rate, turning, a room", apart(other, rate, set = { room(1f) }) { turn(look(it)) })
        }
    }

    @Test
    fun `sixteen bits are never more than one step apart`() {
        // Between two steps both round down, so where a sample falls on a step the last digit of a
        // float decides which: about one in four hundred comes out one step lower or higher.
        val sound = listOf(medley(48000, 11), medley(48000, 12))
        assertSame("head level", apart(sound, 48000, float = false), STEP)
        assertSame("turning, a room", apart(sound, 48000, float = false, set = { room(1f) }) { turn(look(it)) }, STEP)
    }

    @Test
    fun `a recording in surround as well`() {
        for (channels in listOf(6, 8)) {
            val sound = List(channels) { c -> medley(48000, 13L + c).also { for (n in it.indices) it[n] *= 0.4f } }
            assertSame("$channels channels", apart(sound, 48000))
            assertSame("$channels channels, turning", apart(sound, 48000) { turn(look(it)) })
        }
    }

    @Test
    fun `however the player cuts it up`() {
        val sound = listOf(medley(48000, 21), medley(48000, 22))
        assertSame("large", apart(sound, 48000, size = { 4096 }))
        // One frame, a few, and many: both sides of where a transform starts to pay.
        val random = Random(23)
        val sizes = IntArray(2000) { if (random.nextInt(3) == 0) 1 + random.nextInt(40) else 1 + random.nextInt(1500) }
        assertSame("any size", apart(sound, 48000, size = { sizes[it] }))
        assertSame("any size, turning", apart(sound, 48000, size = { sizes[it] }) { turn(look(it)) })
        assertSame("any size, everything", apart(sound, 48000, size = { sizes[it] }, set = { room(1f); ambience(0.5f); strength(0.5f); bass(true) }))
    }

    @Test
    fun `nothing comes out later`() {
        // A click, in the middle of a buffer: the first thing heard of it is heard at the same frame.
        val click = FloatArray(4800).also { it[1234] = 1f }
        val (was, now) = both().map { ears ->
            ears.start(format(48000))
            FloatArray(0).let { (0 until 4800 step 960).fold(it) { all, at -> all + ears.play(listOf(click, click), at, at + 960) } }
        }
        fun first(heard: FloatArray) = heard.indexOfFirst { abs(it) > 1e-5f } / 2
        assertEquals(first(was), first(now))
        assertTrue("not before the click: ${first(now)}", first(now) >= 1234)
    }

    @Test
    fun `a seek, a join and another rate begin as cleanly as they did`() {
        val sound = listOf(medley(48000, 31), medley(48000, 32))
        for ((what, set) in listOf<Pair<String, Ears.(Int) -> Unit>>(
            "at rest" to { _ -> },
            "turning" to { k -> turn(look(k)) },
            "a room and ambience" to { _ -> room(1f); ambience(1f) },
        )) {
            val ears = both().onEach { it.start(format(48000)) }
            var k = 0
            var worst = 0.0
            fun on(from: Int, frames: Int) = repeat(frames / 960) { n ->
                val (was, now) = ears.map { it.set(k); it.play(sound, from + n * 960, from + (n + 1) * 960) }
                worst = max(worst, farthest(was, now))
                k++
            }
            on(0, 4800)
            // A seek.
            for (e in ears) e.chain.flush()
            on(12000, 4800)
            // The end of a song, what is still held back given with it, and the next one straight after.
            val (last, lastNow) = ears.map { it.chain.queueEndOfStream(); it.heard() }
            worst = max(worst, farthest(last, lastNow))
            assertTrue(ears.all { it.chain.isEnded })
            for (e in ears) e.start(format(48000))
            on(18000, 4800)
            // A song at another rate: the sink says so before the one before it is quite played out.
            for (e in ears) e.chain.configure(format(44100))
            on(22800, 1920)
            for (e in ears) e.chain.flush()
            on(25000, 9600)
            assertSame(what, worst)
        }
    }

    @Test
    fun `the head tracked in 3D from the middle of a song`() {
        // More harmonics than there were, for a renderer that has been at rest and kept none of them.
        val sound = listOf(medley(48000, 41), medley(48000, 42))
        val ears = both().onEach { it.start(format(48000)) }
        var worst = 0.0
        fun on(from: Int, k: Int) {
            val (was, now) = ears.map { it.play(sound, from + k * 960, from + (k + 1) * 960) }
            worst = max(worst, farthest(was, now))
        }
        repeat(6) { on(0, it) }
        for (on in listOf(true, false, true)) {
            for (e in ears) { e.sphere(on); e.start(format(48000)) }
            repeat(6) { k -> for (e in ears) e.tilt(if (on) nod(k) else null); on(9600, k) }
        }
        assertSame("3D on, off and on", worst)
    }

    @Test
    fun `a head at rest goes the short way, which is what saves the battery`() {
        val p = BinauralAudioProcessor().apply { enabled = true }
        val ears = Ears(null, p).start(format(48000, float = false))
        val sound = List(2) { FloatArray(960) { n -> 0.5f * sin(n * 0.1f) } }
        fun next(): Boolean { ears.play(sound, 0, 960, float = false); return p.resting }
        fun soon(what: String) = assertTrue(what, (0 until 12).any { next() })

        assertTrue("from the first buffer of a song", next())
        ears.turn(0.3f)
        assertFalse("not while it turns", next())
        soon("again once it is still, wherever it looks")
        ears.room(0.5f)
        assertFalse("not in a room", next())
        ears.room(0f)
        soon("again without it")
        ears.width(50f)
        assertFalse("not as the width moves", next())
        soon("again once it is left alone")
        ears.strength(0.5f)
        ears.bass(true)
        assertTrue("and with the recording beside it", next())
        ears.start(format(44100, float = false))
        assertTrue("and from the first buffer of the next song, at another rate", next())
    }

    private companion object {
        /** A hundred decibels under full scale: ten under the promise, and still twice what the two ever differ by. */
        const val INAUDIBLE = 1e-5

        /** One step of sixteen bits, ninety decibels under full scale. */
        const val STEP = 1.0 / 32768
    }
}
