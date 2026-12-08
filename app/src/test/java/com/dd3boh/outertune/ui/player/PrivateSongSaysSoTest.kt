/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.player

import androidx.media3.common.PlaybackException
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.upstream.Loader
import com.dd3boh.outertune.utils.YTPlayerUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A song private to the account, one uploaded to YouTube Music above all, says so in the player.
 *
 * Issue #400: every client turned the song down, the account's web client was given it at an
 * address on none of YouTube's stream hosts, and the player stopped on "Source error (2000):
 * Unexpected Z: Unknown error". When the walk ends so is ChainWalkTest's; this is what the player
 * says of it, on the error screen and in the toast.
 */
class PrivateSongSaysSoTest {
    private val main = File("src/main/java/com/dd3boh/outertune")

    private fun handedOver(cause: Throwable) =
        ExoPlaybackException.createForSource(Loader.UnexpectedLoaderException(cause), PlaybackException.ERROR_CODE_IO_UNSPECIFIED)

    @Test
    fun `the failure is known for what it is, however it is wrapped, and nothing else is taken for it`() {
        val failure = YTPlayerUtils.PrivateSong()
        assertEquals(PlaybackException.ERROR_CODE_REMOTE_ERROR, failure.errorCode)
        assertTrue(YTPlayerUtils.isPrivateSong(failure))
        assertTrue("as a loader's failure reaches onPlayerError", YTPlayerUtils.isPrivateSong(handedOver(failure)))
        assertFalse(YTPlayerUtils.isPrivateSong(null))
        assertFalse(YTPlayerUtils.isPrivateSong(handedOver(YTPlayerUtils.SongUnavailable("This video is private"))))
        assertFalse(YTPlayerUtils.isPrivateSong(handedOver(Exception("Missing stream expire time"))))
        // Its own words are none of the ones the other sentences are found by.
        assertFalse(YTPlayerUtils.isSignInWanted(handedOver(failure)))
        assertFalse(YTPlayerUtils.isUnavailableSong(handedOver(failure)))
        assertFalse(com.dd3boh.outertune.utils.Throttle.isAgeGated(handedOver(failure)))
    }

    @Test
    fun `the error screen says it in plain words, after the gone song and before the raw text`() {
        val screen = File(main, "ui/player/ThumbnailPlaybackError.kt").readText()
        assertTrue(screen.contains("YTPlayerUtils.isPrivateSong(error)"))
        val gone = screen.indexOf("stringResource(R.string.err_song_unavailable)")
        val said = screen.indexOf("stringResource(R.string.err_private_song)")
        val raw = screen.indexOf("ErrorText.playerLine(")
        assertTrue("no sentence for a private song", said >= 0)
        assertTrue(gone in 0 until said && said < raw)
    }

    @Test
    fun `the toast says it too, before the raw line`() {
        val service = File(main, "playback/MusicService.kt").readText()
        val onError = service.substringAfter("override fun onPlayerError(").substringBefore("override fun onPlayWhenReadyChanged(")
        assertTrue(onError.contains("YTPlayerUtils.isPrivateSong(error)"))
        val words = onError.indexOf("getString(R.string.error_private_song)")
        assertTrue("no plain sentence for it in the toast", words >= 0)
        assertTrue(words < onError.indexOf("ErrorText.withoutAddresses(\"plr: "))
    }

    @Test
    fun `the words are in English and in French, short, and without a dash`() {
        for (folder in listOf("values", "values-fr")) {
            val text = File("src/main/res/$folder/strings-ot.xml").readText()
            for (name in listOf("err_private_song", "error_private_song")) {
                val line = Regex("""<string name="$name"[^>]*>(.*?)</string>""").find(text)?.groupValues?.get(1)
                assertTrue("$folder has no $name", line != null)
                assertFalse("$folder/$name has a dash", "—" in line!! || "–" in line)
                val sentences = line.split(Regex("""(?<=[.!?])\s+""")).filter { it.isNotBlank() }
                assertTrue("$folder/$name is ${sentences.size} sentences", sentences.size <= 2)
            }
        }
        // The toast fits on its two lines in both: ToastLengthTest reads every Toaster.show, this one included.
    }
}
