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
            @Volatile var open = true
            fun tell(text: String) = thread.execute { if (open) listener.onMessage(this, text) }

            override fun send(text: String): Boolean {
                val said = Json.parseToJsonElement(text).jsonArray
                when (said[0].jsonPrimitive.content) {
                    "REQ" -> {
                        tag = said[2].jsonObject.getValue("#t").jsonArray.single().jsonPrimitive.content
                        tell("""["EOSE","room"]""")
                    }
                    "EVENT" -> {
                        val event = said[1].jsonObject
                        published += event
                        val about = event.getValue("tags").jsonArray.map { it.jsonArray }.first { it[0].jsonPrimitive.content == "t" }[1].jsonPrimitive.content
                        phones.filter { it !== this && it.tag == about }.forEach { it.tell("""["EVENT","room",$event]""") }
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
        override fun newWebSocket(request: Request, listener: WebSocketListener): WebSocket = Phone(request, listener).also { phones += it; it.opened() }
    }

    private val main = Executors.newSingleThreadExecutor { Thread(it).apply { isDaemon = true } }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + main)
    private val relays = listOf("wss://one.example")
    private val relay = PretendRelay()
    private val secret = Secp256k1.newSecretKey()
    private val door = Door.of(secret)

    /** Who shows on the asked phone. */
    private val showing = MutableStateFlow<DoorDesk.Request?>(null)

    @After
    fun end() = scope.cancel()

    private suspend fun asked(): DoorLine = withContext(main) { DoorLine(secret, door, relays, relay, scope) { showing.value = it }.also { it.start() } }

    private suspend fun ask(name: String, via: String? = null, to: Door = door, over: List<String> = relays, hurry: Int = 1): DoorAsk =
        withContext(main) { DoorAsk(to, name, via, over, relay, scope, clock = { System.nanoTime() / 1_000_000 * hurry }).also { it.start() } }

    private suspend fun DoorAsk.until(reached: (DoorAsk.State) -> Boolean): DoorAsk.State = withTimeout(20_000) { state.first(reached) }
    private suspend fun shows(): DoorDesk.Request = withTimeout(10_000) { showing.first { it != null } }!!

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
        assertNull("the request is over", showing.value)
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
    fun `Not now reaches the friend, and asked again soon is told so without the person being asked`() = runBlocking {
        val line = asked()
        val friend = ask("Alex")
        val request = shows()
        withContext(main) { line.answer(request, DoorWord.NotNow) }
        friend.until { it == DoorAsk.State.NotNow }
        ask("alex").until { it == DoorAsk.State.NotNow }
        assertNull(showing.value)
        ask("Bo").until { it == DoorAsk.State.Rings }
        assertEquals("somebody else still rings", "Bo", shows().name)
    }

    @Test
    fun `a friend who gives up is taken off the person's screen, and one who waits when the door closes is told`() = runBlocking {
        val line = asked()
        val friend = ask("Alex")
        friend.until { it == DoorAsk.State.Rings }
        shows()
        withContext(main) { friend.end() }
        withTimeout(10_000) { showing.first { it == null } }
        val other = ask("Bo")
        other.until { it == DoorAsk.State.Rings }
        withContext(main) { line.stop() }
        other.until { it == DoorAsk.State.NotNow }
        assertNull(showing.value)
    }

    /** The door's link is public: anyone can throw events at it, each signed well and sealed for nobody. */
    @Test
    fun `a flood at the door is dropped unread, and the next minute hears again`() = runBlocking {
        val now = AtomicLong(0)
        withContext(main) { DoorLine(secret, door, relays, relay, scope, clock = now::get) { showing.value = it }.also { it.start() } }
        val theirs = Secp256k1.newSecretKey()
        withContext(main) {
            val pool = RelayPool(relays, buildJsonObject { put("#t", JsonArray(listOf(JsonPrimitive("theirs")))) }, relay, scope).also { it.start() }
            withTimeout(5_000) { pool.connected.first { it > 0 } }
            repeat(DoorPool.MOST_A_MINUTE + 20) { n -> pool.publish(NostrEvent.signed(theirs, DoorWord.KIND, listOf(listOf("t", door.tag)), "$n")) }
        }
        val friend = ask("Alex")
        delay(2_000)
        assertNull("nothing more is looked at in this minute", showing.value)
        now.set(60_000)
        friend.until { it == DoorAsk.State.Rings }
        assertEquals("Alex", shows().name)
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
        assertEquals("Skye is next", spoken("  Skye\n\tis ‮next\u0000 "))
        assertEquals(40, spoken("🎵".repeat(60))!!.let { it.codePointCount(0, it.length) })
        assertNull(spoken(" \n "))
    }

    private fun DoorDesk.ask(name: String, now: Long, from: String = name) = heard(from, DoorWord.Ask(name, null), now)

    @Test
    fun `one request shows at a time, two wait, and each is over when its asker has stopped waiting`() {
        val desk = DoorDesk()
        assertEquals(DoorWord.Rings, desk.ask("Alex", 0))
        assertEquals("asked again by the same phone: it rings, and is no second request", DoorWord.Rings, desk.ask("Alex", 4_000))
        assertEquals(DoorWord.Rings, desk.ask("Bo", 10_000))
        assertEquals(DoorWord.Rings, desk.ask("Cleo", 20_000))
        assertNull("a fourth is passed over", desk.ask("Dan", 21_000))
        val alex = desk.showing!!
        val room = DoorWord.LetIn(RoomCode.generate())
        assertTrue(desk.answer(alex, room, 30_000))
        assertFalse("an answer given twice counts once", desk.answer(alex, DoorWord.NotNow, 30_000))
        assertEquals("Bo", desk.showing!!.name)
        // The answer never reached it: asked again, it is said again, and nobody is bothered.
        assertEquals(room, desk.ask("Alex", 40_000))
        assertEquals("Bo", desk.showing!!.name)
        desk.gone("Bo")
        assertEquals("Cleo", desk.showing!!.name)
        desk.expire(20_000 + DoorDesk.PATIENCE_MS - 1)
        assertEquals("Cleo", desk.showing!!.name)
        desk.expire(20_000 + DoorDesk.PATIENCE_MS)
        assertNull(desk.showing)
        // The asker stops asking before its request is over here, or it would ring a second time.
        assertTrue(DoorAsk.STILL_HERE_MS < DoorDesk.PATIENCE_MS / 2)
    }

    @Test
    fun `at most five requests in ten minutes, and Not now holds a name for ten`() {
        val desk = DoorDesk()
        repeat(DoorDesk.MOST) { n ->
            assertEquals("$n", DoorWord.Rings, desk.ask("Friend $n", n * 1_000L))
            assertTrue(desk.answer(desk.showing!!, DoorWord.LetIn(RoomCode.generate()), n * 1_000L + 500))
        }
        assertNull(desk.ask("One more", 60_000))
        assertEquals(DoorWord.Rings, desk.ask("One more", DoorDesk.WINDOW_MS))
        desk.answer(desk.showing!!, DoorWord.NotNow, DoorDesk.WINDOW_MS + 1_000)
        val later = DoorDesk.WINDOW_MS + 1_000
        assertEquals("from another phone, by the same name", DoorWord.NotNow, desk.ask("ONE MORE", later + DoorDesk.HOLD_MS - 1, from = "another"))
        assertEquals(DoorWord.Rings, desk.ask("One more", later + DoorDesk.HOLD_MS, from = "another"))
    }

    private val theirs = Door.of("cd".repeat(32))!!
    private fun room(hosts: Boolean = true, locked: Boolean = false, people: Int = 3, guestShows: Boolean = false, door: Door? = null) =
        DoorPlan.Room(hosts, locked, people, guestShows, door, host = "Skye")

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
        assertTrue("Kept(it[ListenRequestsKey] ?: true, it[ListenRequestsGuestsKey] ?: false," in code("together/ListenRequests.kt"))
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
