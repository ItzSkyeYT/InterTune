/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketException

/**
 * #357: every request went to an HTTP proxy that answered 501 within a hundredth of a second, and
 * the app took it for YouTube pausing the connection. The two lines are OkHttp's own, from the
 * tunnel it asks an HTTP proxy for (ConnectPlan.createTunnel, OkHttp 5.1.0), the first as the
 * report's trace has it.
 */
class ProxyRefusalTest {
    private val tunnelRefused = IOException("Unexpected response code for CONNECT: 501")

    @Test
    fun `an HTTP proxy refusing the tunnel is the proxy's refusal, however deep it is wrapped`() {
        assertTrue(ProxyRefusal.isIt(tunnelRefused))
        assertTrue(ProxyRefusal.isIt(IOException("Unexpected response code for CONNECT: 403")))
        // A proxy that wants a user and a password, which the app cannot pass on.
        assertTrue(ProxyRefusal.isIt(IOException("Failed to authenticate with proxy")))
        // As the player has it: its own error, around the resolver's, around OkHttp's.
        assertTrue(ProxyRefusal.isIt(IllegalStateException("Source error", RuntimeException("Unknown error", tunnelRefused))))
        assertTrue(ProxyRefusal.isOne(tunnelRefused))
        assertFalse("only the failure itself", ProxyRefusal.isOne(RuntimeException("Unknown error", tunnelRefused)))
    }

    @Test
    fun `any other failure is not the proxy's refusal`() {
        val others = listOf(
            IOException("unexpected end of stream"),
            IOException("connection reset"),
            IOException(),
            SocketException("Connection reset"),
            // Nothing listening where the proxy should be: no network to speak of, as Throttle
            // and WhyStopped already have it.
            ConnectException("Failed to connect to localhost/IPv4"),
            // The same words from anything but an IOException are not OkHttp's.
            IllegalStateException("Unexpected response code for CONNECT: 501"),
        )
        for (failure in others) assertFalse("$failure", ProxyRefusal.isIt(failure))
        assertFalse(ProxyRefusal.isIt(null))
    }
}
