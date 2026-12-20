/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/** The emojis to tap in a room: the six everyone has, and the person's own, kept as one line in the settings (RoomEmojisKey). */
object RoomEmojis {
    val EVERYONES = listOf("❤️", "🔥", "😂", "😮", "👏", "🤮")

    /** As many of one's own as there are everyone's and the button that adds one: one more line of them. */
    const val OWN_MOST = 7

    /** The person's own, the first added first, from what is [stored]. */
    fun own(stored: String?): List<String> =
        stored.orEmpty().split(' ').mapNotNull(OneEmoji::of).distinct().filter { it !in EVERYONES }.takeLast(OWN_MOST)

    /** What to store once [emoji] is added: the oldest goes when there is no more room. One that is there already stays put. */
    fun with(stored: String?, emoji: String): String =
        own(stored).let { if (emoji in it || emoji in EVERYONES) it else (it + emoji).takeLast(OWN_MOST) }.joinToString(" ")

    /** What to store once [emoji] is taken out. */
    fun without(stored: String?, emoji: String): String = (own(stored) - emoji).joinToString(" ")
}

/** At most [most] in any [windowMs]. */
class ReactionGate(private val most: Int, private val windowMs: Long) {
    private val times = ArrayDeque<Long>()

    /** Up to [wanted] at [now]: how many of them may go. */
    fun take(now: Long, wanted: Int = 1): Int {
        // A time ahead of now is from a clock set back, and would hold anyone back that long.
        times.removeAll { it > now || now - it >= windowMs }
        val some = wanted.coerceIn(0, most - times.size)
        repeat(some) { times.addLast(now) }
        return some
    }
}

/**
 * A room's reactions (Unreleased.ROOM_REACTIONS). Tap as fast as you like (his word of 14 Dec 2026: "we should be able to
 * spam them in the room and like they float up"): each tap flies up this phone's room screen at once ([rising]), and
 * everyone else's a moment later.
 *
 * The taps go out together, the first at once and then one word a second at most ([due]): a word for each tap would have the
 * relays, which are volunteers', drop the room's own words, and with them the music. Another phone spreads a word's emojis
 * over the second they were tapped in, so it looks the same there. Nobody floods it: it takes so many of each phone
 * ([TAKE_MOST]), whatever that phone sends.
 *
 * On the player's cover they stay small (his word for 0.14: light, easy to ignore, never in the way): one pill a person, with
 * the newest of theirs ([shown]).
 */
class RoomReactions {
    /**
     * An emoji on its way up the room's screen from [at]. [name] is who sent it where it says so, null where it doesn't; [key]
     * is theirs in the room, for the pill under it to take their colour (Unreleased.ROOM_PROFILE), null for this phone's.
     */
    data class Rising(val emoji: String, val own: Boolean, val name: String?, val at: Long, val key: String? = null)

    /** Someone's pill on the cover: their newest emoji, since [at]. [key] is theirs in the room, null for this phone. */
    data class Shown(val key: String?, val name: String?, val emoji: String, val at: Long)

    private val _rising = MutableSharedFlow<Rising>(extraBufferCapacity = 256, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Each emoji as it comes, for whoever has the room's screen open: it is for the moment, and nothing is kept for later. */
    val rising: SharedFlow<Rising> = _rising

    private val _shown = MutableStateFlow<List<Shown>>(emptyList())

    /** The pills on the cover, the first to come first. */
    val shown: StateFlow<List<Shown>> = _shown

    private val own = ReactionGate(SEND_MOST, WINDOW_MS)
    private val others = mutableMapOf<String, ReactionGate>()
    private val namedAt = mutableMapOf<String, Long>()
    private val waiting = ArrayList<String>()
    private var sentAt: Long? = null

    /** This phone's [emoji] at [now]: it flies here at once, and waits for the next word ([due]). False past what anyone can tap. */
    fun tap(emoji: String, now: Long): Boolean {
        if (own.take(now) == 0) return false
        waiting += emoji
        _rising.tryEmit(Rising(emoji, own = true, name = null, at = now))
        show(Shown(null, null, emoji, now), now)
        return true
    }

    /** What goes to the others at [now], all that was tapped since the last word; null while there is nothing, or it is too soon. */
    fun due(now: Long): List<String>? {
        if (waiting.isEmpty() || now < mayGoAt(now)) return null
        return waiting.take(WORD_MOST).also {
            waiting.clear()
            sentAt = now
        }
    }

    /** [emojis] from the phone with key [from], who said they are [name], at [now]: how many of them it took. */
    fun heard(emojis: List<String>, from: String, name: String, now: Long): Int {
        val took = others.getOrPut(from) { ReactionGate(TAKE_MOST, WINDOW_MS) }.take(now, emojis.size.coerceAtMost(WORD_MOST))
        if (took == 0) return 0
        // Who it is, on the first of them, and again now and then: a name on every one would be a screen full of names.
        val named = namedAt[from].let { it == null || now - it !in 0 until NAMED_EVERY_MS }
        if (named) namedAt[from] = now
        for (i in 0 until took) {
            _rising.tryEmit(Rising(emojis[i], own = false, name = name.takeIf { named && i == 0 }, at = now + i * SEND_EVERY_MS / took, key = from))
        }
        show(Shown(from, name, emojis[took - 1], now), now)
        return took
    }

    /** At [now]: the pills that have shown their time go. */
    fun tick(now: Long) {
        val showing = showing(now)
        if (showing != _shown.value) _shown.value = showing
    }

    /** When there is something to do next, [tick] or [due]; null for nothing. */
    fun nextAt(now: Long): Long? = listOfNotNull(
        _shown.value.minOfOrNull { it.at + SHOW_MS },
        if (waiting.isNotEmpty()) mayGoAt(now) else null,
    ).minOrNull()

    /** Counts are kept only for the phones in [keys], those still heard in the room. */
    fun keepOnly(keys: Set<String>) {
        others.keys.retainAll(keys)
        namedAt.keys.retainAll(keys)
    }

    /** A clock set back never holds a word back. */
    private fun mayGoAt(now: Long): Long = sentAt?.takeIf { it <= now }?.let { it + SEND_EVERY_MS } ?: now

    /** [pill] takes its person's place, so that nothing jumps while they go on; a new one comes last. This phone's always shows. */
    private fun show(pill: Shown, now: Long) {
        val showing = showing(now)
        val place = showing.indexOfFirst { it.key == pill.key }
        _shown.value = when {
            place >= 0 -> showing.toMutableList().also { it[place] = pill }
            showing.size < SHOWN_AT_ONCE -> showing + pill
            pill.key == null -> showing.drop(1) + pill
            else -> showing
        }
    }

    private fun showing(now: Long) = _shown.value.filter { it.at <= now && now - it.at < SHOW_MS }

    companion object {
        /** More than two thumbs do in [WINDOW_MS]. */
        const val SEND_MOST = 45

        /** What is taken of one other phone in [WINDOW_MS]: a little more than it sends, as relays hand words on in bunches. */
        const val TAKE_MOST = 60
        const val WINDOW_MS = 3_000L

        /** One word at most in this time, with at most [WORD_MOST] emojis. */
        const val SEND_EVERY_MS = 1_000L
        const val WORD_MOST = 20
        const val NAMED_EVERY_MS = 2_500L
        const val SHOWN_AT_ONCE = 3
        const val SHOW_MS = 3_000L
    }
}
