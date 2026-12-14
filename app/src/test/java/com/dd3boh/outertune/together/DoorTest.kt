/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

import com.dd3boh.outertune.discord.PresencePlan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/** Asking to listen together from a Discord profile (Unreleased.LISTEN_REQUESTS): both phones over a relay, the link, the words, the rules. */
class DoorTest {
    /** A relay in this process: what one phone publishes goes to every phone that asked for its tag, as a real one does. */
    private class PretendRelay : WebSocket.Factory {
        private val thread = Executors.newSingleThreadExecutor { Thread(it).apply { isDaemon = true } }

        private inner class Phone(private val request: Request, private val listener: WebSocketListener) : WebSocket {
            @Volatile var tag: String? = null
            @Volatile var authors: Set<String>? = null
            @Volatile var open = true
            fun tell(text: String) = thread.execute { if (open) listener.onMessage(this, text) }

            override fun send(text: String): Boolean {
                val said = Json.parseToJsonElement(text).jsonArray
                when (said[0].jsonPrimitive.content) {
                    "REQ" -> {
                        tag = said[2].jsonObject.getValue("#t").jsonArray.single().jsonPrimitive.content
                        authors = said[2].jsonObject["authors"]?.jsonArray?.map { it.jsonPrimitive.content }?.toSet()
                        tell("""["EOSE","room"]""")
                    }
                    "EVENT" -> {
                        val event = said[1].jsonObject
                        published += event
                        val about = event.getValue("tags").jsonArray.map { it.jsonArray }.first { it[0].jsonPrimitive.content == "t" }[1].jsonPrimitive.content
                        val by = event.getValue("pubkey").jsonPrimitive.content
                        phones.filter { it !== this && it.tag == about && it.authors?.contains(by) != false }.forEach { it.tell("""["EVENT","room",$event]""") }
                    }
                }
                return open
            }

            override fun send(bytes: ByteString) = false
            override fun close(code: Int, reason: String?): Boolean {
                open = false
                return true
            }
            override fun cancel() { open = false }
            override fun queueSize() = 0L
            override fun request() = request
            fun opened() = thread.execute {
                listener.onOpen(this, Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(101).message("Switching Protocols").build())
            }
        }

        private val phones = CopyOnWriteArrayList<Phone>()
        val published = CopyOnWriteArrayList<JsonObject>()

        /** Whose words the phone that waits under [tag] asked for. */
        fun authorsAt(tag: String): Set<String>? = phones.last { it.tag == tag }.authors
        override fun newWebSocket(request: Request, listener: WebSocketListener): WebSocket = Phone(request, listener).also { phones += it; it.opened() }
    }

