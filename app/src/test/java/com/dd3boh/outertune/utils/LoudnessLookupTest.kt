/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import com.zionhuang.innertube.models.ResponseContext
import com.zionhuang.innertube.models.YouTubeClient
import com.zionhuang.innertube.models.YouTubeClient.Companion.IOS
import com.zionhuang.innertube.models.YouTubeClient.Companion.VISIONOS
import com.zionhuang.innertube.models.response.PlayerResponse
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException

/**
 * The loudness repair's lookup of one song (YTPlayerUtils.loudnessFor), its clients answered here
 * in place of YouTube: which clients are asked, when the next one is, and what each outcome says.
 */
class LoudnessLookupTest {

    private val visionos104 = YouTubeClient.VISIONOS_1_04
    private val visionosSafari = YouTubeClient.VISIONOS_SAFARI

    /** An answer with [status], carrying an audioConfig only when a figure is given. */
    private fun answer(status: String, reason: String? = null, loudnessDb: Double? = null, perceptualLoudnessDb: Double? = null) = PlayerResponse(
        responseContext = ResponseContext(visitorData = null, serviceTrackingParams = null),
        playabilityStatus = PlayerResponse.PlayabilityStatus(status, reason),
        playerConfig = if (loudnessDb == null && perceptualLoudnessDb == null) null
        else PlayerResponse.PlayerConfig(PlayerResponse.PlayerConfig.AudioConfig(loudnessDb = loudnessDb, perceptualLoudnessDb = perceptualLoudnessDb)),
        streamingData = null,
        videoDetails = null,
        playbackTracking = null,
    )

    private val bot = answer("LOGIN_REQUIRED", "Sign in to confirm you’re not a bot")
    private val reload = answer("UNPLAYABLE", "The page needs to be reloaded.")

    /** One lookup: what each client answers (unanswered ones fail), and whether the pace lets an extra client go. */
    private class Lookup(private val answers: Map<YouTubeClient, Result<PlayerResponse>>, private val extrasAllowed: Boolean = true) {
        val asked = mutableListOf<YouTubeClient>()
        val paced = mutableListOf<Boolean>()

        fun run(): YTPlayerUtils.LoudnessResult = runBlocking {
            YTPlayerUtils.loudnessFromClients(
                YTPlayerUtils.LOUDNESS_CLIENTS,
                pace = { extra -> paced += extra; !extra || extrasAllowed },
            ) { client ->
                asked += client
                answers[client] ?: Result.failure(IOException("no answer"))
            }
        }
    }

    @Test
    fun `VISIONOS first, then its two other identities, then IOS, all asked without an account`() {
        assertEquals(listOf(VISIONOS, visionos104, visionosSafari, IOS), YTPlayerUtils.LOUDNESS_CLIENTS)
        assertTrue(YTPlayerUtils.LOUDNESS_CLIENTS.none { it.loginSupported })
        // Never ANDROID_VR, which sends no audioConfig even when it plays, so its "OK" would say a
        // song has no loudness; nor the web client, refused without a poToken.
        val names = YTPlayerUtils.LOUDNESS_CLIENTS.map { it.clientName }
        assertFalse(names.toString(), "ANDROID_VR" in names || "WEB_REMIX" in names)
    }

    @Test
    fun `VISIONOS's loudness is the answer, and no other client is asked`() {
        // perceptualLoudnessDb against the -14 target, as YouTube sends it now: 6.27 above it.
        val lookup = Lookup(mapOf(VISIONOS to Result.success(answer("OK", perceptualLoudnessDb = -7.73))))
        assertEquals(YTPlayerUtils.LoudnessResult.Found(-7.73 + 14.0), lookup.run())
        assertEquals(listOf(VISIONOS), lookup.asked)
        assertEquals(listOf(false), lookup.paced)
    }

