/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import androidx.annotation.OptIn
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.mediacodec.MediaCodecDecoderException

/**
 * A phone's own Opus decoder failing, most often dying in the middle of a song. Issue #381: a
 * Redmi 9 on Android 13, signed in with Premium, played the Opus stream 774 through
 * c2.android.opus.decoder, which died with DEAD_OBJECT; the player stopped with its error 4003,
 * "Decoder failed", and the song with it. Decoder fallback only helps a decoder that fails to
 * start, never one that dies while it plays.
 *
 * Now the song goes on from where it stopped, fetched again in AAC, and every stream chosen for
 * the rest of the app's run is AAC wherever the song has one ([aacFirst], AudioPick): a decoder
 * that died once is likely to die again on that phone. In memory only: the next start of the app
 * gives Opus its chance again.
 *
 * Once a song: a song that comes back in Opus (it has no AAC stream) and loses its decoder again
 * is stopped or skipped as before, never sent round again. And only a song that can be fetched
 * again is sent on: a file on the phone or a download is what it is, though AAC still comes first.
 * MusicService.onPlayerError acts on it, before anything else decides.
 *
 * The same the other way: a phone's AAC decoder failing (#478: c2.android.aac.decoder on a TECNO,
 * Android 13, refusing every song's first buffer) sends the song on in Opus, and Opus comes first
 * for the rest of the run ([opusFirst]). Only while no Opus decoder has failed in this run: then
 * both have, nothing is gained by going round, and AAC stays first as above.
 */
@OptIn(UnstableApi::class)
object DecoderDeath {
    /** A decoder's failures, from failing to start to dying while it plays. */
    private val DECODER_FAILURES = setOf(
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED,
    )

    /** Since an Opus decoder failed in this run: AAC first, wherever a song has it. */
    @Volatile
    var aacFirst: Boolean = false
        private set

    /** Since an AAC decoder failed in this run, and no Opus one: Opus first, wherever a song has it. */
    @Volatile
    var opusFirst: Boolean = false
        private set

    /** The songs sent on in the other format this run: each once, whichever way. */
    private val sentOn = HashSet<String>()

    /** Whether [error] is a decoder failing on Opus: the renderer's own error, on an audio/opus track. */
    fun isOpusDecoderFailure(error: PlaybackException): Boolean = isDecoderFailure(error, MimeTypes.AUDIO_OPUS)

    /** Whether [error] is a decoder failing on AAC: the renderer's own error, on an audio/mp4a-latm track. */
    fun isAacDecoderFailure(error: PlaybackException): Boolean = isDecoderFailure(error, MimeTypes.AUDIO_AAC)

    private fun isDecoderFailure(error: PlaybackException, sampleMimeType: String): Boolean {
        if (error.errorCode !in DECODER_FAILURES) return false
        val renderer = error as? ExoPlaybackException ?: return false
        return renderer.type == ExoPlaybackException.TYPE_RENDERER && renderer.rendererFormat?.sampleMimeType == sampleMimeType
    }

    /**
     * The player failed on [songId] with [error]. True when the song is to go on from where it
     * stopped, in AAC: its Opus decoder failed, it can be fetched again ([refetchable]: not a file
     * on the phone, not a download), and it was not sent on already. Any Opus decoder failing puts
     * AAC first for the rest of the run, whatever the song.
     */
    @Synchronized
    fun goesOnInAac(songId: String, error: PlaybackException, refetchable: Boolean): Boolean {
        if (!isOpusDecoderFailure(error)) return false
        aacFirst = true
        opusFirst = false
        return refetchable && sentOn.add(songId)
    }

    /**
     * The player failed on [songId] with [error]. True when the song is to go on from where it
     * stopped, in Opus: its AAC decoder failed, no Opus decoder has failed in this run, it can be
     * fetched again ([refetchable]) and it was not sent on already. Opus comes first for the rest
     * of the run from then on, whatever the song.
     */
    @Synchronized
    fun goesOnInOpus(songId: String, error: PlaybackException, refetchable: Boolean): Boolean {
        if (!isAacDecoderFailure(error) || aacFirst) return false
        opusFirst = true
        return refetchable && sentOn.add(songId)
    }

    /**
     * Whether a stream of [mimeType] kept from before, an address or a cached copy, is to be
     * fetched again at a song's start: Opus once AAC comes first, AAC once Opus does.
     */
    fun refetches(mimeType: String?): Boolean =
        (aacFirst && mimeType?.startsWith("audio/webm") == true) || (opusFirst && mimeType?.startsWith("audio/mp4") == true)

    /** The decoder that failed, by its name, for the log ("c2.android.opus.decoder"); null when the error does not say. */
    fun decoderOf(error: Throwable): String? = generateSequence(error) { it.cause }.take(10)
        .filterIsInstance<MediaCodecDecoderException>().firstOrNull()?.codecInfo?.name

    /** As at the app's start. For the tests. */
    @Synchronized
    internal fun forget() {
        aacFirst = false
        opusFirst = false
        sentOn.clear()
    }
}
