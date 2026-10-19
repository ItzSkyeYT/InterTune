/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wearlink

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.security.KeyPair

class LinkTest {

    private val watchHello = Hello(Role.WATCH, 1, 1, "0.13", "Pixel Watch 4")
    private val phoneHello = Hello(Role.PHONE, 1, 1, "0.13", "SM-S938B")

    /** The keys a watch and a phone kept from pairing earlier. */
    private val watchPair = Keys.newPair()
    private val phonePair = Keys.newPair()

    /** Keys as a test hands them to a link: the one phone for a watch, watches by id for a phone. */
    private class Book(
        val one: KeyPairing? = null,
        val byId: List<KeyPairing> = emptyList(),
        override var pairingOpen: Boolean = false,
    ) : KeyBook {
        override fun pairFor(peerKeyId: ByteArray?): KeyPairing? =
            if (peerKeyId == null) one else byId.firstOrNull { it.peerId.contentEquals(peerKeyId) }
    }

    private fun watchBook(pairing: Boolean = false) = Book(one = KeyPairing(watchPair, phonePair.public), pairingOpen = pairing)
    private fun phoneBook(pairing: Boolean = false) = Book(byId = listOf(KeyPairing(phonePair, watchPair.public)), pairingOpen = pairing)

    /** The messages in plain [bytes], read the way the other side would before a session opens. */
    private fun messages(bytes: ByteArray): List<Message> = FrameReader().read(bytes).map { Codec.decode(it) }

    private fun frame(message: Message) = Frames.encode(Codec.encode(message))

    /** What each link has said to its app, in order. */
    private val events = HashMap<Link, MutableList<Link.Event>>()

    private fun Link.heard(): List<Link.Event> = events[this].orEmpty()

    /**
     * Hands [bytes] from [from] to [to], then the answer back, and so on until neither has more to
     * say, as two sides on a stream would.
     */
    private fun shuttle(from: Link, to: Link, bytes: ByteArray) {
        var sender = from
        var receiver = to
        var pending = bytes
        while (pending.isNotEmpty()) {
            val out = receiver.receive(pending)
            events.getOrPut(receiver) { ArrayList() } += out.events
            pending = out.reply
            sender = receiver.also { receiver = sender }
        }
    }

    /** Both Hellos cross, then the conversation runs its course. */
    private fun connect(watch: Link, phone: Link) {
        val toPhone = watch.start()
        val toWatch = phone.start()
        shuttle(watch, phone, toPhone)
        shuttle(phone, watch, toWatch)
    }

    /** A watch and a phone that paired before, with a session open. */
    private fun openPair(): Pair<Link, Link> {
        val watch = Link(watchHello, watchBook())
        val phone = Link(phoneHello, phoneBook())
        connect(watch, phone)
        assertEquals(listOf(Link.Event.Open(1, phoneHello)), watch.heard())
        assertEquals(listOf(Link.Event.Open(1, watchHello)), phone.heard())
        assertTrue(watch.isOpen && phone.isOpen)
        events.clear()
        return watch to phone
    }

    private fun closedWhy(link: Link): Link.Why = (link.heard().last() as Link.Event.Closed).why

    @Test
    fun `a watch and a phone say hello, open a session and talk`() {
        val (watch, phone) = openPair()
        assertEquals(1, watch.version)

        val atPhone = phone.receive(watch.send(GetHome(1)))
        assertEquals(listOf(Link.Event.Received(GetHome(1))), atPhone.events)
        assertEquals(0, atPhone.reply.size)

        val home = Home(1, listOf(Section(Section.Kind.QUICK_PICKS, items = listOf(Item(Ref(Ref.Kind.SONG, "s"), "Glass Harbour")))))
        assertEquals(listOf(Link.Event.Received(home)), watch.receive(phone.send(home)).events)
    }

