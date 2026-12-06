/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import com.zionhuang.innertube.models.ResponseContext
import com.zionhuang.innertube.models.response.PlayerResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.SocketTimeoutException

/**
 * The developer fault that fakes YouTube turning the connection away (issues #376 and #380), so
 * the fix for that day can be seen on an emulator: every client of the chain answers the song is
 * gone but the web clients, which are asked for real. Guarded from the source, as the other
 * faults are in FaultInjectionTest, and by direct calls; ChainWalkTest walks it end to end.
 */
class TurnedAwayFaultTest {
    private fun source(path: String) = File("src/main/java/com/dd3boh/outertune/$path").readText()

    @After
    fun off() {
        FaultInjection.enabled = true
        FaultInjection.set(FaultInjection.Mode.NONE)
    }

    /** An answer as the walk gets it, the shape ChainWalkTest's refused(...) helper gives. */
    private fun answer(status: String, reason: String?) = PlayerResponse(
        responseContext = ResponseContext(visitorData = null, serviceTrackingParams = null),
        playabilityStatus = PlayerResponse.PlayabilityStatus(status, reason),
        playerConfig = null,
        streamingData = null,
        videoDetails = null,
        playbackTracking = null,
    )

    @Test
    fun `the mode is in the developer options' row, in those words`() {
        assertEquals("YouTube turns the connection away", FaultInjection.Mode.TURNED_AWAY.words)
        assertTrue(FaultInjection.Mode.TURNED_AWAY in FaultInjection.Mode.entries)
    }

    @Test
    fun `on, a client's answer is the song gone in YouTube's words of that day, and off it is the answer itself`() {
        val served = Result.success(answer("OK", null))
        // Result is an inline class: each Result passed as Any is boxed anew, so assertSame compares what is inside.
        assertSame("off, nothing is faked", served.getOrNull(), FaultInjection.turnedAway(served, askedForReal = false).getOrNull())

        FaultInjection.enabled = true
        FaultInjection.set(FaultInjection.Mode.TURNED_AWAY)
        val faked = FaultInjection.turnedAway(served, askedForReal = false).getOrThrow()
        assertEquals("UNPLAYABLE", faked.playabilityStatus.status)
        assertEquals("This video is not available", faked.playabilityStatus.reason)
        assertTrue("the walk's own rule reads it as a song that is gone", StreamCheck.saysGone(faked.playabilityStatus.reason))
        assertNull("and it carries no stream, as a gone song's answer does not", faked.streamingData)
    }

    @Test
    fun `the web clients are asked for real, and a request that never got an answer stays the network's`() {
        FaultInjection.enabled = true
        FaultInjection.set(FaultInjection.Mode.TURNED_AWAY)
        val served = Result.success(answer("OK", null))
        assertSame("asked for real", served.getOrNull(), FaultInjection.turnedAway(served, askedForReal = true).getOrNull())
        val noAnswer = Result.failure<PlayerResponse>(SocketTimeoutException("timed out"))
        assertSame("a timeout is the connection's, not the fault's", noAnswer.exceptionOrNull(), FaultInjection.turnedAway(noAnswer, askedForReal = false).exceptionOrNull())
    }

    @Test
    fun `with the switch off the mode cannot be set and nothing is faked`() {
        FaultInjection.enabled = false
        FaultInjection.set(FaultInjection.Mode.TURNED_AWAY)
        assertEquals(FaultInjection.Mode.NONE, FaultInjection.mode)
        val served = Result.success(answer("OK", null))
        assertSame(served.getOrNull(), FaultInjection.turnedAway(served, askedForReal = false).getOrNull())
    }

    @Test
    fun `the hook is where a client's answer comes back, before the walk judges it`() {
        val text = source("utils/YTPlayerUtils.kt")
        val hook = text.indexOf("FaultInjection.turnedAway(")
        val answered = text.indexOf("val answered =")
        val throttle = text.indexOf("result.onFailure { if (!isTrial && !beforeGone) Throttle.noteFailure(it) }")
        val judged = text.indexOf("streamPlayerResponse = result.getOrNull()")
        assertTrue("the walk's answer is hooked", hook > 0)
        assertTrue("after the answer came back", answered > 0 && hook > answered)
        assertTrue("before the throttle is told of it", throttle > 0 && hook < throttle)
        assertTrue("before the walk judges it", judged > 0 && hook < judged)
    }

    @Test
    fun `the hook names the two web clients as the ones asked for real`() {
        val hook = source("utils/YTPlayerUtils.kt").substringAfter("FaultInjection.turnedAway(").substringBefore("\n")
        assertTrue(hook.contains("client === WEB_FALLBACK_CLIENT"))
        assertTrue(hook.contains("client === ACCOUNT_WEB_CLIENT"))
    }
}
