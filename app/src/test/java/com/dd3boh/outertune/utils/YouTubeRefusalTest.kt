/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException
import androidx.media3.exoplayer.upstream.Loader
import com.dd3boh.outertune.playback.DownloadNotOnPhone
import com.dd3boh.outertune.utils.YouTubeRefusal.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.UnknownHostException

/**
 * Which failures of the player are YouTube's own refusals, told apart as the player's screen goes on to say them
 * (Unreleased.REFUSALS_SAY_WHY): their cause and their way out, and no Report. His decision of 7 Dec 2026: a
 * refusal (gone, taken down, not in this country, the age gate, a connection turned away) can only be closed as a
 * report, and a failure on our side (a decoder, a 403 on our own request, a server that does not answer, a parse
 * error) keeps its report, which found #332/#347, #353, #381 and #392 in one week. The errors are built as media3
 * hands them to the player, a loader's unexpected failure inside the source error.
 */
class YouTubeRefusalTest {

    /** As a loader's failure reaches onPlayerError and the error screen. */
    private fun handedOver(cause: Throwable) =
        ExoPlaybackException.createForSource(Loader.UnexpectedLoaderException(cause), PlaybackException.ERROR_CODE_IO_UNSPECIFIED)

    /** A song every client called gone, in [words], the first client's. */
    private fun gone(words: String?) = handedOver(YTPlayerUtils.SongUnavailable(words))

    /** Only carried by the exception, never read: made without its constructor, as RecoveryTest does. */
    private val spec: DataSpec = run {
        val unsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
        unsafe.javaClass.getMethod("allocateInstance", Class::class.java).invoke(unsafe, DataSpec::class.java) as DataSpec
    }

    @Test
    fun `a song every client called gone is told apart by YouTube's words, the country first`() {
        // YouTube's own sentences, as its clients write them.
        val said = mapOf(
            "The uploader has not made this video available in your country" to Kind.REGION,
            "This video contains content from SME, who has blocked it in your country on copyright grounds" to Kind.REGION,
            // Both "not available" and the country: the country says more.
            "This video is not available in your country" to Kind.REGION,
            "This video has been removed by the uploader" to Kind.REMOVED,
            // 30 Nov 2026, five clients of six (StreamCheck.GONE).
            "It was removed following a copyright removal request by Sony Music Entertainment" to Kind.REMOVED,
            "This video is no longer available because the YouTube account associated with this video has been terminated." to Kind.REMOVED,
            "This video requires payment to watch" to Kind.PAID,
            "This video is only available to Music Premium members" to Kind.PAID,
            "This video is not available" to Kind.UNAVAILABLE,
            "Video unavailable" to Kind.UNAVAILABLE,
        )
        for ((words, kind) in said) {
            assertEquals(words, kind, YouTubeRefusal.of(gone(words)))
            // Each is one StreamCheck calls gone: the way only says more of a song that is gone.
            assertTrue("not a word for a song that is gone: $words", StreamCheck.saysGone(words))
        }
    }

    @Test
    fun `gone with nothing more said is gone, a song set aside and the developer's fault included`() {
        assertEquals(Kind.UNAVAILABLE, YouTubeRefusal.of(gone(null)))
        // StandIns' words for a song set aside as gone, not asked of YouTube again: Retry asks.
        assertEquals(Kind.UNAVAILABLE, YouTubeRefusal.of(gone("Set aside as gone from YouTube, not asked again for now")))
        // FaultInjection's SONG_GONE, for a look on a phone.
        assertEquals(Kind.UNAVAILABLE, YouTubeRefusal.of(gone("This video is not available (fault injection)")))
        assertEquals(Kind.UNAVAILABLE, YouTubeRefusal.goneKind(null))
        assertEquals(Kind.REGION, YouTubeRefusal.goneKind("THIS VIDEO IS NOT AVAILABLE IN YOUR COUNTRY"))
    }

    @Test
    fun `a private song is no refusal, and keeps its report`() {
        // Issue #400: to a visitor YouTube calls a song private to an account so, one uploaded to YouTube Music above all,
        // and InterTune can't play those yet, signed in either. Ours until it can: never "taken off YouTube".
        for (words in listOf("This video is private", "Private video", "This video is private. Sign in if you've been granted access to this video")) {
            assertTrue("StreamCheck no longer calls it gone: $words", StreamCheck.saysGone(words))
            assertNull(words, YouTubeRefusal.of(gone(words)))
            assertNull(words, YouTubeRefusal.goneKind(words))
        }
        // Signed in, the same song fails in words of its own (#400's fix): no refusal either.
        assertNull(YouTubeRefusal.of(handedOver(PlaybackException("YouTube gives this song to the account only, at an address off its stream hosts", null, PlaybackException.ERROR_CODE_REMOTE_ERROR))))
    }

