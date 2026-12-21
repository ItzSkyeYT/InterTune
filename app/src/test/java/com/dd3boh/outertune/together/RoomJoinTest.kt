/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

import com.dd3boh.outertune.utils.ReportTrail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * His two phones, 21 Nov 2026: a room made on the S25U, its QR scanned on the Pixel, the room closed on the S25U while the
 * Pixel showed its Join, then Join. The Pixel joined anyway and waited on a ghost of the host, for six hours: a relay had
 * kept the host's last words, the guest took them as live, and the host's close, handed on first, was passed over
 * because the guest did not know yet who had made the room. Now what a relay kept is history, a close is never passed
 * over, a guest that joins is in only once the room answers live, and nothing in a room takes the app down.
 */
class RoomJoinTest {

    private fun main(path: String) = File("src/main/java/com/dd3boh/outertune/$path").readText()
    private val session by lazy { main("together/TogetherSession.kt") }

    @Test
    fun `a close counts whichever comes first, the close or the word that its sender made the room`() {
        val closeFirst = RoomEnds()
        assertFalse("a stranger's close alone ends nothing", closeFirst.end("host"))
        assertTrue("its sender turns out to have made the room", closeFirst.owner("host"))

        val ownerFirst = RoomEnds()
        assertFalse(ownerFirst.owner("host"))
        assertTrue(ownerFirst.end("host"))

        // Only the one who made the room can close it.
        val other = RoomEnds()
        assertFalse(other.owner("host"))
        assertFalse(other.end("guest"))
        assertFalse(other.owner("someone else"))
    }

    @Test
    fun `a guest gives up only after the wait with a relay up, never for want of a network`() {
        assertEquals(15_000L, JoinCheck.WAIT_MS)
        assertFalse(JoinCheck.nobody(now = 10_000, lookingSince = 0, relays = 3))
        assertTrue(JoinCheck.nobody(now = 15_001, lookingSince = 0, relays = 3))
        assertFalse("no relay up: not an empty room", JoinCheck.nobody(now = 60_000, lookingSince = 0, relays = 0))
        // The session moves the start of the wait on while no relay answers.
        val relays = session.substringAfter("pool.connected.collect { n ->").substringBefore("\n            }\n")
        assertTrue(relays, "if (n == 0) lookingSince = System.currentTimeMillis()" in relays)
    }

    @Test
    fun `what a relay kept is history, and only says who made the room and whether it was closed`() {
        assertTrue(session.contains("scope.launch { pool.events.collect { onIncoming(it) } }"))
        val incoming = session.substringAfter("private fun onIncoming(incoming: Incoming) {").substringBefore("\n    }\n")
        assertTrue(incoming, "if (incoming.live) onEvent(incoming.event) else fromBefore(incoming.event)" in incoming)
        val before = session.substringAfter("private fun fromBefore(event: NostrEvent) {").substringBefore("\n    }\n")
        // It never makes anyone heard, the host answered or a song followed.
        for (live in listOf("heard[", "ownerHeardAt", "lastState", "answered(", "lead(", "ownerKey =")) {
            assertFalse("history touches $live", live in before)
        }
        assertTrue(before, "message is TogetherMessage.Here && message.owner -> ends.owner(from)" in before)
        assertTrue(before, "message == TogetherMessage.End -> from == ownerKey || ends.end(from)" in before)
    }

    @Test
    fun `a live close is never passed over, and a room whose maker closed it ends at once`() {
        val event = session.substringAfter("private fun onEvent(event: NostrEvent) {").substringBefore("\n    }\n\n")
        assertTrue(event, "TogetherMessage.End -> if (from == ownerKey || ends.end(from) && believed()) {" in event)
        assertTrue(event, "if (message.owner && ends.owner(from) && (from == ownerKey || believed())) {" in event)
    }

    @Test
    fun `while the host is heard nobody else is taken for it`() {
        assertFalse(RoomEnds.believed(hosting = false, hostKnown = true, hostAway = false))
        for (known in listOf(true, false)) for (away in listOf(true, false)) {
            assertFalse("on the host's own phone", RoomEnds.believed(hosting = true, hostKnown = known, hostAway = away))
        }
        // What the word is kept for: a close that came before the word of who made the room, and the close of a host this
        // phone never heard take the room, once the one before has gone quiet.
        assertTrue(RoomEnds.believed(hosting = false, hostKnown = false, hostAway = false))
        assertTrue(RoomEnds.believed(hosting = false, hostKnown = true, hostAway = true))
        // It goes by the host's own silence, as the line saying the host is away does, and every place asks it.
        val rule = session.substringAfter("private fun believed(): Boolean = RoomEnds.believed(").substringBefore("\n    )\n")
        assertTrue(rule, "hosting = owner," in rule && "hostKnown = ownerKey != null," in rule)
        assertTrue(rule, "HostAbsence.away(System.currentTimeMillis(), maxOf(ownerHeardAt, startedAt))" in rule)
        val before = session.substringAfter("private fun fromBefore(event: NostrEvent) {").substringBefore("\n    }\n")
        assertEquals(2, Regex("""believed\(\)""").findAll(before).count())
        assertTrue("private fun isHost(key: String, said: Boolean): Boolean = key == ownerKey || said && believed()" in session)
        assertTrue("val joined = owner && newcomer && !isHost(from, message.owner)" in session)
        assertTrue("owner = isHost(key, saidOwner)," in session)
    }

