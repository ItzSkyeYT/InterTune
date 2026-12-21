/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import java.io.IOException

/**
 * An HTTP proxy turning a connection away itself, before anything reached YouTube.
 *
 * Through an HTTP proxy, OkHttp first asks the proxy for a tunnel to YouTube (CONNECT). When the
 * proxy will not open one, the request fails with one of two lines of OkHttp's own
 * (ConnectPlan.createTunnel, OkHttp 5): the proxy answered something other than 200, or it wants
 * a user and a password, which the app cannot pass on (ProxyAddress). Either way the proxy
 * answered and YouTube never heard the request, so it says nothing of YouTube or of how YouTube
 * treats the network behind the proxy.
 *
 * Taken for YouTube's doing, it sent a listener the wrong way (#357). Every request was answered
 * 501 within a hundredth of a second, which is what Tor's SOCKS port answers a request made to it
 * as to an HTTP proxy (Orbot's 127.0.0.1:9050 with the type left at HTTP). The app said YouTube
 * had paused the connection, for 5, then 10, then 20 minutes, and a VPN, other networks and other
 * DNS changed nothing, since every request still went to the proxy.
 */
object ProxyRefusal {
    private const val TUNNEL_REFUSED = "Unexpected response code for CONNECT"
    private const val PASSWORD_WANTED = "Failed to authenticate with proxy"

    /** Whether [failure] itself, and not something it wraps, is the proxy's refusal. */
    fun isOne(failure: Throwable): Boolean {
        val words = (failure as? IOException)?.message ?: return false
        return words.startsWith(TUNNEL_REFUSED) || words == PASSWORD_WANTED
    }

    /** Whether [failure] or anything under it is the proxy's refusal: the player wraps it twice over. */
    fun isIt(failure: Throwable?): Boolean = generateSequence(failure) { it.cause }.take(10).any { isOne(it) }
}
