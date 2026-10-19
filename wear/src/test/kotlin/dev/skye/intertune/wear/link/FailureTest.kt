/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear.link

import dev.skye.intertune.wear.AwayReason
import dev.skye.intertune.wearlink.ByeReason
import dev.skye.intertune.wearlink.Link
import dev.skye.intertune.wearlink.Role
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What the watch says when the phone cannot be had, for each way that can happen. */
class FailureTest {

    @Test
    fun `a quick refusal is the phone there with InterTune not listening, a slow one is the phone away`() {
        assertEquals(TryResult.REFUSED, Failure.ofConnect(200))
        assertEquals(TryResult.REFUSED, Failure.ofConnect(1_499))
        assertEquals(TryResult.AWAY, Failure.ofConnect(1_500))
        assertEquals(TryResult.AWAY, Failure.ofConnect(5_000))
    }

    @Test
    fun `each way a try fails has its words`() {
        assertEquals(AwayReason.BLUETOOTH_OFF, Failure.away(TryResult.BLUETOOTH_OFF))
        assertEquals(AwayReason.NOT_PAIRED, Failure.away(TryResult.NO_PERMISSION))
        assertEquals(AwayReason.NOT_PAIRED, Failure.away(TryResult.NOT_PAIRED))
        assertEquals(AwayReason.APP_CLOSED, Failure.away(TryResult.REFUSED))
        assertEquals(AwayReason.UNKNOWN, Failure.away(TryResult.AWAY))
    }

    @Test
    fun `a link that ends says why, or is worth one more try`() {
        assertEquals(AwayReason.NOT_PAIRED, Failure.away(Link.Why.NotPaired))
        assertEquals(AwayReason.NOT_PAIRED, Failure.away(Link.Why.PairingRefused))
        assertEquals(AwayReason.UPDATE_PHONE, Failure.away(Link.Why.UpdateNeeded(Role.PHONE)))
        assertEquals(AwayReason.UPDATE_WATCH, Failure.away(Link.Why.UpdateNeeded(Role.WATCH)))
        assertNull(Failure.away(Link.Why.Ended))
        assertNull(Failure.away(Link.Why.Broken("bytes that did not open")))
        assertNull(Failure.away(Link.Why.PeerLeft(ByeReason.CLOSING)))
        assertNull(Failure.away(Link.Why.ClosedHere(ByeReason.CLOSING)))
    }
}
