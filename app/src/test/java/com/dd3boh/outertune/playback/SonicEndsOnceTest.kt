/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessingPipeline
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessorChain
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import com.google.common.collect.ImmutableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/** #509: with the pitch lowered, the music stopped for good at the next change of pitch or of song. */
@OptIn(UnstableApi::class)
class SonicEndsOnceTest {

    /** What stands before the speed and pitch stage in the app's chain: always there, and it ends. */
    private fun chain(): AudioProcessorChain =
        DefaultAudioSink.DefaultAudioProcessorChain(arrayOf<AudioProcessor>(GainAudioProcessor()), SilenceSkippingAudioProcessor(), SonicAudioProcessor())

    private val second = 44_100

    /** Music, more or less: two notes and a little noise, in stereo. */
    private fun music(frames: Int, seed: Int): ByteBuffer {
        val random = Random(seed)
        val from = random.nextDouble() * 10
        val buffer = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until frames) {
            val t = from + i.toDouble() / second
            val v = 0.3 * sin(2 * PI * 220 * t) + 0.2 * sin(2 * PI * 331 * t) + 0.05 * (random.nextDouble() - 0.5)
            val sample = (v * Short.MAX_VALUE).toInt().toShort()
            buffer.putShort(sample).putShort(sample)
        }
        buffer.flip()
        return buffer
    }

    /** How many frames come out of [frames] at [parameters], or null when the end has not come after two thousand looks: a few are enough. */
    private fun framesOut(chain: AudioProcessorChain, parameters: PlaybackParameters, frames: Int, seed: Int): Long? {
        chain.applyPlaybackParameters(parameters)
        val pipeline = AudioProcessingPipeline(ImmutableList.copyOf(chain.audioProcessors))
        pipeline.configure(AudioProcessor.AudioFormat(second, 2, C.ENCODING_PCM_16BIT))
        pipeline.flush()
        var out = 0L
        fun take(): Int = pipeline.output.let { got -> (got.remaining() / 4).also { got.position(got.limit()) } }
        val input = music(frames, seed)
        while (input.hasRemaining()) {
            pipeline.queueInput(input)
            do { val got = take(); out += got } while (got > 0)
        }
        pipeline.queueEndOfStream()
        repeat(2_000) {
            if (pipeline.isEnded) return out
            out += take()
        }
        return null
    }

    private fun semitones(by: Int) = Varispeed.parameters(1f, by, linked = false)

    @Test
    fun `at every pitch and tempo a song comes to its end, and is as long as it should be`() {
        for (tempo in listOf(0.5f, 0.75f, 1f, 1.25f, 2f)) for (by in -12..12) for (seed in 0..2) {
            val frames = 60_000 + 7_919 * seed
            val parameters = PlaybackParameters(tempo, semitones(by).pitch)
            val out = framesOut(SonicEndsOnce(chain()), parameters, frames, seed)
            assertTrue("$tempo x, $by semitones, song $seed: the end never came", out != null)
            assertTrue("$tempo x, $by semitones: $out frames of $frames", abs(out!! * tempo - frames) < frames * 0.03)
        }
    }

    @Test
    fun `a second song after the first ends too`() {
        val chain = SonicEndsOnce(chain())
        for (seed in 0..20) assertTrue("song $seed", framesOut(chain, semitones(-3), 60_000 + 7_919 * seed, seed) != null)
    }

    @Test
    fun `media3's own still goes round for ever, so this is still needed`() {
        val stuck = (0..23).count { framesOut(chain(), semitones(-2), 60_000 + 7_919 * it, it) == null }
        assertTrue("media3 ends by itself now: SonicEndsOnce can go", stuck > 0)
    }

    @Test
    fun `both of the app's players have it`() {
        val service = File("src/main/java/com/dd3boh/outertune/playback/MusicService.kt").readText()
        assertEquals(2, Regex("""DefaultAudioSink\.DefaultAudioProcessorChain\(""").findAll(service).count())
        assertEquals(2, Regex("""SonicEndsOnce\(\s*DefaultAudioSink\.DefaultAudioProcessorChain\(""").findAll(service).count())
    }
}
