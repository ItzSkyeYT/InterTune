/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wearlink

/**
 * An enum as it goes on the wire: by a number of its own, never by its position or its name, so
 * entries can be renamed or reordered without changing what a peer reads. A number is never reused.
 */
interface WireEnum {
    val wire: Int
}

/** The entry with this number, or [fallback] for a number from a newer peer. */
inline fun <reified E> wireEnum(wire: Int, fallback: E): E where E : Enum<E>, E : WireEnum =
    enumValues<E>().firstOrNull { it.wire == wire } ?: fallback

/** Which end of the link a device is. */
enum class Role(override val wire: Int) : WireEnum {
    UNKNOWN(0),
    PHONE(1),
    WATCH(2),
}

/**
 * What a row stands for, and so what a tap on it starts or opens. The [id] is the phone's own and
 * means nothing to the watch: it only ever hands it back.
 */
data class Ref(val kind: Kind, val id: String = "") {
    enum class Kind(override val wire: Int) : WireEnum {
        UNKNOWN(0),

        /** A song. Played as a radio from it, as a tap on a song in the phone's search does. */
        SONG(1),

        /** A playlist, in the library or on YouTube Music. */
        PLAYLIST(2),
        ALBUM(3),

        /** An artist. Played as the artist's radio. */
        ARTIST(4),

        /** The library's liked songs, which on the phone is a list of its own rather than a playlist. */
        LIKED_SONGS(5),

        /** The phone's current queue. */
        QUEUE(6),

        /** Every playlist in the library, for the watch's "All playlists". */
        ALL_PLAYLISTS(7),
    }
}

/**
 * One row: a song, a playlist, an album or an artist. Counts and lengths travel as numbers, so the
 * watch writes "34 songs" in its own language rather than in whatever the phone would have put.
 */
data class Item(
    val ref: Ref,
    val title: String,
    /** Who made it, for a song or an album. */
    val artist: String = "",
    /** How many songs, for a playlist or an album. */
    val songCount: Int = 0,
    /** A song's length. */
    val durationMs: Long = 0,
    /** The cover to ask for with [GetArt]; empty when there is none. */
    val artId: String = "",
)

/** A part of the phone's Home as the watch shows it, in the phone's order. */
data class Section(
    val kind: Kind,
    /** The phone's own heading, for a kind this watch does not know and so has no words for. */
    val title: String = "",
    val items: List<Item> = emptyList(),
) {
    enum class Kind(override val wire: Int) : WireEnum {
        UNKNOWN(0),
        QUICK_PICKS(1),
        PLAYLISTS(2),

        /** Radios to start: from the song playing, and from the artists played most. */
        RADIOS(3),
    }
}

/**
 * The playing song's four colours, from the scheme the phone's own player makes from its cover, so
 * the watch wears the same colour as the phone without decoding a cover or picking colours itself.
 * Each is an ARGB colour.
 */
data class SongColors(
    val primary: Int,
    val onPrimary: Int,
    val container: Int,
    val onContainer: Int,
)

enum class Repeat(override val wire: Int) : WireEnum {
    OFF(0),
    ALL(1),
    ONE(2),
}

/** A control on the watch, said as the state wanted rather than as a toggle, so a tap sent twice does not undo itself. */
enum class ControlAction(override val wire: Int) : WireEnum {
    UNKNOWN(0),
    PLAY(1),
    PAUSE(2),
    NEXT(3),
    PREVIOUS(4),
    LIKE(5),
    UNLIKE(6),
    SHUFFLE_ON(7),
    SHUFFLE_OFF(8),
    REPEAT_OFF(9),
    REPEAT_ALL(10),
    REPEAT_ONE(11),

    /** A radio from the song playing. */
    START_RADIO(12),
    ADD_TO_LIBRARY(13),
    REMOVE_FROM_LIBRARY(14),
}

/**
 * Where on the watch a start came from. The numbers are the phone's own PlayOrigin codes, so the
 * phone counts a tap on the watch as the same kind of start as a tap on its own screen, and its
 * recommendations learn from both alike.
 */
enum class Origin(override val wire: Int) : WireEnum {
    UNKNOWN(0),
    SEARCH(1),
    QUICK_PICKS(2),
    PLAYLIST(4),
    ALBUM(5),
    ARTIST(6),
    LIBRARY(7),
    RADIO(8),
    QUEUE(11),
}

enum class FailReason(override val wire: Int) : WireEnum {
    UNKNOWN(0),
    NOT_FOUND(1),
    NO_NETWORK(2),
    BUSY(3),
    NOT_SIGNED_IN(4),
}

enum class ByeReason(override val wire: Int) : WireEnum {
    /** An ordinary goodbye: the app left the screen, or was closed. */
    CLOSING(0),

    /** The two sides have no protocol version in common; see [Agreement.NoCommonVersion]. */
    NO_COMMON_VERSION(1),

    /** The other side sent something this one could not read. */
    PROTOCOL_ERROR(2),

    /** This side does not know the other's key, or was asked to pair while it was not pairing. */
    NOT_PAIRED(3),

    /** Someone said the six digits did not match, or cancelled: nothing of the pairing is kept. */
    PAIRING_REFUSED(4),
}

/**
 * Where the phone sends the music, as its own output button says it, so the watch can show the
 * same: the phone itself, headphones, a cable, a device that casts. The name that goes with it
 * travels as words the phone already shows, never worked out on the watch.
 */
enum class OutputKind(override val wire: Int) : WireEnum {
    UNKNOWN(0),
    PHONE(1),
    BLUETOOTH(2),
    WIRED(3),
    OTHER(4),

    /** A receiver with a screen, such as a television with a Chromecast. */
    CAST_SCREEN(5),

    /** A receiver with only sound, such as a speaker. */
    CAST_SPEAKER(6),
}
