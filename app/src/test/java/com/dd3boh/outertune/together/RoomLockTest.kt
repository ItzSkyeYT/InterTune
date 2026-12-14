/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Locked rooms (Unreleased.ROOM_LOCK). His ask of 22 Nov 2026: rooms "locked down too so no one can join even if they
 * have the code". The host locks the room: the people in it stay, moved to a new code each is told alone and keeping
 * their keys; someone new is told plainly that the room is locked, at the old code or the new one; unlocking lets
 * people in again, by the old invites too. The decisions are RoomLock's and tested here; the session's wiring is read
 * from the source, as a room and its relays cannot be had in a unit test.
 */
class RoomLockTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val src = File("src/main/java/com/dd3boh/outertune")
    private val session = File(src, "together/TogetherSession.kt").readText()
    private val service = File(src, "playback/MusicService.kt").readText()
    private val sheet = File(src, "ui/dialog/TogetherDialog.kt").readText()

    private val host = "ab".repeat(32)
    private val dvd = "cd".repeat(32)
    private val newcomer = "ef".repeat(32)
    private val code = RoomCode.parse("K7QXM2PA9DTZ")!!
    private val other = RoomCode.parse("ABCDEFGHJKLM")!!

    /** The text of the function that starts with [signature]: from its opening brace to the one that closes it. */
    private fun body(text: String, signature: String): String {
        val from = text.indexOf(signature)
        assertTrue("no $signature", from >= 0)
        val open = text.indexOf('{', from)
        var depth = 0
        var i = open
        while (i < text.length) {
            when (text[i]) {
                '{' -> depth++
                '}' -> if (--depth == 0) return text.substring(open, i + 1)
            }
            i++
        }
        error("no end to $signature")
    }

    /** The room [code] locked at 1 s with the host and dvd in it. */
    private fun locked() = RoomLock().locking(code, listOf(host, dvd), now = 1_000L)

    // ---- the lock's word in the protocol ----

    @Test
    fun `the lock's words go and come back whole, and only from the phone that sealed them`() {
        val here = TogetherMessage.Here("Mel", owner = true, lead = host, locked = true)
        assertEquals(here, TogetherMessage.decodeFrom(TogetherMessage.encode(here, sender = host), host))
        val move = TogetherMessage.Move(dvd, "c2VhbGVk", locked = true)
        assertEquals(move, TogetherMessage.decodeFrom(TogetherMessage.encode(move, sender = host), host))
        val out = TogetherMessage.LockedOut(newcomer)
        assertEquals(out, TogetherMessage.decodeFrom(TogetherMessage.encode(out, sender = host), host))
        assertNull(TogetherMessage.decodeFrom(TogetherMessage.encode(out, sender = host), newcomer))
    }

    @Test
    fun `a room never locked says nothing of it, so its words are what they always were`() {
        val here = TogetherMessage.encode(TogetherMessage.Here("Mel", owner = true, lead = host), sender = host)
        assertFalse(here, "locked" in here)
        val move = TogetherMessage.encode(TogetherMessage.Move(dvd, "c2VhbGVk"), sender = host)
        assertEquals("""{"t":"move","to":"$dvd","code":"c2VhbGVk","k":"$host"}""", move)
        // A guest's Here never says it, whatever its phone holds.
        val sayHere = session.substringAfter("private fun sayHere() = send(").substringBefore("\n    )\n")
        assertTrue(sayHere, "locked = owner && roomLock.locked," in sayHere)
    }

    // ---- an old peer's view ----

    @Test
    fun `a build from before locks reads a locked room's words as it always did, and drops the new one unread`() {
        // What it reads of the owner's Here and of a Move, by name and untouched; the lock is one more field it never asks for.
        val here = Json.parseToJsonElement(
            TogetherMessage.encode(TogetherMessage.Here("Mel", owner = true, lead = host, locked = true), sender = host)
        ).jsonObject
        assertEquals("here", here["t"]!!.jsonPrimitive.content)
        assertEquals("Mel", here["name"]!!.jsonPrimitive.content)
        assertTrue(here["owner"]!!.jsonPrimitive.boolean)
        assertEquals(host, here["lead"]!!.jsonPrimitive.content)
        val move = Json.parseToJsonElement(TogetherMessage.encode(TogetherMessage.Move(dvd, "c2VhbGVk", locked = true), sender = host)).jsonObject
        assertEquals("move", move["t"]!!.jsonPrimitive.content)
        assertEquals(dvd, move["to"]!!.jsonPrimitive.content)
        assertEquals("c2VhbGVk", move["code"]!!.jsonPrimitive.content)
        // The words a build before locks knows, 0.13.1's (v0.13.1): LockedOut is none of them, so its decoder passes it
        // over ("else -> null"), the newcomer hears no answer and leaves when nobody answers (JoinCheck).
        val known = setOf(
            "state", "ping", "pong", "here", "suggest", "queue", "arrange", "propose", "notnow", "control", "kick", "move", "end", "bye",
        )
        val out = Json.parseToJsonElement(TogetherMessage.encode(TogetherMessage.LockedOut(newcomer), sender = host)).jsonObject
        assertFalse(out["t"]!!.jsonPrimitive.content in known)
    }

    @Test
    fun `an owner on an older build says nothing of a lock, and its room is open`() {
        val old = """{"t":"here","name":"Mel","owner":true,"lead":"$host","k":"$host"}"""
        assertFalse((TogetherMessage.decodeFrom(old, host) as TogetherMessage.Here).locked)
        // A guest takes the owner's word alone, and an older owner's Here is an open room.
        val event = body(session, "private fun onEvent(event: NostrEvent)")
        assertTrue(event, "if (!owner && from == ownerKey) heardLock(message.locked, now)" in event)
        assertEquals(RoomLock(), locked().heard(locked = false, now = 2_000L))
        assertTrue(RoomLock().heard(locked = true, now = 2_000L).locked)
        assertFalse(RoomLock().heard(locked = true, now = 2_000L).heard(locked = false, now = 3_000L).locked)
    }

    @Test
    fun `a phone on a build from before locks, moved with the room, is let in with its new key in the moments after`() {
        // Such a phone takes a new key at every move: nobody else has the new code yet, so a key not seen before is one of
        // the room's own until the room settles, and from then on.
        val lock = locked()
        val settles = 2_000L + RoomLock.SETTLE_MS
        assertEquals(RoomLock.AtCode.NEW, lock.atCode(newcomer, now = 2_500L, settleUntil = settles))
        val kept = lock.letIn(newcomer)
        assertEquals(RoomLock.AtCode.IN, kept.atCode(newcomer, now = settles + 60_000L, settleUntil = settles))
        // A build that keeps its key is known by it, whenever it comes.
        assertEquals(RoomLock.AtCode.IN, lock.atCode(dvd, now = settles + 60_000L, settleUntil = settles))
        // The owner's session gives itself that time only when it starts locked.
        assertTrue("private val lockSettlesAt = if (owner && this.roomLock.locked) startedAt + RoomLock.SETTLE_MS else 0L" in session)
    }

    // ---- a newcomer refused ----

    @Test
    fun `a newcomer is refused while the room is locked, at its code and at the old one, and let in once it is unlocked`() {
        val lock = locked()
        assertTrue(lock.locked)
        assertEquals(RoomLock.AtCode.IN, lock.atCode(host, now = 99_000L, settleUntil = 0L))
        assertEquals(RoomLock.AtCode.IN, lock.atCode(dvd, now = 99_000L, settleUntil = 0L))
        assertEquals(RoomLock.AtCode.OUT, lock.atCode(newcomer, now = 99_000L, settleUntil = 0L))
        // The code shared before the lock is a door: one of the room's own that missed the move is let in, anyone else told.
        assertEquals(listOf(code), lock.doors)
        assertEquals(RoomLock.AtDoor.MOVE_IN, lock.atDoor(dvd))
        assertEquals(RoomLock.AtDoor.LOCKED_OUT, lock.atDoor(newcomer))
        // Unlocked: everyone is let in, and the invite from before leads in.
        val open = lock.unlocked()
        assertFalse(open.locked)
        assertEquals(RoomLock.AtCode.IN, open.atCode(newcomer, now = 99_000L, settleUntil = 0L))
        assertEquals(RoomLock.AtDoor.MOVE_IN, open.atDoor(newcomer))
        assertEquals(listOf(code), open.doors)
        // An open room never refuses anyone.
        assertEquals(RoomLock.AtCode.IN, RoomLock().atCode(newcomer, now = 0L, settleUntil = 0L))
    }

    @Test
    fun `the owner refuses before it serves, says it plainly and now and then, and tells its own person who tried`() {
        val event = body(session, "private fun onEvent(event: NostrEvent)")
        val gate = event.indexOf("if (owner && !letIn(from, message, now)) return")
        assertTrue(event, gate >= 0)
        // Before a newcomer is sent the song and the queue, heard, listed or greeted.
        assertTrue(gate < event.indexOf("sendQueue()"))
        assertTrue(gate < event.indexOf("heard[from] = now"))
        val letIn = body(session, "private fun letIn(")
        assertTrue(letIn, "if (!Unreleased.ROOM_LOCK) return true" in letIn)
        assertTrue(letIn, "roomLock.atCode(from, now, lockSettlesAt)" in letIn)
        val refuse = body(session, "private fun refuse(")
        assertTrue(refuse, "if (message !is TogetherMessage.Here || message.owner || !lockAnswers.answer(from, now)) return" in refuse)
        assertTrue(refuse, "say(TogetherMessage.LockedOut(from))" in refuse)
        assertTrue(refuse, "if (knocked.add(from)) {" in refuse && "R.string.together_knocked" in refuse)
        // The newcomer is told plainly, and leaves; the others pass it over until the room is unlocked.
        val out = event.substringAfter("is TogetherMessage.LockedOut ->").substringBefore("is TogetherMessage.Move ->")
        assertTrue(out, "if (message.to == me && (from == ownerKey || ownerKey == null)) {" in out)
        assertTrue(out, "closed(R.string.together_locked_out)" in out && "ReportTrail.Room.LOCKED_OUT" in out)
        assertTrue(out, "if (from == ownerKey && message.to != me) passOver(message.to)" in out)
        assertTrue("sentOut -= lockedOut" in body(session, "private fun heardLock("))
    }

    @Test
    fun `an answer goes once to a phone every few seconds, so one whose answer was lost hears it again`() {
        val answers = LockedOutReplies(everyMs = 5_000L)
        assertTrue(answers.answer(newcomer, now = 0L))
        assertFalse(answers.answer(newcomer, now = 4_999L))
        assertTrue(answers.answer(dvd, now = 4_999L))
        assertTrue(answers.answer(newcomer, now = 5_000L))
        // Each Here comes every ten seconds: each one is answered.
        assertTrue(LockedOutReplies.EVERY_MS < TogetherMessage.HERE_MS)
    }

    @Test
    fun `a locked room's owner listens at its old codes, and answers only a live word there`() {
        assertTrue("put(\"#t\", JsonArray((listOf(code) + doors).map { JsonPrimitive(it.tag) }))" in session)
        assertTrue("private val doors = if (owner) this.roomLock.doors.filter { it != code } else emptyList()" in session)
        val incoming = body(session, "private fun onIncoming(incoming: Incoming)")
        assertTrue(incoming, incoming.indexOf("if (door != null) atDoor(door, incoming)") in 0 until incoming.indexOf("if (incoming.live) onEvent(incoming.event) else fromBefore(incoming.event)"))
        val door = body(session, "private fun atDoor(door: RoomCode, incoming: Incoming)")
        assertTrue(door, "if (!incoming.live || from == me || event.kind != TogetherMessage.KIND || from in sentOut) return" in door)
        assertTrue(door, "door.open(event.content)" in door)
        assertTrue(door, "PairSeal.seal(secret, from, code.raw)" in door)
        // Answered at that old code, sealed with its key and filed under its tag.
        assertTrue("listOf(listOf(\"t\", door.tag)), door.seal(" in body(session, "private fun sendAt("))
        val event = NostrEvent("id", host, 0L, TogetherMessage.KIND, listOf(listOf("t", code.tag)), "", "sig")
        assertEquals(code.tag, event.roomTag())
    }

    @Test
    fun `someone sent out shuts every door behind them, and a locked room stays locked`() {
        val lock = locked().sendingOut(dvd)
        assertTrue(lock.locked)
        assertTrue(lock.doors.isEmpty())
        assertEquals(RoomLock.AtCode.OUT, lock.atCode(dvd, now = 99_000L, settleUntil = 0L))
        val kick = body(session, "fun kick(member: Member)")
        assertTrue(kick, "roomLock = roomLock.sendingOut(member.key)" in kick)
        assertTrue(kick, "TogetherMessage.Move(key, it, locked = roomLock.locked)" in kick)
    }

    @Test
    fun `each lock adds a door, the newest last, four at most`() {
        val codes = listOf("K7QXM2PA9DTZ", "ABCDEFGHJKLM", "23456789ABCD", "EFGHJKLMNPQR", "STUVWXYZ2345").map { RoomCode.parse(it)!! }
        var lock = RoomLock()
        codes.forEachIndexed { i, c -> lock = lock.locking(c, listOf(host), now = 1_000L + i).unlocked() }
        assertEquals(codes.takeLast(RoomLock.DOORS), lock.doors)
        assertEquals(RoomLock.DOORS, 4)
    }

    // ---- the people in the room stay ----

    @Test
    fun `the people in the room move with it, keep their keys and the lock, and are not told they are joining`() {
        val lock = body(session, "fun lock()")
        assertTrue(lock, "if (!Unreleased.ROOM_LOCK || !owner || roomLock.locked || locking) return" in lock)
        assertTrue(lock, "TogetherMessage.Move(key, it, locked = true)" in lock)
        assertTrue(lock, lock.indexOf("send(TogetherMessage.Move(") in 0 until lock.indexOf("service.moveTogether(next)"))
        assertTrue(lock, "roomLock = roomLock.locking(code, staying + me, System.currentTimeMillis())" in lock)
        val move = body(service, "fun moveTogether(")
        assertTrue(move, "identity = room.identityHex.hexToBytes()," in move)
        assertTrue(move, "roomLock = room.roomLock," in move)
        assertTrue(move, "hostHeardAt = if (!room.owner && room.inRoom) System.currentTimeMillis() else null," in move)
        // And what any move carries: whose the room's songs were and how this phone listened (WhoAdded, RoomWay).
        assertTrue(move, "carried = room.carriedSongs(), way = room.way(),\n            roomLock = room.roomLock," in move)
        // Without the flag a move is as it was, new keys for everyone.
        assertTrue(
            move,
            "if (!Unreleased.ROOM_LOCK) {\n            // Everyone has a new key there.\n" +
                "            startTogether(code, room.owner, room.relays, room.name, moving = true, carried = room.carriedSongs(), way = room.way())\n" +
                "            return" in move,
        )
        // A guest moved by a lock starts locked; one let in by an old invite is not told who has control, it was not in.
        val event = body(session, "private fun onEvent(event: NostrEvent)")
        val moved = event.substringAfter("is TogetherMessage.Move ->").substringBefore("TogetherMessage.End ->")
        assertTrue(moved, "if (message.to == me && (from == ownerKey || ledIn())) {" in moved)
        assertTrue(moved, "if (inRoom) inControl(from)" in moved)
        assertTrue(moved, "if (Unreleased.ROOM_LOCK && message.locked) heardLock(true, now)" in moved)
        // Coming back under the new code, they are not announced to the host as newcomers: nobody new gets in while locked.
        // The host's line for a newcomer, the developer's included, waits on the badge's check (joinedLine).
        assertTrue(event, "val joined = owner && newcomer && !message.owner && !roomLock.locked" in event)
        assertFalse(event, "R.string.together_someone_joined" in event)
        assertTrue("private fun ledIn(): Boolean = Unreleased.ROOM_LOCK && ownerKey == null && joiningNow && answeredAt == 0L" in session)
    }

    @Test
    fun `a locked room comes back locked after a restart, with its own people and its doors`() {
        val memory = RoomMemory(File(folder.root, "room.txt"))
        memory.save(code, owner = true, identity = host, now = 0L)
        assertNull(memory.load(now = 1L)!!.lock)
        val lock = locked()
        memory.lock(code, lock)
        assertEquals(lock, RoomMemory(File(folder.root, "room.txt")).load(now = 2L)!!.lock)
        // Kept through a touch and a word on who leads; another room's word changes nothing.
        memory.touch(code, now = 3L)
        memory.lead(code, dvd)
        memory.lock(other, RoomLock())
        assertEquals(lock, memory.load(now = 4L)!!.lock)
        // What it writes reads back the same, and a line that cannot be read is an open room, never a lost one.
        assertEquals(lock, RoomLock.of(lock.line()))
        assertEquals(lock.unlocked(), RoomLock.of(lock.unlocked().line()))
        assertNull(RoomLock().line())
        File(folder.root, "odd.txt").writeText("code=K7QXM2PA9DTZ\nowner=true\nidentity=$host\naliveAt=5\nlock=junk\n")
        assertEquals(RoomLock(), RoomMemory(File(folder.root, "odd.txt")).load(now = 6L)!!.lock)
        assertEquals(RoomLock(lockedAt = 7L), RoomLock.of("7;not-a-key;NOPE"))
        // The service keeps it as the room starts, and gives it back to the room that comes back.
        val start = body(service, "fun startTogether(")
        assertTrue(start, "if (Unreleased.ROOM_LOCK && lock.line() != null) roomMemory.lock(code, lock)" in start)
        // A guest keeps what it heard too, so that its sheet shows no code when the room comes back still locked.
        assertTrue("service.roomLock(code, roomLock)" in body(session, "private fun heardLock("))
        assertTrue("roomLock = saved.lock," in body(service, "private fun rejoinSavedRoom()"))
        assertTrue("scope.launch(Dispatchers.IO) { roomMemory.lock(code, lock) }" in body(service, "fun roomLock("))
        val source = File(src, "together/RoomMemory.kt").readText()
        assertTrue(source.substringBefore("fun lock(").trimEnd().endsWith("@Synchronized"))
    }

    @Test
    fun `a locked room handed on stays locked, with everyone already in it let in`() {
        // The host's last word, handing the room on (RoomHandOn), is its Here too: every guest reads the lock from it.
        val word = session.substringAfter("private fun handOnWord(").substringBefore("\n    )\n")
        assertTrue(word, "locked = roomLock.locked" in word)
        // The phone that takes the room knew only that it was locked, with nobody let in (RoomLock.heard): as host it lets
        // in the phones in it now, itself with them, before it first speaks as host, and keeps that for a restart.
        val become = body(session, "private fun becomeHost()")
        assertTrue(become, "if (roomLock.locked) {" in become)
        assertTrue(become, "roomLock = RoomLock(lockedAt = roomLock.lockedAt, members = heard.keys.filterTo(HashSet()) { it !in sentOut } + me)" in become)
        assertTrue(become, become.indexOf("roomLock = RoomLock(") in 0 until become.indexOf("sayHere()"))
        assertTrue(become, "service.roomLock(code, roomLock)" in become)
        // What that lock decides: the room's own are in, a newcomer is not. A guest's own view of it let no one in.
        val handed = RoomLock(lockedAt = 5L, members = setOf(dvd, host))
        assertEquals(RoomLock.AtCode.IN, handed.atCode(dvd, now = 10L, settleUntil = 0L))
        assertEquals(RoomLock.AtCode.OUT, handed.atCode(newcomer, now = 10L, settleUntil = 0L))
        assertEquals(RoomLock.AtCode.OUT, RoomLock().heard(locked = true, now = 5L).atCode(dvd, now = 10L, settleUntil = 0L))
    }

    // ---- the sheet ----

    @Test
    fun `nobody's sheet shows the code while the room is locked, and the host locks it in Room settings`() {
        assertTrue("if (showingQr && !status.roomLocked) RoomQrDialog(room.code, onDismiss = { showingQr = false })" in sheet)
        assertTrue("LaunchedEffect(status.roomLocked) { if (status.roomLocked) showingQr = false }" in sheet)
        val invite = sheet.substringAfter("WalkFrom(WalkStop.INVITE)").substringBefore("WalkTo(WalkStop.INVITE)")
        val locked = invite.indexOf("if (Unreleased.ROOM_LOCK && status.roomLocked) {")
        assertTrue(invite, locked >= 0)
        assertTrue(invite, locked < invite.indexOf("RoomLockedRow(canUnlock = room.owner") && locked < invite.indexOf("} else {"))
        assertTrue(invite, invite.indexOf("} else {") < invite.indexOf("CodeChips(room.code, onClick = ::copy)"))
        val settings = sheet.substringAfter("// The host's own switches for the room").substringBefore("Spacer(Modifier.height(24.dp))")
        assertTrue(settings, settings.indexOf("RoomSettingsSwitches()") < settings.indexOf("if (Unreleased.ROOM_LOCK) RoomLockSwitch(locked = status.roomLocked"))
        assertTrue(settings, "if (it) room.lock() else room.unlock()" in settings)
        assertTrue("_status.value = _status.value.copy(roomLocked = roomLock.locked)" in body(session, "private fun showRoomLock()"))
    }

    // ---- held back ----

    @Test
    fun `the lock is for debug builds only, and without it a room is as it was`() {
        val flags = File(src, "constants/Unreleased.kt").readText()
        assertTrue("    val ROOM_LOCK = BuildConfig.DEV_BUILD && BuildConfig.BUILD_TYPE == \"debug\"\n" in flags)
        assertTrue("internal var roomLock: RoomLock = if (Unreleased.ROOM_LOCK) roomLock else RoomLock()" in session)
        val out = body(session, "private fun onEvent(event: NostrEvent)").substringAfter("is TogetherMessage.LockedOut ->")
        assertTrue(out.trimStart().startsWith("if (Unreleased.ROOM_LOCK && !owner) {"))
        assertTrue("if (!Unreleased.ROOM_LOCK || owner || locked == roomLock.locked) return" in body(session, "private fun heardLock("))
    }

    @Test
    fun `the lock's lines are in English and French, short, with their apostrophes escaped`() {
        val names = listOf("together_lock", "together_lock_explain", "together_unlock", "together_locked_line", "together_locked_out", "together_knocked")
        for (xml in listOf("src/main/res/values/strings-ot.xml", "src/main/res/values-fr/strings-ot.xml").map { File(it).readText() }) {
            for (name in names) {
                val text = Regex("""<string name="$name">([^<]*)</string>""").find(xml)?.groupValues?.get(1)
                assertTrue("$name is missing", text != null)
                assertTrue("$name: two sentences at most", text!!.split(Regex("""[.!?](\s|$)""")).count { it.isNotBlank() } <= 2)
                assertFalse("$name: apostrophe not escaped", Regex("""(?<!\\)'""").containsMatchIn(text))
                assertFalse("$name: no dashes", '—' in text || '–' in text)
            }
            assertTrue("%1\$s" in Regex("""<string name="together_knocked">([^<]*)</string>""").find(xml)!!.groupValues[1])
        }
    }
}
