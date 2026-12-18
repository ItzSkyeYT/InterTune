/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.discord

import com.dd3boh.outertune.discord.GatewayMachine.Action
import com.dd3boh.outertune.discord.GatewayMachine.Frame
import com.dd3boh.outertune.discord.GatewayMachine.Phase
import com.dd3boh.outertune.discord.GatewayMachine.Timer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Discord's gateway protocol, the way InterTune keeps it (GatewayMachine): identify or resume, the beat and a dead line,
 * Discord's own requests (op 1, 7 and 9), what each close code does, and the waits between tries.
 */
class GatewayMachineTest {

    private val resumeAt = "wss://gateway-us-east1-b.discord.gg/?v=10&encoding=json"
    private val hello = GatewayMessage(op = 10, heartbeatInterval = 41_250)
    private val ack = GatewayMessage(op = 11)
    private fun ready(
        session: String = "s1",
        resume: String? = "wss://gateway-us-east1-b.discord.gg",
        seq: Long = 1,
        statuses: Map<String, String> = emptyMap(),
    ) = GatewayMessage(op = 0, seq = seq, type = "READY", sessionId = session, resumeUrl = resume, statuses = statuses)

    private val resumed = GatewayMessage(op = 0, seq = 9, type = "RESUMED")

    /** A machine with a session up, at [now]; its first beat's time with it. */
    private fun readyMachine(seed: Int = 1, now: Long = 0, given: GatewayMessage = ready()): Pair<GatewayMachine, Long> {
        val m = GatewayMachine(Random(seed))
        m.want()
        m.opened()
        val beat = m.heard(hello, now).filterIsInstance<Action.Wake>().single().at
        assertEquals(listOf(Action.Ready(fresh = true)), m.heard(given, now))
        return m to beat
    }

    private fun List<Action>.wake(): Action.Wake = filterIsInstance<Action.Wake>().single()

    @Test
    fun `HELLO gives IDENTIFY on a new line and RESUME on one coming back`() {
        val m = GatewayMachine(Random(1))
        assertEquals(listOf(Action.Connect(DiscordApp.GATEWAY)), m.want())
        assertEquals("a second want opens nothing more", emptyList<Action>(), m.want())
        assertEquals(Phase.CONNECTING, m.phase)
        m.opened()
        val first = m.heard(hello, 0)
        assertEquals(Action.Send(Frame.Identify), first[0])
        assertEquals(Phase.IDENTIFYING, m.phase)
        assertFalse("not ready before READY", m.ready)
        assertEquals(listOf(Action.Ready(fresh = true)), m.heard(ready(seq = 4), 100))
        assertTrue(m.ready)

        // The network drops: the session is resumed where READY said, from the last number heard.
        val retry = m.closed(null, 1_000).wake()
        assertEquals(Timer.RETRY, retry.timer)
        assertEquals(Phase.WAITING, m.phase)
        assertEquals("early, nothing", emptyList<Action>(), m.timer(Timer.RETRY, retry.at - 1))
        assertEquals(listOf(Action.Connect(resumeAt)), m.timer(Timer.RETRY, retry.at))
        m.opened()
        assertEquals(Action.Send(Frame.Resume("s1", 4)), m.heard(hello, retry.at + 10)[0])
        assertEquals(Phase.RESUMING, m.phase)
        assertEquals(listOf(Action.Ready(fresh = false)), m.heard(resumed, retry.at + 20))
        assertTrue(m.ready)
    }

    @Test
    fun `the first beat falls within the interval, then one each interval`() {
        val firsts = (0 until 200).map { seed ->
            val m = GatewayMachine(Random(seed))
            m.want()
            m.opened()
            m.heard(hello, 1_000).wake().at
        }
        assertTrue(firsts.toString(), firsts.all { it in 1_000 until 1_000 + 41_250 })
        assertTrue("always the same moment", firsts.toSet().size > 100)

        val (m, beat) = readyMachine()
        val after = m.timer(Timer.BEAT, beat)
        assertEquals(Action.Send(Frame.Heartbeat(1)), after[0])
        assertEquals(beat + 41_250, after.wake().at)
        assertEquals("a beat that is not due yet, nothing", emptyList<Action>(), m.timer(Timer.BEAT, beat + 41_249))
    }

    @Test
    fun `a beat with no acknowledgement by the next closes, keeping the session, and resumes`() {
        val (m, beat) = readyMachine()
        m.timer(Timer.BEAT, beat)
        m.heard(ack, beat + 50)
        val second = beat + 41_250
        assertEquals(Action.Send(Frame.Heartbeat(1)), m.timer(Timer.BEAT, second)[0])
        // No ACK this time.
        val dead = m.timer(Timer.BEAT, second + 41_250)
        assertEquals(listOf(Action.Close(4000), Action.Connect(resumeAt)), dead)
        assertFalse(Action.Close(1000) in dead)
        m.opened()
        assertEquals(Action.Send(Frame.Resume("s1", 1)), m.heard(hello, second + 41_300)[0])
    }

