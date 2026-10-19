/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear.link

import dev.skye.intertune.wear.AwayReason
import dev.skye.intertune.wearlink.ByeReason
import dev.skye.intertune.wearlink.Link
import dev.skye.intertune.wearlink.Role

/**
 * When the watch tries to reach the phone and when it lets the link go, so the radio is used only
 * while the app is in front: three tries when the app opens or Try again is tapped, one at once
 * when an open link drops, nothing in the background, and the link closed 30 s after the app
 * leaves the screen or 10 minutes into the dim screen. Pure: a clock in, decisions out.
 */
internal class LinkPolicy(private val clock: () -> Long) {
    private var openedAt = 0L
    private var made = 0
    private var allowed = 0

    /** Whether the last opening ran out of tries: nothing more until Try again or the screen opening again. */
    var gaveUp = false
        private set

    /** A new opening, the app on screen or Try again: the delay before its first try. */
    fun open(): Long {
        openedAt = clock()
        made = 0
        allowed = TRIES_AT_MS.size
        gaveUp = false
        return 0
    }

    /** An open link dropped: one try at once, then Try again. */
    fun dropped(): Long {
        openedAt = clock()
        made = 0
        allowed = 1
        gaveUp = false
        return 0
    }

    /** Whether a try may start now: false once the opening is used up. */
    fun mayTry(): Boolean = !gaveUp && made < allowed

    /** A try starts. */
    fun trying() {
        made++
    }

    /** A try failed: the delay before the next one, or null when the opening is over. */
    fun failed(): Long? {
        if (made >= allowed) {
            gaveUp = true
            return null
        }
        return (openedAt + TRIES_AT_MS[made] - clock()).coerceAtLeast(0)
    }

    /** The link worked: the next drop gets its own try. */
    fun opened() {
        gaveUp = false
    }

    companion object {
        /** An opening's tries start this long after it: at once, after 2 s, after 8 s. */
        val TRIES_AT_MS = longArrayOf(0, 2_000, 8_000)

        /** A try is given up after this, by closing its socket. */
        const val TRY_LIMIT_MS = 5_000L

        /** A try refused sooner than this found the phone but nothing listening on it. */
        const val REFUSED_WITHIN_MS = 1_500L

        const val CLOSE_OFF_SCREEN_MS = 30_000L
        const val CLOSE_DIM_MS = 10 * 60_000L

        /** While pairing, every bonded phone is tried this often, for [PAIRING_FOR_MS]. */
        const val PAIRING_EVERY_MS = 3_000L
        const val PAIRING_FOR_MS = 120_000L

        /** A request with no answer in this long has the screen say the phone cannot be reached. */
        const val REQUEST_LIMIT_MS = 10_000L

        /** When the link should close: [CLOSE_OFF_SCREEN_MS] after the app leaves, [CLOSE_DIM_MS] into the dim screen, never while awake in front. */
        fun closeAfter(onScreen: Boolean, dim: Boolean): Long? = when {
            !onScreen -> CLOSE_OFF_SCREEN_MS
            dim -> CLOSE_DIM_MS
            else -> null
        }
    }
}

/** How a try to reach the phone went, before any link is made. */
internal enum class TryResult {
    BLUETOOTH_OFF,

    /** Nearby devices is not allowed, or there are no keys: the pairing page is the way on. */
    NO_PERMISSION,
    NOT_PAIRED,

    /** The phone answered at once that nothing listens: InterTune is not open, or cannot be woken. */
    REFUSED,

    /** No answer: out of reach, or switched off. */
    AWAY,
}

/** What the watch shows when the phone cannot be had, from how the try went or how the link ended. */
internal object Failure {
    /** A connect that failed after [elapsedMs]: quickly means the phone said no, slowly that it never answered. */
    fun ofConnect(elapsedMs: Long): TryResult = if (elapsedMs < LinkPolicy.REFUSED_WITHIN_MS) TryResult.REFUSED else TryResult.AWAY

    fun away(result: TryResult): AwayReason = when (result) {
        TryResult.BLUETOOTH_OFF -> AwayReason.BLUETOOTH_OFF
        TryResult.NO_PERMISSION, TryResult.NOT_PAIRED -> AwayReason.NOT_PAIRED
        TryResult.REFUSED -> AwayReason.APP_CLOSED
        TryResult.AWAY -> AwayReason.UNKNOWN
    }

    /** What a link that ended says, or null when it is worth one more try first. */
    fun away(why: Link.Why): AwayReason? = when (why) {
        Link.Why.NotPaired, Link.Why.PairingRefused -> AwayReason.NOT_PAIRED
        is Link.Why.UpdateNeeded -> if (why.update == Role.PHONE) AwayReason.UPDATE_PHONE else AwayReason.UPDATE_WATCH
        is Link.Why.PeerLeft -> when (why.reason) {
            ByeReason.NOT_PAIRED, ByeReason.PAIRING_REFUSED -> AwayReason.NOT_PAIRED
            ByeReason.NO_COMMON_VERSION -> AwayReason.UPDATE_WATCH
            else -> null
        }
        Link.Why.Ended, is Link.Why.Broken, is Link.Why.ClosedHere -> null
    }
}
