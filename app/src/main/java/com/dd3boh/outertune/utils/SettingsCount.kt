/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import com.dd3boh.outertune.constants.AdaptiveQueueMode
import com.dd3boh.outertune.constants.AudioQuality
import com.dd3boh.outertune.constants.BatteryMode
import com.dd3boh.outertune.constants.DarkMode
import com.dd3boh.outertune.constants.DownloadBitrate
import com.dd3boh.outertune.constants.DownloadFormat
import com.dd3boh.outertune.constants.DownloadQuality
import com.dd3boh.outertune.constants.HeadTrackingResponse
import com.dd3boh.outertune.constants.LikedAutodownloadMode
import com.dd3boh.outertune.constants.LivingColours
import com.dd3boh.outertune.constants.LyricsPosition
import com.dd3boh.outertune.constants.PlayerBackgroundStyle
import com.dd3boh.outertune.constants.PlayerButtonsStyle
import com.dd3boh.outertune.constants.QuickPicksSource
import com.dd3boh.outertune.constants.ScannerImpl
import com.dd3boh.outertune.constants.ScannerMatchCriteria
import com.dd3boh.outertune.constants.SeekIncrement
import com.dd3boh.outertune.constants.SleepTimerDefaults
import com.dd3boh.outertune.constants.SpatialAudioMode
import com.dd3boh.outertune.constants.Speed
import com.dd3boh.outertune.models.AiFilterMode
import com.dd3boh.outertune.playback.BatteryUse
import com.dd3boh.outertune.ui.component.Vibration
import com.dd3boh.outertune.ui.utils.Animations

/**
 * The weekly settings count: which settings somebody changed from their default, and nothing else.
 *
 * His idea of 19 Nov 2026, talked through with Ti-Die the same evening, and his poll of 21 Nov (70
 * answers: yes 53%, "only if I can see exactly what's sent" 34%, no 13%). So it is off until it is
 * turned on, asked in setup and switched in Settings, and Settings shows the last report word for
 * word before anything goes (WhatsSentScreen).
 *
 * What a report is, in full: the app version, and for each setting of [counted] that is not at its
 * default, its name and its value. A switch is true or false, a choice is one of its enum's names.
 * Only these, never what a setting holds that somebody typed or picked from their own things: no
 * account, address, folder, path, name, search, song, history, token or app. A setting is counted
 * only if it is in this list, and only with a value of the set its entry names, so a stored value
 * the list does not know (an old enum name, something edited by hand into a backup) is sent as
 * nothing. SettingsCountTest holds each default to the code that reads the setting.
 *
 * No id of any kind: no install name, nothing tied to the phone, and not the daily count's name
 * either. The two are kept apart on purpose, sent at different moments (SettingsCountTiming) to
 * different tables, so that the counter cannot put a name to a report. The counter adds the week
 * and the country it reads from the connection, and keeps nothing else (count/worker.js).
 *
 * Plain Kotlin: no Android here. The app hands in what is stored as a map of names to values
 * (SettingsCountSender), and the text that comes out is the very text that is sent and shown.
 */
object SettingsCount {

    /** One setting the count may name: its key in the settings file and what it is when nothing is stored. */
    sealed class Counted(val key: String) {
        /** What the report says of [stored], or null when it says nothing: at the default, or not a value this knows. */
        abstract fun changed(stored: Any?): Any?
    }

    /** A switch: sent as true or false when it is not at [default]. */
    class Switch(key: String, val default: Boolean) : Counted(key) {
        override fun changed(stored: Any?): Any? = (stored as? Boolean)?.takeIf { it != default }
    }

    /** One of a set of named choices, an enum's names: sent when it is one of [choices] and not [default]. */
    class Choice(key: String, val default: String, val choices: Set<String>) : Counted(key) {
        init {
            require(default in choices) { "$key: $default is not one of its choices" }
        }

        override fun changed(stored: Any?): Any? = (stored as? String)?.takeIf { it != default && it in choices }
    }

    private fun <E : Enum<E>> choice(key: String, default: E, all: List<E>) = Choice(key, default.name, all.map { it.name }.toSet())

