/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.discord

import com.dd3boh.outertune.discord.DiscordGateway.Heard
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * The socket to Discord's gateway (DiscordGateway): one at a time, a socket that opens after it was given up is closed,
 * and a socket given up changes nothing by what it says late (RelayPool's lessons, 18 Nov 2026).
 */
class DiscordGatewayTest {

    private class FakeSocket(private val request: Request) : WebSocket {
        val sent = mutableListOf<String>()
        var closedWith: Int? = null
        var cancelled = false
        override fun request() = request
        override fun queueSize() = 0L
        override fun send(text: String): Boolean {
            if (closedWith != null || cancelled) return false
            sent += text
            return true
        }
        override fun send(bytes: ByteString) = false
        override fun close(code: Int, reason: String?): Boolean {
            if (closedWith != null) return false
            closedWith = code
            return true
        }
        override fun cancel() {
            cancelled = true
        }
    }

    /** Every socket asked for, in order, with the listener OkHttp would call. */
    private class Sockets : WebSocket.Factory {
        val made = mutableListOf<Pair<FakeSocket, WebSocketListener>>()
        override fun newWebSocket(request: Request, listener: WebSocketListener): WebSocket =
            FakeSocket(request).also { made += it to listener }
    }

    private fun opened(socket: FakeSocket) =
        Response.Builder().request(socket.request()).protocol(Protocol.HTTP_1_1).code(101).message("Switching Protocols").build()

    private val ack = """{"t":null,"s":null,"op":11,"d":null}"""

    @Test
    fun `one socket at a time`() {
        val sockets = Sockets()
        val heard = mutableListOf<Heard>()
        val gateway = DiscordGateway(sockets) { _, said -> heard += said }
        gateway.open(DiscordApp.GATEWAY)
        gateway.open(DiscordApp.GATEWAY)
        assertEquals(2, sockets.made.size)
        val (first, _) = sockets.made[0]
        assertTrue("the first socket was kept", first.cancelled)
        // Let go without a close: its session may still be resumed.
        assertEquals(null, first.closedWith)

        val (second, listener) = sockets.made[1]
        listener.onOpen(second, opened(second))
        listener.onMessage(second, ack)
        assertEquals(listOf(Heard.Opened, Heard.Message(GatewayMessage(op = 11))), heard)
        assertTrue(gateway.send("beat"))
        assertEquals(listOf("beat"), second.sent)
        assertEquals(DiscordApp.USER_AGENT, second.request().header("User-Agent"))
        assertEquals("gateway.discord.gg", second.request().url.host)
    }

    @Test
    fun `a socket that opens after the line was closed is closed, and nothing is heard of it`() {
        val sockets = Sockets()
        val heard = mutableListOf<Heard>()
        val gateway = DiscordGateway(sockets) { _, said -> heard += said }
        gateway.open(DiscordApp.GATEWAY)
        gateway.close(1000)
        val (late, listener) = sockets.made.single()
        assertEquals("closed as the line was", 1000, late.closedWith)
        late.closedWith = null
        listener.onOpen(late, opened(late))
        assertEquals("it opened late and was left open", 1000, late.closedWith)
        listener.onMessage(late, ack)
        assertEquals(emptyList<Heard>(), heard)
        assertFalse("something was sent on a closed line", gateway.send("beat"))
    }

    @Test
    fun `a socket given up changes nothing by what it says late`() {
        val sockets = Sockets()
        val heard = mutableListOf<Heard>()
        val gateway = DiscordGateway(sockets) { _, said -> heard += said }
        gateway.open(DiscordApp.GATEWAY)
        val (old, oldListener) = sockets.made[0]
        oldListener.onOpen(old, opened(old))
        gateway.open("wss://gateway-us-east1-b.discord.gg/?v=10&encoding=json")
        val (new, newListener) = sockets.made[1]
        newListener.onOpen(new, opened(new))
        heard.clear()

        oldListener.onMessage(old, ack)
        oldListener.onClosing(old, 4004, "")
        oldListener.onClosed(old, 4004, "")
        oldListener.onFailure(old, IOException("gone"), null)
        assertEquals(emptyList<Heard>(), heard)
        assertTrue("the socket there is stopped working", gateway.send("still"))
        assertEquals(listOf("still"), new.sent)

        // Its own end is heard once, its close answered with Discord's own code.
        newListener.onClosing(new, 4000, "bye")
        newListener.onClosed(new, 4000, "bye")
        newListener.onFailure(new, IOException("and then"), null)
        assertEquals(listOf(Heard.Closed(4000)), heard)
        assertEquals(4000, new.closedWith)
        assertFalse(gateway.send("after"))
    }

    @Test
    fun `what was heard of a socket counts until another is opened or it is closed`() {
        val sockets = Sockets()
        val numbers = mutableListOf<Pair<Long, Heard>>()
        val gateway = DiscordGateway(sockets) { socket, said -> numbers += socket to said }
        gateway.open(DiscordApp.GATEWAY)
        val (first, firstListener) = sockets.made[0]
        firstListener.onOpen(first, opened(first))
        val one = numbers.single().first
        assertTrue(gateway.isCurrent(one))
        // Its close is the last thing it says, and still counts when it is acted on.
        firstListener.onFailure(first, IOException("gone"), null)
        assertEquals(one to Heard.Closed(null), numbers.last())
        assertTrue(gateway.isCurrent(one))
        gateway.open(DiscordApp.GATEWAY)
        assertFalse("the first socket's words count after a new one was opened", gateway.isCurrent(one))
        val (second, secondListener) = sockets.made[1]
        secondListener.onOpen(second, opened(second))
        val two = numbers.last().first
        assertTrue(two != one && gateway.isCurrent(two))
        gateway.close(4000)
        assertFalse(gateway.isCurrent(two))
    }

    @Test
    fun `a failure is heard as a close without a code`() {
        val sockets = Sockets()
        val heard = mutableListOf<Heard>()
        val gateway = DiscordGateway(sockets) { _, said -> heard += said }
        gateway.open(DiscordApp.GATEWAY)
        val (socket, listener) = sockets.made.single()
        listener.onFailure(socket, IOException("no network"), null)
        assertEquals(listOf(Heard.Closed(null)), heard)
        // What is not a message of the gateway is not heard at all.
        gateway.open(DiscordApp.GATEWAY)
        val (next, nextListener) = sockets.made[1]
        heard.clear()
        nextListener.onMessage(next, "not json")
        assertEquals(emptyList<Heard>(), heard)
    }
}
