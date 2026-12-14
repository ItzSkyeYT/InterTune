/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import com.dd3boh.outertune.R
import com.zionhuang.innertube.YouTube
import com.zionhuang.innertube.models.Artist
import com.zionhuang.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_UGC
import com.zionhuang.innertube.models.response.PlayerResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A link to a video YouTube Music doesn't carry, opened as a song from YouTube's player answer (LinkVideo,
 * Unreleased.YOUTUBE_LINKS), or why it can't be.
 *
 * The answers are YouTube's own, asked the way the link path asks (VISIONOS, signed out, hl=en) on 7 Dec 2026 and kept in
 * src/test/resources/youtube-links with everything of the session taken out (experiments/features/youtube-links:
 * fetch_answers.py, trim_answers.py; none made by hand): a lecture, the first YouTube video, a Short, a live on air, a
 * past live, a live not started, an age-gated video, an id with no video, and the bot check. Each is read with the
 * innertube's own settings (YouTube.decodePlayerAnswer), so one that lacks a field the app's model has proves it still
 * reads.
 */
class LinkVideoTest {

    private fun answer(name: String): PlayerResponse {
        val text = requireNotNull(javaClass.getResourceAsStream("/youtube-links/$name.json")) { "missing fixture $name" }
            .readBytes().decodeToString()
        return YouTube.decodePlayerAnswer(text)
    }

    private fun songOf(name: String, signedIn: Boolean = false) =
        (LinkVideo.from(answer(name), signedIn) as? LinkVideo.Answer.Song)?.song ?: error("$name: no song")

    private fun whyOf(name: String, signedIn: Boolean = false) =
        (LinkVideo.from(answer(name), signedIn) as? LinkVideo.Answer.Refused)?.why ?: error("$name: not refused")

    @Test
    fun `a lecture YouTube Music doesn't carry is a song, with its title, channel, length and largest still`() {
        val lecture = songOf("lecture")
        assertEquals("3dT8Wm5oI_o", lecture.id)
        assertEquals("Lecture 1: Introduction to China's History", lecture.title)
        // The channel, with no page: View artist searches for its name.
        assertEquals(listOf(Artist(name = "MIT OpenCourseWare", id = null)), lecture.artists)
        assertNull(lecture.album)
        assertEquals(4820, lecture.duration)
        assertEquals("https://i.ytimg.com/vi/3dT8Wm5oI_o/hq720.jpg", lecture.thumbnail)
        assertEquals(MUSIC_VIDEO_TYPE_UGC, lecture.musicVideoType)
    }

    @Test
    fun `the first YouTube video and a Short are songs, the Short six seconds long`() {
        val zoo = songOf("zoo")
        assertEquals("Me at the zoo", zoo.title)
        assertEquals("jawed", zoo.artists.single().name)
        assertEquals(19, zoo.duration)
        // Its only still.
        assertTrue(zoo.thumbnail, zoo.thumbnail.startsWith("https://i.ytimg.com/vi/jNQXAC9IVRw/mqdefault.jpg"))
        val short = songOf("short")
        assertEquals("UZg10O3pY_o", short.id)
        assertEquals(6, short.duration)
        assertEquals("Vidnotes", short.artists.single().name)
    }

    @Test
    fun `a live on air can't play, a past live plays, and a live not started says so`() {
        assertEquals(LinkVideo.Why.LIVE, whyOf("live"))
        assertEquals(LinkVideo.Why.LIVE, whyOf("live", signedIn = true))
        // Only isLiveContent: a plain video since, four and a half hours of it.
        val past = songOf("past-live")
        assertEquals(16518, past.duration)
        assertEquals("The Spiffing Brit", past.artists.single().name)
        assertEquals(LinkVideo.Why.NOT_STARTED, whyOf("upcoming"))
    }