    private val main = Executors.newSingleThreadExecutor { Thread(it).apply { isDaemon = true } }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + main)
    private val relays = listOf("wss://one.example")
    private val relay = PretendRelay()
    private val secret = Secp256k1.newSecretKey()
    private val door = Door.of(secret)

    /** Who shows on the asked phone. */
    private val showing = MutableStateFlow<List<DoorDesk.Request>>(emptyList())

    @After
    fun end() = scope.cancel()

    private suspend fun asked(): DoorLine = withContext(main) { DoorLine(secret, door, relays, relay, scope) { showing.value = it }.also { it.start() } }

    private suspend fun ask(name: String, via: String? = null, to: Door = door, over: List<String> = relays, hurry: Int = 1): DoorAsk =
        withContext(main) { DoorAsk(to, name, via, over, relay, scope, clock = { System.nanoTime() / 1_000_000 * hurry }).also { it.start() } }

    private suspend fun DoorAsk.until(reached: (DoorAsk.State) -> Boolean): DoorAsk.State = withTimeout(20_000) { state.first(reached) }
    private suspend fun shows(): DoorDesk.Request = withTimeout(10_000) { showing.first { it.isNotEmpty() } }.first()

    @Test
    fun `a friend asks, the person is shown who, and Let in hands over the room's code`() = runBlocking {
        val line = asked()
        val friend = ask("Alexandra", via = "Bonaventure")
        friend.until { it == DoorAsk.State.Rings }
        val request = shows()
        assertEquals("Alexandra" to "Bonaventure", request.name to request.via)
        val room = RoomCode.generate()
        assertTrue(withContext(main) { line.answer(request, DoorWord.LetIn(room)) })
        assertEquals(room, (friend.until { it is DoorAsk.State.LetIn } as DoorAsk.State.LetIn).room)
        assertEquals("the request is over", emptyList<DoorDesk.Request>(), showing.value)
        assertFalse("and can't be answered twice", withContext(main) { line.answer(request, DoorWord.NotNow) })
        // Nothing of it can be read on the way: no name, nobody's door, no room.
        assertTrue(relay.published.size >= 3)
        for (event in relay.published) for (word in listOf("Alexandra", "Bonaventure", room.raw)) assertFalse(word, word in event.toString())
    }

    @Test
    fun `whoever else has the link reads neither the request nor the answer, and can't let anyone in`() = runBlocking {
        val line = asked()
        val friend = ask("Alex")
        friend.until { it == DoorAsk.State.Rings }
        // Everybody who sees the profile has the door's key. And the relays hand the request to whoever asks for its tag.
        val theirs = Secp256k1.newSecretKey()
        val request = relay.published.first { it.toString().contains(door.tag) }
        val friendsKey = request.getValue("pubkey").jsonPrimitive.content
        assertNull(PairSeal.open(theirs, friendsKey, request.getValue("content").jsonPrimitive.content))
        val trap = RoomCode.generate()
        withContext(main) {
            val pool = DoorPool(theirs, Door.of(theirs), relays, relay, scope, { System.nanoTime() / 1_000_000 }) { _, _, _ -> }.also { it.start() }
            withTimeout(5_000) { pool.connected.first { it > 0 } }
            pool.say(Door.of(friendsKey)!!, DoorWord.LetIn(trap)).join()
        }
        delay(500)
        assertEquals("only the door's own word counts", DoorAsk.State.Rings, friend.state.value)
        val room = RoomCode.generate()
        withContext(main) { line.answer(shows(), DoorWord.LetIn(room)) }
        assertEquals(room, (friend.until { it is DoorAsk.State.LetIn } as DoorAsk.State.LetIn).room)
        val answer = relay.published.last { Door.of(friendsKey)!!.tag in it.toString() && it.getValue("pubkey").jsonPrimitive.content == door.key }
        assertNull(PairSeal.open(theirs, door.key, answer.getValue("content").jsonPrimitive.content))
    }

    @Test
    fun `Not now reaches the friend, and the same name asked again soon waits without a sound, never refused for the person`() = runBlocking {
        val line = asked()
        val friend = ask("Alex")
        val request = shows()
        assertFalse(request.quiet)
        withContext(main) { line.answer(request, DoorWord.NotNow) }
        friend.until { it == DoorAsk.State.NotNow }
        // A stranger can ask as Alex: the real one is heard all the same.
        ask("alex").until { it == DoorAsk.State.Rings }
        assertEquals("alex" to true, shows().let { it.name to it.quiet })
        ask("Bo").until { it == DoorAsk.State.Rings }
        withTimeout(10_000) { showing.first { it.size == 2 } }
        assertEquals("somebody else still calls, and comes first", listOf("Bo" to false, "alex" to true), showing.value.map { it.name to it.quiet })
    }

    @Test
    fun `a friend who gives up is taken off the person's screen, and one who waits when the door closes is told`() = runBlocking {
        val line = asked()
        val friend = ask("Alex")
        friend.until { it == DoorAsk.State.Rings }
        shows()
        withContext(main) { friend.end() }
        withTimeout(10_000) { showing.first { it.isEmpty() } }
        val other = ask("Bo")
        other.until { it == DoorAsk.State.Rings }
        withContext(main) { line.stop() }
        other.until { it == DoorAsk.State.NotNow }
        assertTrue(showing.value.isEmpty())
    }

    /** The music stopped, and the door stays open for the one who waits alone: the answer ends the wait, and with it the line. */
    @Test
    fun `an answer is said before the door closes after it`() = runBlocking {
        val line = asked()
        val friend = ask("Alex")
        friend.until { it == DoorAsk.State.Rings }
        val request = shows()
        val room = RoomCode.generate()
        withContext(main) {
            line.answer(request, DoorWord.LetIn(room))
            line.stop()
        }
        assertEquals(room, (friend.until { it is DoorAsk.State.LetIn } as DoorAsk.State.LetIn).room)
        // And nobody is heard at a door that is shut.
        assertEquals(DoorAsk.State.Nobody, ask("Bo", hurry = 20).until { it != DoorAsk.State.Asking })
        assertTrue(showing.value.isEmpty())
    }

    /** The door's link is public: anyone can throw events at it, each signed well and sealed for nobody. */
    private suspend fun flood(over: List<String>, with: String = "") = withContext(main) {
        val theirs = Secp256k1.newSecretKey()
        val pool = RelayPool(over, buildJsonObject { put("#t", JsonArray(listOf(JsonPrimitive("theirs")))) }, relay, scope).also { it.start() }
        withTimeout(5_000) { pool.connected.first { it == over.size } }
        repeat(DoorPool.EVENTS_A_MINUTE + 10) { n -> pool.publish(NostrEvent.signed(theirs, DoorWord.KIND, listOf(listOf("t", door.tag)), "$n$with")) }
    }

    @Test
    fun `a relay that hands on a flood is left alone, the others still carry the door, and one relay alone is no reason for a new one`() = runBlocking {
        val two = listOf("wss://one.example", "wss://two.example")
        var floods = 0
        val other = PretendRelay()
        // Two relays, each with its own phones, as two servers have.
        val both = WebSocket.Factory { request, listener -> (if ("two" in request.url.host) other else relay).newWebSocket(request, listener) }
        val line = withContext(main) { DoorLine(secret, door, two, both, scope, flooded = { floods++ }) { showing.value = it }.also { it.start() } }
        withTimeout(5_000) { line.connected.first { it == 2 } }
        flood(listOf("wss://one.example"))
        withTimeout(10_000) { line.connected.first { it == 1 } }
        delay(300)
        assertEquals(0, floods)
        val friend = withContext(main) { DoorAsk(door, "Alex", null, two, both, scope).also { it.start() } }
        friend.until { it == DoorAsk.State.Rings }
        assertEquals("Alex", shows().name)
    }

    @Test
    fun `a flood through two relays calls for a new door, once`() = runBlocking {
        val two = listOf("wss://one.example", "wss://two.example")
        var floods = 0
        val line = withContext(main) { DoorLine(secret, door, two, relay, scope, flooded = { floods++ }) { showing.value = it }.also { it.start() } }
        withTimeout(5_000) { line.connected.first { it == 2 } }
        flood(listOf("wss://one.example"))
        withTimeout(10_000) { line.connected.first { it == 0 } }
        delay(300)
        assertEquals(1, floods)
    }

    @Test
    fun `a friend listens to the door alone, whoever else knows where they wait`() = runBlocking {
        val line = asked()
        val friend = ask("Alex")
        friend.until { it == DoorAsk.State.Rings }
        val friends = Door.of(relay.published.first { door.tag in it.toString() }.getValue("pubkey").jsonPrimitive.content)!!
        // Their tag can be worked out by anybody who saw the request: a flood there isn't handed on to them.
        assertEquals(setOf(door.key), relay.authorsAt(friends.tag))
        val room = RoomCode.generate()
        withContext(main) { line.answer(shows(), DoorWord.LetIn(room)) }
        assertEquals(room, (friend.until { it is DoorAsk.State.LetIn } as DoorAsk.State.LetIn).room)
    }

    @Test
    fun `where nobody answers the door, nobody is there, and with no relay there is no connection`() = runBlocking {
        // A clock twenty times as fast: the wait is over after a second or so.
        assertEquals(DoorAsk.State.Nobody, ask("Alex", to = Door.of(Secp256k1.newSecretKey()), hurry = 20).until { it != DoorAsk.State.Asking })
        assertEquals(DoorAsk.State.NoLine, ask("Alex", over = emptyList(), hurry = 20).until { it != DoorAsk.State.Asking })
    }

    @Test
    fun `the link carries the door and the names, and fits a Discord button`() {
        assertEquals(PresencePlan.URL_MAX, DoorLink.LENGTH_MAX)
        val family = "👩‍👩‍👧‍👦".repeat(8)
        for (name in listOf("Skye", "Zoé de la Fontaine", "mo ꉂ(˵˃ ᗜ ˂˵) [they]", family, "a~b/c?d#e&f")) for (via in listOf(null, "Bo", family)) {
            val link = DoorLink.of(door, name, via)
            assertTrue("$name: ${link.length}", link.length <= DoorLink.LENGTH_MAX)
            assertTrue(link, link.startsWith("https://intertune.app/listen/#${door.key}"))
            val read = DoorLink.parse(link)!!
            assertEquals(door, read.door)
            assertTrue("$name became ${read.name}", name.startsWith(read.name!!) && read.name!!.length > 3)
            assertEquals(via == null, read.via == null)
        }
        assertNull(DoorLink.parse(DoorLink.of(door, null))!!.name)
        assertEquals("Bo", DoorLink.parse(DoorLink.of(door, null, via = "Bo"))!!.let { assertNull(it.name); it.via })
        assertEquals("Skye", DoorLink.parse("intertune://listen/${door.key}~Skye")!!.name)
    }

    @Test
    fun `a room's invite is no door, and a door is no room`() {
        val code = RoomCode.generate()
        for (link in listOf(code.webLink, code.appLink, "https://example.com/listen/#${door.key}", "https://intertune.app/listen/#short", "https://intertune.app/together/#${door.key}", ListenRequests.OPEN_LINK)) {
            assertNull(link, DoorLink.parse(link))
        }
        // The versions from before this leave the address to the browser (their manifest has /together/ alone), and no version
        // takes it for a room.
        for (link in listOf(DoorLink.of(door, "Skye"), DoorLink.of(door, null), ListenRequests.OPEN_LINK)) {
            assertFalse(link, RoomCode.isInviteLink(link))
            assertNull(link, RoomCode.parse(link))
        }
    }

    @Test
    fun `words come through as they were, unknown and broken ones as none, and a name is one clean line`() {
        val ask = DoorWord.decode(DoorWord.Ask("Alex", "Bo").encode()) as DoorWord.Ask
        assertEquals("Alex" to "Bo", ask.name to ask.via)
        assertNull((DoorWord.decode(DoorWord.Ask("Alex", null).encode()) as DoorWord.Ask).via)
        for (word in listOf(DoorWord.Rings, DoorWord.NotNow, DoorWord.Gone)) assertEquals(word, DoorWord.decode(word.encode()))
        val room = RoomCode.generate()
        assertEquals(room, (DoorWord.decode(DoorWord.LetIn(room).encode()) as DoorWord.LetIn).room)
        for (text in listOf("", "{}", "[]", """{"t":"dance"}""", """{"t":"ask"}""", """{"t":"ask","name":" "}""", """{"t":"in","room":"short"}""")) {
            assertNull(text, DoorWord.decode(text))
        }
        // Every word is as long as the next: a relay can't tell by that who was let in.
        assertEquals(1, listOf(DoorWord.Rings, DoorWord.NotNow, DoorWord.Gone, DoorWord.LetIn(room), DoorWord.Ask("🎵".repeat(40), "é".repeat(40))).map { it.encode().toByteArray().size }.toSet().size)
        assertEquals("Skye is next", spoken("  Skye\n\tis ‮next\u0000 "))
        // Nothing to see is no name, and what hides or piles up is left out. A family stays one picture, and Persian one word.
        for (empty in listOf("\u3164", "\u200B\u2800", "\u200D\u200D", "\u0301\u0301", "\uFEFF \u115F")) assertNull(empty, spoken(empty))
        assertEquals("Alex", spoken("\u200BAl\u2060ex\u200D"))
        assertEquals("Z\u0301\u0301\u0301oe", spoken("Z" + "\u0301".repeat(39) + "oe"))
        for (whole in listOf("👩‍👩‍👧‍👦", "علی‌رضا", "❤️ Zoé", "ꉂ(˵˃ ᗜ ˂˵)")) assertEquals(whole, spoken(whole))
        assertEquals(40, spoken("🎵".repeat(60))!!.let { it.codePointCount(0, it.length) })
        assertNull(spoken(" \n "))
    }

    private fun DoorDesk.ask(name: String, now: Long, from: String = name) = heard(from, DoorWord.Ask(name, null), now)

    private val DoorDesk.names: List<String> get() = waiting.map { it.name }

    @Test
    fun `everyone who asks shows at once, each over when their phone has stopped waiting`() {
        var open = true
        val desk = DoorDesk(stands = { open })
        assertEquals(DoorWord.Rings, desk.ask("Stranger", 0))
        assertEquals(DoorWord.Rings, desk.ask("Alex", 2_000))
        assertEquals("nobody hides behind the first", listOf("Stranger", "Alex"), desk.names)
        assertEquals("asked again by the same phone: it rings, and is no second request", DoorWord.Rings, desk.ask("Alex", 6_000))
        assertNull("told a moment ago", desk.ask("Alex", 7_000))
        assertEquals(listOf("Stranger", "Alex"), desk.names)
        val alex = desk.waiting.last()
        val room = DoorWord.LetIn(RoomCode.generate())
        assertTrue(desk.answer(alex, room, 30_000))
        assertFalse("an answer given twice counts once", desk.answer(alex, DoorWord.NotNow, 30_000))
        assertEquals("and is nobody else's", listOf("Stranger"), desk.names)
        // The answer never reached it: asked again, it is said again, and nobody is bothered.
        assertEquals(room, desk.ask("Alex", 40_000))
        assertEquals(listOf("Stranger"), desk.names)
        // That room is over by now: they ask anew, and aren't sent to it.
        open = false
        assertEquals(DoorWord.Rings, desk.ask("Alex", 50_000))
        assertEquals(listOf("Stranger", "Alex"), desk.names)
        desk.gone("Stranger")
        desk.expire(50_000 + DoorDesk.PATIENCE_MS - 1)
        assertEquals(listOf("Alex"), desk.names)
        desk.expire(50_000 + DoorDesk.PATIENCE_MS)
        assertEquals(emptyList<String>(), desk.names)
        // The asker stops asking before its request is over here, or it would ring a second time, and asks again later than it is told.
        assertTrue(DoorAsk.STILL_HERE_MS < DoorDesk.PATIENCE_MS / 2)
        assertTrue(DoorAsk.ASK_AGAIN_MS > DoorDesk.TELL_AGAIN_MS)
    }

    @Test
    fun `past a few in ten minutes requests wait without a sound, the newest ten, and nobody is dropped for it`() {
        val desk = DoorDesk()
        // A script's: asked and taken back at once, which closed the door to everybody for ten minutes.
        repeat(DoorDesk.LOUD_MOST) { n ->
            desk.ask("Script $n", n * 10L)
            desk.gone("Script $n")
        }
        assertEquals(DoorWord.Rings, desk.ask("Alex", 1_000))
        assertEquals(listOf("Alex" to true), desk.waiting.map { it.name to it.quiet })
        repeat(DoorDesk.MOST + 3) { n -> assertEquals(DoorWord.Rings, desk.ask("More $n", 2_000L + n)) }
        assertEquals(DoorDesk.MOST, desk.waiting.size)
        assertEquals("the newest stay", "More ${DoorDesk.MOST + 2}", desk.names.last())
        desk.expire(DoorDesk.WINDOW_MS)
        desk.ask("Bo", DoorDesk.WINDOW_MS + 100)
        assertFalse("ten minutes on, one is heard again", desk.waiting.single().quiet)
        desk.ask("Quiet", DoorDesk.WINDOW_MS + 200)
        desk.ask("Cleo", DoorDesk.WINDOW_MS + 300)
    }

    @Test
    fun `those that were heard keep their place and aren't pushed out, and friends let in are no noise`() {
        val desk = DoorDesk()
        repeat(DoorDesk.LOUD_MOST) { n -> desk.ask("Friend $n", n * 1_000L) }
        repeat(30) { n -> desk.ask("Flood $n", 10_000L + n) }
        assertEquals(DoorDesk.MOST, desk.waiting.size)
        assertEquals((0 until DoorDesk.LOUD_MOST).map { "Friend $it" }, desk.names.take(DoorDesk.LOUD_MOST))
        // One after another let in: each is heard, however many come.
        val party = DoorDesk()
        repeat(20) { n ->
            party.ask("Guest $n", n * 1_000L)
            val guest = party.waiting.single()
            assertFalse("$n", guest.quiet)
            assertTrue(party.answer(guest, DoorWord.LetIn(RoomCode.generate()), n * 1_000L + 500))
        }
        party.ask("Pest", 30_000)
        party.answer(party.waiting.single(), DoorWord.NotNow, 31_000)
        party.ask("PEST", 40_000, from = "another")
        assertTrue("the same name soon after Not now", party.waiting.single().quiet)
        party.gone("another")
        party.ask("Pest", 31_000 + DoorDesk.HOLD_MS, from = "a third")
        assertFalse(party.waiting.single().quiet)
    }

    /** Whose profile somebody came by is what they say, and InterTune says it in its own voice. */
    @Test
    fun `a guest's profile is named only where that guest is in the room`() {
        val long = "A very long name of a guest who shows"
        val here = DoorPlan.Room(hosts = true, locked = false, people = 3, showing = listOf("Lena", long), door = null, host = "Skye")
        val desk = DoorDesk(guest = here::guestCalled)
        fun via(said: String?) = DoorLink.parse(DoorLink.of(door, "Skye", said))!!.via.also { desk.heard("$said", DoorWord.Ask("Alex", it), 0) }.let { desk.waiting.first { r -> r.from == "$said" } }
        assertEquals("Lena" to false, via("Lena").let { it.via to it.elsewhere })
        assertEquals("cut in the link, and whole here", long to false, via(long).let { it.via to it.elsewhere })
        assertEquals(null to true, via("Mallory").let { it.via to it.elsewhere })
        assertEquals("a piece of a name is nobody's", null to true, via("Le").let { it.via to it.elsewhere })
        assertEquals(null to false, via(null).let { it.via to it.elsewhere })
    }

    private val theirs = Door.of("cd".repeat(32))!!
    private fun room(hosts: Boolean = true, locked: Boolean = false, people: Int = 3, guestShows: Boolean = false, door: Door? = null, hostAway: Boolean = false) =
        DoorPlan.Room(hosts, locked, people, if (guestShows) listOf("Alex") else emptyList(), door, host = "Skye", hostAway = hostAway)

    @Test
    fun `the door is open while the profile shows music, or a guest's may offer the room, and never in a locked room or somebody else's`() {
        fun stand(mine: Boolean = true, playing: Boolean = true, guests: Boolean = false, room: DoorPlan.Room? = null) = DoorPlan.stand(mine, playing, guests, room)
        assertEquals(DoorPlan.Stand.OPEN, stand())
        assertEquals(DoorPlan.Stand.OPEN, stand(room = room()))
        assertEquals("the music stopped", DoorPlan.Stand.IDLE, stand(playing = false))
        assertEquals("requests are off, or nothing goes to Discord", DoorPlan.Stand.SHUT, stand(mine = false))
        assertEquals(DoorPlan.Stand.SHUT, stand(room = room(locked = true)))
        assertEquals(DoorPlan.Stand.SHUT, stand(room = room(hosts = false)))
        // Through a guest's profile: only with the host's switch, and with the host's own profile off too.
        assertEquals(DoorPlan.Stand.SHUT, stand(mine = false, room = room(guestShows = true)))
        assertEquals(DoorPlan.Stand.SHUT, stand(mine = false, guests = true, room = room()))
        assertEquals(DoorPlan.Stand.OPEN, stand(mine = false, guests = true, playing = false, room = room(guestShows = true)))
        assertEquals(DoorPlan.Stand.SHUT, stand(guests = true, room = room(locked = true, guestShows = true)))
        assertEquals(DoorPlan.Stand.SHUT, stand(mine = false, guests = true))
    }

    @Test
    fun `the button always leads to a door, the host's on a guest's profile, with how many are in the room`() {
        fun offer(mine: Boolean = true, own: Door? = door, room: DoorPlan.Room? = null) = DoorPlan.offer(mine, own, "Alex", room)
        assertEquals(JoinOffer(DoorLink.of(door, "Alex"), 0), offer())
        assertEquals(JoinOffer(DoorLink.of(door, "Alex"), 3), offer(room = room()))
        assertNull("a locked room lets nobody new in", offer(room = room(locked = true)))
        assertNull("no relay carries the door yet", offer(own = null))
        assertNull("requests are off, or nothing goes to Discord", offer(mine = false))
        // In somebody else's room: nothing, until its host lets the guests' profiles have the host's door.
        assertNull(offer(room = room(hosts = false)))
        val through = offer(own = null, room = room(hosts = false, door = theirs))!!
        val read = DoorLink.parse(through.link)!!
        assertEquals(listOf(theirs, "Skye", "Alex", 3), listOf(read.door, read.name, read.via, through.people))
        assertNull(offer(mine = false, room = room(hosts = false, door = theirs)))
        assertNull(offer(room = room(hosts = false, locked = true, door = theirs)))
        assertNull("nobody there to answer", offer(room = room(hosts = false, door = theirs, hostAway = true)))
    }

    @Test
    fun `this phone's door is kept, and is a new one once requests were switched off`() {
        val file = File.createTempFile("door", ".txt").also { it.delete() }
        try {
            val memory = DoorMemory(file)
            val first = memory.secret()
            assertEquals(first.toHex(), DoorMemory(file).secret().toHex())
            memory.forget()
            val second = memory.secret()
            assertNotEquals("the links given out until then lead nowhere", first.toHex(), second.toHex())
            file.writeText("not a key")
            assertEquals(64, memory.secret().toHex().length)
        } finally {
            file.delete()
        }
    }

    @Test
    fun `the host says its door to the room with its settings, and a guest that it shows on Discord`() {
        val settings = RoomSettings(everyoneControls = true, door = door)
        val host = TogetherMessage.Here("Skye", owner = true, lead = "ab12", settings = settings)
        assertEquals(host, TogetherMessage.decodeFrom(TogetherMessage.encode(host, sender = "ab12"), "ab12"))
        assertNull("off by default", RoomSettings().door)
        assertFalse("nothing said then", "door" in RoomSettings().toJson())
        val guest = TogetherMessage.Here("Alex", owner = false, shows = true)
        assertEquals(guest, TogetherMessage.decodeFrom(TogetherMessage.encode(guest, sender = "cd34"), "cd34"))
        assertFalse("shows" in TogetherMessage.encode(guest.copy(shows = false), sender = "cd34"))
        // The session says both, and a log, which can be posted in public, neither key nor link.
        assertFalse(door.key in "$settings ${JoinOffer(DoorLink.of(door, "Skye"), 2)} $door")
    }

    private val src = File("src/main/java/com/dd3boh/outertune")
    private fun code(path: String) = File(src, path).readText()
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "").lines().joinToString("\n") { it.substringBefore("//") }

    /** His word of 14 Dec 2026: rooms "locked by default to public joining, aka discord joining, but let anyone else join with the link". */
    @Test
    fun `a room's own link never goes to Discord`() {
        val discord = File(src, "discord").walkTopDown().filter { it.extension == "kt" }.toList()
        assertTrue(discord.size > 5)
        for (file in discord + File(src, "together/Door.kt") + File(src, "together/ListenRequests.kt")) {
            assertFalse(file.name, Regex("""\bwebLink\b|\bappLink\b|\.pretty\b""").containsMatchIn(code(file.relativeTo(src).path)))
        }
        assertTrue("offers: Flow<JoinOffer?>" in code("discord/DiscordPresence.kt"))
        assertTrue("presence.attach(player, listenRequests?.offer ?: flowOf(null))" in code("playback/MusicService.kt"))
    }

    @Test
    fun `it hangs on one flag, with the presence for the button and without it for asking`() {
        val readers = src.walkTopDown().filter { it.extension == "kt" && it.name != "Unreleased.kt" }
            .filter { Regex("""Unreleased\.LISTEN_REQUESTS\b""").containsMatchIn(code(it.relativeTo(src).path)) }.map { it.name }.toSet()
        assertEquals(setOf("MusicService.kt", "MainActivity.kt", "DiscordFrag.kt", "SettingsIndex.kt"), readers)
        assertTrue("if (Unreleased.LISTEN_REQUESTS && togetherAvailable) listenRequests = ListenRequests(this, player, presence.on).also { it.begin() }" in code("playback/MusicService.kt"))
        assertTrue("if (Unreleased.LISTEN_REQUESTS && togetherAvailable) DoorLink.parse(link) else null" in code("MainActivity.kt"))
        // On by default, and the guests' profiles off.
        val keeper = code("together/ListenRequests.kt")
        assertTrue("Kept(it[ListenRequestsKey] ?: true, it[ListenRequestsGuestsKey] ?: false," in keeper)
        // Off ends it for the guests' profiles too, and a door left from before a start with it off; locked, no guest hears of a door.
        assertTrue("val guests: Boolean get() = asks && guestsOn" in keeper)
        assertTrue("if (!new.kept.asks && now?.kept?.asks != false ||" in keeper)
        assertTrue("takeIf { new.kept.guests && new.room?.locked != true }" in keeper)
        // Let in is for the one who was tapped, also after the question for a name, and opens a room only where there is none.
        assertTrue("tapped?.let { request ->" in code("ui/dialog/ListenRequest.kt") && "requests.letIn(request)" in code("ui/dialog/ListenRequest.kt"))
        assertTrue("if (here != null) here.takeIf { it.owner && !it.status.value.roomLocked }?.code" in keeper)
        val card = code("ui/screens/settings/fragments/DiscordFrag.kt")
        assertTrue("rememberPreference(ListenRequestsKey, defaultValue = true)" in card && "rememberPreference(ListenRequestsGuestsKey, defaultValue = false)" in card)
        assertTrue("rememberPreference(ListenRequestsGuestsKey, defaultValue = false)" in code("ui/dialog/RoomSettingsSwitches.kt"))
    }

    @Test
    fun `every text of it is held from translators, with French beside it, and fits where it goes`() {
        val english = File("src/main/res/values/strings-ot.xml").readText()
        val french = File("src/main/res/values-fr/strings-ot.xml").readText()
        val names = Regex("""<string name="(listen_(?:request|ask)[a-z_]*)"""").findAll(english).map { it.groupValues[1] }.toList()
        assertTrue(names.toString(), names.size >= 19)
        for (name in names) for (text in listOf(english, french)) assertTrue(name, "<string name=\"$name\" translatable=\"false\">" in text)
        for (file in listOf("together/RequestNotice.kt", "ui/dialog/ListenRequest.kt")) {
            for (used in Regex("""R\.string\.(listen_[a-z_]+)""").findAll(code(file))) assertTrue(used.value, used.groupValues[1] in names)
        }
        for (text in listOf(english, french)) {
            val counted = Regex("""<string name="discord_listen_together_with"[^>]*>([^<]*)<""").find(text)!!.groupValues[1]
            assertTrue(counted, counted.format(12).length <= PresencePlan.BUTTON_LABEL_MAX)
        }
    }
}
