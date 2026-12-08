/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import androidx.media3.common.C
import androidx.media3.common.TrackSelectionParameters
import com.dd3boh.outertune.extensions.withoutVideo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * What becomes of the web client's video stream once the walk has taken it (Unreleased.WEB_VIDEO_STREAM,
 * YTPlayerUtils.VIDEO_STREAM_ITAG): its sound is played and its video never decoded, nothing of it is kept in the
 * song cache, from which downloads, casts and exports take a song, and a receiver's walk never takes it. The walk
 * itself is ChainWalkTest's. The players and the cache are built in MusicService and RecapPlayer, which a test
 * cannot start, so this reads their source for the checks as they are written, as ReleasedFlagsTest does.
 */
class VideoStreamTest {
    private val sources = File("src/main/java/com/dd3boh/outertune")

    /** The text without its comments, so a sentence that quotes a check is not taken for it. */
    private fun code(path: String) = File(sources, path).readText()
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.substringBefore("//") }

    private fun assertWritten(path: String, written: String) =
        assertTrue("$path no longer has `$written`", written in code(path).lines().map { it.trim() })

    @Test
    fun `no video track is selected once the parameters are made without video, and the offload's change keeps it so`() {
        val without = TrackSelectionParameters.DEFAULT.withoutVideo()
        assertTrue(C.TRACK_TYPE_VIDEO in without.disabledTrackTypes)
        assertFalse("the sound is still played", C.TRACK_TYPE_AUDIO in without.disabledTrackTypes)
        // What setOffloadEnabled does on top, at every change of Battery use.
        val offloaded = without.buildUpon().setAudioOffloadPreferences(
            TrackSelectionParameters.AudioOffloadPreferences.Builder()
                .setAudioOffloadMode(TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED)
                .build(),
        ).build()
        assertTrue(C.TRACK_TYPE_VIDEO in offloaded.disabledTrackTypes)
    }

    @Test
    fun `the player and the Recap's are built with their video tracks off, under the flag`() {
        assertWritten("playback/MusicService.kt", "if (Unreleased.WEB_VIDEO_STREAM) trackSelectionParameters = trackSelectionParameters.withoutVideo()")
        // Before the first offload setting, which builds on what is there.
        val service = code("playback/MusicService.kt")
        val off = service.indexOf("trackSelectionParameters = trackSelectionParameters.withoutVideo()")
        val offload = service.indexOf("setOffloadEnabled(BatteryUse.offload(batteryMode, offloadSwitch, needsAppPath = false")
        assertTrue("the video tracks are turned off before the offload is set", off in 0 until offload)
        assertWritten("recap/RecapPlayer.kt", "if (Unreleased.WEB_VIDEO_STREAM) p.trackSelectionParameters = p.trackSelectionParameters.withoutVideo()")
    }

    @Test
    fun `the song cache keeps nothing of the video stream, so no download, cast or export takes its video from there`() {
        assertWritten("playback/MusicService.kt", "!(Unreleased.WEB_VIDEO_STREAM && YTPlayerUtils.isVideoStreamAddress(dataSpec.uri.toString()))")
        assertTrue(YTPlayerUtils.isVideoStreamAddress("https://rr4---sn-abc.googlevideo.com/videoplayback?c=WEB_REMIX&itag=18&n=SOLVED&sig=X&cpn=0123456789abcdef"))
        assertFalse(YTPlayerUtils.isVideoStreamAddress("https://rr4---sn-abc.googlevideo.com/videoplayback?c=WEB_REMIX&itag=251&n=SOLVED&sig=X"))
        assertFalse(YTPlayerUtils.isVideoStreamAddress("https://rr4---sn-abc.googlevideo.com/videoplayback?itag=180"))
        assertFalse(YTPlayerUtils.isVideoStreamAddress("https://rr4---sn-abc.googlevideo.com/videoplayback?xitag=18"))
        assertFalse("a SABR read is never one", YTPlayerUtils.isVideoStreamAddress("sabr://TESTVIDEO01?itag=18&lmt=0"))
    }

    @Test
    fun `a whole copy fetched at a lower setting is kept rather than given up for the video stream`() {
        // Its AAC of about 96 kbps is no upgrade, and the cache would keep nothing of it in the copy's place.
        assertWritten("playback/MusicService.kt", "val videoStream = Unreleased.WEB_VIDEO_STREAM && format.itag == YTPlayerUtils.VIDEO_STREAM_ITAG")
        assertWritten("playback/MusicService.kt", "if (staleQuality && (!playbackData.validated || standIn || videoStream) && !partialCopy) {")
    }

    @Test
    fun `the cast server's resolver asks for audio only, and a download asks as a download`() {
        assertWritten("playback/MusicService.kt", "resolver = SongResolver(forReceiver = true).also { castResolver = it },")
        assertWritten("playback/MusicService.kt", "audioOnly = forReceiver,")
        assertWritten(
            "playback/DownloadUtil.kt",
            "YTPlayerUtils.playerResponseForPlayback(id, audioQuality = quality, connectivityManager = connectivityManager, forDownload = true)",
        )
    }
}
