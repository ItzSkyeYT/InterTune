/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.discord

import com.dd3boh.outertune.BuildConfig
import com.dd3boh.outertune.constants.Links
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * InterTune as Discord knows it, and Discord's own addresses: the only places Discord presence talks to
 * (Unreleased.DISCORD_PRESENCE). Plain Kotlin, so the checks below are tested without a phone.
 */
object DiscordApp {
    /**
     * InterTune's application in Discord's Developer Portal, made on 13 Dec 2026 with its developer's own account, apart from
     * the community bot's application. Discord's developer terms keep an application's id out of open source code, so it
     * stands nowhere in this repository: the debug app and the Preview get it from the machine that builds them
     * (discord.applicationId in the gitignored local.properties), and every other build has none, which also keeps a release
     * the same file whoever builds it. Empty, the profile shows the words and the time bar alone, since a cover and the logo
     * ([LOGO_ASSET], its art asset) both belong to an application; InterTune for Discord has its own copy.
     */
    const val APPLICATION_ID = BuildConfig.DISCORD_APPLICATION_ID

    /** The logo, uploaded to that application as an art asset under this name: the cover of a song from the person's own files. */
    const val LOGO_ASSET = "intertune"

    /**
     * The pause sign in the corner of a paused song's cover (his rule of 16 Dec 2026: "It should show that it's paused and
     * stop showing if you closed the app"), an art asset of the application as [LOGO_ASSET] is, in both applications.
     */
    const val PAUSED_ASSET = "paused"

    /** What the profile says: Listening to InterTune. */
    const val NAME = "InterTune"

    /** Discord's own sign-in page, shown in the app (DiscordLoginScreen). */
    const val LOGIN_PAGE = "https://discord.com/login"

    /** Discord's API: the account's name, a cover's key and signing out. */
    const val API = "https://discord.com/api/v9"

    /** The gateway, where the presence goes: version 10, JSON, nothing compressed. */
    const val GATEWAY = "wss://gateway.discord.gg/?v=10&encoding=json"

    /**
     * What every request and the socket say they are: InterTune by its own name and its code's page, as Unison's client
     * does, read from the address book (Links.REPO) like every address of InterTune's own. Never one of Discord's own apps.
     */
    val USER_AGENT: String get() = "InterTune (${Links.REPO})"

    /**
     * Where to resume a session, from the address READY [given] for it: one of Discord's gateways over wss (discord.gg or a
     * host under it) on its usual port, asked with the version and the encoding of the first connection, which Discord
     * gives it without. Null for anything else, and the session is then resumed at [GATEWAY].
     */
    fun resumeAddress(given: String?): String? {
        if (given == null || !given.startsWith("wss://")) return null
        val url = ("https://" + given.removePrefix("wss://")).toHttpUrlOrNull() ?: return null
        val host = url.host
        if (host != "discord.gg" && !host.endsWith(".discord.gg")) return null
        if (url.port != 443 || url.username.isNotEmpty() || url.password.isNotEmpty()) return null
        return "wss://$host/?v=10&encoding=json"
    }

    /** Whether [url] is Discord's API over https: the only place a request carries the sign-in. */
    fun isApi(url: String): Boolean =
        url.toHttpUrlOrNull()?.let { it.isHttps && it.host == "discord.com" && it.port == 443 && it.encodedPath.startsWith("/api/") } == true
}
