/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.discord

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

/**
 * The line to Discord's gateway: one OkHttp WebSocket at a time, opened with [sockets] (the app's client, or a test's own,
 * as RelayPool's). What a socket says goes to [heard] with the socket's number, on OkHttp's thread, read already
 * (GatewayFrames.read) and nothing of it kept; what to do about it is GatewayMachine's.
 *
 * Each socket has a number. Opening or closing a socket moves the number on, so one given up, closed by InterTune or
 * replaced, changes nothing by what it says late: its last message, its close, its failure. What was heard of it but not
 * acted on yet is weighed the same way ([isCurrent]). A socket that opens after it was given up is closed at once: it went
 * on otherwise with nothing left to end it (RelayPool's lesson, 18 Nov 2026).
 */
class DiscordGateway(
    private val sockets: WebSocket.Factory,
    private val heard: (socket: Long, Heard) -> Unit,
) {
    sealed interface Heard {
        data object Opened : Heard
        data class Message(val message: GatewayMessage) : Heard

        /** The socket ended: [code] is the close code it ended with, null when it failed. */
        data class Closed(val code: Int?) : Heard
    }

    private val lock = Any()
    private var number = 0L
    private var endedNumber = -1L
    private var socket: WebSocket? = null

    /** Opens a socket to [url]. One still there is let go without a close, so its session can still be resumed. */
    fun open(url: String) {
        synchronized(lock) {
            socket?.cancel()
            val mine = ++number
            val request = Request.Builder().url(url).header("User-Agent", DiscordApp.USER_AGENT).build()
            socket = sockets.newWebSocket(request, Listener(mine))
        }
    }

    /** Sends [text] on the socket there is; false when there is none. */
    fun send(text: String): Boolean = synchronized(lock) { socket?.send(text) == true }

    /** Closes the socket there is with [code]; nothing it says from now on is heard. */
    fun close(code: Int) {
        synchronized(lock) {
            number++
            socket?.close(code, null)
            socket = null
        }
    }

    /** Whether what was heard from the socket numbered [socket] still counts: no other was opened, nor this one closed, since. */
    fun isCurrent(socket: Long): Boolean = synchronized(lock) { socket == number }

    private inner class Listener(private val mine: Long) : WebSocketListener() {
        private fun live(): Boolean = synchronized(lock) { mine == number && endedNumber != mine }

        override fun onOpen(webSocket: WebSocket, response: Response) {
            if (!live()) {
                webSocket.close(GatewayMachine.NORMAL, null)
                return
            }
            heard(mine, Heard.Opened)
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            if (!live()) return
            val message = GatewayFrames.read(text) ?: return
            heard(mine, Heard.Message(message))
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            // Discord's close, answered with its own code, which leaves the session as Discord left it.
            runCatching { webSocket.close(code, null) }
            ended(code)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = ended(code)

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = ended(null)

        /** Said once per socket, and only for the socket there is. */
        private fun ended(code: Int?) {
            val report = synchronized(lock) {
                (mine == number && endedNumber != mine).also { first ->
                    if (first) {
                        endedNumber = mine
                        socket = null
                    }
                }
            }
            if (report) heard(mine, Heard.Closed(code))
        }
    }
}

/**
 * The one client Discord presence uses, for the line and its few requests. OkHttp takes the default ProxySelector, which
 * is the app's proxy when one is set (App). A WebSocket has no read timeout once open: a dead line is found by its
 * heartbeat (GatewayMachine).
 */
internal object DiscordHttp {
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }
}
