/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import com.dd3boh.outertune.playback.MediaControlButton.LIKE
import com.dd3boh.outertune.playback.MediaControlButton.RADIO
import com.dd3boh.outertune.playback.MediaControlButton.REPEAT
import com.dd3boh.outertune.playback.MediaControlButton.SHUFFLE
import com.dd3boh.outertune.constants.Unreleased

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
object MediaControlButtons {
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
    fun toggle(picked: List<MediaControlButton>, button: MediaControlButton): List<MediaControlButton> = when {
        button in picked -> picked - button
        picked.size < SLOTS -> picked + button
        else -> picked
    }
}

/**
 * A place in the notification's row, in the row's own order: previous's, next's (play and pause stand between them and
 * never move), then the two after next.
 */
enum class RowPlace { BACK, FORWARD, END_1, END_2 }

/** What can stand in the notification's row: previous, next, or a button of [MediaControlButton]. */
sealed interface RowButton {
    data object Previous : RowButton
    data object Next : RowButton
    data class Of(val button: MediaControlButton) : RowButton
}

/**
 * The notification's row as the listener lays it out (pull request #366, xanderlmk: on a phone without Google's services
 * or Android Auto, the notification is the remote in the car). A button can take previous's place or next's, and each of
 * the two places after next holds one or nothing.
 *
 * Saved only when the two-button pick cannot say it ([pick]). Everyone else keeps the buttons the app has always sent,
 * sent the same way ([MediaControlButtons]).
 */
data class NotificationLayout(
    /** In previous's place: null for previous itself. */
    val back: MediaControlButton? = null,
    /** In next's place: null for next itself. */
    val forward: MediaControlButton? = null,
    /** After next, in order, at most [NotificationLayouts.END_PLACES]. */
    val end: List<MediaControlButton> = emptyList(),
) {
    /** The two picked that give this row: previous and next in their places and two after them. Null when it is not one. */
    val pick: List<MediaControlButton>?
        get() = end.takeIf { back == null && forward == null && it.size == MediaControlButtons.SLOTS && it.distinct() == it }
}

/**
 * Reads, writes and moves a [NotificationLayout]. Previous goes only in its own place and next in its own: they are the
 * player's own commands, which the system draws there and nowhere else. Any other button can go in any place, once.
 */
object NotificationLayouts {
    /** How many places there are after next: the system shows two. */
    const val END_PLACES = 2

    /** The row the app has always sent: previous, next, then shuffle and repeat. */
    val DEFAULT = of(MediaControlButtons.DEFAULT)

    /** The row the two-button pick gives. */
    fun of(pick: List<MediaControlButton>) = NotificationLayout(end = pick.distinct().take(END_PLACES))

    /** What stands in [place]: previous or next in their own places unless a button took them, or null for a free place after next. */
    fun at(layout: NotificationLayout, place: RowPlace): RowButton? = when (place) {
        RowPlace.BACK -> layout.back?.let { RowButton.Of(it) } ?: RowButton.Previous
        RowPlace.FORWARD -> layout.forward?.let { RowButton.Of(it) } ?: RowButton.Next
        RowPlace.END_1 -> layout.end.getOrNull(0)?.let { RowButton.Of(it) }
        RowPlace.END_2 -> layout.end.getOrNull(1)?.let { RowButton.Of(it) }
    }

    /** Where [button] stands, or null when the row does not show it. */
    fun placeOf(layout: NotificationLayout, button: RowButton): RowPlace? = RowPlace.entries.firstOrNull { at(layout, it) == button }

    /** Whether [button] can stand in [place]: previous only in its own, next only in its own, any other anywhere. */
    fun fits(button: RowButton, place: RowPlace): Boolean = when (button) {
        RowButton.Previous -> place == RowPlace.BACK
        RowButton.Next -> place == RowPlace.FORWARD
        is RowButton.Of -> true
    }

