/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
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
import java.io.File
import java.io.IOException
import java.util.Collections

/**
 * Leaving a room closed the relays already connected, but one still connecting was not among them: it opened a moment
 * later, asked for the room, and stayed open with nothing to end it, receiving the room's every word and showing the
 * relay this phone. And the reconnects waiting were kept in a plain list, filled from OkHttp's threads and emptied on
 * the main one, one more for every drop as long as the room lasted (review of 0.13, 18 Nov 2026).
 */
class RelayPoolTest {

    private class FakeSocket(private val request: Request) : WebSocket {
        val sent = mutableListOf<String>()
        var closed = false
        override fun request() = request
        override fun queueSize() = 0L
        override fun send(text: String): Boolean {
            if (closed) return false
            sent += text
            return true
        }
        override fun send(bytes: ByteString) = false
        override fun close(code: Int, reason: String?): Boolean = !closed.also { closed = true }
        override fun cancel() {
            closed = true
        }
    }

    /** Every connection the pool asks for, in order, with the listener OkHttp would call. */
    private class Relays : WebSocket.Factory {
        val made = mutableListOf<Pair<FakeSocket, WebSocketListener>>()
        override fun newWebSocket(request: Request, listener: WebSocketListener): WebSocket =
            FakeSocket(request).also { made += it to listener }
    }

    private fun opened(socket: FakeSocket) =
        Response.Builder().request(socket.request()).protocol(Protocol.HTTP_1_1).code(101).message("Switching Protocols").build()

    private val event = NostrEvent.signed(Secp256k1.newSecretKey(), TogetherMessage.KIND, listOf(listOf("t", "tag")), "sealed")

    @Test
    fun `a relay that opens after the room stopped is closed, not kept`() {
        val relays = Relays()
        val job = SupervisorJob()
        val pool = RelayPool(listOf("wss://one.example", "wss://two.example"), buildJsonObject {}, relays, CoroutineScope(job + Dispatchers.Default))
        pool.start()
        assertEquals(2, relays.made.size)
        val (first, firstListener) = relays.made[0]
        firstListener.onOpen(first, opened(first))
        assertEquals(1, pool.connected.value)
        assertTrue(first.sent.single().startsWith("[\"REQ\""))
        // the room stops while the second relay is still connecting
        pool.stop()
        assertTrue(first.closed)
        val (late, lateListener) = relays.made[1]
        lateListener.onOpen(late, opened(late))
        assertTrue("a relay that opened after the stop is left open", late.closed)
        assertEquals("it asked the relay for the room", emptyList<String>(), late.sent)
        assertEquals(0, pool.connected.value)
        assertEquals(0, pool.publish(event))
        job.cancel()
    }

    @Test
    fun `a dropped relay has one reconnect waiting, and the stop ends it`() {
        val relays = Relays()
        val job = SupervisorJob()
        val pool = RelayPool(listOf("wss://one.example"), buildJsonObject {}, relays, CoroutineScope(job + Dispatchers.Default))
        pool.start()
        val (socket, listener) = relays.made.single()
        listener.onOpen(socket, opened(socket))
        // however often it is reported lost, one reconnect waits for it
        repeat(3) { listener.onFailure(socket, IOException("gone"), null) }
        assertEquals(0, pool.connected.value)
        assertEquals(1, job.children.count { it.isActive })
        pool.stop()
        assertEquals("the stop left a reconnect waiting", 0, job.children.count { it.isActive })
        Thread.sleep(1_300)  // past the first reconnect's second
        assertEquals("a relay was asked again after the stop", 1, relays.made.size)
        job.cancel()
    }

    @Test
    fun `only events their author signed are taken, each once`() {
        val relays = Relays()
        val job = SupervisorJob()
        val scope = CoroutineScope(job + Dispatchers.Unconfined)
        val pool = RelayPool(listOf("wss://one.example"), buildJsonObject {}, relays, scope)
        val got = Collections.synchronizedList(mutableListOf<NostrEvent>())
        scope.launch(start = CoroutineStart.UNDISPATCHED) { pool.events.collect { got += it.event } }
        pool.start()
        val (socket, listener) = relays.made.single()
        listener.onOpen(socket, opened(socket))
        fun relayed(e: NostrEvent) = listener.onMessage(socket, buildJsonArray { add(JsonPrimitive("EVENT")); add(JsonPrimitive("room")); add(e.toJson()) }.toString())

        val word = NostrEvent.signed(Secp256k1.newSecretKey(), TogetherMessage.KIND, listOf(listOf("t", "tag")), "sealed")
        // a relay's forgeries: the same id over other content, a new time with the id made again but the old signature,
        // and the word passed off as someone else's
        val forgedSameId = word.copy(content = "other")
        val later = word.createdAt + 60
        val newId = Secp256k1.sha256(NostrEvent.serialize(word.pubkey, later, word.kind, word.tags, word.content).toByteArray()).toHex()
        val replayed = word.copy(id = newId, createdAt = later)
        val other = Secp256k1.publicKey(Secp256k1.newSecretKey()).toHex()
        val otherKey = word.copy(
            pubkey = other,
            id = Secp256k1.sha256(NostrEvent.serialize(other, word.createdAt, word.kind, word.tags, word.content).toByteArray()).toHex(),
        )
        for (forged in listOf(forgedSameId, replayed, otherKey)) relayed(forged)
        assertEquals("a forged event was taken", emptyList<NostrEvent>(), got.toList())
        // the real one still comes through after a forgery under its id, and once however many relays pass it on
        relayed(word)
        relayed(word)
        assertEquals(listOf(word), got.toList())
        pool.stop()
        job.cancel()
    }