    @Test
    fun `every frame after the opening is sealed, and its words are not on the wire`() {
        val (watch, phone) = openPair()
        val bytes = watch.send(Search(2, "Glass Harbour"))
        assertEquals(Frames.KIND_SEALED, bytes[4].toInt())
        assertFalse(String(bytes, Charsets.ISO_8859_1).contains("Glass"))
        assertEquals(listOf(Link.Event.Received(Search(2, "Glass Harbour"))), phone.receive(bytes).events)
    }

    @Test
    fun `a request of a type from a newer version is answered with Unsupported`() {
        val (watch, phone) = openPair()
        val newer = watch.forge(Frame(WireWriter().apply { varint(120); int(1, 7) }.toByteArray()))
        val out = phone.receive(newer)
        assertTrue(out.events.isEmpty())
        // The answer is sealed too, and the watch reads it like any other.
        assertEquals(listOf(Link.Event.Received(Unsupported(7, 120))), watch.receive(out.reply).events)
    }

    @Test
    fun `a push of a type from a newer version is dropped quietly`() {
        val (watch, phone) = openPair()
        val out = watch.receive(phone.forge(Frame(WireWriter().apply { varint(121) }.toByteArray())))
        assertTrue(out.events.isEmpty())
        assertEquals(0, out.reply.size)
        assertTrue(watch.isOpen)
    }

    @Test
    fun `a request from the wrong side is answered with Unsupported, an answer from it is dropped`() {
        val (watch, phone) = openPair()
        val control = watch.receive(phone.forge(Control(3, ControlAction.PLAY)))
        assertTrue(control.events.isEmpty())
        assertEquals(listOf(Link.Event.Received(Unsupported(3, Codec.CONTROL))), phone.receive(control.reply).events)

        val home = phone.receive(watch.forge(Home(4, emptyList())))
        assertTrue(home.events.isEmpty())
        assertEquals(0, home.reply.size)
    }

    @Test
    fun `anything before Hello breaks the link`() {
        val phone = Link(phoneHello, phoneBook())
        val out = phone.receive(frame(GetHome(1)))
        assertEquals(1, out.events.size)
        assertTrue((out.events.single() as Link.Event.Closed).why is Link.Why.Broken)
        assertEquals(listOf(Bye(ByeReason.PROTOCOL_ERROR)), messages(out.reply))
        assertFalse(phone.isOpen)
    }

    @Test
    fun `with no version in common both sides know which one to update`() {
        val newerWatch = Hello(Role.WATCH, 2, 2)
        val phone = Link(phoneHello, phoneBook())
        val atPhone = phone.receive(frame(newerWatch))
        assertEquals(listOf(Link.Event.Closed(Link.Why.UpdateNeeded(Role.PHONE))), atPhone.events)
        assertEquals(listOf(Bye(ByeReason.NO_COMMON_VERSION)), messages(atPhone.reply))

        val watch = Link(newerWatch, watchBook())
        assertEquals(listOf(Link.Event.Closed(Link.Why.UpdateNeeded(Role.PHONE))), watch.receive(frame(phoneHello)).events)
    }

    @Test
    fun `a Hello that makes no sense breaks the link`() {
        for (hello in listOf(Hello(Role.WATCH, 1, 1), Hello(Role.UNKNOWN, 1, 1), Hello(Role.PHONE, 0, 1), Hello(Role.PHONE, 3, 2))) {
            val events = Link(watchHello, watchBook()).receive(frame(hello)).events
            assertTrue("$hello", (events.single() as Link.Event.Closed).why is Link.Why.Broken)
        }
    }

    @Test
    fun `a second Hello breaks the link`() {
        val (watch, phone) = openPair()
        val events = watch.receive(phone.forge(phoneHello)).events
        assertTrue((events.single() as Link.Event.Closed).why is Link.Why.Broken)
    }

    @Test
    fun `bytes that are not frames break the link, and the goodbye still reaches the other side`() {
        val (watch, phone) = openPair()
        val out = watch.receive(byteArrayOf(0x7F, 0, 0, 0, 1))
        assertTrue((out.events.single() as Link.Event.Closed).why is Link.Why.Broken)
        assertEquals(listOf(Link.Event.Closed(Link.Why.PeerLeft(ByeReason.PROTOCOL_ERROR))), phone.receive(out.reply).events)
        // Nothing more is read after that.
        assertTrue(watch.receive(phone.forge(Done(1))).events.isEmpty())
    }

