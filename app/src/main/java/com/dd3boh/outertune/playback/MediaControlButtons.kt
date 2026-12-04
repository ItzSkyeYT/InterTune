/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.R
import com.dd3boh.outertune.playback.MediaControlButton.LIKE
import com.dd3boh.outertune.playback.MediaControlButton.RADIO
import com.dd3boh.outertune.playback.MediaControlButton.REPEAT
import com.dd3boh.outertune.playback.MediaControlButton.SHUFFLE
import com.dd3boh.outertune.constants.Unreleased
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * A button the session offers the phone's media controls, beside previous, play and next.
 *
 * Saved by name, so the names must never change. The order here is only the order the settings
 * dialog lists them in.
 */
enum class MediaControlButton {
    LIKE, RADIO, SHUFFLE, REPEAT, LIBRARY,

    /** YouTube Music's thumbs down on the song playing, which is then passed over (Unreleased.DISLIKE). */
    DISLIKE,
}

/**
 * Which buttons the session sends as its custom layout, and in what order.
 *
 * The notification, the lock screen and One UI's media panel draw the first two buttons of the
 * layout beside previous, play and next and drop everything after them. Like and radio were third
 * and fourth, so nobody ever saw them there. The order is the whole setting: the listener picks
 * which two go first, and the rest still follow for controllers that show more, Android Auto
 * among them.
 */
data object MediaControlButtons {
    /** How many the system media controls show. */
    const val SLOTS = 2

    /** The two that were always first. Nobody who updates sees a change. */
    val DEFAULT: List<MediaControlButton> = listOf(SHUFFLE, REPEAT)

    /**
     * The layout as it was before this was a setting. Whatever was not picked follows the picked
     * two in this order. Add to library was never part of it, so it joins only when picked, and
     * the default gives exactly the layout the app always sent. Dislike joins the same way.
     */
    private val BEFORE: List<MediaControlButton> = listOf(SHUFFLE, REPEAT, LIKE, RADIO)

    /**
     * The order in a car, where all of them show in one row and the first is the nearest to
     * hand: the one answer to the song that is playing, then the two that change what comes
     * next, and last repeat, which is set once if at all.
     */
    val CAR: List<MediaControlButton> = listOf(LIKE, SHUFFLE, RADIO, REPEAT)

    /** The picked buttons first, then the rest of [BEFORE] in its own order. */
    fun layout(chosen: List<MediaControlButton>): List<MediaControlButton> {
        val first = chosen.distinct().take(SLOTS)
        return first + BEFORE.filterNot { it in first }
    }

    /** The buttons this build offers: Dislike only with its flag. */
    val offered: List<MediaControlButton>
        get() = MediaControlButton.entries.filter { it != MediaControlButton.DISLIKE || Unreleased.DISLIKE }

    /**
     * Reads the saved setting. Always two different buttons: a name this version does not know,
     * from a later one or a backup edited by hand, is skipped, and a gap is filled from [DEFAULT].
     * So is a button this build does not offer, Dislike without its flag.
     */
    fun parse(raw: String?): List<MediaControlButton> {
        val read = raw.orEmpty()
            .split(',')
            .mapNotNull { name -> offered.firstOrNull { it.name == name.trim() } }
            .distinct()
            .take(SLOTS)
        return (read + DEFAULT.filterNot { it in read }).take(SLOTS)
    }

    fun serialize(chosen: List<MediaControlButton>): String = chosen.joinToString(",") { it.name }

    /**
     * One tap in the settings dialog. A picked button is taken back, and the one after it moves
     * up. Any other fills the next free slot, and does nothing while both are taken.
     */
    fun toggle(
        picked: List<MediaControlButton>,
        button: MediaControlButton
    ): List<MediaControlButton> = when {
        button in picked -> picked - button
        picked.size < SLOTS -> picked + button
        else -> picked
    }
}

private const val PLAYER_CONTROLS = "InterTune.PlayerControls"
private const val XC_COMMAND_BUTTON = "XCCommandButton"


/**
 * @param buttonTwo on OverFlow Two
 */

