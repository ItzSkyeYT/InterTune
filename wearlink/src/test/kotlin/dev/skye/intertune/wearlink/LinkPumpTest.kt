/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wearlink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Two pumps on streams joined to each other, each reading on a thread of its own, as the phone and
 * the watch will over Bluetooth: pairing included, with the handshake, the sealing and the
 * goodbyes all going through the real code.
 */
class LinkPumpTest {

    /** One direction of a socket: what is written comes out of [read], in pieces as it pleases. */
    private class Pipe {
        private val lock = Object()
        private val pending = ArrayDeque<Byte>()
        private var closed = false

        fun write(bytes: ByteArray) = synchronized(lock) {
            if (closed) throw IOException("the pipe is closed")
            bytes.forEach { pending.addLast(it) }
            lock.notifyAll()
        }

        fun read(buffer: ByteArray): Int = synchronized(lock) {
            while (pending.isEmpty() && !closed) lock.wait()
            if (pending.isEmpty()) return -1
            // Never more than a little at a time, so frames arrive cut up as a real stream cuts them.
            val count = minOf(buffer.size, pending.size, 700)
            repeat(count) { buffer[it] = pending.removeFirst() }
            count
        }

        fun close() = synchronized(lock) {
            closed = true
            lock.notifyAll()
        }
    }

    /** One end of a socket made of two pipes; closing it closes both directions, as a socket does. */
    private class End(val incoming: Pipe, val outgoing: Pipe) : Transport {
        override fun read(buffer: ByteArray): Int = incoming.read(buffer)
        override fun write(bytes: ByteArray) = outgoing.write(bytes)
        override fun close() {
            incoming.close()
            outgoing.close()
        }
    }

    private class Book(var one: KeyPairing? = null, var byId: List<KeyPairing> = emptyList(), override var pairingOpen: Boolean = false) : KeyBook {
        override fun pairFor(peerKeyId: ByteArray?): KeyPairing? =
            if (peerKeyId == null) one else byId.firstOrNull { it.peerId.contentEquals(peerKeyId) }
    }

    private val watchHello = Hello(Role.WATCH, 1, 1, "0.13", "Pixel Watch 4")
    private val phoneHello = Hello(Role.PHONE, 1, 1, "0.13", "SM-S938B")

    /** A pump on a thread, and everything it told its app. */
    private class Side(link: Link, transport: Transport) {
        val events = LinkedBlockingQueue<Link.Event>()
        val pump = LinkPump(link, transport) { events.put(it) }
        val done = CountDownLatch(1)
        val reader = thread(name = "pump", isDaemon = true) {
            pump.run()
            done.countDown()
        }

        fun next(): Link.Event = events.poll(10, TimeUnit.SECONDS) ?: throw AssertionError("nothing heard in 10 s")

        fun <T : Link.Event> next(type: Class<T>): T {
            val event = next()
            assertTrue("expected a ${type.simpleName}, heard $event", type.isInstance(event))
            return type.cast(event)
        }
    }

    private fun connect(watchKeys: KeyBook, phoneKeys: KeyBook): Pair<Side, Side> {
        val toPhone = Pipe()
        val toWatch = Pipe()
        val phone = Side(Link(phoneHello, phoneKeys), End(toPhone, toWatch))
        val watch = Side(Link(watchHello, watchKeys), End(toWatch, toPhone))
        return watch to phone
    }

    private fun pairedBooks(): Pair<Book, Book> {
        val watchPair = Keys.newPair()
        val phonePair = Keys.newPair()
        return Book(one = KeyPairing(watchPair, phonePair.public)) to Book(byId = listOf(KeyPairing(phonePair, watchPair.public)))
    }

    @Test
    fun `a thousand messages each way arrive whole and in order`() {
        val (watchKeys, phoneKeys) = pairedBooks()
        val (watch, phone) = connect(watchKeys, phoneKeys)
        watch.next(Link.Event.Open::class.java)
        phone.next(Link.Event.Open::class.java)

        val fromWatch = thread(isDaemon = true) {
            for (i in 1..1000) assertTrue(watch.pump.send(Search(i, "song number $i")))
        }
        val fromPhone = thread(isDaemon = true) {
            for (i in 1..1000) assertTrue(phone.pump.send(Art(i, "song/$i", 64, ByteArray(i % 300) { it.toByte() })))
        }
        for (i in 1..1000) assertEquals(Link.Event.Received(Search(i, "song number $i")), phone.next())
        for (i in 1..1000) assertEquals(Link.Event.Received(Art(i, "song/$i", 64, ByteArray(i % 300) { it.toByte() })), watch.next())
        fromWatch.join()
        fromPhone.join()

        watch.pump.close()
        assertEquals(Link.Event.Closed(Link.Why.ClosedHere(ByeReason.CLOSING)), watch.next())
        assertEquals(Link.Event.Closed(Link.Why.PeerLeft(ByeReason.CLOSING)), phone.next())
        assertTrue(watch.done.await(5, TimeUnit.SECONDS) && phone.done.await(5, TimeUnit.SECONDS))
    }

    @Test
    fun `a stream cut off ends the other side's link as ended, told once`() {
        val (watchKeys, phoneKeys) = pairedBooks()
        val toPhone = Pipe()
        val toWatch = Pipe()
        val phone = Side(Link(phoneHello, phoneKeys), End(toPhone, toWatch))
        val watch = Side(Link(watchHello, watchKeys), End(toWatch, toPhone))
        watch.next(Link.Event.Open::class.java)
        phone.next(Link.Event.Open::class.java)
        // Out of range: the bytes stop with no goodbye.
        toPhone.close()
        assertEquals(Link.Event.Closed(Link.Why.Ended), phone.next())
        assertTrue(phone.done.await(5, TimeUnit.SECONDS))
        assertTrue(phone.events.isEmpty())
        assertTrue(!phone.pump.send(GetHome(1)))
    }

    @Test
    fun `a pairing over the pumps, both yes, then a session on the same connection`() {
        val (watch, phone) = connect(Book(pairingOpen = true), Book(pairingOpen = true))
        val onWatch = watch.next(Link.Event.PairDigits::class.java)
        val onPhone = phone.next(Link.Event.PairDigits::class.java)
        assertEquals(onWatch.digits, onPhone.digits)
        phone.pump.confirmPairing(true)
        watch.pump.confirmPairing(true)
        watch.next(Link.Event.Paired::class.java)
        phone.next(Link.Event.Paired::class.java)
        watch.next(Link.Event.Open::class.java)
        phone.next(Link.Event.Open::class.java)
        assertTrue(watch.pump.send(GetHome(1)))
        assertEquals(Link.Event.Received(GetHome(1)), phone.next())
        phone.pump.close(ByeReason.CLOSING)
        assertEquals(Link.Event.Closed(Link.Why.PeerLeft(ByeReason.CLOSING)), watch.next())
    }

    @Test
    fun `a no ends both sides as refused`() {
        val (watch, phone) = connect(Book(pairingOpen = true), Book(pairingOpen = true))
        watch.next(Link.Event.PairDigits::class.java)
        phone.next(Link.Event.PairDigits::class.java)
        watch.pump.confirmPairing(false)
        assertEquals(Link.Event.Closed(Link.Why.PairingRefused), watch.next())
        assertEquals(Link.Event.Closed(Link.Why.PairingRefused), phone.next())
        assertTrue(watch.done.await(5, TimeUnit.SECONDS) && phone.done.await(5, TimeUnit.SECONDS))
    }
}
