/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear.link

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The watch reaches for the phone only while the app is in front, and lets go when it is not. */
class LinkPolicyTest {

    private var now = 50_000L
    private val policy = LinkPolicy { now }

    /** A try that fails after [takes] ms: the delay before the next, or null. */
    private fun fail(takes: Long): Long? {
        assertTrue(policy.mayTry())
        policy.trying()
        now += takes
        return policy.failed()
    }

    @Test
    fun `three tries as the app opens, at once, after 2 s and after 8 s, then nothing`() {
        assertEquals(0L, policy.open())
        // Refused at once: the second waits for its 2 s.
        assertEquals(1_700L, fail(300))
        now += 1_700
        // Out of reach, 5 s gone by: the third is due at 8 s, 1 s from now.
        assertEquals(1_000L, fail(5_000))
        now += 1_000
        assertNull(fail(5_000))
        assertTrue(policy.gaveUp)
        assertFalse(policy.mayTry())
    }

    @Test
    fun `a try slower than the schedule is followed at once`() {
        policy.open()
        now += 0
        assertEquals(0L, fail(5_000))
    }

    @Test
    fun `an open link that drops gets one try at once, then Try again`() {
        policy.open()
        fail(200)
        policy.trying()
        policy.opened()
        assertEquals(0L, policy.dropped())
        assertNull(fail(5_000))
        assertTrue(policy.gaveUp)
    }

    @Test
    fun `Try again or the app opening again starts afresh`() {
        policy.open()
        repeat(2) { fail(100); now += 10_000 }
        fail(100)
        assertTrue(policy.gaveUp)
        policy.open()
        assertTrue(policy.mayTry())
        assertFalse(policy.gaveUp)
    }

    @Test
    fun `the link closes half a minute after the app leaves, or ten minutes into the dim screen, never while it is in front`() {
        assertEquals(30_000L, LinkPolicy.closeAfter(onScreen = false, dim = false))
        assertEquals(30_000L, LinkPolicy.closeAfter(onScreen = false, dim = true))
        assertEquals(600_000L, LinkPolicy.closeAfter(onScreen = true, dim = true))
        assertNull(LinkPolicy.closeAfter(onScreen = true, dim = false))
    }

    @Test
    fun `pairing looks every 3 s for two minutes, and a request waits 10 s`() {
        assertEquals(3_000L, LinkPolicy.PAIRING_EVERY_MS)
        assertEquals(120_000L, LinkPolicy.PAIRING_FOR_MS)
        assertEquals(10_000L, LinkPolicy.REQUEST_LIMIT_MS)
        assertEquals(5_000L, LinkPolicy.TRY_LIMIT_MS)
    }
}