    @Test
    fun `op 1 is a beat at once, op 7 resumes at once, and op 9 identifies or resumes a moment later`() {
        run {
            val (m, _) = readyMachine()
            m.heard(GatewayMessage(op = 0, seq = 6, type = "PRESENCES_REPLACE"), 10)
            assertEquals(listOf(Action.Send(Frame.Heartbeat(6))), m.heard(GatewayMessage(op = 1), 20))
        }
        run {
            val (m, _) = readyMachine()
            assertEquals(listOf(Action.Close(4000), Action.Connect(resumeAt)), m.heard(GatewayMessage(op = 7), 30))
            m.opened()
            assertEquals(Action.Send(Frame.Resume("s1", 1)), m.heard(hello, 40)[0])
        }
        run {
            // Op 9, not resumable: the session is gone, IDENTIFY again on the same socket after 1 to 5 s.
            val (m, _) = readyMachine()
            val again = m.heard(GatewayMessage(op = 9, resumable = false), 1_000).wake()
            assertEquals(Timer.AGAIN, again.timer)
            assertTrue(again.at.toString(), again.at in 2_000..6_000)
            assertFalse(m.ready)
            assertEquals(emptyList<Action>(), m.timer(Timer.AGAIN, again.at - 1))
            assertEquals(listOf(Action.Send(Frame.Identify)), m.timer(Timer.AGAIN, again.at))
            assertEquals(listOf(Action.Ready(fresh = true)), m.heard(ready(session = "s2"), again.at + 100))
        }
        run {
            // Op 9, resumable: RESUME after the wait.
            val (m, _) = readyMachine()
            val again = m.heard(GatewayMessage(op = 9, resumable = true), 1_000).wake()
            assertEquals(listOf(Action.Send(Frame.Resume("s1", 1))), m.timer(Timer.AGAIN, again.at))
        }
    }

    @Test
    fun `every close code does what Discord's table says`() {
        // 4004: the sign-in is refused. No retry.
        run {
            val (m, _) = readyMachine()
            assertEquals(listOf(Action.SignedOut), m.closed(4004, 100))
            assertEquals(Phase.CLOSED, m.phase)
            assertEquals(emptyList<Action>(), m.timer(Timer.RETRY, Long.MAX_VALUE))
        }
        // 4008: too much too fast, a minute's wait, then the session again.
        run {
            val (m, _) = readyMachine()
            val wait = m.closed(4008, 100).wake()
            assertEquals(100 + 60_000L, wait.at)
            assertEquals(listOf(Action.Connect(resumeAt)), m.timer(Timer.RETRY, wait.at))
        }
        // 4003, 4005, 4007, 4009: the session is lost, IDENTIFY at the gateway itself.
        for (code in listOf(4003, 4005, 4007, 4009)) {
            val (m, _) = readyMachine()
            val wait = m.closed(code, 100).wake()
            assertEquals("$code", listOf(Action.Connect(DiscordApp.GATEWAY)), m.timer(Timer.RETRY, wait.at))
            m.opened()
            assertEquals("$code", Action.Send(Frame.Identify), m.heard(hello, wait.at + 1)[0])
        }
        // 4010 to 4014: stopped, and nothing opens again until a reset (a new sign-in, or PresenceDriver a long while on).
        for (code in 4010..4014) {
            val (m, _) = readyMachine()
            assertEquals("$code", listOf(Action.Stopped), m.closed(code, 100))
            assertEquals(Phase.STOPPED, m.phase)
            assertEquals("$code", emptyList<Action>(), m.want())
            assertEquals("$code", emptyList<Action>(), m.drop())
            assertEquals(Phase.STOPPED, m.phase)
            m.reset()
            assertEquals("$code", listOf(Action.Connect(DiscordApp.GATEWAY)), m.want())
        }
        // Anything else, a network gone included: resumed.
        for (code in listOf(4000, 4001, 4002, 1000, 1001, 1006, null)) {
            val (m, _) = readyMachine()
            val wait = m.closed(code, 100).wake()
            assertEquals("$code", listOf(Action.Connect(resumeAt)), m.timer(Timer.RETRY, wait.at))
            m.opened()
            assertEquals("$code", Action.Send(Frame.Resume("s1", 1)), m.heard(hello, wait.at + 1)[0])
        }
    }