    @Test
    fun `a goodbye closes the link, and what came before it in the same read still counts`() {
        val (watch, phone) = openPair()
        val events = watch.receive(phone.forge(Done(2)) + phone.forge(Bye()) + phone.forge(Done(3))).events
        assertEquals(listOf(Link.Event.Received(Done(2)), Link.Event.Closed(Link.Why.PeerLeft(ByeReason.CLOSING))), events)
    }

    @Test
    fun `closing says goodbye once`() {
        val (watch, phone) = openPair()
        val bye = watch.close()
        assertTrue(bye.isNotEmpty())
        assertEquals(0, watch.close().size)
        assertEquals(listOf(Link.Event.Closed(Link.Why.PeerLeft(ByeReason.CLOSING))), phone.receive(bye).events)
    }

    @Test
    fun `a stream that ends between frames ended, one that ends inside a frame broke`() {
        val (watch, _) = openPair()
        assertEquals(listOf(Link.Event.Closed(Link.Why.Ended)), watch.end().events)

        val (cut, phone) = openPair()
        val bytes = phone.send(Done(5))
        cut.receive(bytes, 0, 3)
        assertTrue((cut.end().events.single() as Link.Event.Closed).why is Link.Why.Broken)
    }

    @Test
    fun `nothing is sent before the link is open, nor what the other side or the link itself sends`() {
        val watch = Link(watchHello, watchBook())
        try {
            watch.send(GetHome(1))
            fail("sent before Hello came back")
        } catch (expected: IllegalStateException) {
        }
        val (open, _) = openPair()
        for (refused in listOf(Home(1, emptyList()), Ready, Bye(), PairConfirm(true), Open(ByteArray(8), ByteArray(16)))) {
            try {
                open.send(refused)
                fail("a watch sent $refused")
            } catch (expected: IllegalArgumentException) {
            }
        }
    }

    @Test
    fun `an unsealed frame on an open link breaks it`() {
        val (watch, _) = openPair()
        val out = watch.receive(frame(Done(1)))
        assertTrue((out.events.single() as Link.Event.Closed).why is Link.Why.Broken)
    }