    @Test
    fun `the reconnects are kept where OkHttp's threads and the main one can both reach them`() {
        val nostr = File("src/main/java/com/dd3boh/outertune/together/Nostr.kt").readText()
        assertTrue("private val retries = ConcurrentHashMap<String, Job>()" in nostr)
        assertTrue("retries.put(url, scope.launch {" in nostr)
        assertFalse("retries +=" in nostr)
        assertFalse("mutableListOf<Job>()" in nostr)
    }

    @Test
    fun `what a relay kept is history until it says EOSE, and what comes after is live`() {
        // 21 Nov 2026, his two phones: a guest joined just after the host closed the room, a relay handed it the host's
        // last words it had kept, and the guest took them for a live room. What comes before a relay's EOSE is history.
        val relays = Relays()
        val job = SupervisorJob()
        val scope = CoroutineScope(job + Dispatchers.Unconfined)
        var now = 1_000L
        val pool = RelayPool(listOf("wss://one.example", "wss://two.example"), buildJsonObject {}, relays, scope, clock = { now })
        val got = Collections.synchronizedList(mutableListOf<Incoming>())
        scope.launch(start = CoroutineStart.UNDISPATCHED) { pool.events.collect { got += it } }
        pool.start()
        val (one, oneListener) = relays.made[0]
        val (two, twoListener) = relays.made[1]
        oneListener.onOpen(one, opened(one))
        twoListener.onOpen(two, opened(two))
        fun word() = NostrEvent.signed(Secp256k1.newSecretKey(), TogetherMessage.KIND, listOf(listOf("t", "tag")), "sealed")
        fun relayed(listener: okhttp3.WebSocketListener, socket: FakeSocket, e: NostrEvent) =
            listener.onMessage(socket, buildJsonArray { add(JsonPrimitive("EVENT")); add(JsonPrimitive("room")); add(e.toJson()) }.toString())

        val kept = word()
        relayed(oneListener, one, kept)
        oneListener.onMessage(one, """["EOSE","room"]""")
        val live = word()
        relayed(oneListener, one, live)
        assertEquals(listOf(kept.id to false, live.id to true), got.map { it.event.id to it.live })

        // A relay that never says EOSE is taken as caught up a while after it was asked.
        got.clear()
        val early = word()
        relayed(twoListener, two, early)
        now += RelayPool.CAUGHT_UP_MS
        val late = word()
        relayed(twoListener, two, late)
        assertEquals(listOf(early.id to false, late.id to true), got.map { it.event.id to it.live })

        pool.stop()
        job.cancel()
    }

    @Test
    fun `this phone's own words handed back are dropped unread, those from before it came too`() {
        // 15 Dec 2026: five relays of seven handed the one in control its own beat back, half its download, each read,
        // its id hashed and passed over. And a phone back in its room with the same key (RoomMemory) took its own words
        // from before as anyone's: they were valid, and not among the ones this pool sent.
        val secret = Secp256k1.newSecretKey()
        val me = Secp256k1.publicKey(secret).toHex()
        val relays = Relays()
        val job = SupervisorJob()
        val scope = CoroutineScope(job + Dispatchers.Unconfined)
        val pool = RelayPool(listOf("wss://one.example", "wss://two.example", "wss://three.example"), buildJsonObject {}, relays, scope, own = me)
        val got = Collections.synchronizedList(mutableListOf<NostrEvent>())
        scope.launch(start = CoroutineStart.UNDISPATCHED) { pool.events.collect { got += it.event } }
        pool.start()
        relays.made.forEach { (socket, listener) -> listener.onOpen(socket, opened(socket)); listener.onMessage(socket, """["EOSE","room"]""") }
        fun relayed(at: Int, e: NostrEvent) = relays.made[at].let { (socket, listener) ->
            listener.onMessage(socket, buildJsonArray { add(JsonPrimitive("EVENT")); add(JsonPrimitive("room")); add(e.toJson()) }.toString())
        }
        val mine = NostrEvent.signed(secret, TogetherMessage.KIND, listOf(listOf("t", "tag")), "sealed")
        pool.publish(mine)
        relayed(1, mine)
        val before = NostrEvent.signed(secret, TogetherMessage.KIND, listOf(listOf("t", "tag")), "said before", createdAt = mine.createdAt - 600)
        relayed(2, before)
        assertEquals("this phone's own word was taken", emptyList<NostrEvent>(), got.toList())
        val theirs = NostrEvent.signed(Secp256k1.newSecretKey(), TogetherMessage.KIND, listOf(listOf("t", "tag")), "sealed")
        relayed(0, theirs)
        assertEquals(listOf(theirs), got.toList())
        // Handing a phone its own words back shows a relay passes words on: before anyone is heard there, the beat goes
        // there first. Here someone is heard through the first: that one, then those that hand words back.
        val beat = NostrEvent.signed(secret, TogetherMessage.KIND, listOf(listOf("t", "tag")), "beat")
        assertEquals(2, pool.publish(beat, most = 2))
        val beatSentTo = relays.made.map { (socket, _) -> socket.sent.any { beat.id in it } }
        assertEquals(listOf(true, true, false), beatSentTo)
        pool.stop()
        job.cancel()
    }

