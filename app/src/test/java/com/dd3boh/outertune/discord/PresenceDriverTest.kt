/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.discord

import com.dd3boh.outertune.together.JoinOffer
import com.dd3boh.outertune.discord.PresenceDriver.Input
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Discord presence as a whole run, with the phone played by the test (PresenceDriver): the song shows once the line is
 * ready, a pause shows it as paused after its grace for as long as the app is open, the queue's end clears it and the line
 * closes after its linger; a line that drops while the song shows comes back for the clear only by resuming, never with a
 * new session; a Keystore busy for a moment is no sign-out; a line that sticks, or that Discord stops, comes back by
 * itself after a while, as an app restart brings it back.
 */
class PresenceDriverTest {

    /** The phone: what the driver asks of it is written down, and its timers wait for the test to run them. */
    private class Phone : PresenceDriver.Host {
        var following = false
        var playing = PlayerSnapshot(null, false, PlayState.IDLE, 0, 0, 1f, 0, null)
        val opened = mutableListOf<String>()
        val sent = mutableListOf<String>()
        val closed = mutableListOf<Int>()

        /** The number of the socket there is, moved on by each open and close, as DiscordGateway's. */
        var socket = 0L

        /** Whether the socket is open: a frame sent before, or after it dropped, goes nowhere. */
        var up = false
        val wakes = HashMap<Any, Pair<Long, Input>>()
        val tokenAsks = mutableListOf<Int>()
        var refused = 0
        var notKept = 0

        override fun follow(on: Boolean) {
            following = on
        }

        override fun player() = playing

        override fun open(url: String) {
            opened += url
            socket++
            up = false
        }

        override fun send(text: String): Boolean {
            if (up) sent += text
            return up
        }

        override fun close(code: Int) {
            closed += code
            socket++
            up = false
        }

        override fun isCurrent(socket: Long) = socket == this.socket

        override fun wake(key: Any, at: Long, input: Input) {
            wakes[key] = at to input
        }

        override fun cancelWakes() = wakes.clear()

        override fun readToken(asked: Int) {
            tokenAsks += asked
        }

        override fun cachedCover(url: String): String? = null

        override fun askCover(url: String, token: String) = Unit

        /** The numbers Discord has for the application's pictures, known once [artGiven]; each ask written down. */
        val art = mapOf(DiscordApp.LOGO_ASSET to "1001", DiscordApp.PAUSED_ASSET to "1002")
        var artGiven = true
        var artAsks = 0

        override fun cachedArt(name: String): String? = if (artGiven) art[name] else null

        override fun askArt() {
            artAsks++
        }

        override fun refused() {
            refused++
        }

        override fun notKept() {
            notKept++
        }
    }

    private val phone = Phone()
    private val labels = PresenceLabels(listenTogether = "Listen together", listenTogetherWith = "Listen together · %d in the room", openInApp = "Open in InterTune")
    private var driver = PresenceDriver(phone, labels, GatewayMachine(Random(3)))
    private var now = 0L

    private val on = PresenceSettings(on = true, signedIn = true, historyPaused = false)
    private val hello = GatewayMessage(op = 10, heartbeatInterval = 41_250)
    private val ack = GatewayMessage(op = 11)
    private val ready = GatewayMessage(op = 0, seq = 1, type = "READY", sessionId = "s1", resumeUrl = "wss://gateway-us-east1-b.discord.gg")
    private val resumed = GatewayMessage(op = 0, seq = 2, type = "RESUMED")
    private val resumeAt = "wss://gateway-us-east1-b.discord.gg/?v=10&encoding=json"
    private val token = listOf("a".repeat(24), "b".repeat(6), "c".repeat(30)).joinToString(".")