    @Test
    fun `only a live said to be coming hasn't started, and one offline with no start to come is a live`() {
        val upcoming = answer("upcoming")
        // The same answer without isUpcoming: a live that ended with no recording, say. Never "hasn't started yet".
        val ended = upcoming.copy(videoDetails = upcoming.videoDetails!!.copy(isUpcoming = null))
        assertEquals(LinkVideo.Answer.Refused(LinkVideo.Why.LIVE), LinkVideo.from(ended, signedIn = false))
        assertEquals(LinkVideo.Answer.Refused(LinkVideo.Why.LIVE), LinkVideo.from(ended.copy(videoDetails = null), signedIn = true))
        // A premiere still to come, whatever the status says.
        val lecture = answer("lecture")
        val premiere = lecture.copy(videoDetails = lecture.videoDetails!!.copy(isUpcoming = true))
        assertEquals(LinkVideo.Answer.Refused(LinkVideo.Why.NOT_STARTED), LinkVideo.from(premiere, signedIn = false))
    }

    @Test
    fun `an age-gated video is refused signed out, and offered signed in, where the account may be old enough`() {
        assertEquals(LinkVideo.Why.AGE_CHECK, whyOf("age"))
        val song = songOf("age", signedIn = true)
        assertEquals("6kLq3WMV1nU", song.id)
        assertEquals("LloydVEVO", song.artists.single().name)
        assertEquals(246, song.duration)
    }

    @Test
    fun `an id with no video behind it is gone, on YouTube's say`() {
        assertEquals(LinkVideo.Why.GONE, whyOf("removed"))
        assertEquals(LinkVideo.Why.GONE, whyOf("removed", signedIn = true))
    }

    @Test
    fun `the bot check is a refusal of the connection, never the video gone`() {
        assertEquals(LinkVideo.Why.TURNED_AWAY, whyOf("bot"))
    }

    @Test
    fun `a refusal in words nobody knows is no reason, and never gone on a guess`() {
        fun refused(status: String, reason: String?) = PlayerResponse(
            responseContext = answer("removed").responseContext,
            playabilityStatus = PlayerResponse.PlayabilityStatus(status, reason),
            playerConfig = null, streamingData = null, videoDetails = null, playbackTracking = null,
        )
        assertEquals(LinkVideo.Answer.Refused(LinkVideo.Why.UNKNOWN), LinkVideo.from(refused("UNPLAYABLE", "Something went wrong"), false))
        assertEquals(LinkVideo.Answer.Refused(LinkVideo.Why.UNKNOWN), LinkVideo.from(refused("ERROR", null), false))
        // An OK with no details: nothing to make a song from, and nothing said of the video.
        assertEquals(LinkVideo.Answer.Refused(LinkVideo.Why.UNKNOWN), LinkVideo.from(refused("OK", null), false))
        // A video turned away on this app, not gone (StreamCheck's own rule).
        assertEquals(LinkVideo.Answer.Refused(LinkVideo.Why.UNKNOWN), LinkVideo.from(refused("UNPLAYABLE", "This video is not available on this app"), false))
    }

    @Test
    fun `details with a refusal that says gone are gone, and with any other refusal a song for the player to try`() {
        val lecture = answer("lecture")
        val gone = lecture.copy(playabilityStatus = PlayerResponse.PlayabilityStatus("UNPLAYABLE", "Video unavailable. This video is private."))
        assertEquals(LinkVideo.Answer.Refused(LinkVideo.Why.GONE), LinkVideo.from(gone, signedIn = true))
        val other = lecture.copy(playabilityStatus = PlayerResponse.PlayabilityStatus("LOGIN_REQUIRED", "Sign in to confirm you're not a bot"))
        assertEquals("3dT8Wm5oI_o", (LinkVideo.from(other, signedIn = false) as LinkVideo.Answer.Song).song.id)
    }