    @Test
    fun `the beat goes to three relays, those that bring the others' words, and every other word to all`() {
        var now = 0L
        val relays = Relays()
        val job = SupervisorJob()
        val scope = CoroutineScope(job + Dispatchers.Unconfined)
        val urls = (1..5).map { "wss://r$it.example" }
        val pool = RelayPool(urls, buildJsonObject {}, relays, scope, clock = { now }, own = Secp256k1.publicKey(Secp256k1.newSecretKey()).toHex())
        pool.start()
        relays.made.forEach { (socket, listener) -> listener.onOpen(socket, opened(socket)); listener.onMessage(socket, """["EOSE","room"]""") }
        // Ana's word comes through the fourth and the fifth relays only.
        val ana = NostrEvent.signed(Secp256k1.newSecretKey(), TogetherMessage.KIND, listOf(listOf("t", "tag")), "here")
        for (at in listOf(3, 4)) relays.made[at].let { (socket, listener) ->
            listener.onMessage(socket, buildJsonArray { add(JsonPrimitive("EVENT")); add(JsonPrimitive("room")); add(ana.toJson()) }.toString())
        }
        fun sentTo(e: NostrEvent) = relays.made.mapIndexedNotNull { i, (socket, _) -> i.takeIf { socket.sent.any { e.id in it } } }
        val beat = event.copy(id = "1".repeat(64))
        assertEquals(3, pool.publish(beat, most = BeatRelays.MOST))
        assertEquals(listOf(0, 3, 4), sentTo(beat))
        val word = event.copy(id = "2".repeat(64))
        assertEquals(5, pool.publish(word))
        assertEquals(listOf(0, 1, 2, 3, 4), sentTo(word))
        // Half a minute without a word of Ana's: the first three again.
        now += BeatRelays.CARRIES_MS + 1
        val later = event.copy(id = "3".repeat(64))
        pool.publish(later, most = BeatRelays.MOST)
        assertEquals(listOf(0, 1, 2), sentTo(later))
        pool.stop()
        job.cancel()
    }

    @Test
    fun `a relay that had stayed up starts its waits again from a second when it drops`() {
        // The waits: a second, doubling, half a minute at most.
        assertEquals(listOf(1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 30_000L, 30_000L), (0..6).map(RelayRetry::waitMs))
        // A connection that never opened, or opened a moment before, keeps its count.
        assertEquals(5, RelayRetry.attemptAfter(5, openedAt = null, now = 100_000L))
        assertEquals(5, RelayRetry.attemptAfter(5, openedAt = 90_000L, now = 100_000L))
        // One that stayed up a while counts as a first try again.
        assertEquals(0, RelayRetry.attemptAfter(5, openedAt = 60_000L, now = 100_000L))
    }

    @Test
    fun `after a failed try a relay that then stayed up is asked again within a second of its next drop`() {
        var now = 0L
        val relays = Relays()
        val job = SupervisorJob()
        val pool = RelayPool(listOf("wss://one.example"), buildJsonObject {}, relays, CoroutineScope(job + Dispatchers.Default), clock = { now })
        pool.start()
        // The first try fails before it opens: the next one waits a second.
        val (first, firstListener) = relays.made.single()
        firstListener.onFailure(first, IOException("no network"), null)
        Thread.sleep(1_600)
        assertEquals(2, relays.made.size)
        // That one opens and stays up a minute, then drops: asked again after a second, not after the two its count says.
        val (second, secondListener) = relays.made[1]
        secondListener.onOpen(second, opened(second))
        now += 60_000L
        secondListener.onFailure(second, IOException("gone"), null)
        Thread.sleep(1_600)
        assertEquals("a relay that had stayed up waited as after a failed try", 3, relays.made.size)
        pool.stop()
        job.cancel()
    }
}