//@SerialName("${PLAYER_CONTROLS}.Custom")
@Serializable
data class CustomMediaControlButtons(
    val buttonOne: CustomCB? = null, val prevButton: CustomCB = CustomCB.Previous,
    val nextButton: CustomCB = CustomCB.Next, val buttonTwo: CustomCB? = null
) {
    companion object {
        const val OVERFLOW_ONE = 0
        const val PREV = 1
        const val NEXT = 2
        const val OVERFLOW_TWO = 3
        const val UNSET = -1
        fun fromJsonStringOrNull(string: String) = try {
            Json.decodeFromString<CustomMediaControlButtons>(string)
        } catch (_: Exception) {
            null
        }
    }

    fun toListOfNotNull() = listOfNotNull(
        buttonOne?.let { Pair(it, CommandButton.SLOT_OVERFLOW) },
        Pair(prevButton, CommandButton.SLOT_BACK),
        Pair(nextButton, CommandButton.SLOT_FORWARD),
        buttonTwo?.let { Pair(it, CommandButton.SLOT_OVERFLOW) }
    )

    fun toList() = listOf(buttonOne, prevButton, nextButton, buttonTwo)

    private fun notInOverflow(int: Int) = int != OVERFLOW_ONE && int != OVERFLOW_TWO
    fun isInOverflow(int: Int) = int == OVERFLOW_ONE || int == OVERFLOW_TWO

    fun toNull(location: Int): CustomMediaControlButtons {
        if (notInOverflow(location)) return this
        val list = mutableListOf(buttonOne, prevButton, nextButton, buttonTwo)
        list[location] = null
        return this.copy(
            buttonOne = list[OVERFLOW_ONE],
            prevButton = prevButton,
            nextButton = nextButton,
            buttonTwo = list[OVERFLOW_TWO]
        )
    }

    fun canChange(current: CustomCB, location: Int): Boolean {
        val list = mutableListOf(buttonOne, prevButton, nextButton, buttonTwo)
        val existingIndex = list.indexOf(current)
        if (existingIndex == location) return true

        val temp = list[location]

        return !(existingIndex >= 0 && existingIndex in PREV..NEXT && temp == null)
    }

    fun canChange(pickedIdx: Int, location: Int): Boolean {
        val list = mutableListOf(buttonOne, prevButton, nextButton, buttonTwo)
        return if (pickedIdx == -1) true
        else if (notInOverflow(pickedIdx) && list[location] == null) false
        else true
    }

    fun onChange(new: CustomCB, location: Int): Pair<CustomMediaControlButtons, Boolean> {
        if (location !in OVERFLOW_ONE..OVERFLOW_TWO) return Pair(this, false)

        val list = mutableListOf(buttonOne, prevButton, nextButton, buttonTwo)
        val existingIndex = list.indexOf(new)
        // nothing to do if new already in the requested location
        if (existingIndex == location) return Pair(this, true)

        val temp = list[location]
        if (existingIndex >= 0) {
            list[location] = new
            list[existingIndex] = temp
        } else {
            // new not present — place it at the requested location
            list[location] = new
        }

        return Pair(
            this.copy(
                buttonOne = list[OVERFLOW_ONE],
                prevButton = list[PREV]!!,   // guaranteed non-null from data invariants
                nextButton = list[NEXT]!!,
                buttonTwo = list[OVERFLOW_TWO]
            ), true
        )
    }

    private fun List<CustomCB?>.isValid(idx: Int) = this[idx] != null

    private fun getNewButtonLocation(
        list: List<CustomCB?>, location: Int
    ) = when (location) {
        OVERFLOW_ONE -> if (list.isValid(OVERFLOW_TWO)) OVERFLOW_TWO else PREV
        PREV -> when {
            list.isValid(OVERFLOW_TWO) -> OVERFLOW_TWO
            list.isValid(OVERFLOW_ONE) -> OVERFLOW_ONE
            else -> NEXT
        }

        NEXT -> when {
            list.isValid(OVERFLOW_TWO) -> OVERFLOW_TWO
            list.isValid(OVERFLOW_ONE) -> OVERFLOW_ONE
            else -> PREV
        }

        OVERFLOW_TWO -> if (list.isValid(OVERFLOW_ONE)) OVERFLOW_ONE else PREV
        else -> error("Invalid location")
    }

    fun toJsonString() = Json.encodeToString(serializer(), this)
}


@Serializable
@SerialName("${XC_COMMAND_BUTTON}.CustomCB")
enum class CustomCB(val icon: Int) {
    @Serializable
    Repeat(R.drawable.media3_icon_repeat_all),

    @Serializable
    Shuffle(R.drawable.media3_icon_shuffle_on),

    @Serializable
    Next(R.drawable.media3_icon_next),

    @Serializable
    Previous(R.drawable.media3_icon_previous),

    @Serializable
    Favorite(R.drawable.media3_icon_heart_filled),

    @Serializable
    Radio(R.drawable.media3_icon_radio),

    @Serializable
    Library(R.drawable.media3_icon_check_circle_filled)
}