    @Test
    fun `a sealed frame that does not open breaks the link`() {
        val (watch, phone) = openPair()
        val sealed = phone.send(Done(1)).also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }
        assertTrue(closed(watch.receive(sealed)) is Link.Why.Broken)
        // Replayed: the next frame the watch expects is not this one.
        val (again, phoneAgain) = openPair()
        val done = phoneAgain.send(Done(2))
        assertEquals(listOf(Link.Event.Received(Done(2))), again.receive(done).events)
        assertTrue(closed(again.receive(done)) is Link.Why.Broken)
    }

    private fun closed(out: Link.Output): Link.Why = (out.events.single() as Link.Event.Closed).why

    @Test
    fun `a phone that does not know the watch's key refuses it, and does nothing for it`() {
        val stranger = Link(watchHello, Book(one = KeyPairing(Keys.newPair(), phonePair.public)))
        val phone = Link(phoneHello, phoneBook())
        connect(stranger, phone)
        assertEquals(listOf(Link.Event.Closed(Link.Why.NotPaired)), phone.heard())
        assertEquals(listOf(Link.Event.Closed(Link.Why.NotPaired)), stranger.heard())
        assertFalse(phone.isOpen)
    }

    @Test
    fun `a watch whose phone answers under another key closes as not paired`() {
        // The phone knows this watch, but answers with a key the watch never paired with.
        val watch = Link(watchHello, watchBook())
        val phone = Link(phoneHello, Book(byId = listOf(KeyPairing(Keys.newPair(), watchPair.public))))
        connect(watch, phone)
        assertEquals(listOf(Link.Event.Closed(Link.Why.NotPaired)), watch.heard())
        // The phone still hears the plain goodbye, which comes before any sealed frame could.
        assertEquals(listOf(Link.Event.Closed(Link.Why.NotPaired)), phone.heard())
    }

    @Test
    fun `a watch with no keys that is not pairing says so and leaves`() {
        val watch = Link(watchHello, Book())
        val phone = Link(phoneHello, phoneBook())
        connect(watch, phone)
        assertEquals(listOf(Link.Event.Closed(Link.Why.NotPaired)), watch.heard())
        assertEquals(listOf(Link.Event.Closed(Link.Why.NotPaired)), phone.heard())
    }

    /** A watch written out by hand, to send what a real one never would. */
    private inner class HandWatch(val pair: KeyPair = watchPair) {
        val nonce = ByteArray(16) { 42 }
        private var sealer: Sealer? = null

        fun hello(): ByteArray = frame(watchHello)

        fun open(): ByteArray = frame(Open(Keys.id(pair.public.encoded), nonce))

        /** Takes the phone's answer to [open] and makes the session's keys from it. */
        fun heard(reply: ByteArray) {
            val theirs = messages(reply).filterIsInstance<Open>().single()
            val keys = SessionKeys.derive(pair.private, phonePair.public, nonce, theirs.nonce)
            sealer = Sealer(keys.watchToPhone, Seal.WATCH_TO_PHONE)
        }

        fun sealed(message: Message): ByteArray = sealer!!.seal(Codec.encode(message))
    }

    @Test
    fun `the phone takes nothing from the watch before Ready`() {
        val phone = Link(phoneHello, phoneBook())
        val watch = HandWatch()
        val out = phone.receive(watch.hello() + watch.open())
        assertTrue(out.events.isEmpty())
        watch.heard(out.reply)
        // Sealed with the right keys, but not Ready.
        val early = phone.receive(watch.sealed(GetHome(1)))
        assertTrue(closed(early) is Link.Why.Broken)

        // The same watch, done properly: Ready, and then the request is taken.
        val honest = Link(phoneHello, phoneBook())
        val again = HandWatch()
        again.heard(honest.receive(again.hello() + again.open()).reply)
        assertEquals(listOf(Link.Event.Open(1, watchHello)), honest.receive(again.sealed(Ready)).events)
        assertEquals(listOf(Link.Event.Received(GetHome(1))), honest.receive(again.sealed(GetHome(1))).events)
    }

    @Test
    fun `a whole pairing, both yes, and the same connection opens a session`() {
        val watchKeys = Book(pairingOpen = true)
        val phoneKeys = Book(pairingOpen = true)
        val watch = Link(watchHello, watchKeys)
        val phone = Link(phoneHello, phoneKeys)
        connect(watch, phone)
        val onWatch = watch.heard().single() as Link.Event.PairDigits
        val onPhone = phone.heard().single() as Link.Event.PairDigits
        assertEquals(onWatch.digits, onPhone.digits)
        assertEquals(phoneHello, onWatch.peer)
        assertEquals(watchHello, onPhone.peer)
        assertTrue(watch.awaitsConfirmation && phone.awaitsConfirmation)

        // The watch says yes first: nothing is kept until the phone says it too.
        val watchYes = watch.confirmPairing(true)
        assertTrue(watchYes.events.isEmpty())
        shuttle(watch, phone, watchYes.reply)
        assertEquals(1, phone.heard().size)

        val phoneYes = phone.confirmPairing(true)
        val phonePaired = phoneYes.events.single() as Link.Event.Paired
        shuttle(phone, watch, phoneYes.reply)
        val watchPaired = watch.heard()[1] as Link.Event.Paired
        assertArrayEquals(watchPaired.pairing.own.public.encoded, phonePaired.peerKey)
        assertArrayEquals(phonePaired.pairing.own.public.encoded, watchPaired.peerKey)
        assertEquals(Link.Event.Open(1, phoneHello), watch.heard().last())
        assertEquals(Link.Event.Open(1, watchHello), phone.heard().last())
        // Each side knows whom the session is with: the phone tells its watches apart by it.
        assertArrayEquals(watchPaired.pairing.ownId, phone.peerKeyId)
        assertArrayEquals(phonePaired.pairing.ownId, watch.peerKeyId)

        // And the session works like any other.
        assertEquals(listOf(Link.Event.Received(GetHome(9))), phone.receive(watch.send(GetHome(9))).events)

        // The keys kept open the next session on a new connection.
        val nextWatch = Link(watchHello, Book(one = watchPaired.pairing))
        val nextPhone = Link(phoneHello, Book(byId = listOf(phonePaired.pairing)))
        events.clear()
        connect(nextWatch, nextPhone)
        assertEquals(listOf(Link.Event.Open(1, phoneHello)), nextWatch.heard())
    }

    @Test
    fun `a no from either side keeps nothing`() {
        for (refuser in listOf("watch", "phone")) {
            events.clear()
            val watch = Link(watchHello, Book(pairingOpen = true))
            val phone = Link(phoneHello, Book(pairingOpen = true))
            connect(watch, phone)
            // The other side has already said yes.
            val (no, yes) = if (refuser == "watch") watch to phone else phone to watch
            shuttle(yes, no, yes.confirmPairing(true).reply)
            val out = no.confirmPairing(false)
            assertEquals(listOf(Link.Event.Closed(Link.Why.PairingRefused)), out.events)
            shuttle(no, yes, out.reply)
            assertEquals(Link.Event.Closed(Link.Why.PairingRefused), yes.heard().last())
            for (link in listOf(watch, phone)) {
                assertTrue(link.heard().none { it is Link.Event.Paired })
                assertTrue(link.isClosed)
            }
        }
    }

    @Test
    fun `a phone that is not pairing refuses a watch that is`() {
        val watch = Link(watchHello, Book(pairingOpen = true))
        val phone = Link(phoneHello, phoneBook(pairing = false))
        connect(watch, phone)
        assertEquals(listOf(Link.Event.Closed(Link.Why.NotPaired)), phone.heard())
        assertEquals(listOf(Link.Event.Closed(Link.Why.NotPaired)), watch.heard())
    }

    @Test
    fun `a watch that reveals another key than it promised breaks the pairing`() {
        val phone = Link(phoneHello, Book(pairingOpen = true))
        val promised = Keys.newPair().public.encoded
        val nonce = ByteArray(16) { 7 }
        val out = phone.receive(frame(watchHello) + frame(PairStart(Pairing.commitment(promised, nonce))))
        assertTrue(messages(out.reply).single() is PairKey)
        val revealed = phone.receive(frame(PairReveal(Keys.newPair().public.encoded, nonce)))
        assertTrue(closed(revealed) is Link.Why.Broken)
        assertTrue(revealed.events.none { it is Link.Event.PairDigits })
    }

    @Test
    fun `a pairing through a stranger in the middle shows different digits on the two screens`() {
        // The stranger is a phone to the watch and a watch to the phone, and passes nothing on.
        val watch = Link(watchHello, Book(pairingOpen = true))
        val phone = Link(phoneHello, Book(pairingOpen = true))
        val strangerAsPhone = Link(phoneHello, Book(pairingOpen = true))
        val strangerAsWatch = Link(watchHello, Book(pairingOpen = true))
        connect(watch, strangerAsPhone)
        connect(strangerAsWatch, phone)
        val onWatch = (watch.heard().single() as Link.Event.PairDigits).digits
        val onPhone = (phone.heard().single() as Link.Event.PairDigits).digits
        // Fresh keys on all four: the two match by chance once in a million pairings.
        assertNotEquals(onWatch, onPhone)
    }

    @Test
    fun `a pairing message on an open link breaks it`() {
        val (watch, phone) = openPair()
        assertTrue(closed(phone.receive(watch.forge(PairStart(ByteArray(32))))) is Link.Why.Broken)
    }
}