    private fun playing(title: String = "Song") = PlayerSnapshot(
        song = PresenceSong(
            id = "dQw4w9WgXcQ", title = title, artists = listOf("Artist"), album = "Album",
            cover = null, page = null, local = false, knownLengthMs = 0,
        ),
        meansToPlay = true,
        state = PlayState.READY,
        positionMs = 0,
        durationMs = 200_000,
        speed = 1f,
        readAt = 1_700_000_000_000 + now,
        pausedAt = null,
    )

    private fun give(input: Input) = driver.handle(input, now)

    private fun hear(message: GatewayMessage) = give(Input.Heard(phone.socket, DiscordGateway.Heard.Message(message)))

    /** The socket asked for opens. */
    private fun opens() {
        phone.up = true
        give(Input.Heard(phone.socket, DiscordGateway.Heard.Opened))
    }

    /** The socket drops, as it does for a phone asleep or out of reach. */
    private fun drops() {
        phone.up = false
        give(Input.Heard(phone.socket, DiscordGateway.Heard.Closed(null)))
    }

    /** Discord closes the line with [code]. */
    private fun closedBy(code: Int) {
        phone.up = false
        give(Input.Heard(phone.socket, DiscordGateway.Heard.Closed(code)))
    }

    /** Time goes on to [until]: each timer due on the way runs in its turn, and Discord acknowledges each beat. */
    private fun passTo(until: Long) {
        while (true) {
            val next = phone.wakes.entries.filter { it.value.first <= until }.minByOrNull { it.value.first } ?: break
            val key = next.key
            val (at, input) = next.value
            phone.wakes.remove(key)
            now = maxOf(now, at)
            val before = phone.sent.size
            give(input)
            if (phone.sent.drop(before).any { op(it) == 1 }) hear(ack)
        }
        now = until
    }

    private fun op(frame: String): Int = Json.parseToJsonElement(frame).jsonObject["op"]!!.jsonPrimitive.int

    /** The activity a presence frame shows; null for a clear. */
    private fun activity(frame: String): JsonObject? =
        (Json.parseToJsonElement(frame).jsonObject["d"]!!.jsonObject["activities"] as JsonArray).firstOrNull()?.jsonObject

    private fun details(frame: String): String? = activity(frame)?.get("details")?.jsonPrimitive?.content

    /** The buttons' labels a presence frame shows. */
    private fun buttons(frame: String): List<String> =
        (activity(frame)?.get("buttons") as? JsonArray)?.map { it.jsonPrimitive.content }.orEmpty()

    private fun presences() = phone.sent.filter { op(it) == 3 }

    private fun identifies() = phone.sent.count { op(it) == 2 }

    /** Music plays, the line comes up, and the song shows. */
    private fun startShowing() {
        give(Input.Settings(on))
        assertTrue(phone.following)
        phone.playing = playing()
        give(Input.Played)
        assertEquals("the sign-in is read for the line", 1, phone.tokenAsks.size)
        give(Input.Token(token, failed = false, asked = phone.tokenAsks.last()))
        assertEquals(listOf(DiscordApp.GATEWAY), phone.opened)
        opens()
        hear(hello)
        assertEquals(1, identifies())
        hear(ready)
        assertEquals("Song", details(presences().single()))
    }

    /** Paused at [at]. */
    private fun pause(at: Long) {
        now = at
        phone.playing = playing().copy(meansToPlay = false)
        give(Input.Played)
    }

    /** The queue ends at [at]: the player stops with nothing more to play. */
    private fun end(at: Long) {
        now = at
        phone.playing = playing().copy(meansToPlay = false, state = PlayState.ENDED)
        give(Input.Played)
    }

