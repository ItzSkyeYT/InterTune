/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import android.os.SystemClock
import android.util.Log
import com.zionhuang.innertube.NetHooks
import okhttp3.Call
import okhttp3.Connection
import okhttp3.EventListener
import okhttp3.Handshake
import okhttp3.Protocol
import okhttp3.Response
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * How long content takes to load, written to the log on a test phone and nowhere else (his priority of 2 Dec 2026, a
 * faster app; experiments/features/speed-1203/LOADING.md). Off unless the phone asks for it:
 * `adb shell setprop log.tag.LoadTiming DEBUG` turns it on, `adb shell setprop log.tag.LoadTiming INFO` off again.
 *
 * Each of YouTube's requests gets one line when it ends: what it asked for, the name lookup, the connection and its TLS
 * (0 for a connection kept from before), the wait from the request sent to the first byte of the answer, the body and
 * its size as it travelled, the whole, and the time it took to turn the answer into the client's objects, with the
 * thread. [mark] adds the steps of a screen (Home's load, Quick picks shown). Every time is the phone's elapsed real
 * time in ms, the clock atrace uses, so the lines sit on a trace's time line too.
 */
object LoadTiming {
    const val TAG = "LoadTiming"

    /** Asked each time, so a setprop takes at once; isLoggable(DEBUG) is false unless the phone sets the tag. */
    val on: Boolean get() = Log.isLoggable(TAG, Log.DEBUG)

    private fun now() = SystemClock.elapsedRealtimeNanos() / 1e6

    fun mark(what: String) {
        if (on) Log.i(TAG, String.format(Locale.ROOT, "t=%.1f mark %s", now(), what))
    }

    /** Set once, as the app starts: the hooks themselves do nothing while [on] is false. */
    fun install() {
        NetHooks.listener = EventListener.Factory { call -> if (on) Timed(call) else EventListener.NONE }
        NetHooks.decoded = { path, key, start, end, thread ->
            if (on) Log.i(TAG, String.format(Locale.ROOT, "t=%.1f decoded %s %s ms=%.1f thread=%s", now(), path, key ?: "-", (end - start) / 1e6, thread))
        }
    }

    private val ids = AtomicInteger()

    private class Timed(call: Call) : EventListener() {
        private val id = ids.incrementAndGet()
        private val path = call.request().url.encodedPath
        private val t0 = now()
        private var dns0 = 0.0; private var dns = 0.0
        private var connect0 = 0.0; private var connect = 0.0
        private var tls0 = 0.0; private var tls = 0.0
        private var sent = 0.0
        private var firstByte = 0.0
        private var body0 = 0.0; private var body = 0.0; private var bytes = 0L
        private var reused = true
        private var protocol: String = "-"
        private var code = 0

        override fun dnsStart(call: Call, domainName: String) { dns0 = now() }
        override fun dnsEnd(call: Call, domainName: String, inetAddressList: List<InetAddress>) { dns = now() - dns0 }
        override fun connectStart(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy) { connect0 = now(); reused = false }
        override fun secureConnectStart(call: Call) { tls0 = now() }
        override fun secureConnectEnd(call: Call, handshake: Handshake?) { tls = now() - tls0 }
        override fun connectEnd(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy, protocol: Protocol?) { connect = now() - connect0 }
        override fun connectionAcquired(call: Call, connection: Connection) { protocol = connection.protocol().toString() }
        override fun requestHeadersEnd(call: Call, request: okhttp3.Request) { sent = now() }
        override fun requestBodyEnd(call: Call, byteCount: Long) { sent = now() }
        override fun responseHeadersStart(call: Call) { firstByte = now() }
        override fun responseHeadersEnd(call: Call, response: Response) { code = response.code }
        override fun responseBodyStart(call: Call) { body0 = now() }
        override fun responseBodyEnd(call: Call, byteCount: Long) { body = now() - body0; bytes = byteCount }
        override fun callEnd(call: Call) = line("ok")
        override fun callFailed(call: Call, ioe: IOException) = line("failed ${ioe.javaClass.simpleName}")

        private fun line(end: String) {
            val total = now() - t0
            val ttfb = if (firstByte > 0 && sent > 0) firstByte - sent else -1.0
            Log.i(
                TAG, String.format(
                    Locale.ROOT,
                    "t=%.1f net #%d %s start=%.1f dns=%.1f connect=%.1f tls=%.1f ttfb=%.1f body=%.1f bytes=%d total=%.1f reused=%s proto=%s code=%d %s",
                    now(), id, path, t0, dns, connect, tls, ttfb, body, bytes, total, reused, protocol, code, end,
                )
            )
        }
    }
}
