/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The lean beat (his yes of 15 Dec 2026 for 0.14, "the lean beat for everyone, no setting"). Measured that day, the one in
 * control of a room used 33 MB an hour and a guest 12 (experiments/features/room-data/RESULT.md): where it is every 2 s,
 * to every relay, each relay handing back the phone's own words. Now: every 6 s while nothing changes, at once on a
 * change, three quick beats after it; through three relays, those that carry the room; its own words dropped unread.
 */
class RoomBeatTest {

    @Test
    fun `while nothing changes the beat is six seconds apart, and after a change three come two seconds apart`() {
        val pace = BeatPace()
        assertEquals(6_000L, pace.gapMs())
        assertFalse(pace.due(now = 5_900L, lastSent = 0L))
        // Its loop looks once a second: a beat a hair early is due, never one a second early.
        assertTrue(pace.due(now = 5_950L, lastSent = 0L))
        pace.changed()
        val gaps = (1..5).map { pace.gapMs().also { pace.beat() } }
        assertEquals(listOf(2_000L, 2_000L, 2_000L, 6_000L, 6_000L), gaps)
        // A change in the middle of the quick ones starts them again.
        pace.changed()
        pace.beat()
        pace.changed()
        assertEquals(listOf(2_000L, 2_000L, 2_000L, 6_000L), (1..4).map { pace.gapMs().also { pace.beat() } })
    }

    /** The session's beat loop, once a second, over an hour of songs of 3.5 minutes: how many words on where it is. */
    private fun statesAnHour(pace: BeatPace?): Int {
        var sent = 0
        var lastSent = -1_000_000L
        for (t in 0L until 3_600_000L step 1_000L) {
            // A new song every 210 s: said at once by the player's events.
            if (t % 210_000L == 0L) {
                sent++
                lastSent = t
                pace?.changed()
                continue
            }
            val due = pace?.due(t, lastSent) ?: (t - lastSent >= TogetherMessage.HEARTBEAT_MS - 50)
            if (due) {
                sent++
                lastSent = t
                pace?.beat()
            }
        }
        return sent
    }

    @Test
    fun `an hour of music is about a third as many words on where it is`() {
        val before = statesAnHour(null)
        val now = statesAnHour(BeatPace())
        assertTrue("before: $before", before in 1_790..1_810)
        assertTrue("now: $now", now in 600..700)
    }

    private val a = "wss://a.example"
    private val b = "wss://b.example"
    private val c = "wss://c.example"
    private val d = "wss://d.example"
    private val e = "wss://e.example"
    private val open = listOf(a, b, c, d, e)
    private val now = 100_000L

    @Test
    fun `before anyone is heard the beat goes to three relays, those that hand this phone its own words back first`() {
        assertEquals(listOf(c, e, a), BeatRelays.pick(open, emptyMap(), echoes = setOf(c, e), now = now))
        assertEquals(listOf(a, b, c), BeatRelays.pick(open, emptyMap(), echoes = emptySet(), now = now))
    }

    @Test
    fun `a guest heard through some relays gets the beat through them`() {
        val heard = mapOf(b to mapOf("ana" to now - 1_000), d to mapOf("ana" to now - 2_000), e to mapOf("ana" to now - 500))
        assertEquals(listOf(b, d, e), BeatRelays.pick(open, heard, echoes = setOf(b, d, e), now = now))
        // One that brings the guest's words but not this phone's own back comes first: no copy of the beat comes home.
        val quiet = mapOf(c to mapOf("ana" to now - 1_000), d to mapOf("ana" to now - 1_000))
        assertEquals(listOf(c, d, a), BeatRelays.pick(open, quiet, echoes = setOf(d), now = now))
    }

    @Test
    fun `everyone heard gets the beat, a guest on a relay of its own too, and as many relays as that takes`() {
        // Ana comes through a, b and c, Leo through e alone: e is one of the three.
        val two = mapOf(a to mapOf("ana" to now), b to mapOf("ana" to now), c to mapOf("ana" to now), e to mapOf("leo" to now))
        assertEquals(listOf(a, e, b), BeatRelays.pick(open, two, echoes = emptySet(), now = now))
        // Four guests each on a relay of their own: four relays, never one of them left out.
        val four = mapOf(a to mapOf("ana" to now), b to mapOf("leo" to now), d to mapOf("zoe" to now), e to mapOf("bo" to now))
        assertEquals(setOf(a, b, d, e), BeatRelays.pick(open, four, echoes = emptySet(), now = now).toSet())
        // One relay that brings them all is enough for them, and the rest of the three are the next best.
        val all = mapOf(d to mapOf("ana" to now, "leo" to now), b to mapOf("ana" to now))
        assertEquals(listOf(d, b, a), BeatRelays.pick(open, all, echoes = emptySet(), now = now))
    }