    @Test
    fun `a song shows once the line is ready, a pause shows it as paused after its grace, and once the queue ends the line closes after its linger`() {
        // No application, whatever the build has: the pause's word goes before the artists (with one, the pause sign: PresencePlanTest).
        driver = PresenceDriver(phone, labels, GatewayMachine(Random(3)), applicationId = "")
        startShowing()
        // What shows stays for the grace, so a passing pause does not flicker, then the song shows as paused.
        pause(30_000)
        passTo(now + PresencePlan.PAUSE_GRACE_MS - 1)
        assertEquals(1, presences().size)
        passTo(now + 1)
        assertEquals(2, presences().size)
        val paused = activity(presences().last())!!
        assertEquals("Song", paused["details"]?.jsonPrimitive?.content)
        assertEquals("no application here: the word before the artists", "Paused · Artist", paused["state"]?.jsonPrimitive?.content)
        assertNull("no time bar while paused", paused["timestamps"])
        // Paused, it stays as long as the app is open: the line stays up, and nothing more goes.
        passTo(now + 10 * PresenceDriver.LINGER_MS)
        assertTrue(phone.closed.isEmpty())
        assertEquals(2, presences().size)

        // The queue ends: the song goes, and the line stays a while.
        end(now)
        assertEquals(3, presences().size)
        assertNull("cleared", activity(presences().last()))
        assertTrue("the line stays a while", phone.closed.isEmpty())

        // Nothing to show for its linger: closed with 1000, which ends the session.
        passTo(now + PresenceDriver.LINGER_MS)
        assertEquals(listOf(1000), phone.closed)
        assertEquals(GatewayMachine.Phase.CLOSED, driver.phase)
        assertTrue("a timer is left", phone.wakes.isEmpty())

        // Music again: a new line, with the sign-in read again, since it went with the line.
        phone.playing = playing("Another")
        give(Input.Played)
        assertEquals(2, phone.tokenAsks.size)
    }

    @Test
    fun `a call that holds the music back shows the song as paused after the grace, and it plays on after the call`() {
        startShowing()
        // A call: the player still means to play, and Android holds it back (audio focus lost for a while).
        now = 30_000
        phone.playing = playing().copy(held = true)
        give(Input.Played)
        passTo(now + PresencePlan.PAUSE_GRACE_MS - 1)
        assertEquals("a passing hold does not flicker", 1, presences().size)
        passTo(now + 1)
        assertEquals(2, presences().size)
        assertNull("paused during the call: no time bar", activity(presences().last())!!["timestamps"])

        // The call ends: the song plays on, with its time bar, on the same line.
        now += 60_000
        phone.playing = playing("Song")
        give(Input.Played)
        passTo(now + 5_000)
        assertEquals(3, presences().size)
        assertEquals("Song", details(presences().last()))
        assertTrue(activity(presences().last())!!["timestamps"] != null)
        assertEquals(1, identifies())
    }

    @Test
    fun `with Hide it while paused, the song goes once the pause's grace is over, and comes back on the same line as the music goes on`() {
        startShowing()
        give(Input.Settings(on.copy(hidePaused = true)))
        assertEquals("nothing changes while it plays", 1, presences().size)

        pause(30_000)
        passTo(now + PresencePlan.PAUSE_GRACE_MS - 1)
        assertEquals("a passing pause does not flicker", 1, presences().size)
        passTo(now + 1)
        assertEquals(2, presences().size)
        assertNull("cleared", activity(presences().last()))
        assertTrue("the line stays a while for a quick return", phone.closed.isEmpty())

        // The music goes on within the line's linger: the song and its time bar, on the same session.
        now += 60_000
        phone.playing = playing()
        give(Input.Played)
        assertEquals(3, presences().size)
        assertEquals("Song", details(presences().last()))
        assertTrue(activity(presences().last())!!["timestamps"] != null)

        // Turned off during a pause, the song shows as paused, at the pace's next turn; turned on again, it goes.
        pause(now + 30_000)
        passTo(now + PresencePlan.PAUSE_GRACE_MS)
        assertNull(activity(presences().last()))
        give(Input.Settings(on))
        passTo(now + PresencePacer.GAP_MS)
        assertEquals("Song", details(presences().last()))
        assertNull("as paused: no time bar", activity(presences().last())!!["timestamps"])
        give(Input.Settings(on.copy(hidePaused = true)))
        passTo(now + PresencePacer.GAP_MS)
        assertNull(activity(presences().last()))
        assertEquals(6, presences().size)
        assertEquals(1, identifies())
    }

