/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import androidx.annotation.OptIn
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessorChain
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer

/**
 * media3's chain, its speed and pitch stage told only once that a song has ended.
 *
 * Behind a stage that has ended, AudioProcessingPipeline says so again on every round, and Sonic (media3 1.8.0) works its last
 * samples out anew each time. At some lower pitches, two and three semitones down among them, that is one more frame every
 * time: the end never came, the player's thread took no other word, and the music stayed stopped until the app was closed
 * (#509). The sink ends the stream at every change of pitch, of speed and of song.
 */
@OptIn(UnstableApi::class)
internal class SonicEndsOnce(private val chain: AudioProcessorChain) : AudioProcessorChain {

    private val processors: Array<AudioProcessor> =
        chain.audioProcessors.map { if (it is SonicAudioProcessor) ToldOnce(it) else it }.toTypedArray()

    override fun getAudioProcessors(): Array<AudioProcessor> = processors

    override fun applyPlaybackParameters(playbackParameters: PlaybackParameters): PlaybackParameters =
        chain.applyPlaybackParameters(playbackParameters)

    override fun applySkipSilenceEnabled(skipSilenceEnabled: Boolean): Boolean =
        chain.applySkipSilenceEnabled(skipSilenceEnabled)

    override fun getMediaDuration(playoutDuration: Long): Long = chain.getMediaDuration(playoutDuration)

    override fun getSkippedOutputFrameCount(): Long = chain.skippedOutputFrameCount

    /** [stage] as it is, but for the end, which it hears of once until a flush starts the next stream. Every method by hand: `by` leaves Java's defaults out. */
    private class ToldOnce(private val stage: AudioProcessor) : AudioProcessor {
        private var told = false

        override fun queueEndOfStream() {
            if (told) return
            told = true
            stage.queueEndOfStream()
        }

        override fun flush() {
            told = false
            stage.flush()
        }

        override fun reset() {
            told = false
            stage.reset()
        }

        override fun getDurationAfterProcessorApplied(durationUs: Long): Long = stage.getDurationAfterProcessorApplied(durationUs)
        override fun configure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat = stage.configure(inputAudioFormat)
        override fun isActive(): Boolean = stage.isActive
        override fun queueInput(inputBuffer: ByteBuffer) = stage.queueInput(inputBuffer)
        override fun getOutput(): ByteBuffer = stage.output
        override fun isEnded(): Boolean = stage.isEnded
    }
}