    @Test
    fun `a word from long ago carries nothing, and fewer than three relays up get the beat all`() {
        val old = mapOf(b to mapOf("ana" to now - BeatRelays.CARRIES_MS - 1))
        assertEquals(listOf(a, b, c), BeatRelays.pick(open, old, echoes = emptySet(), now = now))
        assertEquals(listOf(a, d), BeatRelays.pick(listOf(a, d), emptyMap(), echoes = emptySet(), now = now))
        assertEquals(emptyList<String>(), BeatRelays.pick(emptyList(), emptyMap(), echoes = emptySet(), now = now))
        // A relay no longer up is never picked, whatever it brought.
        assertEquals(listOf(a, c, d), BeatRelays.pick(listOf(a, c, d), mapOf(b to mapOf("ana" to now)), echoes = emptySet(), now = now))
    }

    @Test
    fun `a phone's own word is known by its author before it is read`() {
        val me = "ab".repeat(32)
        val other = "cd".repeat(32)
        fun relayed(pubkey: String, spaced: Boolean = false) = if (spaced) {
            """["EVENT", "room", {"id": "${"0".repeat(64)}", "pubkey": "$pubkey", "created_at": 1, "kind": 21430, "tags": [], "content": "x", "sig": "s"}]"""
        } else {
            """["EVENT","room",{"id":"${"0".repeat(64)}","pubkey":"$pubkey","created_at":1,"kind":21430,"tags":[],"content":"x","sig":"s"}]"""
        }
        assertTrue(NostrEvent.byAuthor(relayed(me), me))
        assertTrue(NostrEvent.byAuthor(relayed(me, spaced = true), me))
        assertFalse(NostrEvent.byAuthor(relayed(other), me))
        // A key that only starts like this phone's is someone else's.
        assertFalse(NostrEvent.byAuthor(relayed(me + "ef"), me))
        assertFalse(NostrEvent.byAuthor("""["EOSE","room"]""", me))
        assertFalse(NostrEvent.byAuthor("""["OK","${"0".repeat(64)}",true,""]""", me))
        // Cut short in the middle of the key: not this phone's, as far as it says.
        assertFalse(NostrEvent.byAuthor("[\"EVENT\",\"room\",{\"pubkey\":\"" + me.take(10), me))
    }

    private val session = File("src/main/java/com/dd3boh/outertune/together/TogetherSession.kt").readText()
    private val nostr = File("src/main/java/com/dd3boh/outertune/together/Nostr.kt").readText()

    @Test
    fun `the beat is lean, and every change, every newcomer and every other word goes at once to every relay`() {
        val loop = session.substringAfter("// The leader's beat:").substringBefore("// A follower's pings:")
        assertTrue(loop, "if (beat.due(now, lastSentState) && sendState(lean = true)) beat.beat()" in loop)
        assertTrue(loop, "if (now - lastSentQueue >= QUEUE_EVERY_MS) sendQueue(lean = true)" in loop)
        assertTrue(loop, "delay(BeatPace.LOOK_MS)" in loop)
        // The player's events say a change at once, to every relay, and the quick beats follow it.
        val events = session.substringAfter("override fun onEvents(player: Player, events: Player.Events) {").substringBefore("fun start()")
        assertTrue(") sendState()\n" in events)
        val state = session.substringAfter("private fun sendState(").substringBefore("\n    }\n")
        assertTrue("toFew = lean," in state)
        assertTrue("if (!lean) beat.changed()" in state)
        // Only the beat goes to few relays: every other word to all.
        val send = session.substringAfter("private fun send(message: TogetherMessage, toFew: Boolean = false) {").substringBefore("\n    }\n")
        assertTrue("pool.publish(event, most = if (toFew) BeatRelays.MOST else null)" in send)
        assertEquals(2, Regex("""toFew = lean""").findAll(session).count())
        assertFalse("toFew = true" in session)
    }

    @Test
    fun `a newcomer and a phone back after a silence get where the room is and its queue at once`() {
        val event = session.substringAfter("private fun onEvent(event: NostrEvent) {").substringBefore("\n    }\n")
        val answer = event.substringAfter("if (leading && heard.silentFor(from, now) > BACK_AFTER_MS) {").substringBefore("}")
        assertTrue(answer, "sendQueue(pictures = true)" in answer && "sendState()" in answer && "queueSoon()" in answer)
        // Asked before this word counts as heard.
        assertTrue(event.indexOf("heard.silentFor(from, now)") < event.indexOf("heard[from] = now"))
        assertTrue("private const val BACK_AFTER_MS = 2 * TogetherMessage.HERE_MS" in session)
        val heard = RoomPresence(timeoutMs = 45_000L)
        assertEquals(Long.MAX_VALUE, heard.silentFor("ana", now = 1_000L))
        heard["ana"] = 1_000L
        assertEquals(19_000L, heard.silentFor("ana", now = 20_000L))
    }

    @Test
    fun `the room's pool drops this phone's own words before it reads them`() {
        assertTrue("        own = me,\n    )\n    private var gap = ClockGap()" in session)
        val handler = nostr.substringAfter("override fun onMessage(webSocket: WebSocket, text: String) {").substringBefore("override fun onClosed(")
        val drop = handler.indexOf("if (own != null && NostrEvent.byAuthor(text, own)) {")
        assertTrue(handler, drop > 0)
        assertTrue(drop < handler.indexOf("Json.parseToJsonElement(text)"))
        assertTrue(drop < handler.indexOf("event.valid()"))
    }
}
