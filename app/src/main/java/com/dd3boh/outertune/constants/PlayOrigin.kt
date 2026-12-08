/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.constants

/**
 * Where a play was started from. Stored by code, never by ordinal, so reordering this enum can
 * never silently relabel history.
 *
 * The strength of a signal depends on this: a song searched for and then played is the clearest
 * statement of intent a listener makes, a song that autoplayed sixth in a radio queue is barely a
 * statement at all. Until now the app knew this at the moment of play and threw it away.
 */
enum class PlayOrigin(val code: Int) {
    UNKNOWN(0),
    SEARCH(1),
    QUICK_PICKS(2),
    HOME_ROW(3),
    PLAYLIST(4),
    ALBUM(5),
    ARTIST(6),
    LIBRARY(7),
    RADIO(8),
    HISTORY(9),
    STATS(10),
    QUEUE(11),
    LOCAL_FILES(12),
    MENU(13),
    /** Playback resumed by the system after a restart, through onPlaybackResumption. */
    RESUMED(14),
    /** Set by another app or a controller, through onSetMediaItems. */
    EXTERNAL(15),
    /** A song the listener identified by ear, which is as deliberate as a search. */
    RECOGNISED(16),
    /** A card tapped on the home screen widget: the Quick picks row, outside the app. */
    WIDGET(17),
    /** A card tapped in Discover something new, the row of songs never played. */
    DISCOVER(18);