    @Test
    fun `a line wanted only for a clear resumes its session, but never makes a new one`() {
        // The session is still Discord's: resumed, so the clear can go on it.
        run {
            val (m, _) = readyMachine()
            val wait = m.closed(null, 100).wake()
            assertEquals(emptyList<Action>(), m.onlyResume())
            assertEquals(listOf(Action.Connect(resumeAt)), m.timer(Timer.RETRY, wait.at))
            m.opened()
            assertEquals(Action.Send(Frame.Resume("s1", 1)), m.heard(hello, wait.at + 1)[0])
            assertEquals(listOf(Action.Ready(fresh = false)), m.heard(resumed, wait.at + 2))
        }
        // Discord no longer holds it: the activity went with it, so the line closes in place of an IDENTIFY.
        run {
            val (m, _) = readyMachine()
            val wait = m.closed(null, 100).wake()
            m.onlyResume()
            m.timer(Timer.RETRY, wait.at)
            m.opened()
            m.heard(hello, wait.at + 1)
            assertEquals(listOf(Action.Close(1000), Action.Lost), m.heard(GatewayMessage(op = 9, resumable = false), wait.at + 2))
            assertEquals(Phase.CLOSED, m.phase)
            assertEquals(emptyList<Action>(), m.timer(Timer.AGAIN, Long.MAX_VALUE))
            assertEquals(emptyList<Action>(), m.timer(Timer.RETRY, Long.MAX_VALUE))
        }
        // A close that loses the session: no new line at all.
        for (code in listOf(4003, 4005, 4007, 4009)) {
            val (m, _) = readyMachine()
            m.onlyResume()
            assertEquals("$code", listOf(Action.Lost), m.closed(code, 100))
            assertEquals(Phase.CLOSED, m.phase)
        }
        // Op 9 heard first, the clear after: the IDENTIFY it was waiting to send is never sent.
        run {
            val (m, _) = readyMachine()
            m.heard(GatewayMessage(op = 9, resumable = false), 1_000)
            assertEquals(listOf(Action.Close(1000), Action.Lost), m.onlyResume())
            assertEquals(emptyList<Action>(), m.timer(Timer.AGAIN, Long.MAX_VALUE))
        }
        // An IDENTIFY sent already: its READY is not waited for.
        run {
            val m = GatewayMachine(Random(1))
            m.want()
            m.opened()
            m.heard(hello, 0)
            assertEquals(Phase.IDENTIFYING, m.phase)
            assertEquals(listOf(Action.Close(1000), Action.Lost), m.onlyResume())
        }
        // Something to show again: a new session may be made again.
        run {
            val (m, _) = readyMachine()
            m.onlyResume()
            m.closed(4009, 100)
            assertEquals(listOf(Action.Connect(DiscordApp.GATEWAY)), m.want())
            m.opened()
            assertEquals(Action.Send(Frame.Identify), m.heard(hello, 200)[0])
        }
    }

    @Test
    fun `the waits grow to a minute, each with a random part, only while wanted, and start again at READY`() {
        val m = GatewayMachine(Random(7))
        m.want()
        var now = 0L
        val waits = (0 until 9).map { i ->
            val wait = m.closed(null, now).wake()
            val waited = wait.at - now
            val full = minOf(60_000L, 1_000L shl i)
            assertTrue("try $i waited $waited", waited in full / 2..full)
            now = wait.at
            assertEquals(listOf(Action.Connect(DiscordApp.GATEWAY)), m.timer(Timer.RETRY, now))
            waited
        }
        assertTrue(waits.toString(), waits.last() >= 30_000)
        m.opened()
        m.heard(hello, now)
        m.heard(ready(), now)
        val afterReady = m.closed(null, now).wake().at - now
        assertTrue("READY did not start the waits again: $afterReady", afterReady in 500L..1_000L)

        // No longer wanted: the wait ends in nothing.
        m.drop()
        assertEquals(emptyList<Action>(), m.timer(Timer.RETRY, Long.MAX_VALUE))
        assertEquals(Phase.CLOSED, m.phase)
    }

