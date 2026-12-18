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
 * song, and AAC comes first for the rest of the run. Its AAC decoder failing the same way (#478:
 * c2.android.aac.decoder on a TECNO), the song goes on in Opus, while no Opus decoder has failed.
 * With the errors built as media3 builds them.
 */
class DecoderDeathTest {
    @Before
    @After
    fun fresh() = DecoderDeath.forget()

    private fun track(mime: String) = Format.Builder()
        .setContainerMimeType(if (mime == MimeTypes.AUDIO_AAC) MimeTypes.AUDIO_MP4 else MimeTypes.VIDEO_WEBM)
        .setSampleMimeType(mime)
        .build()

    /** The issue's error: the renderer's, a MediaCodec failure under it, on the track it was decoding. */
    private fun died(
        mime: String = MimeTypes.AUDIO_OPUS,
        code: Int = PlaybackException.ERROR_CODE_DECODING_FAILED,
        decoder: String = if (mime == MimeTypes.AUDIO_AAC) "c2.android.aac.decoder" else "c2.android.opus.decoder",
    ) =
        ExoPlaybackException.createForRenderer(
            MediaCodecDecoderException(
                IllegalStateException(),
                MediaCodecInfo.newInstance(decoder, mime, mime, null, false, true, false, false, false),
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
    fun `an AAC decoder failing is no Opus death, and never puts AAC first`() {
        assertFalse(DecoderDeath.goesOnInAac("song", died(MimeTypes.AUDIO_AAC), refetchable = true))
        assertFalse(DecoderDeath.aacFirst)
        assertFalse(DecoderDeath.refetches("audio/webm"))
    }

    @Test
    fun `an AAC decoder that failed is told from every other failure (#478)`() {
        assertTrue("the issue's own", DecoderDeath.isAacDecoderFailure(died(MimeTypes.AUDIO_AAC)))
        for (code in 4001..4006) assertTrue("decoder failure $code", DecoderDeath.isAacDecoderFailure(died(MimeTypes.AUDIO_AAC, code = code)))
        assertFalse("an Opus decoder", DecoderDeath.isAacDecoderFailure(died()))
        assertFalse("the sound's output, not the decoder", DecoderDeath.isAacDecoderFailure(died(MimeTypes.AUDIO_AAC, code = PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED)))
        assertFalse("a load", DecoderDeath.isAacDecoderFailure(ExoPlaybackException.createForSource(IOException(), PlaybackException.ERROR_CODE_IO_UNSPECIFIED)))
    }

    @Test
    fun `the song that lost its AAC decoder goes on in Opus once, and Opus comes first from then on (#478)`() {
        assertFalse(DecoderDeath.opusFirst)
        assertTrue(DecoderDeath.goesOnInOpus("song", died(MimeTypes.AUDIO_AAC), refetchable = true))
        assertTrue(DecoderDeath.opusFirst)
        assertFalse(DecoderDeath.aacFirst)
        assertFalse("once a song: dead again, it stops as before", DecoderDeath.goesOnInOpus("song", died(MimeTypes.AUDIO_AAC), refetchable = true))
        assertTrue("another song is sent on in its turn", DecoderDeath.goesOnInOpus("other", died(MimeTypes.AUDIO_AAC), refetchable = true))
        assertFalse("an Opus decoder failing is not this", DecoderDeath.goesOnInOpus("third", died(), refetchable = true))
        assertTrue("a kept AAC address or copy is fetched again at a song's start", DecoderDeath.refetches("audio/mp4"))
        assertTrue(DecoderDeath.refetches("audio/mp4; codecs=\"mp4a.40.2\""))
        assertFalse("an Opus one is not", DecoderDeath.refetches("audio/webm"))
        assertFalse(DecoderDeath.refetches(null))
    }

    @Test
    fun `a file on the phone or a download is not sent on in Opus, but Opus comes first all the same`() {
        assertFalse(DecoderDeath.goesOnInOpus("local", died(MimeTypes.AUDIO_AAC), refetchable = false))
        assertTrue(DecoderDeath.opusFirst)
    }

    @Test
    fun `once an Opus decoder has failed, an AAC one failing too goes round no more and AAC stays first`() {
        assertTrue(DecoderDeath.goesOnInAac("song", died(), refetchable = true))
        assertFalse("both have failed: nothing to go on in", DecoderDeath.goesOnInOpus("other", died(MimeTypes.AUDIO_AAC), refetchable = true))
        assertTrue(DecoderDeath.aacFirst)
        assertFalse(DecoderDeath.opusFirst)
    }

    @Test
    fun `an Opus decoder failing after an AAC one puts AAC first, as #381 has it, and a song goes round once in all`() {
        assertTrue(DecoderDeath.goesOnInOpus("song", died(MimeTypes.AUDIO_AAC), refetchable = true))
        assertFalse("sent on once already, the other way", DecoderDeath.goesOnInAac("song", died(), refetchable = true))
        assertTrue(DecoderDeath.aacFirst)
        assertFalse(DecoderDeath.opusFirst)
        assertTrue(DecoderDeath.refetches("audio/webm"))
        assertFalse(DecoderDeath.refetches("audio/mp4"))
    }

    @Test
    fun `a decoder that failed on AAC says so in the log, and that the song goes on in Opus`() {
        assertEquals(
            "PLAYING: [TESTVIDEO01] the AAC decoder c2.android.aac.decoder failed at 0:00: the song goes on from there in Opus, " +
                "which comes first for the rest of this run",
            com.dd3boh.outertune.utils.StepLog.decoderDied("TESTVIDEO01", DecoderDeath.decoderOf(died(MimeTypes.AUDIO_AAC)), 0, failed = "AAC", goesOnIn = "Opus"),
        )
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
    fun `the player's error sends a song whose AAC decoder failed on in Opus, after the Opus check and before anything else decides (#478)`() {
        val handler = body("override fun onPlayerError(error: PlaybackException) {", "private fun scheduleQuietRetry(")
        val asked = handler.indexOf("DecoderDeath.goesOnInOpus(failedId, error, refetchable)")
        assertTrue(asked > 0)
        assertTrue("after the Opus one, which has the last word once both have failed", handler.indexOf("DecoderDeath.goesOnInAac(failedId, error,") in 0 until asked)
        assertTrue("before the cached copy's go-on, which would fetch AAC again", asked < handler.indexOf("if (goOn && failedId =="))
        assertTrue("before the fault is judged final", asked < handler.indexOf("Recovery.kind(error)"))
        val sent = handler.substring(asked).substringBefore("return")
        assertTrue("from where it stopped", sent.contains("player.prepare()"))
        assertTrue("one line in the log, saying which way", sent.contains("StepLog.decoderDied(failedId, DecoderDeath.decoderOf(error), player.currentPosition, failed = \"AAC\", goesOnIn = \"Opus\")"))
    }

    @Test
    fun `both ways the renderers are built, a decoder that fails to start hands the song to the phone's next one`() {
        val factory = body("private fun createRenderersFactory(", "\n// Misc")
        assertEquals("the full app's and the core app's", 2, Regex("""\.setEnableDecoderFallback\(true\)""").findAll(factory).count())
    }

    @Test
    fun `every stream is chosen with AAC first once an Opus decoder failed, a kept Opus one fetched again at a song's start`() {
        val pick = File("src/main/java/com/dd3boh/outertune/utils/YTPlayerUtils.kt").readText()
            .substringAfter("private fun findFormat(").substringBefore("private suspend fun streamStatus(")
        assertTrue(pick.contains("val aacFirst = DecoderDeath.aacFirst"))
        assertTrue("and Opus first once an AAC one failed (#478)", pick.contains("val opusFirst = DecoderDeath.opusFirst"))
        assertTrue(pick.contains("AudioPick.choose(audioFormats, audioQuality, connectivityManager.isActiveNetworkMetered, aacFirst, opusFirst)"))
        val resolve = body("fun resolve(mediaId: String, position: Long, length: Long, ahead: Boolean = false): ResolvedSong {", "val one = fetches ?:")
        assertTrue(resolve.contains("val keptFailedFormat = position == 0L && DecoderDeath.refetches(formats[mediaId]?.mimeType)"))
        assertTrue("the kept address", resolve.contains("known?.takeIf { !staleQuality && !notTheDownloads && !keptFailedFormat }"))
        assertTrue("a start held from SABR's read ahead", resolve.contains("formats[mediaId]?.takeIf { !staleQuality && !notTheDownloads && !keptFailedFormat }"))
        val cached = body("private fun shouldUpgradeCached(mediaId: String): Boolean {", "private fun metered()")
        assertTrue("a whole copy kept in Opus", cached.contains("DecoderDeath.refetches(stored?.mimeType)"))
    }
}