    @Test
    fun `a podcast episode after a song takes the song off at once, and nothing of the episode goes`() {
        startShowing()
        now = 10_000
        phone.playing = playing("Episode 3").let { it.copy(song = it.song!!.copy(episode = true)) }
        give(Input.Played)
        passTo(now + PresencePacer.GAP_MS)
        assertEquals(2, presences().size)
        assertNull("cleared", activity(presences().last()))
        assertTrue(phone.sent.none { "Episode 3" in it })
    }

    @Test
    fun `Listen together comes with a door to ask at, counts who is in the room, and goes with it`() {
        // With InterTune's application, which buttons belong to.
        driver = PresenceDriver(phone, labels, GatewayMachine(Random(3)), applicationId = "123")
        val link = "https://intertune.app/listen/#${"ab12".repeat(16)}"
        startShowing()
        assertEquals("a file's or a song's without a page: no button yet", emptyList<String>(), buttons(presences().last()))

        now = 10_000
        give(Input.Join(JoinOffer(link, people = 0)))
        assertEquals(2, presences().size)
        assertEquals(listOf("Listen together"), buttons(presences().last()))
        assertTrue(link in presences().last())

        // Somebody is let in, then the room locks: each with the next update the pace allows.
        now = 11_000
        give(Input.Join(JoinOffer(link, people = 2)))
        passTo(now + PresencePacer.GAP_MS)
        assertEquals(listOf("Listen together · 2 in the room"), buttons(presences().last()))
        give(Input.Join(null))
        passTo(now + PresencePacer.GAP_MS)
        assertEquals(4, presences().size)
        assertEquals(emptyList<String>(), buttons(presences().last()))
        assertEquals("Song", details(presences().last()))
    }

    @Test
    fun `a line that drops while the song shows comes back for its clear only by resuming, never with a new session`() {
        startShowing()
        // Paused with the screen off, the line drops; the queue ends: the line is back only for the clear.
        pause(30_000)
        drops()
        end(31_000)
        passTo(now + PresencePlan.PAUSE_GRACE_MS)
        assertEquals("back where the session can be resumed", listOf(DiscordApp.GATEWAY, resumeAt), phone.opened)
        opens()
        hear(hello)
        assertEquals("RESUME", 6, op(phone.sent.last()))

        // Discord no longer holds the session, and its activity went with it: no IDENTIFY and no READY for a clear.
        hear(GatewayMessage(op = 9, resumable = false))
        assertEquals(1, identifies())
        assertEquals(listOf(1000), phone.closed)
        assertEquals(GatewayMachine.Phase.CLOSED, driver.phase)
        passTo(now + 10 * 60_000)
        assertEquals("something opened again", 2, phone.opened.size)
        assertEquals(1, identifies())
    }

    @Test
    fun `a line back in time resumes its session and clears the song there`() {
        startShowing()
        pause(30_000)
        drops()
        end(31_000)
        passTo(now + PresencePlan.PAUSE_GRACE_MS)
        opens()
        hear(hello)
        hear(resumed)
        assertEquals(2, presences().size)
        assertNull("cleared on the session that showed it", activity(presences().last()))
        assertEquals(1, identifies())
    }

    @Test
    fun `turned off, the song goes at once with the line, and the player is no longer followed`() {
        startShowing()
        now = 10_000
        give(Input.Settings(on.copy(on = false)))
        assertNull(activity(presences().last()))
        assertEquals(listOf(1000), phone.closed)
        assertFalse(phone.following)
        assertEquals(GatewayMachine.Phase.CLOSED, driver.phase)
    }

