/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

/**
 * Who has just come into the room, for the line everyone in it gets: "Bo joined the room" (the host's alone since 21 Nov 2026;
 * everyone's since 14 Dec, his "let me get a toast when someone joins").
 *
 * The host hears each one come: nobody was in the room before it. A guest comes into a room with people in it, and hears
 * each of them for the first time, as they say they are there every ten seconds (TogetherMessage.HERE_MS). So whoever it
 * first hears in its first [SETTLE_MS] was there already, and so it is again once its own line was away.
 */
internal class Arrivals {
    private var since = 0L
    private var last = 0L

    /**
     * Any word of the room's came at [now]. After a silence this long it is this phone that was away, and it may have taken
     * the others off its list meanwhile: it hears them afresh, and none of them has just come.
     */
    fun heard(now: Long) {
        if (last == 0L || now - last !in 0..SILENCE_MS) since = now
        last = now
    }

    /**
     * Whether someone heard for the first time at [now], the time of the word just [heard], has just come. [host]: this
     * phone hosts the room.
     */
    fun isNew(now: Long, host: Boolean): Boolean = host || now - since >= SETTLE_MS

    companion object {
        /** Everyone has said they are there twice by then: a word can be lost on its way. */
        const val SETTLE_MS = 25_000L

        /** Less than it takes for anyone to come off the list (TogetherSession's MEMBER_TIMEOUT_MS, less one such word). */
        const val SILENCE_MS = 30_000L
    }
}
