/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db.entities

import java.security.SecureRandom

/**
 * The random part of the ids InterTune makes up itself: eight letters after the two that say what the id is for ("LS" a
 * song on the phone, "LA" an artist, "LB" an album, "LG" a genre, "LP" a playlist), and a number for a queue.
 *
 * From a SecureRandom, which gets its start anew in each process. Never from ThreadLocalRandom, which they came from
 * before (commons-lang3's insecure() is made of it): up to Android 13 its start is set once, in the process Android
 * makes every app from, so each time the app starts it can draw the same numbers again until the phone restarts. Kotlin's
 * own Random takes it only from Android 14 on.
 *
 * A new id could then be one already in the database. Its row was left out, as inserts do for an id that is there:
 * a song on the phone was shown under another artist's name (Android 10, 30 Nov 2026), and the same could leave a
 * song out or put a new playlist's songs into an old one. A queue's row replaced the one that had its number.
 */
internal object LocalIds {
    private const val LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"

    /** How many letters an id has after its two: ArtistCredit and CreditSql know a made-up artist by them. */
    const val LENGTH = 8

    /** The largest queue number, as before: eight digits. */
    const val MAX_QUEUE = 99_999_999

    private val random = SecureRandom()

    /** [LENGTH] random letters, capital or not. */
    fun letters(): String = buildString(LENGTH) { repeat(LENGTH) { append(LETTERS[random.nextInt(LETTERS.length)]) } }

    /** A random number for a queue, from 1 to [MAX_QUEUE]. */
    fun queue(): Long = 1L + random.nextInt(MAX_QUEUE)
}
