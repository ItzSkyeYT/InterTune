/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear

import androidx.compose.ui.graphics.ImageBitmap
import dev.skye.intertune.wearlink.ControlAction
import dev.skye.intertune.wearlink.Home
import dev.skye.intertune.wearlink.ListPage
import dev.skye.intertune.wearlink.NowPlaying
import dev.skye.intertune.wearlink.Origin
import dev.skye.intertune.wearlink.Ref
import dev.skye.intertune.wearlink.SearchResults

/**
 * The phone as the screens see it: what it last said, and what can be asked of it, in the link's
 * own types. Over Bluetooth that is [dev.skye.intertune.wear.link.BluetoothPhone]; for previews,
 * the render tool and the tests it is the made-up [dev.skye.intertune.wear.sample.SamplePhone].
 * Every value is Compose state, so a screen redraws when the phone says something new.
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

    /** Asks for the first page of [ref]: called when its screen opens. */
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

    /** Why the last ask for [ref] came to nothing, or null while it waits or once it came. */
    fun problem(ref: Ref): Problem? = null

    /** Why the search for [text] came to nothing, or null. */
    fun searchProblem(text: String): Problem? = null

    /** A few words Now playing shows for a moment, such as a start the phone did not make, or null. */
    val notice: Problem? get() = null

    // The phone's covers. A null here draws a placeholder, and [drawnCovers] says whether that is
    // the made-up set of the pictures or a plain tile while the real cover comes.

    /** The cover [artId] at [px] across, or null until it has come. */
    fun cover(artId: String, px: Int): ImageBitmap? = null

    /** Asks for the cover [artId] at [px] across, unless it is here already. */
    fun requestCover(artId: String, px: Int) = Unit

    /** Whether covers are drawn by code, as the made-up phone's are, rather than fetched. */
    val drawnCovers: Boolean get() = true

    // Pairing, once, with six digits on both screens.

    /** Whether the watch has a phone's keys. Without them the link cannot open, and Start says to pair. */
    val paired: Boolean get() = true

    /** The phone's model, from its Hello, for "Your phone". */
    val phoneModel: String? get() = null

    val pairing: PairingState get() = PairingState.Idle

    /** Pair was tapped, with the permission given: the watch looks for the phone's pairing page. */
    fun startPairing() = Unit

    /** The person's answer to the six digits. */
    fun confirmPairing(accepted: Boolean) = Unit

    /** The pairing page was left. */
    fun stopPairing() = Unit

    /** Forget this phone: the keys go, and the watch must pair again. */
    fun forgetPhone() = Unit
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

/** Why an answer did not come, for the screen that waited for it to say. */
enum class Problem {
    /** No answer within the time a request is given. */
    TIMED_OUT,

    /** The phone could not reach YouTube. */
    NO_NETWORK,
    NOT_FOUND,

    /** A start the phone did not make. */
    DID_NOT_START,
}

/** How far a pairing has come, as the pairing page shows it. */
sealed interface PairingState {
    data object Idle : PairingState

    /** Pair was tapped: "Looking for your phone…". */
    data object Looking : PairingState

    /** Both screens show [digits]. */
    data class Compare(val digits: String) : PairingState

    /** The tick was tapped here: "Confirm on your phone". */
    data object AwaitPhone : PairingState

    data object Done : PairingState

    /** Someone said no: nothing was kept. */
    data object Mismatch : PairingState

    /** Two minutes and no phone answered. */
    data object NoPhone : PairingState

    /** Nearby devices was refused, without which the watch cannot reach the phone. */
    data object NeedsPermission : PairingState

    /** The watch's Bluetooth is off. */
    data object BluetoothOff : PairingState
}
