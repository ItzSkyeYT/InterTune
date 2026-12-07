/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import android.util.Log
import okhttp3.HttpUrl
import okhttp3.Interceptor
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap

/**
 * A stream address's second server, for when its own gives no answer (#353: a phone whose every
 * connection to some stream servers timed out, 10 of 15 songs failed).
 *
 * A stream address is served by the server its host names, rrN---<node>.googlevideo.com, and its
 * mn= parameter names that node and a second one. The second serves the very same address under
 * its own name: tried from here on 5 Dec 2026, HEAD 200 and a range from a megabyte in, with the
 * address's rr number and with its fvip one. The first node's name sent to the second node's
 * server is refused (400), so it is the address's host that changes and nothing else
 * (experiments/release-0.13.5/bugs/353/).
 *
 * The stream clients' [interceptor]: a GET or a HEAD to an address's first node that gets no
 * answer at all (no connection, no name, or nothing back before the read limit or the call's own
 * limit) is asked once more of the second node, and the first is passed over for [QUIET_MS], so
 * that the check, every piece the player reads and a download go to the second at once instead of
 * waiting out a connection each time. Anything that came back, refused or not, is the answer as it
 * was, and a call cut by the app (the stall watch, a skip) is never made again here.
 */
object StreamNodes {
    private const val TAG = "StreamNodes"

    /** How long a node that gave no answer is passed over for its address's second node. */
    const val QUIET_MS = 10 * 60_000L

    private val NODE_HOST = Regex("""rr(\d+)---(sn-[a-z0-9-]+)\.googlevideo\.com""")
    private val NODE = Regex("""sn-[a-z0-9-]+""")

    /** The time in milliseconds, for the tests to set. */
    @Volatile
    internal var now: () -> Long = { System.nanoTime() / 1_000_000 }

    /** The nodes' hosts that gave no answer, each with when it is asked again. */
    private val quiet = ConcurrentHashMap<String, Long>()

    /**
     * [url] at its second node, or null when it has none: its host is its first node's
     * (rrN---<the first name in mn=>.googlevideo.com) and mn= names another.
     */
    fun second(url: HttpUrl): HttpUrl? {
        val host = NODE_HOST.matchEntire(url.host.lowercase()) ?: return null
        val nodes = url.queryParameter("mn")?.split(',')?.map { it.trim().lowercase() } ?: return null
        if (nodes.size < 2 || nodes[0] != host.groupValues[2]) return null
        val other = nodes[1].takeIf { NODE.matches(it) && it != nodes[0] } ?: return null
        return url.newBuilder().host("rr${host.groupValues[1]}---$other.googlevideo.com").build()
    }

    /** Whether the server at [host] gave no answer in the last [QUIET_MS]. */
    fun isQuiet(host: String): Boolean {
        val until = quiet[host] ?: return false
        if (now() < until) return true
        quiet.remove(host, until)
        return false
    }

    private fun gaveNoAnswer(host: String) {
        if (quiet.size > 64) quiet.entries.removeAll { now() >= it.value }
        quiet[host] = now() + QUIET_MS
    }

    /** For the tests, each of which starts as a new process does. */
    internal fun forget() = quiet.clear()

    /**
     * Whether [e] means the server gave no answer at all: no connection to it, no address for its
     * name, nothing back before the read limit, or the call's own limit run out ([timedOut]). A call
     * the app cut, or an answer that broke off, is not one.
     */
    internal fun noAnswer(e: IOException, timedOut: Boolean): Boolean = when (e) {
        is SocketTimeoutException, is ConnectException, is NoRouteToHostException, is UnknownHostException -> true
        is InterruptedIOException -> e.message == "timeout" || timedOut
        else -> timedOut
    }

    val interceptor = Interceptor { chain ->
        val request = chain.request()
        val second = if (request.method == "GET" || request.method == "HEAD") second(request.url) else null
        if (second == null) return@Interceptor chain.proceed(request)
        val first = request.url.host
        // Passed over while it is quiet, unless the second has gone quiet too: then the first is
        // asked again, as nothing is lost by it.
        if (isQuiet(first) && !isQuiet(second.host)) {
            return@Interceptor try {
                chain.proceed(request.newBuilder().url(second).build())
            } catch (e: IOException) {
                if (!chain.call().isCanceled() && noAnswer(e, false)) gaveNoAnswer(second.host)
                throw e
            }
        }
        val began = System.nanoTime()
        try {
            chain.proceed(request)
        } catch (e: IOException) {
            val call = chain.call()
            val limit = call.timeout().timeoutNanos()
            // A call cut by its own limit, which is also how OkHttp ends it, is a server that kept
            // the check waiting; a call cut by the app is not.
            val timedOut = call.isCanceled() && limit > 0 && System.nanoTime() - began >= limit - 50_000_000L
            if (!noAnswer(e, timedOut)) throw e
            gaveNoAnswer(first)
            if (call.isCanceled() || isQuiet(second.host)) {
                Log.w(TAG, "A stream server gave no answer (${e.javaClass.simpleName}): passed over for ${QUIET_MS / 60_000} min for its address's second server")
                throw e
            }
            Log.w(TAG, "A stream server gave no answer (${e.javaClass.simpleName}): asking its address's second server, and passing the first over for ${QUIET_MS / 60_000} min")
            try {
                chain.proceed(request.newBuilder().url(second).build()).also {
                    Log.i(TAG, "The address's second server answered ${it.code}")
                }
            } catch (again: IOException) {
                if (noAnswer(again, false)) gaveNoAnswer(second.host)
                e.addSuppressed(again)
                throw e
            }
        }
    }
}