    @Test
    fun `VISIONOS turned away, the next client that has the loudness gives it, each paced as an extra`() {
        val lookup = Lookup(
            mapOf(
                VISIONOS to Result.success(reload),
                visionos104 to Result.failure(IOException("reset")),
                visionosSafari to Result.success(reload),
                IOS to Result.success(answer("OK", loudnessDb = 3.0)),
            )
        )
        assertEquals(YTPlayerUtils.LoudnessResult.Found(3.0), lookup.run())
        assertEquals(listOf(VISIONOS, visionos104, visionosSafari, IOS), lookup.asked)
        assertEquals(listOf(false, true, true, true), lookup.paced)
    }

    @Test
    fun `a refusal is never taken for a song without loudness`() {
        // What the repair used to report as "no volume information on YouTube" while VISIONOS was turned away.
        val lookup = Lookup(mapOf(VISIONOS to Result.success(bot), IOS to Result.success(reload)))
        val result = lookup.run()
        assertTrue(result.toString(), result is YTPlayerUtils.LoudnessResult.Failed)
        val cause = (result as YTPlayerUtils.LoudnessResult.Failed).cause
        // The last client's own words, for the log.
        assertTrue(cause.toString(), cause?.message.orEmpty().contains("UNPLAYABLE"))
        assertEquals(4, lookup.asked.size)
    }

    @Test
    fun `a song without loudness is one a client answered without it, and no other had it`() {
        val none = Lookup(mapOf(VISIONOS to Result.success(answer("OK")), IOS to Result.success(reload)))
        assertEquals(YTPlayerUtils.LoudnessResult.Unavailable, none.run())
        // One client's silence is not the song's: ANDROID_VR stopped sending audioConfig while it played.
        val elsewhere = Lookup(mapOf(VISIONOS to Result.success(answer("OK")), IOS to Result.success(answer("OK", loudnessDb = -2.5))))
        assertEquals(YTPlayerUtils.LoudnessResult.Found(-2.5), elsewhere.run())
    }

    @Test
    fun `a figure outside the band is not a loudness`() {
        val lookup = Lookup(mapOf(VISIONOS to Result.success(answer("OK", loudnessDb = 99.0))))
        assertEquals(YTPlayerUtils.LoudnessResult.Unavailable, lookup.run())
        val nan = Lookup(mapOf(VISIONOS to Result.success(answer("OK", loudnessDb = Double.NaN)), IOS to Result.success(answer("OK", loudnessDb = 1.5))))
        assertEquals(YTPlayerUtils.LoudnessResult.Found(1.5), nan.run())
    }

    @Test
    fun `no extra client when the pace says none, and the lookup ends with what it had`() {
        val refused = Lookup(mapOf(VISIONOS to Result.success(bot), IOS to Result.success(answer("OK", loudnessDb = 3.0))), extrasAllowed = false)
        assertTrue(refused.run() is YTPlayerUtils.LoudnessResult.Failed)
        assertEquals(listOf(VISIONOS), refused.asked)
        val silent = Lookup(mapOf(VISIONOS to Result.success(answer("OK"))), extrasAllowed = false)
        assertEquals(YTPlayerUtils.LoudnessResult.Unavailable, silent.run())
    }

    @Test
    fun `the repair paces the extra clients and gives each request its own time limit`() {
        val repair = File("src/main/java/com/dd3boh/outertune/utils/LoudnessRepair.kt").readText()
        assertTrue("YTPlayerUtils.loudnessFor(id, REQUEST_TIMEOUT_MS) { extra -> turnFor(extra) }" in repair)
        assertTrue("pacing.turn(SystemClock.elapsedRealtime(), extra, Throttle.isBlocked)" in repair)
        assertTrue("pacing.newRun()" in repair)
        val lookup = File("src/main/java/com/dd3boh/outertune/utils/YTPlayerUtils.kt").readText()
            .substringAfter("suspend fun loudnessFor(").substringBefore("\n    }\n")
        assertTrue(lookup, "withTimeoutOrNull(timeoutMs)" in lookup)
        assertTrue(lookup, ".noteThrottle()" in lookup)
    }
}
