/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

/**
 * A locked room (Unreleased.ROOM_LOCK). His ask of 22 Nov 2026: rooms "locked down too so no one can join even if they
 * have the code". The owner locks it from Room settings: the people in it stay, someone new is told plainly that it is
 * locked, and unlocking lets people in again.
 *
 * Whoever has a room's code can read it, so a lock cannot be a polite request. Locking moves the room to a new code, told
 * to each phone in it alone (PairSeal), as sending someone out does; the phones keep their keys through the move. The
 * code shared until then becomes a door: its owner still listens there, and answers whoever comes by it, the room's own
 * people with the new code, anyone else with [TogetherMessage.LockedOut]. Nobody's sheet shows a code while it is locked.
 * At the room's own code the owner is the one who says who is in: [members] are let in, anyone else is told the room is
 * locked and not heard. Unlocked, the room's code is shown again and the doors lead in: an invite from before the lock
 * works again. Sending someone out shuts every door, since the one sent out knew them.
 *
 * What a lock cannot do: anyone already in the room, or anyone they pass the new code to, can still read the room's
 * words with a build of their own or one from before locks. It refuses them; it cannot unread.
 *
 * A guest keeps only [locked], as the owner last said it, for its sheet.
 */
data class RoomLock(
    /** When the room was locked, by the owner's clock; 0 while it is open. */
    val lockedAt: Long = 0L,
    /** The owner's: the keys of the phones in the room, the only ones let in while it is locked. */
    val members: Set<String> = emptySet(),
    /** The owner's: the codes the room had when it was locked, the newest last, [DOORS] at most. */
    val doors: List<RoomCode> = emptyList(),
) {
    val locked: Boolean get() = lockedAt > 0L

    /** Locked at [now], moving away from [code], which becomes one more door; [inRoom] are the room's own. */
    fun locking(code: RoomCode, inRoom: Collection<String>, now: Long) =
        RoomLock(lockedAt = now.coerceAtLeast(1L), members = inRoom.toSet(), doors = (doors - code + code).takeLast(DOORS))

    /** Open again: everyone is let in, and the doors lead to the room. */
    fun unlocked() = copy(lockedAt = 0L, members = emptySet())

    /** The phone with [key] was sent out: it is no longer one of the room's own, and no door leads back in. */
    fun sendingOut(key: String) = copy(members = members - key, doors = emptyList())

    /** The phone with [key] is one of the room's own from now on. */
    fun letIn(key: String) = copy(members = members + key)

    /** A guest's view: the owner says the room is [locked], or not, at [now]. */
    fun heard(locked: Boolean, now: Long): RoomLock = when {
        locked == this.locked -> this
        locked -> RoomLock(lockedAt = now.coerceAtLeast(1L))
        else -> RoomLock()
    }

    /** What the owner does with a word from [key] at the room's code. */
    enum class AtCode {
        /** One of the room's own, or the room is open. */
        IN,

        /** New, in the moments after a move ([settleUntil]): one of the room's own back with a new key. */
        NEW,

        /** New while the room is locked: told so, and not heard. */
        OUT,
    }

    /**
     * A word from [key] at the room's code at [now]. Until [settleUntil], after the room moved while it is locked, a key
     * not seen before is one of the room's own: a phone on a build from before locks takes a new key at every move, and
     * nobody else has the new code yet.
     */
    fun atCode(key: String, now: Long, settleUntil: Long): AtCode = when {
        !locked || key in members -> AtCode.IN
        now < settleUntil -> AtCode.NEW
        else -> AtCode.OUT
    }

    /** What the owner answers someone at one of the [doors]. */
    enum class AtDoor {
        /** The room's code, sealed for that phone alone: the room is open, or it is one of the room's own that missed the move. */
        MOVE_IN,

        /** The room is locked. */
        LOCKED_OUT,
    }

    fun atDoor(key: String): AtDoor = if (!locked || key in members) AtDoor.MOVE_IN else AtDoor.LOCKED_OUT

    /**
     * As RoomMemory keeps it, for the owner's room that comes back after a restart: when it was locked, its own and its
     * doors. Null when there is nothing to keep, so that the file of a room never locked is as it always was.
     */
    fun line(): String? {
        if (!locked && doors.isEmpty()) return null
        return "$lockedAt;${members.joinToString(",")};${doors.joinToString(",") { it.raw }}"
    }

    companion object {
        /** The most doors a room keeps: one for each lock since someone was last sent out. */
        const val DOORS = 4

        /** How long after a move of a locked room a new key is taken for one of its own: see [atCode]. */
        const val SETTLE_MS = 20_000L

        /** What [line] wrote; anything missing or unreadable is as an open room has it. */
        fun of(line: String?): RoomLock {
            val parts = line?.split(';', limit = 3)?.takeIf { it.size == 3 } ?: return RoomLock()
            return RoomLock(
                lockedAt = parts[0].toLongOrNull()?.coerceAtLeast(0L) ?: 0L,
                members = parts[1].split(',').filter(::isKey).toSet(),
                doors = parts[2].split(',').mapNotNull(RoomCode::parse).distinct().takeLast(DOORS),
            )
        }

        private fun isKey(key: String) = key.length == 64 && key.all { it in "0123456789abcdef" }
    }
}

/**
 * The owner's answers to [TogetherMessage.Here] words it does not let in, at a door or at the room's code: once to each
 * phone every [everyMs] at most, so that one that keeps saying it is there (every ten seconds, or a build of its own
 * that says it all the time) is not answered at every word, and one whose answer was lost hears it again.
 */
internal class LockedOutReplies(private val everyMs: Long = EVERY_MS) {
    private val answered = HashMap<String, Long>()

    /** True when [key] is to be answered at [now]. */
    fun answer(key: String, now: Long): Boolean {
        answered.entries.removeAll { now - it.value >= everyMs }
        if (key in answered) return false
        answered[key] = now
        return true
    }

    companion object {
        const val EVERY_MS = 5_000L
    }
}

/** The tag a room's event is filed under (its "t"), or null. */
internal fun NostrEvent.roomTag(): String? = tags.firstOrNull { it.size >= 2 && it[0] == "t" }?.get(1)