    @Test
    fun `ten skips in three seconds send the song before them and the last one`() {
        startShowing()
        for (i in 1..10) {
            now += 300
            phone.playing = playing("Song $i")
            give(Input.Played)
        }
        assertEquals("sent before the pace allows", 1, presences().size)
        passTo(now + 5_000)
        assertEquals(listOf("Song", "Song 10"), presences().map { details(it) })
    }

    @Test
    fun `a sign-in the Keystore can't read for a moment is read again, never taken for a sign-out`() {
        give(Input.Settings(on))
        phone.playing = playing()
        give(Input.Played)
        give(Input.Token(null, failed = true, asked = phone.tokenAsks.last()))
        assertEquals(0, phone.notKept)
        assertTrue(phone.opened.isEmpty())
        passTo(now + 2_000)
        assertEquals("not asked again", 2, phone.tokenAsks.size)
        give(Input.Token(token, failed = false, asked = phone.tokenAsks.last()))
        assertEquals(listOf(DiscordApp.GATEWAY), phone.opened)
    }

    @Test
    fun `no sign-in kept after all is signed out, and nothing opens`() {
        give(Input.Settings(on))
        phone.playing = playing()
        give(Input.Played)
        give(Input.Token(null, failed = false, asked = phone.tokenAsks.last()))
        assertEquals(1, phone.notKept)
        assertEquals(GatewayMachine.Phase.CLOSED, driver.phase)
        passTo(now + 10 * 60_000)
        assertTrue(phone.opened.isEmpty())
    }

    @Test
    fun `Discord refusing the sign-in says so, and nothing connects again`() {
        startShowing()
        now = 10_000
        closedBy(4004)
        assertEquals(1, phone.refused)
        // Not even after the safety net's longest wait (watch): a sign-in Discord refused needs a new sign-in.
        passTo(now + 60 * 60_000)
        assertEquals(1, phone.opened.size)
        assertEquals(1, phone.tokenAsks.size)
    }

    @Test
    fun `a line Discord stopped comes back by itself a long while on, and is tried once in that while at most`() {
        // 17 Dec 2026: his status went while the music played on, and came back only when he restarted the app.
        startShowing()
        now = 10_000
        closedBy(4013)
        assertEquals(GatewayMachine.Phase.STOPPED, driver.phase)
        passTo(now + PresenceDriver.STOPPED_WAIT_MS - 1)
        assertEquals("tried again before the long wait was over", 1, phone.tokenAsks.size)
        assertEquals(1, phone.opened.size)

        // The wait over, the song still playing: a new line from nothing, the sign-in read again, as when the app starts.
        passTo(now + 1)
        assertEquals(2, phone.tokenAsks.size)
        give(Input.Token(token, failed = false, asked = phone.tokenAsks.last()))
        assertEquals(listOf(DiscordApp.GATEWAY, DiscordApp.GATEWAY), phone.opened)
        opens()
        hear(hello)
        assertEquals(2, identifies())
        hear(ready)
        assertEquals("the song shows again", listOf("Song", "Song"), presences().map { details(it) })

        // Stopped again at once: the next try waits the whole while again.
        now += 1_000
        closedBy(4013)
        passTo(now + PresenceDriver.STOPPED_WAIT_MS - 1)
        assertEquals(2, phone.tokenAsks.size)
        passTo(now + 1)
        assertEquals(3, phone.tokenAsks.size)
    }

    @Test
    fun `a line Discord stopped is tried again only while something is to show, and at once for a song after the wait`() {
        startShowing()
        now = 10_000
        closedBy(4012)
        // The queue ends a minute on: with nothing to show, nothing is tried, however long it waits.
        end(70_000)
        passTo(now + 2 * 60 * 60_000)
        assertEquals(1, phone.tokenAsks.size)
        assertEquals(listOf(DiscordApp.GATEWAY), phone.opened)

        // A song again, the long wait long over: the line comes back at once.
        phone.playing = playing("Another")
        give(Input.Played)
        assertEquals(2, phone.tokenAsks.size)
        give(Input.Token(token, failed = false, asked = phone.tokenAsks.last()))
        opens()
        hear(hello)
        hear(ready)
        assertEquals("Another", details(presences().last()))
    }

