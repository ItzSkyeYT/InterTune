/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.discord

import androidx.datastore.core.DataMigration
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import com.dd3boh.outertune.constants.DiscordWayKey
import com.dd3boh.outertune.extensions.toEnum

/**
 * How what plays reaches the person's Discord profile (Unreleased.DISCORD_PRESENCE): one way at a time, or none. Kept by
 * its name in the settings (DiscordWayKey).
 */
enum class DiscordWay {
    /** Nothing goes to Discord. */
    OFF,

    /**
     * Through the Discord app on this phone, with no sign-in: Discord's own way for apps, and what the card recommends and
     * its switch turns on. InterTune hands the song to InterTune for Discord, a small app of its own (DiscordAddon), which
     * gives it to the Discord app with Discord's library. That library is closed, so it can't be in InterTune itself.
     */
    APP,

    /**
     * Signed in to Discord inside InterTune (DiscordAccount), which Discord doesn't allow apps to do: only ever picked by
     * the person, on the card, beside the line on what it risks.
     */
    SIGNED_IN;

    /** What the sign-in's line goes by (PresenceDriver): off while this isn't the way, whatever sign-in is still kept. */
    fun forSignIn(signedIn: Boolean, historyPaused: Boolean, hidePaused: Boolean = false) =
        PresenceSettings(on = this == SIGNED_IN, signedIn = signedIn, historyPaused = historyPaused, hidePaused = hidePaused)

    /** What the add-on's line goes by (AddonDriver): off while this isn't the way, though the add-on is there. */
    internal fun forAddon(ready: Boolean, historyPaused: Boolean, awake: Boolean = true, hidePaused: Boolean = false) =
        AddonDriver.Settings(on = this == APP, ready = ready, historyPaused = historyPaused, awake = awake, hidePaused = hidePaused)

    companion object {
        /** The way [stored] names; [OFF] for none, or for a name this version doesn't know. */
        fun of(stored: String?): DiscordWay = stored.toEnum(OFF)

        /** The way after a sign out: off where the sign-in was the way, and otherwise as it was. */
        fun afterSignOut(now: DiscordWay): DiscordWay = if (now == SIGNED_IN) OFF else now
    }
}

/**
 * Before there were two ways there was one switch, and on meant signed in to Discord (7 to 13 Dec 2026, in the debug app).
 * Whoever had it on keeps that way; off, or never touched, stays off. Run as the settings are first read, and only while
 * the old switch is still there, so it happens once; a backup from before brings it back and is moved again as it is read.
 */
object DiscordWayFromSwitch : DataMigration<Preferences> {
    /** The old switch, read here and nowhere else. */
    private val switchKey = booleanPreferencesKey("discordPresence")

    override suspend fun shouldMigrate(currentData: Preferences) = currentData.contains(switchKey)

    override suspend fun migrate(currentData: Preferences): Preferences =
        currentData.toMutablePreferences().apply {
            if (this[switchKey] == true && this[DiscordWayKey] == null) this[DiscordWayKey] = DiscordWay.SIGNED_IN.name
            remove(switchKey)
        }.toPreferences()

    override suspend fun cleanUp() = Unit
}