    @Test
    fun `each refusal says it in the player's words where it has them`() {
        assertEquals(R.string.link_live_video, LinkVideo.words(LinkVideo.Why.LIVE, signedIn = false))
        assertEquals(R.string.link_not_started, LinkVideo.words(LinkVideo.Why.NOT_STARTED, signedIn = true))
        assertEquals(R.string.err_age_sign_in, LinkVideo.words(LinkVideo.Why.AGE_CHECK, signedIn = false))
        assertEquals(R.string.err_age_restricted, LinkVideo.words(LinkVideo.Why.AGE_CHECK, signedIn = true))
        assertEquals(R.string.err_sign_in_wanted, LinkVideo.words(LinkVideo.Why.TURNED_AWAY, signedIn = false))
        assertEquals(R.string.err_youtube_busy, LinkVideo.words(LinkVideo.Why.TURNED_AWAY, signedIn = true))
        assertEquals(R.string.err_song_unavailable, LinkVideo.words(LinkVideo.Why.GONE, signedIn = false))
        // Said as a link that didn't open, with Retry.
        assertNull(LinkVideo.words(LinkVideo.Why.UNKNOWN, signedIn = false))
    }

    @Test
    fun `each refusal a sign-in or another try gets past has that button, as the player's error card does`() {
        // Signed out, the two lines that ask for a sign-in: Log in.
        assertEquals(LinkVideo.Fix.SIGN_IN, LinkVideo.fix(LinkVideo.Why.AGE_CHECK, signedIn = false))
        assertEquals(LinkVideo.Fix.SIGN_IN, LinkVideo.fix(LinkVideo.Why.TURNED_AWAY, signedIn = false))
        // Signed in, a connection turned away passes in a while: Retry. The account was asked for its age already.
        assertEquals(LinkVideo.Fix.RETRY, LinkVideo.fix(LinkVideo.Why.TURNED_AWAY, signedIn = true))
        assertNull(LinkVideo.fix(LinkVideo.Why.AGE_CHECK, signedIn = true))
        // Nothing on the phone changes a live, a video not started or one that's gone; a refusal nobody knows is said as a
        // link that didn't open, with its own Retry.
        for (why in listOf(LinkVideo.Why.LIVE, LinkVideo.Why.NOT_STARTED, LinkVideo.Why.GONE, LinkVideo.Why.UNKNOWN)) {
            for (signedIn in listOf(false, true)) assertNull("$why $signedIn", LinkVideo.fix(why, signedIn))
        }
    }

    @Test
    fun `a play from a link's time starts there, inside the song only`() {
        assertEquals(90_000L, LinkVideo.playFromMs(90, 4820))
        assertEquals(754_000L, LinkVideo.playFromMs(754, null))
        assertEquals(754_000L, LinkVideo.playFromMs(754, 0))
        assertEquals(0L, LinkVideo.playFromMs(null, 4820))
        assertEquals(0L, LinkVideo.playFromMs(0, 4820))
        assertEquals(0L, LinkVideo.playFromMs(-5, 4820))
        // At or past its end it would end as it started: from the top.
        assertEquals(0L, LinkVideo.playFromMs(19, 19))
        assertEquals(0L, LinkVideo.playFromMs(600, 19))
        assertEquals(18_000L, LinkVideo.playFromMs(18, 19))
    }

    @Test
    fun `the fixtures hold nothing of the session that asked for them`() {
        for (name in listOf("lecture", "zoo", "short", "live", "past-live", "upcoming", "age", "removed", "bot")) {
            // What YouTube sent, without the fixture's own note on how it was asked ("asked with no visitorData").
            val sent = requireNotNull(javaClass.getResourceAsStream("/youtube-links/$name.json")).readBytes().decodeToString()
                .lines().filterNot { it.trimStart().startsWith("\"_fixture\"") }.joinToString("\n")
            for (key in listOf("visitorData", "streamingData", "playbackTracking", "serviceTrackingParams", "trackingParams", "attestation")) {
                assertTrue("$name holds $key", "\"$key\"" !in sent)
            }
            assertTrue("$name holds a stream's address", "googlevideo.com" !in sent)
        }
    }
}