    @Test
    fun `a line stuck with no answer is made again from nothing a few minutes on, as an app restart makes it`() {
        startShowing()
        // The phone changes networks: the line drops, and the socket it comes back on opens but never hears HELLO.
        val dropped = 10_000L
        now = dropped
        drops()
        passTo(now + 1_000)
        assertEquals(listOf(DiscordApp.GATEWAY, resumeAt), phone.opened)
        opens()
        passTo(dropped + PresenceDriver.STUCK_MS - 1)
        assertEquals("made again while it could still come back", 2, phone.opened.size)
        assertTrue(phone.closed.isEmpty())

        // A few minutes on: that socket is closed, and a new line made at the gateway itself with the sign-in held.
        passTo(dropped + PresenceDriver.STUCK_MS)
        assertEquals(listOf(1000), phone.closed)
        assertEquals(listOf(DiscordApp.GATEWAY, resumeAt, DiscordApp.GATEWAY), phone.opened)
        assertEquals(1, phone.tokenAsks.size)
        opens()
        hear(hello)
        assertEquals(2, identifies())
        hear(ready)
        assertEquals("the song shows again", listOf("Song", "Song"), presences().map { details(it) })
    }

    /** Music plays and the line comes up with InterTune's application, its pictures' numbers not known yet. */
    private fun upWithApplication() {
        phone.artGiven = false
        driver = PresenceDriver(phone, labels, GatewayMachine(Random(3)), applicationId = "123")
        give(Input.Settings(on))
        phone.playing = playing()
        give(Input.Played)
        give(Input.Token(token, failed = false, asked = phone.tokenAsks.last()))
        opens()
        hear(hello)
        hear(ready)
    }

    private fun assets(frame: String): JsonObject? = activity(frame)?.get("assets")?.jsonObject

    @Test
    fun `on the sign-in's line the pictures go by Discord's numbers, asked for once, and the pause sign shows`() {
        // 17 Dec 2026, his profile: the pause sign went by its name, under which Discord serves nothing: an empty circle.
        upWithApplication()
        assertEquals("the numbers are asked for once", 1, phone.artAsks)
        assertTrue("the card waits a moment for them", presences().isEmpty())
        phone.artGiven = true
        give(Input.Cover)
        assertEquals("the logo by its number, the song's cover not there", "1001", assets(presences().single())!!["large_image"]!!.jsonPrimitive.content)

        pause(30_000)
        passTo(now + PresencePlan.PAUSE_GRACE_MS)
        val paused = assets(presences().last())!!
        assertEquals("1002" to "Paused", paused["small_image"]!!.jsonPrimitive.content to paused["small_text"]!!.jsonPrimitive.content)
        assertEquals("the sign says it: the artists alone", "Artist", activity(presences().last())!!["state"]!!.jsonPrimitive.content)
        assertEquals("asked for once only", 1, phone.artAsks)
    }

    @Test
    fun `the pictures' numbers not come, the card goes after its short wait without them, and they are asked for again a minute on`() {
        upWithApplication()
        assertTrue(presences().isEmpty())
        passTo(now + PresenceDriver.COVER_WAIT_MS)
        val shown = activity(presences().single())!!
        assertNull("no picture rather than an empty circle", shown["assets"])
        assertEquals("Song", shown["details"]!!.jsonPrimitive.content)

        pause(30_000)
        passTo(now + PresencePlan.PAUSE_GRACE_MS)
        assertEquals("the pause in words", "Paused · Artist", activity(presences().last())!!["state"]!!.jsonPrimitive.content)
        assertEquals("not asked again within the minute", 1, phone.artAsks)
        now = PresenceDriver.ART_RETRY_MS
        give(Input.Played)
        assertEquals("asked again a minute on", 2, phone.artAsks)
    }
}