    /**
     * Every setting the count may name, in the order of the screens of Settings, which is the order
     * a report lists them in.
     *
     * @param playerBackground what the player's background is when nothing is stored, which depends on
     *   the phone: Blur from Android 12, Gradient before (DEFAULT_PLAYER_BACKGROUND).
     *
     * Quick picks' source is the one setting whose default is not the value read when nothing is
     * stored: setup stores Best recommendations for every new install (applyNewInstallDefaults), so
     * that is its default here, or every new install would send a setting nobody changed. An install
     * from before then reads YouTube with nothing stored, and nothing stored is never sent.
     */
    fun counted(playerBackground: PlayerBackgroundStyle = PlayerBackgroundStyle.BLUR): List<Counted> = listOf(
        // Look and feel
        choice("darkMode", DarkMode.AUTO, DarkMode.entries),
        Switch("pureBlack", false),
        Switch("dynamicTheme", true),
        Switch("highContrast", false),
        choice("playerBackgroundStyle", playerBackground, PlayerBackgroundStyle.entries),
        choice("livingBlurColours", LivingColours.MAIN, LivingColours.entries),
        Switch("playerLiquidGlass", false),
        choice("playerButtonsStyle", PlayerButtonsStyle.CLASSIC, PlayerButtonsStyle.entries),
        Switch("queueButton", false),
        Switch("queueBackClosesPlayer", false),
        Switch("outputPill", false),
        Switch("animations", Animations.SWITCH_DEFAULT),
        Switch("backAnimations", true),
        Switch("slimNavBar", false),
        Switch("tabletUi", false),
        Switch("swipeToQueue", true),
        Switch("swipeToSkip", false),
        Switch("swipeToDismissPlayer", true),
        choice("vibration", Vibration.DEFAULT, Vibration.entries),
        Switch("showLikedAndDownloadedPlaylist", true),
        Switch("hideExplicit", false),
        Switch("hideVideoSongs", false),

        // Player and audio
        choice("audioQuality", AudioQuality.AUTO, AudioQuality.entries),
        choice("batteryMode", BatteryUse.DEFAULT, BatteryMode.entries),
        Switch("batteryFollowPhoneSaver", BatteryUse.FOLLOW_PHONE_DEFAULT),
        Switch("audioNormalization", true),
        Switch("skipSilence", false),
        Switch("varispeed", false),
        Switch("skipOnError", false),
        Switch("enableOffload", false),
        Switch("shareAudioFocus", false),
        Switch("persistentQueue", true),
        Switch("resumePlaybackOnLaunch", false),
        Switch("resumeOnBluetooth", false),
        choice("seekIncrement", SeekIncrement.OFF, SeekIncrement.entries),
        Switch("autoLoadMore", true),
        Switch("keepAlive", false),
        Switch("stopMusicOnTaskClear", true),
        Switch("sleepTimerFade", SleepTimerDefaults.FADE_ENABLED),
        Switch("sleepTimerSongFinish", SleepTimerDefaults.LET_SONG_FINISH),
        Switch("sleepSchedule", false),
        Switch("transitionFade", false),
        Switch("equalizerEnabled", false),
        Switch("highPrecisionAudio", false),
        choice("spatialAudio", SpatialAudioMode.OFF, SpatialAudioMode.entries),
        Switch("headTracking", false),
        choice("headTrackingResponse", HeadTrackingResponse.BALANCED, HeadTrackingResponse.entries),
        Switch("headTracking3d", false),
        Switch("spatialBassDirect", false),
        Switch("proximityVolume", false),
        choice("adaptiveQueueMode", AdaptiveQueueMode.AUTOPLAY_ONLY, AdaptiveQueueMode.entries),

        // Lyrics
        choice("lyricsTextPosition", LyricsPosition.CENTER, LyricsPosition.entries),
        Switch("multilineLrc", true),
        Switch("preferLocalLyrics", true),
        Switch("lyricClickable", true),
        Switch("lyricAutoScroll", true),
        Switch("lyricKaraokeEnable", false),
        choice("lyricUpdateSpeed", Speed.MEDIUM, Speed.entries),
        Switch("lyricLatin", false),
        Switch("enableBetterLyrics", true),
        Switch("enableYouTubeCaptions", true),
        Switch("enableLrcLib", true),
        Switch("enableKugou", true),
        Switch("enableYouTubeLyrics", true),

        // Downloads, storage and backups
        Switch("downloadOnWifiOnly", false),
        choice("downloadQuality", DownloadQuality.SAME, DownloadQuality.entries),
        choice("downloadFormat", DownloadFormat.ORIGINAL, DownloadFormat.entries),
        choice("downloadBitrate", DownloadBitrate.AUTO, DownloadBitrate.entries),
        choice("likedAutoDownloadKey", LikedAutodownloadMode.OFF, LikedAutodownloadMode.entries),
        Switch("likedDownloadSync", false),
        Switch("autoBackupEnabled", false),

        // Local files
        Switch("localLibraryEnable", true),
        Switch("autoLocalScanner", true),
        choice("scannerSensitivity", ScannerMatchCriteria.LEVEL_2, ScannerMatchCriteria.entries),
        choice("scannerImpl", ScannerImpl.TAGLIB, ScannerImpl.entries),
        Switch("scannerStrictFilePaths", false),
        Switch("scannerStrictExt", false),
        Switch("lookupYtmArtists", false),
        Switch("flatSubfolders", true),

        // Recommendations
        choice("quickPicksSource", QuickPicksSource.ENGINE, QuickPicksSource.entries),
        Switch("tidyHomeRows", true),
        Switch("rankWithListening", true),
        Switch("showReasons", true),
        Switch("discoverRow", true),
        Switch("favouritesStrict", true),
        Switch("restSongsISkip", false),
        Switch("restsEverywhere", false),
        Switch("learnFromListening", true),
        choice("aiFilter", AiFilterMode.OFF, AiFilterMode.entries),

        // Song recognition
        Switch("recogniseKeepListening", false),
        Switch("recognisePauseOnSpeaker", true),
        Switch("recogniseAutoAdd", true),
        Switch("recogniseKeepAwake", false),

        // Sharing
        choice("shareLinkKind", ShareLinks.START, ShareLinkKind.entries),
    )

