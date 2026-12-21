/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The English wording the fallback clients' refusals arrive in, now that YTPlayerUtils asks them
 * with hl=en whatever the app's language. The main client is still asked in the app's language,
 * so its reason only matches here when the app is in English. YouTubeClientTest checks that the
 * override reaches the request; these cases pin the wording it relies on.
 */
class ThrottleTest {
    @Test
    fun `the bot check is recognised`() {
        assertTrue(Throttle.looksLikeBlock("Sign in to confirm you're not a bot"))
        assertTrue(Throttle.looksLikeBlock("Sign in to confirm you’re not a bot"))
    }

    @Test
    fun `the age gate text is not read as a block`() {
        assertFalse(Throttle.looksLikeBlock("Sign in to confirm your age"))
        assertFalse(Throttle.looksLikeBlock("Sign in to confirm your age, this video may be inappropriate for some users."))
    }

    @Test
    fun `the age gate is recognised as itself`() {
        assertTrue(Throttle.looksLikeAgeGate("Sign in to confirm your age"))
        assertTrue(Throttle.looksLikeAgeGate("This video may be inappropriate for some users."))
        assertTrue(Throttle.looksLikeAgeGate("age-restricted"))
    }

    @Test
    fun `an unrelated refusal is neither a block nor an age gate`() {
        assertFalse(Throttle.looksLikeBlock("This video is not available"))
        assertFalse(Throttle.looksLikeAgeGate("This video is not available"))
        assertFalse(Throttle.looksLikeBlock(null))
        assertFalse(Throttle.looksLikeAgeGate(null))
    }

    @Test
    fun `note trips the back off only for a block, not any non-OK status`() {
        Throttle.clear("test setup")
        Throttle.note("LOGIN_REQUIRED", "Sign in to confirm you're not a bot")
        assertTrue(Throttle.isBlocked)
        Throttle.clear("test teardown")
    }

    @Test
    fun `a step we gave up on ourselves never counts toward the back off, a failure that came back does`() {
        Throttle.clear("test setup")
        repeat(20) { Throttle.noteFailure(StepTimedOut("/player", 5_000)) }
        assertFalse(Throttle.isBlocked)
        repeat(8) { Throttle.noteFailure(java.io.IOException("connection reset")) }
        assertTrue(Throttle.isBlocked)
        Throttle.clear("test teardown")
    }

    @Test
    fun `note does not trip for a plain unavailable song`() {
        Throttle.clear("test setup")
        Throttle.note("UNPLAYABLE", "This video is not available")
        assertFalse(Throttle.isBlocked)
    }

    @Test
    fun `no network at all never counts toward the back off`() {
        // A song's fetch mid-song is tried again every few seconds while the network is gone, and
        // a phone with no network is not one YouTube refuses.
        Throttle.clear("test setup")
        repeat(10) { Throttle.noteFailure(java.net.UnknownHostException("music.youtube.com")) }
        repeat(10) { Throttle.noteFailure(java.net.NoRouteToHostException("no route")) }
        repeat(10) { Throttle.noteFailure(java.net.ConnectException("Network is unreachable")) }
        assertFalse(Throttle.isBlocked)
        Throttle.clear("test teardown")
    }

    @Test
    fun `a proxy turning every request away itself never counts toward the back off`() {
        // #357: an HTTP proxy answered 501 to every request within a hundredth of a second, six
        // clients a song, and the app said YouTube had paused the connection, for 5, 10, then 20
        // minutes. YouTube never heard those requests. See ProxyRefusal.
        Throttle.clear("test setup")
        repeat(20) { Throttle.noteFailure(java.io.IOException("Unexpected response code for CONNECT: 501")) }
        repeat(20) { Throttle.noteFailure(java.io.IOException("Failed to authenticate with proxy")) }
        assertFalse(Throttle.isBlocked)
        // And they leave the count of real failures where it was.
        repeat(7) { Throttle.noteFailure(java.io.IOException("connection reset")) }
        assertFalse(Throttle.isBlocked)
        Throttle.clear("test teardown")
    }
}
