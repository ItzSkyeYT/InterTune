/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The reactions a room has (Unreleased.ROOM_REACTIONS; Ti-Die's idea in #testers, 22 Nov 2026): a short fixed set. Each
 * goes by its [wire] name, never by its emoji, so that a build that knows fewer reads one it does not know as nothing.
 * The names never change: two builds in one room must agree on them.
 */
enum class Reaction(val wire: String, val emoji: String) {
    HEART("heart", "❤️"),
    FIRE("fire", "🔥"),
    LAUGH("laugh", "😂"),
    WOW("wow", "😮"),
    CLAP("clap", "👏");

    companion object {
        /** The reaction sent as [wire], or null for one this build does not know. */
        fun ofWire(wire: String?): Reaction? = entries.firstOrNull { it.wire == wire }
    }
}

/** At most [most] in any [windowMs]: what this phone sends of its reactions, and what it takes of one other phone's. */
class ReactionGate(private val most: Int, private val windowMs: Long) {
    private val times = ArrayDeque<Long>()

    /** One at [now]: false when [most] went in the [windowMs] before it, and then it does not count. */
    fun take(now: Long): Boolean {
        forget(now)
        if (times.size >= most) return false
        times.addLast(now)
        return true
    }

    /** When the next one may go: [now] when it may go now. */
    fun opensAt(now: Long): Long {
        forget(now)
        return if (times.size < most) now else times.min() + windowMs
    }

    /** What has left the window goes; so does a time ahead of [now], from a clock set back, which would hold anyone back that long. */
    private fun forget(now: Long) {
        times.removeAll { it > now || now - it >= windowMs }
    }
}

/**
 * What a room shows of its reactions, and the limits that keep anyone from flooding it (his word for 0.14: light, easy to
 * ignore, never in the way). This phone sends at most [SEND_MOST] in any [WINDOW_MS], and its buttons rest until it may
 * again ([resting]). It shows at most [TAKE_MOST] of any other phone's in that time, one more than a phone sends, as
 * relays hand words on in bunches, and at most [SHOWN_AT_ONCE] at once, each for [SHOW_MS]. Another phone's that comes
 * while that many show is not shown at all, never kept for later, when it would come late. This phone's own always
 * shows, in the oldest one's place, so that a tap is seen to work.
 */
class RoomReactions {
    /** A reaction on screen: [name] is who sent it, null for this phone. [id] tells two alike apart. */
    data class Shown(val id: Long, val reaction: Reaction, val name: String?, val at: Long)

    private val _shown = MutableStateFlow<List<Shown>>(emptyList())

    /** What shows now, the oldest first. */
    val shown: StateFlow<List<Shown>> = _shown

    private val _resting = MutableStateFlow(false)

    /** This phone has sent its most for now: its buttons wait until it may again. */
    val resting: StateFlow<Boolean> = _resting

    private val own = ReactionGate(SEND_MOST, WINDOW_MS)
    private val others = mutableMapOf<String, ReactionGate>()
    private var lastId = 0L

    /** This phone's [reaction] at [now]: true when it goes out, and then it shows here at once. */
    fun send(reaction: Reaction, now: Long): Boolean {
        val sent = own.take(now)
        if (sent) _shown.value = showing(now).takeLast(SHOWN_AT_ONCE - 1) + Shown(++lastId, reaction, null, now)
        _resting.value = own.opensAt(now) > now
        return sent
    }

    /** [reaction] from the phone with key [from], who said they are [name], at [now]: true when it shows. */
    fun heard(reaction: Reaction, from: String, name: String, now: Long): Boolean {
        if (!others.getOrPut(from) { ReactionGate(TAKE_MOST, WINDOW_MS) }.take(now)) return false
        val showing = showing(now)
        if (showing.size >= SHOWN_AT_ONCE) return false
        _shown.value = showing + Shown(++lastId, reaction, name, now)
        return true
    }

    /** At [now]: what has shown its time goes, and the buttons are back once this phone may send again. */
    fun tick(now: Long) {
        val showing = showing(now)
        if (showing != _shown.value) _shown.value = showing
        if (_resting.value && own.opensAt(now) <= now) _resting.value = false
    }

    /** When [tick] has something to do next, or null while nothing shows and the buttons do not rest. */
    fun nextTickAt(now: Long): Long? = listOfNotNull(
        _shown.value.minOfOrNull { it.at + SHOW_MS },
        if (_resting.value) own.opensAt(now) else null,
    ).minOrNull()

    /** Counts are kept only for the phones in [keys], those still heard in the room. */
    fun keepOnly(keys: Set<String>) {
        others.keys.retainAll(keys)
    }

    private fun showing(now: Long) = _shown.value.filter { it.at <= now && now - it.at < SHOW_MS }

    companion object {
        const val SEND_MOST = 3
        const val TAKE_MOST = 4
        const val WINDOW_MS = 5_000L
        const val SHOWN_AT_ONCE = 3
        const val SHOW_MS = 3_000L
    }
}
