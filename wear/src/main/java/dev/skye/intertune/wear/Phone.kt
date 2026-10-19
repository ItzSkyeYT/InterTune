/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear

import dev.skye.intertune.wearlink.ControlAction
import dev.skye.intertune.wearlink.Home
import dev.skye.intertune.wearlink.ListPage
import dev.skye.intertune.wearlink.NowPlaying
import dev.skye.intertune.wearlink.Origin
import dev.skye.intertune.wearlink.Ref
import dev.skye.intertune.wearlink.SearchResults

/**
 * The phone as the screens see it: what it last said, and what can be asked of it, in the link's
 * own types. Made-up for now ([dev.skye.intertune.wear.sample.SamplePhone]); the link fills the same
 * values over Bluetooth later. Every value is Compose state, so a screen redraws when the phone says
 * something new.
 *
 * Reads only read. A screen asks for what it shows when it opens ([requestHome], [requestList],
 * [requestSearch]) and draws a waiting form while the answer is null, since over the link an
 * answer comes a moment after the question.
 */
interface Phone {
    val status: LinkStatus

    /**
     * What plays on the phone, or null when its queue is empty, or before the phone has first said
     * (while [status] is [LinkStatus.Connecting]).
     */
    val nowPlaying: NowPlaying?

    /** When [nowPlaying] arrived, on SystemClock.elapsedRealtime: the watch runs the song's clock from it. */
    val nowPlayingAt: Long

    /** What the phone's Home shows, or null until its answer arrives. */
    val home: Home?

    /** Asks for Home: once each time Start opens, never on a timer. */
    fun requestHome()

    /** A list as far as it has come, rows from 0, or null until its first page arrives. */
    fun list(ref: Ref): ListPage?

    /** Asks for the first page of [ref], unless the watch has it already: called when its screen opens. */
    fun requestList(ref: Ref)

    /**
     * Asks for the next page of [ref], once the rows on the watch run short. Asking again before
     * that page has arrived does nothing, so the same page never comes twice.
     */
    fun loadMore(ref: Ref)

    /** The phone's results for [text], or null until they arrive. */
    fun search(text: String): SearchResults?

    /** Asks the phone to search for [text], unless its results are here already. */
    fun requestSearch(text: String)

    fun control(action: ControlAction)

    /** The phone's volume, up or down by [steps]. */
    fun volume(steps: Int)

    /**
     * Starts [ref] on the phone: a list from row [startIndex], which held [startSongId] on the
     * watch, so the phone can tell when the list changed in between.
     */
    fun play(
        ref: Ref,
        startIndex: Int = 0,
        startSongId: String = "",
        shuffle: Boolean = false,
        origin: Origin = Origin.UNKNOWN,
        slot: Int = 0,
    )

    /** Jumps to row [index] of the phone's queue. */
    fun playQueueItem(index: Int)

    /** Tries the link again, after "Phone away". */
    fun retry()
}

/** Where the music is, as the clock says it, and what is wrong when the phone cannot be reached. */
sealed interface LinkStatus {
    data object Connecting : LinkStatus

    data object OnPhone : LinkStatus

    data class PhoneAway(val reason: AwayReason = AwayReason.UNKNOWN) : LinkStatus
}

enum class AwayReason {
    /** Out of range, or no answer: Try again. */
    UNKNOWN,
    BLUETOOTH_OFF,
    NOT_PAIRED,

    /** The phone is there, but InterTune is not listening and cannot be woken. */
    APP_CLOSED,

    /** The two share no link protocol version, and the phone is behind. */
    UPDATE_PHONE,

    /** The two share no link protocol version, and the watch is behind. */
    UPDATE_WATCH,
}