    @Test
    fun `reset makes a new line from any phase, as a machine made new would, and the old line's timers do nothing`() {
        // A machine in [phase]: a line can stick in any of them while something waits to show, and PresenceDriver's
        // safety net resets it there. Every phase is here, or this does not compile.
        fun machineIn(phase: Phase): GatewayMachine = when (phase) {
            Phase.CLOSED -> GatewayMachine(Random(1))
            Phase.CONNECTING -> GatewayMachine(Random(1)).apply { want() }
            Phase.HELLO -> GatewayMachine(Random(1)).apply { want(); opened() }
            Phase.IDENTIFYING -> GatewayMachine(Random(1)).apply { want(); opened(); heard(hello, 0) }
            Phase.RESUMING -> readyMachine().first.apply {
                closed(null, 10)
                timer(Timer.RETRY, 60_000)
                opened()
                heard(hello, 60_000)
            }
            Phase.READY -> readyMachine().first
            Phase.INVALID -> readyMachine().first.apply { heard(GatewayMessage(op = 9, resumable = true), 10) }
            Phase.WAITING -> readyMachine().first.apply { closed(null, 10) }
            Phase.STOPPED -> readyMachine().first.apply { closed(4014, 10) }
        }
        for (phase in Phase.entries) {
            val m = machineIn(phase)
            assertEquals(phase, m.phase)
            // Closed with 1000 where a socket is, which ends the session and what it showed.
            val closes = if (m.hasSocket) listOf<Action>(Action.Close(1000)) else emptyList<Action>()
            assertEquals("$phase", closes, m.reset())
            assertEquals("$phase", Phase.CLOSED, m.phase)
            assertEquals("$phase", "unknown", m.status)
            for (timer in Timer.entries) assertEquals("$phase $timer", emptyList<Action>(), m.timer(timer, Long.MAX_VALUE))
            assertEquals("$phase", emptyList<Action>(), m.closed(null, 100_000))
            // A new session at the gateway itself: nothing of the old one is resumed.
            assertEquals("$phase", listOf(Action.Connect(DiscordApp.GATEWAY)), m.want())
            m.opened()
            assertEquals("$phase", Action.Send(Frame.Identify), m.heard(hello, 100_000)[0])
            assertEquals("$phase", listOf(Action.Ready(fresh = true)), m.heard(ready(session = "s2"), 100_000))
        }
    }

    @Test
    fun `drop closes with 1000, ends the session, and the next line identifies`() {
        val (m, beat) = readyMachine()
        assertEquals(listOf(Action.Close(1000)), m.drop())
        assertEquals(Phase.CLOSED, m.phase)
        assertEquals("a beat after the drop, nothing", emptyList<Action>(), m.timer(Timer.BEAT, beat))
        assertEquals("a late close of the socket, nothing", emptyList<Action>(), m.closed(1000, 10))
        assertEquals(listOf(Action.Connect(DiscordApp.GATEWAY)), m.want())
        m.opened()
        assertEquals(Action.Send(Frame.Identify), m.heard(hello, 20)[0])
        assertEquals("a socket that never opened is not closed", emptyList<Action>(), GatewayMachine().drop())
    }

    @Test
    fun `a resume address that is not one of Discord's gateways is refused`() {
        for (given in listOf("wss://evil.example", "wss://discord.gg.evil.example", "ws://gateway.discord.gg", "https://gateway.discord.gg", "wss://user@gateway.discord.gg", "wss://gateway.discord.gg:8443", "", null)) {
            assertNull("$given", DiscordApp.resumeAddress(given))
        }
        assertEquals(resumeAt, DiscordApp.resumeAddress("wss://gateway-us-east1-b.discord.gg"))
        assertEquals("wss://discord.gg/?v=10&encoding=json", DiscordApp.resumeAddress("wss://discord.gg/some/path?x=1"))

        // READY naming another host: the session is resumed at the gateway itself.
        val (m, _) = readyMachine(given = ready(resume = "wss://evil.example"))
        val wait = m.closed(null, 100).wake()
        assertEquals(listOf(Action.Connect(DiscordApp.GATEWAY)), m.timer(Timer.RETRY, wait.at))
        m.opened()
        assertEquals(Action.Send(Frame.Resume("s1", 1)), m.heard(hello, wait.at + 1)[0])
    }

    @Test
    fun `the status is the one Discord gives this session, never one of InterTune's`() {
        val (fresh, _) = readyMachine()
        assertEquals("until Discord says, Discord gives it", "unknown", fresh.status)

        val (m, _) = readyMachine(given = ready(statuses = mapOf("other" to "online", "s1" to "dnd")))
        assertEquals("dnd", m.status)
        val replace = { statuses: Map<String, String> -> GatewayMessage(op = 0, seq = 2, type = "SESSIONS_REPLACE", statuses = statuses) }
        assertEquals(listOf(Action.StatusChanged), m.heard(replace(mapOf("all" to "online", "s1" to "idle")), 10))
        assertEquals("idle", m.status)
        assertEquals("the same again, nothing", emptyList<Action>(), m.heard(replace(mapOf("s1" to "idle")), 20))
        assertEquals("another session's, nothing", emptyList<Action>(), m.heard(replace(mapOf("all" to "dnd", "other" to "dnd")), 30))
        // An invisible session is reported offline, and offline is never sent: invisible it stays.
        assertEquals(listOf(Action.StatusChanged), m.heard(replace(mapOf("s1" to "offline")), 40))
        assertEquals("invisible", m.status)
        assertEquals("a status Discord may invent, nothing", emptyList<Action>(), m.heard(replace(mapOf("s1" to "streaming")), 50))
        assertEquals("invisible", m.status)
    }
}