    /** A report: what goes, in the order it goes. */
    class Report(val version: String, val settings: List<Pair<String, Any>>) {
        /**
         * The report as it is sent and as it is shown, character for character: JSON, a setting a
         * line, so that the page that shows it can show the very text and still be read.
         */
        val text: String
            get() = buildString {
                append("{\n")
                append("  \"version\": ").append(quoted(version)).append(",\n")
                if (settings.isEmpty()) append("  \"settings\": {}\n")
                else {
                    append("  \"settings\": {\n")
                    settings.forEachIndexed { at, (key, value) ->
                        append("    ").append(quoted(key)).append(": ")
                        append(if (value is Boolean) value.toString() else quoted(value.toString()))
                        append(if (at < settings.lastIndex) ",\n" else "\n")
                    }
                    append("  }\n")
                }
                append("}")
            }
    }

    /**
     * The report of what is [stored] (the settings file as names and values), for the app [version].
     * Only what [counted] names, and only what is not at its default.
     */
    fun report(stored: Map<String, Any?>, version: String, counted: List<Counted> = counted()): Report =
        Report(version, counted.mapNotNull { setting -> setting.changed(stored[setting.key])?.let { setting.key to it } })

    /**
     * What See what's sent shows: [text] as it is, and when it went, or null for a report that has not.
     * The page shows [text] and nothing in its place: no reformatting, no translation of the names.
     */
    data class Shown(val text: String, val sentAt: Long?)

    /**
     * The last report as it went ([sentText], kept by the look that sent it, untouched), or before
     * the first one the [next] as it would go now, made by the very code that makes the reports.
     */
    fun shown(sentText: String?, sentAt: Long?, next: () -> Report): Shown =
        if (sentText != null) Shown(sentText, sentAt) else Shown(next().text, null)

    /** [text] as a JSON string, quotes and all. */
    internal fun quoted(text: String): String = buildString {
        append('"')
        for (c in text) {
            when {
                c == '"' -> append("\\\"")
                c == '\\' -> append("\\\\")
                c == '\n' -> append("\\n")
                c == '\r' -> append("\\r")
                c == '\t' -> append("\\t")
                c < ' ' || c == ' ' || c == ' ' -> append("\\u%04x".format(c.code))
                else -> append(c)
            }
        }
        append('"')
    }
}
