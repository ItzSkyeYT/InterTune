/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.mediacodec.MediaCodecDecoderException
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException

/**
 * A phone's own Opus decoder dying mid-song (#381: c2.android.opus.decoder on a Redmi 9, DEAD_OBJECT,
 * the player's error 4003, the song stopped). The song goes on in AAC from where it stopped, once a
 * song, and AAC comes first for the rest of the run. With the errors built as media3 builds them.
 */
class DecoderDeathTest {
    @Before
    @After
    fun fresh() = DecoderDeath.forget()

    private fun track(mime: String) = Format.Builder().setContainerMimeType(MimeTypes.VIDEO_WEBM).setSampleMimeType(mime).build()

    /** The issue's error: the renderer's, a MediaCodec failure under it, on the track it was decoding. */
    private fun died(mime: String = MimeTypes.AUDIO_OPUS, code: Int = PlaybackException.ERROR_CODE_DECODING_FAILED) =
        ExoPlaybackException.createForRenderer(
            MediaCodecDecoderException(
                IllegalStateException(),
                MediaCodecInfo.newInstance("c2.android.opus.decoder", mime, mime, null, false, true, false, false, false),
            ),
            "MediaCodecAudioRenderer", 1, track(mime), C.FORMAT_HANDLED, false, code,
        )

    @Test
    fun `an Opus decoder that failed is told from every other failure`() {
        assertTrue("the issue's own", DecoderDeath.isOpusDecoderFailure(died()))
        for (code in 4001..4006) assertTrue("decoder failure $code", DecoderDeath.isOpusDecoderFailure(died(code = code)))
        assertFalse("an AAC decoder", DecoderDeath.isOpusDecoderFailure(died(MimeTypes.AUDIO_AAC)))
        assertFalse("the sound's output, not the decoder", DecoderDeath.isOpusDecoderFailure(died(code = PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED)))
        assertFalse("a load", DecoderDeath.isOpusDecoderFailure(ExoPlaybackException.createForSource(IOException(), PlaybackException.ERROR_CODE_IO_UNSPECIFIED)))
        assertFalse("no track to tell by", DecoderDeath.isOpusDecoderFailure(PlaybackException("Decoder failed", null, PlaybackException.ERROR_CODE_DECODING_FAILED)))
    }

    @Test
    fun `the song that lost its Opus decoder goes on in AAC once, and AAC comes first from then on`() {
        assertFalse(DecoderDeath.aacFirst)
        assertTrue(DecoderDeath.goesOnInAac("song", died(), refetchable = true))
        assertTrue(DecoderDeath.aacFirst)
        assertFalse("once a song: back in Opus and dead again, it stops as before", DecoderDeath.goesOnInAac("song", died(), refetchable = true))
        assertTrue("another song is sent on in its turn", DecoderDeath.goesOnInAac("other", died(), refetchable = true))
        assertFalse("an AAC decoder failing is not this", DecoderDeath.goesOnInAac("third", died(MimeTypes.AUDIO_AAC), refetchable = true))
    }

    @Test
    fun `a file on the phone or a download is not sent on, but AAC comes first all the same`() {
        assertFalse(DecoderDeath.goesOnInAac("local", died(), refetchable = false))
        assertTrue(DecoderDeath.aacFirst)
    }

    @Test
    fun `an AAC decoder failing leaves the choice of streams as it was`() {
        assertFalse(DecoderDeath.goesOnInAac("song", died(MimeTypes.AUDIO_AAC), refetchable = true))
        assertFalse(DecoderDeath.aacFirst)
        assertFalse(DecoderDeath.refetches("audio/webm"))
    }

    @Test
    fun `once AAC is first, an Opus address or copy kept from before is fetched again, an AAC one is not`() {
        assertFalse("not before", DecoderDeath.refetches("audio/webm"))
        DecoderDeath.goesOnInAac("song", died(), refetchable = true)
        assertTrue("the format row's type", DecoderDeath.refetches("audio/webm"))
        assertTrue("a stream's own", DecoderDeath.refetches("audio/webm; codecs=\"opus\""))
        assertFalse(DecoderDeath.refetches("audio/mp4"))
        assertFalse(DecoderDeath.refetches(null))
    }

    @Test
    fun `the decoder that failed is named for the log`() {
        assertEquals("c2.android.opus.decoder", DecoderDeath.decoderOf(died()))
        assertNull(DecoderDeath.decoderOf(PlaybackException("Decoder failed", null, PlaybackException.ERROR_CODE_DECODING_FAILED)))
    }

    private val service = File("src/main/java/com/dd3boh/outertune/playback/MusicService.kt").readText()

    private fun body(after: String, before: String) = service.substringAfter(after).substringBefore(before)

    @Test
    fun `the player's error sends a song whose Opus decoder failed on in AAC, before anything else decides`() {
        val handler = body("override fun onPlayerError(error: PlaybackException) {", "private fun scheduleQuietRetry(")
        val asked = handler.indexOf("DecoderDeath.goesOnInAac(failedId, error,")
        assertTrue(asked > 0)
        assertTrue("its address forgotten first, so the next resolve asks afresh", handler.indexOf("streamAddresses.playerFailedOn(failedId)") in 0 until asked)
        assertTrue("before the cached copy's go-on, which would fetch Opus again", asked < handler.indexOf("if (goOn && failedId =="))
        assertTrue("before the fault is judged final", asked < handler.indexOf("Recovery.kind(error)"))
        val sent = handler.substring(asked).substringBefore("return")
        assertTrue("from where it stopped", sent.contains("player.prepare()"))
        assertTrue("one line in the log", sent.contains("Log.w(TAG, StepLog.decoderDied("))
    }

    @Test
    fun `every stream is chosen with AAC first once an Opus decoder failed, a kept Opus one fetched again at a song's start`() {
        val pick = File("src/main/java/com/dd3boh/outertune/utils/YTPlayerUtils.kt").readText()
            .substringAfter("private fun findFormat(").substringBefore("private suspend fun streamStatus(")
        assertTrue(pick.contains("val aacFirst = DecoderDeath.aacFirst"))
        assertTrue(pick.contains("AudioPick.choose(audioFormats, audioQuality, connectivityManager.isActiveNetworkMetered, aacFirst)"))
        val resolve = body("fun resolve(mediaId: String, position: Long, length: Long, ahead: Boolean = false): ResolvedSong {", "val one = fetches ?:")
        assertTrue(resolve.contains("val keptOpus = position == 0L && DecoderDeath.refetches(formats[mediaId]?.mimeType)"))
        assertTrue("the kept address", resolve.contains("known?.takeIf { !staleQuality && !notTheDownloads && !keptOpus }"))
        assertTrue("a start held from SABR's read ahead", resolve.contains("formats[mediaId]?.takeIf { !staleQuality && !notTheDownloads && !keptOpus }"))
        val cached = body("private fun shouldUpgradeCached(mediaId: String): Boolean {", "private fun metered()")
        assertTrue("a whole copy kept in Opus", cached.contains("DecoderDeath.refetches(stored?.mimeType)"))
    }
}