    /** The buttons the row does not show: previous and next when a button took their places, then the [offered] ones left. */
    fun notShown(layout: NotificationLayout, offered: List<MediaControlButton>): List<RowButton> =
        listOfNotNull(RowButton.Previous.takeIf { layout.back != null }, RowButton.Next.takeIf { layout.forward != null }) +
            offered.filter { placeOf(layout, RowButton.Of(it)) == null }.map { RowButton.Of(it) }

    /**
     * [button] put in [place] instead of what stands there, which leaves the row; the place it leaves goes back to its own
     * (previous, next, or free). Null when it cannot stand there.
     */
    fun put(layout: NotificationLayout, button: RowButton, place: RowPlace): NotificationLayout? {
        if (!fits(button, place)) return null
        val from = placeOf(layout, button)
        if (from == place) return layout
        val row = rowOf(layout)
        if (from != null) row[from] = own(from)
        row[place] = button
        return layoutOf(row)
    }

    /**
     * A drop in the editor: as [put], except that two buttons of the row change places, so the two after next can be put
     * in another order by a drag.
     */
    fun drop(layout: NotificationLayout, button: RowButton, place: RowPlace): NotificationLayout? {
        val from = placeOf(layout, button) ?: return put(layout, button, place)
        val there = at(layout, place)
        if (from == place || there !is RowButton.Of || !fits(button, place)) return put(layout, button, place)
        val row = rowOf(layout)
        row[from] = there
        row[place] = button
        return layoutOf(row)
    }

    /** [button] taken out of the row, its place back to its own. Previous and next leave only for a button put in their place. */
    fun remove(layout: NotificationLayout, button: RowButton): NotificationLayout {
        if (button !is RowButton.Of) return layout
        val from = placeOf(layout, button) ?: return layout
        val row = rowOf(layout)
        row[from] = own(from)
        return layoutOf(row)
    }

    private const val PREVIOUS = "PREVIOUS"
    private const val NEXT = "NEXT"

    /** Previous's place, next's, then the places after next, by name: "PREVIOUS,NEXT,LIKE,SHUFFLE", "LIKE,NEXT". */
    fun write(layout: NotificationLayout): String =
        (listOf(layout.back?.name ?: PREVIOUS, layout.forward?.name ?: NEXT) + layout.end.map { it.name }).joinToString(",")

    /**
     * Reads the saved row: null when none is saved, for the two picked. A name this version does not know, from a later
     * one or a backup edited by hand, leaves its place as it is by default, and so does a button this build does not offer
     * (Dislike without its flag). No button stands twice.
     */
    fun read(raw: String?, offered: List<MediaControlButton> = MediaControlButtons.offered): NotificationLayout? {
        if (raw.isNullOrBlank()) return null
        val names = raw.split(',').map { it.trim() }
        fun button(name: String?) = offered.firstOrNull { it.name == name }
        val back = button(names.getOrNull(0))
        val forward = button(names.getOrNull(1))?.takeIf { it != back }
        val end = names.drop(2).mapNotNull(::button).distinct().filter { it != back && it != forward }.take(END_PLACES)
        return NotificationLayout(back, forward, end)
    }

    private fun own(place: RowPlace): RowButton? = when (place) {
        RowPlace.BACK -> RowButton.Previous
        RowPlace.FORWARD -> RowButton.Next
        RowPlace.END_1, RowPlace.END_2 -> null
    }

    private fun rowOf(layout: NotificationLayout): MutableMap<RowPlace, RowButton?> =
        RowPlace.entries.associateWithTo(LinkedHashMap()) { at(layout, it) }

    // Previous and next anywhere but their own places cannot happen (fits); a free place before a taken one closes up, as
    // the system draws the row.
    private fun layoutOf(row: Map<RowPlace, RowButton?>) = NotificationLayout(
        back = (row[RowPlace.BACK] as? RowButton.Of)?.button,
        forward = (row[RowPlace.FORWARD] as? RowButton.Of)?.button,
        end = listOf(row[RowPlace.END_1], row[RowPlace.END_2]).mapNotNull { (it as? RowButton.Of)?.button },
    )
}