    @Test
    fun `a guest that joins now is in once the host or the leader answers live, else it leaves with a line`() {
        assertTrue(session.contains("private val joiningNow = !owner && hostHeardAt == 0L"))
        val event = session.substringAfter("private fun onEvent(event: NostrEvent) {").substringBefore("\n    }\n\n")
        assertTrue(event, "if (answeredAt == 0L && !owner && (from == ownerKey || from == leaderKey)) answered(now)" in event)
        val watch = session.substringAfter("private fun watchHost() {").substringBefore("\n    }\n")
        assertTrue(watch, "if (joiningNow && answeredAt == 0L) {" in watch)
        assertTrue(watch, "JoinCheck.nobody(now, lookingSince, _status.value.relaysConnected)" in watch)
        val nobody = session.substringAfter("private fun nobodyAnswered(").substringBefore("\n    }\n")
        assertTrue(nobody, "closed(R.string.together_nobody)" in nobody)
    }

    @Test
    fun `nothing in a room takes the app down`() {
        assertTrue(session.contains("private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + failure)"))
        val failed = session.substringAfter("private fun failed(e: Throwable) {").substringBefore("\n    }\n")
        assertTrue(failed, "closed(R.string.together_failed)" in failed)
        assertTrue(failed, "ReportTrail.thisRun.room(ReportTrail.Room.FAILED)" in failed)
        val incoming = session.substringAfter("private fun onIncoming(incoming: Incoming) {").substringBefore("\n    }\n")
        assertTrue(incoming, "ReportTrail.thisRun.room(ReportTrail.Room.BAD_WORD)" in incoming)
    }

    @Test
    fun `a room's moments go into a report, and never its code or anyone's name`() {
        val trail = main("utils/ReportTrail.kt")
        val words = Regex("""^\s+[A-Z_]+\("([^"]*)"\),?$""", RegexOption.MULTILINE)
            .findAll(trail.substringAfter("enum class Room(val words: String) {").substringBefore("\n    }\n"))
            .map { it.groupValues[1] }.toList()
        // Every step's words read, however many steps there are.
        assertEquals(ReportTrail.Room.entries.size, words.size)
        words.forEach { assertFalse(it, '$' in it || '%' in it) }
        // The session's log lines that reports keep never carry the code.
        assertFalse(Regex("""Log\.[iwe]\(TAG, "[^"\n]*\$\{?code\b""").containsMatchIn(session))
        assertTrue(main("utils/ProblemLog.kt").contains("\"Together\",\n    )"))
    }

    @Test
    fun `the new lines have their words in English and French`() {
        for (xml in listOf("src/main/res/values/strings-ot.xml", "src/main/res/values-fr/strings-ot.xml").map { File(it).readText() }) {
            for (name in listOf("together_nobody", "together_failed", "together_joining", "together_youre_in", "together_someone_joined", "together_someone")) {
                val text = Regex("""<string name="$name">([^<]*)</string>""").find(xml)?.groupValues?.get(1)
                assertTrue("$name is missing", text != null)
                assertTrue("$name: two sentences at most", text!!.split(Regex("""[.!?](\s|$)""")).count { it.isNotBlank() } <= 2)
                assertFalse("$name: apostrophe not escaped", Regex("""(?<!\\)'""").containsMatchIn(text))
            }
        }
    }

    @Test
    fun `on a phone on its side the room sheet has a slim top`() {
        // His S25U, 21 Nov 2026: about 90dp above the title, and Close the room off the bottom of the screen.
        val sheet = main("ui/dialog/TogetherDialog.kt").substringAfter("fun TogetherSheet(").substringBefore("    ) {\n")
        assertTrue(sheet, "dragHandle = if (landscape.active) ({ SlimDragHandle() }) else ({ BottomSheetDefaults.DragHandle() })" in sheet)
        assertTrue(sheet, "if (landscape.active) WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)\n" in sheet)
        val handle = main("ui/dialog/TogetherDialog.kt").substringAfter("private fun SlimDragHandle() {").substringBefore("\n}\n")
        assertTrue(handle, "Modifier.padding(vertical = 8.dp)" in handle)
    }

    @Test
    fun `the host sees a newcomer come in, and a guest sees it is joining and then in`() {
        // His word of 21 Nov 2026: no sign on the S25U that the Pixel was joining, nor on the Pixel after Join.
        val event = session.substringAfter("private fun onEvent(event: NostrEvent) {").substringBefore("\n    }\n\n")
        assertTrue(event, "val newcomer = from !in said" in event)
        assertTrue(event, "val joined = owner && newcomer && !isHost(from, message.owner)" in event)
        // by the name they chose, once the proof of InterTune's developer in their Here is checked (DevBadge), else at once
        assertTrue(event, "if (joined) joinedLine(message.name, ok)" in event)
        assertTrue(event, "} else if (joined) {\n                joinedLine(message.name, devs.proven(from))" in event)
        val line = session.substringAfter("private fun joinedLine(name: String, dev: Boolean) {").substringBefore("\n    }\n")
        assertTrue(line, "R.string.together_someone_joined" in line)
        assertTrue(session.contains("if (joiningNow) Toaster.show(service, R.string.together_joining)"))
        val answered = session.substringAfter("private fun answered(now: Long) {").substringBefore("\n    }\n")
        assertTrue(answered, "if (joiningNow) Toaster.show(service, R.string.together_youre_in)" in answered)
    }
}
