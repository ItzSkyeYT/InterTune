/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

/**
 * When the one in control says where it is (TogetherMessage.State) while nothing changes: the lean beat, for everyone
 * (his yes of 15 Dec 2026 for 0.14, no setting). A beat every two seconds to every relay was most of a room's data, 33 MB
 * an hour for the one in control (experiments/features/room-data/RESULT.md). A change is said at once, to every relay,
 * by the player's events (a pause, a play, a skip, a seek), and so is where it is to a newcomer; [QUICK] beats follow it
 * [TogetherMessage.HEARTBEAT_MS] apart, so that the line a guest draws through the words (HostLine), started over by the
 * change, has its points as soon as before; then one every [STEADY_MS].
 */
internal class BeatPace {
    private var quick = 0

    /** Where it is was just said at once: the next [QUICK] beats come quickly. */
    fun changed() {
        quick = QUICK
    }

    /** Whether a beat is due at [now], where it is having last been said at [lastSent]. */
    fun due(now: Long, lastSent: Long): Boolean = now - lastSent >= gapMs() - SLACK_MS

    /** A beat went out. */
    fun beat() {
        if (quick > 0) quick--
    }

    /** How long after the last word on where it is the next beat comes. */
    fun gapMs(): Long = if (quick > 0) TogetherMessage.HEARTBEAT_MS else STEADY_MS

    companion object {
        /** The beat while nothing changes. */
        const val STEADY_MS = 6_000L

        /** The beats that come [TogetherMessage.HEARTBEAT_MS] apart after a change. */
        const val QUICK = 3

        /** How early a beat may be, its loop looking only every [LOOK_MS]. */
        const val SLACK_MS = 50L

        /** How often the beat's loop looks whether one is due. */
        const val LOOK_MS = 1_000L
    }
}

/**
 * The relays the beat goes to: [MOST] of them, where every word else goes to every relay. A guest takes the first copy
 * of each word and drops the others, so three more copies cost data and bring nothing (RESULT.md: a guest got the beat up
 * to seven times). Which three counts: on 15 Dec 2026 some of the relays that answered passed nobody's words on, while
 * one that hands a phone its own words back plainly passes words on. So first, for everyone heard lately, a relay that
 * brought their word, the fewest that do for all; then, up to [MOST], those that brought anyone's, those that hand this
 * phone its own back, then the rest. No Android in here, so it is tested (RoomBeatTest).
 */
internal object BeatRelays {
    const val MOST = 3

    /** A relay that brought someone's word this long ago or less carries the room for them. */
    const val CARRIES_MS = 30_000L

    /**
     * The relays of [open] (connected, in the pool's order) the beat goes to. [heard]: by relay, when each author's word
     * last came through it, by the pool's clock [now]; [echoes]: the relays that handed this phone its own words back.
     */
    fun pick(open: List<String>, heard: Map<String, Map<String, Long>>, echoes: Set<String>, now: Long, most: Int = MOST): List<String> {
        val carries = open.associateWith { url -> heard[url].orEmpty().filterValues { now - it <= CARRIES_MS }.keys }
        // Better first, the pool's order among equals: one that brings the others' words without handing back this
        // phone's own, one that brings them, one that is known to pass words on, any other.
        val order = open.sortedBy { url ->
            val brings = carries.getValue(url).isNotEmpty()
            when {
                brings && url !in echoes -> 0
                brings -> 1
                url in echoes -> 2
                else -> 3
            }
        }
        val picked = LinkedHashSet<String>()
        val uncovered = carries.values.flatten().toMutableSet()
        while (uncovered.isNotEmpty()) {
            val best = order.maxByOrNull { url -> carries.getValue(url).count { it in uncovered } } ?: break
            val got = carries.getValue(best).filter { it in uncovered }
            if (got.isEmpty()) break
            picked += best
            uncovered -= got.toSet()
        }
        for (url in order) {
            if (picked.size >= most) break
            picked += url
        }
        return picked.toList()
    }
}
