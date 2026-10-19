/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wearlink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class LinkTest {

    private val watchHello = Hello(Role.WATCH, 1, 1, "0.13", "Pixel Watch 4")
    private val phoneHello = Hello(Role.PHONE, 1, 1, "0.13", "SM-S938B")

    /** The messages in [bytes], read the way the other side would. */
    private fun messages(bytes: ByteArray): List<Message> = FrameReader().read(bytes).map { Codec.decode(it) }

    private fun frame(message: Message) = Frames.encode(Codec.encode(message))

    /** A watch and a phone that have exchanged Hellos. */
    private fun openPair(): Pair<Link, Link> {
        val watch = Link(watchHello)
        val phone = Link(phoneHello)
        val toPhone = watch.start()
        val toWatch = phone.start()
        assertEquals(listOf(Link.Event.Open(1, watchHello)), phone.receive(toPhone).events)
        assertEquals(listOf(Link.Event.Open(1, phoneHello)), watch.receive(toWatch).events)
        assertTrue(watch.isOpen && phone.isOpen)
        return watch to phone
    }

    @Test
    fun `a watch and a phone say hello and then talk`() {
        val (watch, phone) = openPair()
        assertEquals(1, watch.version)

        val atPhone = phone.receive(watch.send(GetHome(1)))
        assertEquals(listOf(Link.Event.Received(GetHome(1))), atPhone.events)
        assertEquals(0, atPhone.reply.size)

        val home = Home(1, listOf(Section(Section.Kind.QUICK_PICKS, items = listOf(Item(Ref(Ref.Kind.SONG, "s"), "Glass Harbour")))))
        assertEquals(listOf(Link.Event.Received(home)), watch.receive(phone.send(home)).events)
    }

    @Test
    fun `a request of a type from a newer version is answered with Unsupported`() {
        val (watch, phone) = openPair()
        val newer = Frames.encode(Frame(WireWriter().apply { varint(120); int(1, 7) }.toByteArray()))
        val out = phone.receive(newer)
        assertTrue(out.events.isEmpty())
        assertEquals(listOf(Unsupported(7, 120)), messages(out.reply))
        // And the watch, reading the answer, gets it like any other.
        assertEquals(listOf(Link.Event.Received(Unsupported(7, 120))), watch.receive(out.reply).events)
    }

    @Test
    fun `a push of a type from a newer version is dropped quietly`() {
        val (watch, _) = openPair()
        val out = watch.receive(Frames.encode(Frame(WireWriter().apply { varint(121) }.toByteArray())))
        assertTrue(out.events.isEmpty())
        assertEquals(0, out.reply.size)
        assertTrue(watch.isOpen)
    }

    @Test
    fun `a request from the wrong side is answered with Unsupported, an answer from it is dropped`() {
        val (watch, phone) = openPair()
        val control = watch.receive(frame(Control(3, ControlAction.PLAY)))
        assertTrue(control.events.isEmpty())
        assertEquals(listOf(Unsupported(3, Codec.CONTROL)), messages(control.reply))

        val home = phone.receive(frame(Home(4, emptyList())))
        assertTrue(home.events.isEmpty())
        assertEquals(0, home.reply.size)
    }

    @Test
    fun `anything before Hello breaks the link`() {
        val phone = Link(phoneHello)
        val out = phone.receive(frame(GetHome(1)))
        assertEquals(1, out.events.size)
        assertTrue((out.events.single() as Link.Event.Closed).why is Link.Why.Broken)
        assertEquals(listOf(Bye(ByeReason.PROTOCOL_ERROR)), messages(out.reply))
        assertFalse(phone.isOpen)
    }

    @Test
    fun `with no version in common both sides know which one to update`() {
        val newerWatch = Hello(Role.WATCH, 2, 2)
        val phone = Link(phoneHello)
        val atPhone = phone.receive(frame(newerWatch))
        assertEquals(listOf(Link.Event.Closed(Link.Why.UpdateNeeded(Role.PHONE))), atPhone.events)
        assertEquals(listOf(Bye(ByeReason.NO_COMMON_VERSION)), messages(atPhone.reply))

        val watch = Link(newerWatch)
        assertEquals(listOf(Link.Event.Closed(Link.Why.UpdateNeeded(Role.PHONE))), watch.receive(frame(phoneHello)).events)
    }

    @Test
    fun `a Hello that makes no sense breaks the link`() {
        for (hello in listOf(Hello(Role.WATCH, 1, 1), Hello(Role.UNKNOWN, 1, 1), Hello(Role.PHONE, 0, 1), Hello(Role.PHONE, 3, 2))) {
            val events = Link(watchHello).receive(frame(hello)).events
            assertTrue("$hello", (events.single() as Link.Event.Closed).why is Link.Why.Broken)
        }
    }

    @Test
    fun `a second Hello breaks the link`() {
        val (watch, _) = openPair()
        val events = watch.receive(frame(phoneHello)).events
        assertTrue((events.single() as Link.Event.Closed).why is Link.Why.Broken)
    }

    @Test
    fun `bytes that are not frames break the link`() {
        val (watch, _) = openPair()
        val out = watch.receive(byteArrayOf(0x7F, 0, 0, 0, 1))
        assertTrue((out.events.single() as Link.Event.Closed).why is Link.Why.Broken)
        assertEquals(listOf(Bye(ByeReason.PROTOCOL_ERROR)), messages(out.reply))
        // Nothing more is read after that.
        assertTrue(watch.receive(frame(Done(1))).events.isEmpty())
    }

    @Test
    fun `a goodbye closes the link, and what came before it in the same read still counts`() {
        val (watch, _) = openPair()
        val events = watch.receive(frame(Done(2)) + frame(Bye()) + frame(Done(3))).events
        assertEquals(listOf(Link.Event.Received(Done(2)), Link.Event.Closed(Link.Why.PeerLeft(ByeReason.CLOSING))), events)
    }

    @Test
    fun `closing says goodbye once`() {
        val (watch, phone) = openPair()
        val bye = watch.close()
        assertEquals(listOf(Bye(ByeReason.CLOSING)), messages(bye))
        assertEquals(0, watch.close().size)
        assertEquals(listOf(Link.Event.Closed(Link.Why.PeerLeft(ByeReason.CLOSING))), phone.receive(bye).events)
    }

    @Test
    fun `a stream that ends between frames ended, one that ends inside a frame broke`() {
        val (watch, _) = openPair()
        assertEquals(listOf(Link.Event.Closed(Link.Why.Ended)), watch.end().events)

        val (cut, _) = openPair()
        val bytes = frame(Done(5))
        cut.receive(bytes, 0, 3)
        assertTrue((cut.end().events.single() as Link.Event.Closed).why is Link.Why.Broken)
    }

    @Test
    fun `nothing is sent before the link is open, nor what the other side sends`() {
        val watch = Link(watchHello)
        try {
            watch.send(GetHome(1))
            fail("sent before Hello came back")
        } catch (expected: IllegalStateException) {
        }
        val (open, _) = openPair()
        try {
            open.send(Home(1, emptyList()))
            fail("a watch sent the phone's Home")
        } catch (expected: IllegalArgumentException) {
        }
    }
}