    companion object {
        fun fromCode(code: Int): PlayOrigin = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

/**
 * How a play ended. Same rule: by code.
 *
 * Natural end and skip are the two that matter most, because a skip in the middle of a song is
 * the one negative signal a listener gives without meaning to, and the play log never held it.
 */
object EndReason {
    const val UNKNOWN = 0
    /** Played to the end, or repeated. */
    const val ENDED = 1
    /** The listener moved to another song before the end. */
    const val SKIPPED = 2
    /** The queue was replaced under it. */
    const val REPLACED = 3
    /** Playback stopped: paused and never resumed, the app closed, the service released. */
    const val STOPPED = 4
    /** Playback failed. */
    const val ERROR = 5
    /** Still playing, or the app died before this row was closed. Closed as STOPPED on the next launch. */
    const val OPEN = 6
}

/** Things the listener did during or about a song, beyond playing it. Stored by code. */
object SignalKind {
    const val SEEK_BACK = 1
    const val SEEK_FORWARD = 2
    const val REPEAT_ONE_ON = 3
    const val REPEAT_ONE_OFF = 4
    const val VOLUME_UP = 5
    const val VOLUME_DOWN = 6
    const val ADD_TO_PLAYLIST = 7
    const val DOWNLOAD = 8
    const val SHARE = 9
    const val LYRICS = 10
    const val ARTIST_PAGE = 11
    const val REMOVED_FROM_QUEUE = 12
    /**
     * A card on Home taken away from its menu (Not this song, Less of this artist, Never this artist), written since
     * 0.13.5. Its value is what was picked, the exclusion's kind times ten plus its reason: 11 Not this song, 22 Less
     * of this artist, 21 Never this artist ([com.dd3boh.outertune.viewmodels.ExclusionsViewModel]).
     */
    const val CARD_DISMISSED = 13
    /**
     * Taken out of History by the listener, against the listen it names. Not something the engine
     * reads: the listen stays for it, as it always did when a play left History.
     */
    const val REMOVED_FROM_HISTORY = 14

    // From 0.13.5, recorded for the 0.14 engine to learn from and read by nothing yet.

    /** Put in the queue with Play next, one row a song; its value is how many songs went in together. */
    const val PLAY_NEXT = 15
    /** Put in a queue with Add to queue (the menus' and the swipe's), one row a song; its value as for [PLAY_NEXT]. */
    const val ADD_TO_QUEUE = 16
    /**
     * A song's like taken back by the listener in the app: the heart, a Dislike, or Remove from library, which takes the
     * like with it. Its value is how many days the like had stood, -1 when it had no date. A like taken away by a sync
     * of YouTube Music's liked songs is not one: nothing was done on this phone.
     */
    const val UNLIKE = 17

    /**
     * A song Smart Shuffle put into a playlist's or an album's queue (Unreleased.SMART_SHUFFLE) began to play, one row a
     * play. For the engine to tell its songs from the list's, read by nothing yet.
     */
    const val SMART_SHUFFLE_PICK = 18
}

/**
 * What a play's sound came out of, as listen.output keeps it (0.13.5 on). By kind only, never a device's name: the same
 * rule as SoundRoute's. A car is a car whatever carries the sound there (Android Auto, or a car's own audio bus); a
 * Bluetooth car stereo without Android Auto is only Bluetooth, since the phone cannot tell it from headphones without a
 * permission the app does not ask for. Stored by code; codes are only ever added.
 */
object OutputKind {
    const val UNKNOWN = 0
    const val PHONE_SPEAKER = 1
    const val EARPIECE = 2
    const val WIRED_HEADPHONES = 3
    const val BLUETOOTH = 4
    const val BLE_HEADSET = 5
    const val BLE_SPEAKER = 6
    const val USB = 7
    const val HDMI = 8
    const val LINE_OUT = 9
    const val HEARING_AID = 10
    const val CAR = 11
    const val CAST = 12
    const val OTHER = 13

    /**
     * The kind for an output of Android's [type] (an AudioDeviceInfo type, or null when the phone could not say), with
     * a car connected ([inCar]) or a cast under way ([casting]), which say more than the device does.
     */
    fun of(type: Int?, inCar: Boolean, casting: Boolean): Int = when {
        casting -> CAST
        inCar -> CAR
        type == null -> UNKNOWN
        else -> when (type) {
            TYPE_BUILTIN_SPEAKER, TYPE_BUILTIN_SPEAKER_SAFE -> PHONE_SPEAKER
            TYPE_BUILTIN_EARPIECE -> EARPIECE
            TYPE_WIRED_HEADSET, TYPE_WIRED_HEADPHONES -> WIRED_HEADPHONES
            TYPE_BLUETOOTH_A2DP, TYPE_BLUETOOTH_SCO -> BLUETOOTH
            TYPE_BLE_HEADSET -> BLE_HEADSET
            TYPE_BLE_SPEAKER, TYPE_BLE_BROADCAST -> BLE_SPEAKER
            TYPE_USB_HEADSET, TYPE_USB_DEVICE, TYPE_USB_ACCESSORY -> USB
            TYPE_HDMI, TYPE_HDMI_ARC, TYPE_HDMI_EARC -> HDMI
            TYPE_LINE_ANALOG, TYPE_LINE_DIGITAL, TYPE_AUX_LINE, TYPE_DOCK, TYPE_DOCK_ANALOG -> LINE_OUT
            TYPE_HEARING_AID -> HEARING_AID
            TYPE_BUS -> CAR
            else -> OTHER
        }
    }

    // AudioDeviceInfo's numbers, written out so this stays plain Kotlin that a JVM test runs as the phone does. They
    // never change: Android keeps them for good (OutputKindTest holds them to the SDK's).
    internal const val TYPE_BUILTIN_EARPIECE = 1
    internal const val TYPE_BUILTIN_SPEAKER = 2
    internal const val TYPE_WIRED_HEADSET = 3
    internal const val TYPE_WIRED_HEADPHONES = 4
    internal const val TYPE_LINE_ANALOG = 5
    internal const val TYPE_LINE_DIGITAL = 6
    internal const val TYPE_BLUETOOTH_SCO = 7
    internal const val TYPE_BLUETOOTH_A2DP = 8
    internal const val TYPE_HDMI = 9
    internal const val TYPE_HDMI_ARC = 10
    internal const val TYPE_USB_DEVICE = 11
    internal const val TYPE_USB_ACCESSORY = 12
    internal const val TYPE_DOCK = 13
    internal const val TYPE_AUX_LINE = 19
    internal const val TYPE_BUS = 21
    internal const val TYPE_USB_HEADSET = 22
    internal const val TYPE_HEARING_AID = 23
    internal const val TYPE_BUILTIN_SPEAKER_SAFE = 24
    internal const val TYPE_BLE_HEADSET = 26
    internal const val TYPE_BLE_SPEAKER = 27
    internal const val TYPE_HDMI_EARC = 29
    internal const val TYPE_BLE_BROADCAST = 30
    internal const val TYPE_DOCK_ANALOG = 31
}