    @Test
    fun `a sign-in wanted, the age gate and a connection turned away are refusals too`() {
        assertEquals(Kind.SIGN_IN, YouTubeRefusal.of(handedOver(YTPlayerUtils.SignInWanted(null))))
        // The bot check in YouTube's words alone, as the walk has always thrown them.
        assertEquals(Kind.SIGN_IN, YouTubeRefusal.of(handedOver(PlaybackException("Sign in to confirm you’re not a bot", null, PlaybackException.ERROR_CODE_REMOTE_ERROR))))
        assertEquals(Kind.AGE, YouTubeRefusal.of(handedOver(PlaybackException("Sign in to confirm your age. This video may be inappropriate for some users.", null, PlaybackException.ERROR_CODE_REMOTE_ERROR))))
        // Issue #28: song after song "not available", which StandIns took for the connection. Never a song gone.
        val turnedAway = handedOver(YTPlayerUtils.ConnectionTurnedAway("This video is not available"))
        assertEquals(Kind.TURNED_AWAY, YouTubeRefusal.of(turnedAway))
        assertFalse(YTPlayerUtils.isUnavailableSong(turnedAway))
    }

    @Test
    fun `a failure on our side is no refusal, and keeps its report`() {
        val ours = listOf(
            // A refused stream: the 403 on our own request.
            ExoPlaybackException.createForSource(
                HttpDataSource.InvalidResponseCodeException(403, "Forbidden", null, emptyMap(), spec, ByteArray(0)),
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            ),
            // Every address the walk found refused by its check.
            handedOver(PlaybackException(StreamCheck.refusalMessage(null, 403), null, PlaybackException.ERROR_CODE_REMOTE_ERROR)),
            // A server that does not answer.
            handedOver(PlaybackException("Timeout", StepTimedOut("resolve", 20_000), PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT)),
            // A decoder.
            PlaybackException("Decoder failed", null, PlaybackException.ERROR_CODE_DECODING_FAILED),
            // A parse error: an answer the walk could not use, and a stream that is not audio.
            handedOver(PlaybackException("Unknown error", Exception("Missing stream expire time"), PlaybackException.ERROR_CODE_REMOTE_ERROR)),
            PlaybackException(
                "Source error",
                UnrecognizedInputFormatException("None of the available extractors could read the stream.", android.net.Uri.EMPTY, emptyList()),
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            ),
            // The phone's own: a download that is not all there.
            handedOver(PlaybackException("Counted as downloaded", DownloadNotOnPhone(UnknownHostException("music.youtube.com")), PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)),
            // No network.
            handedOver(PlaybackException("No network connection", ConnectException("failed to connect"), PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)),
            // YouTube's words for a song gone, from some clients and not all of them: not clear, and our doing before (#29).
            handedOver(PlaybackException("This video is not available", null, PlaybackException.ERROR_CODE_REMOTE_ERROR)),
            handedOver(IOException("This video is not available")),
        )
        for (error in ours) assertNull(error.toString(), YouTubeRefusal.of(error))
        assertNull(YouTubeRefusal.of(null))
    }

    @Test
    fun `a chain of causes that never ends is given up on`() {
        val a = RuntimeException("a")
        val b = RuntimeException("b", a)
        a.initCause(b)
        assertNull(YouTubeRefusal.of(a))
    }

    @Test
    fun `the proxy setting is the way out of a refused connection and a country, signing in of what wants an account`() {
        val proxy = Kind.entries.filter { YouTubeRefusal.proxyHelps(it) }
        assertEquals(listOf(Kind.SIGN_IN, Kind.TURNED_AWAY, Kind.REGION), proxy)
        val signIn = Kind.entries.filter { YouTubeRefusal.signInHelps(it) }
        assertEquals(listOf(Kind.SIGN_IN, Kind.AGE, Kind.PAID), signIn)
        // Nothing to do about a song taken off YouTube, or gone with nothing more said, but Retry.
        for (kind in listOf(Kind.REMOVED, Kind.UNAVAILABLE)) {
            assertFalse(kind.name, YouTubeRefusal.proxyHelps(kind) || YouTubeRefusal.signInHelps(kind))
        }
    }
}
