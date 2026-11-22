/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

/**
 * What the owner of a room has decided for it (Unreleased.ROOM_PRIVACY; his ask of 22 Nov 2026, a room "locked down too
 * so no one can join even if they have the code", and Ti-Die's of the same day: nobody adds songs without a yes).
 *
 * Locked, the room is closed to newcomers. Whoever has a room's code can read it, so a lock cannot be a polite request:
 * locking moves everyone in the room to a new code, told to each alone (PairSeal), as sending someone out does, and the
 * sheet shows no code while it is locked. The codes shared before are the room's [doors]: its owner still listens there,
 * and tells anyone who comes by one of them that the room is closed to newcomers. Unlocked, the sheet shows the room's
 * code again, the new one: the old invites stay dead.
 *
 * [onlyControlAdds]: only the person in control adds songs; the others' Play next in the room is refused, with a line.
 */
data class RoomRules(
    /** When the room was locked, 0 while it is open. */
    val lockedAt: Long = 0L,
    val onlyControlAdds: Boolean = false,
    /** The codes the room had before it was locked, the newest last, [DOORS] at most. */
    val doors: List<RoomCode> = emptyList(),
) {
    val locked: Boolean get() = lockedAt > 0L

    /** Locked at [now], moving away from [code], which becomes one more door. */
    fun lockedFrom(code: RoomCode, now: Long) = copy(lockedAt = now, doors = (doors - code + code).takeLast(DOORS))

    /** The owner's word as a guest hears it: [locked] or not, and who adds songs. When it was locked is the guest's own reading. */
    fun heard(locked: Boolean, onlyControlAdds: Boolean, now: Long) = copy(
        lockedAt = if (!locked) 0L else lockedAt.takeIf { it > 0L } ?: now,
        onlyControlAdds = onlyControlAdds,
    )

    /** Whether a phone that [leads] the room, or not, may add a song to it. */
    fun mayAdd(leads: Boolean): Boolean = leads || !onlyControlAdds

    /**
     * Whether a newcomer the owner hears at [now] is one of the room's own, back under the new code after the lock: each
     * of them comes back with a new key, and the owner's "X joined the room" was said for every one.
     */
    fun justLocked(now: Long): Boolean = locked && now - lockedAt in 0 until SETTLE_MS

    /** As RoomMemory keeps them: nothing for a room with none, so that its file is as it always was. */
    fun lines(): String = buildString {
        if (locked) append("lockedAt=$lockedAt\n")
        if (onlyControlAdds) append("onlyControlAdds=true\n")
        if (doors.isNotEmpty()) append("doors=${doors.joinToString(",") { it.raw }}\n")
    }

    companion object {
        const val DOORS = 4

        /** How long after a lock the room's own are still coming back under the new code. */
        const val SETTLE_MS = 20_000L

        /** What [lines] wrote, from a file's words; anything missing or unreadable is as an open room has it. */
        fun of(words: Map<String, String>) = RoomRules(
            lockedAt = words["lockedAt"]?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L,
            onlyControlAdds = words["onlyControlAdds"]?.toBooleanStrictOrNull() ?: false,
            doors = words["doors"]?.split(',')?.mapNotNull(RoomCode::parse)?.takeLast(DOORS).orEmpty(),
        )
    }
}

/**
 * The owner's answers at a door: once to each newcomer every [everyMs], so that one who keeps knocking (a build from
 * before locks, which does not know the answer and says it is there every ten seconds) is not answered at every word.
 */
internal class DoorAnswers(private val everyMs: Long = EVERY_MS) {
    private val answered = HashMap<String, Long>()

    /** True when [key] is to be answered now. */
    fun answer(key: String, now: Long): Boolean {
        answered.entries.removeAll { now - it.value >= everyMs }
        if (key in answered) return false
        answered[key] = now
        return true
    }

    companion object {
        const val EVERY_MS = 30_000L
    }
}

/** The tag a room's event is filed under (its "t"), or null. */
internal fun NostrEvent.roomTag(): String? = tags.firstOrNull { it.size >= 2 && it[0] == "t" }?.get(1)
