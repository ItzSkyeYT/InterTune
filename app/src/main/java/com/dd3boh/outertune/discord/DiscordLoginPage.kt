/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.discord

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * What the Discord sign-in page (DiscordLoginScreen) goes by, in plain Kotlin so it is tested without a web view.
 *
 * The person signs in on Discord's own page, the way Kizzy does it (our own code: Kizzy's login file forbids copying).
 * Once the page shows Discord's app, the sign-in Discord's page keeps is read out of the page with a script, and the page
 * is left. Nothing on the page can call the app: the screen gives it no JavaScript interface.
 */
object DiscordLoginPage {
    /** Where the page starts. */
    const val ADDRESS = DiscordApp.LOGIN_PAGE

    /** How often the page is asked for the sign-in once it shows Discord's app: Discord may still be storing it. */
    const val ASK_EVERY_MS = 500L

    /** And for how long, before the page says it could not finish. */
    const val ASK_FOR_MS = 10_000L

    /**
     * Run in the page once it shows Discord's app. Discord keeps the sign-in in its page's local storage, then takes its
     * own window's storage away, so it is read through a new, hidden frame of the same page, which is removed at once.
     * Answers null where there is none.
     */
    const val READ_SCRIPT = """(function () {
  try {
    var frame = document.createElement('iframe');
    frame.style.display = 'none';
    document.body.appendChild(frame);
    var kept = frame.contentWindow.localStorage.getItem('token');
    frame.remove();
    return kept;
  } catch (e) {
    return null;
  }
})()"""

    /** Parts of letters, digits, - and _, joined by dots: the shape of a Discord sign-in. */
    private val SHAPE = Regex("""[A-Za-z0-9_-]+(\.[A-Za-z0-9_-]+){1,3}""")

    private fun discordPage(url: String?): HttpUrl? =
        url?.toHttpUrlOrNull()?.takeIf { it.isHttps && it.port == 443 && (it.host == "discord.com" || it.host.endsWith(".discord.com")) }

    /** Whether [url] is a page of Discord's own, over https: the only pages the sign-in follows a link to. */
    fun isDiscordPage(url: String?): Boolean = discordPage(url) != null

    /**
     * Whether [url] is Discord's app, where a sign-in has ended: /app, or a page under /channels/ (/channels/@me first).
     * Not /login, /register, /verify or any other step of the sign-in.
     */
    fun signedInPage(url: String?): Boolean {
        val path = discordPage(url)?.encodedPath ?: return false
        return path == "/app" || path.startsWith("/app/") || path.startsWith("/channels/")
    }

    /**
     * The sign-in in [answer], what evaluateJavascript hands back for [READ_SCRIPT]: JSON, a string holding what the page
     * stored, which Discord stores as a JSON string itself, so it comes quoted twice. Null for no answer, null, an empty
     * one, anything that is not a string, and a string without a sign-in's shape.
     */
    fun tokenFrom(answer: String?): String? {
        if (answer.isNullOrBlank()) return null
        var value = unquoted(answer) ?: return null
        if (value.startsWith("\"")) value = unquoted(value) ?: return null
        value = value.trim()
        if (value.length !in 20..512 || !SHAPE.matches(value)) return null
        return value
    }

    private fun unquoted(json: String): String? = runCatching {
        (Json.parseToJsonElement(json) as? JsonPrimitive)?.takeIf { it.isString }?.content
    }.getOrNull()

    /**
     * The web view's own user agent as Chrome's: without the "wv" mark and the "Version/4.0" a web view adds. For Motorola
     * phones, whose web view's own agent breaks Discord's sign-in (Kizzy #345).
     */
    fun plainChrome(webViewAgent: String): String =
        webViewAgent.replace("; wv)", ")").replace(Regex("""Version/\d+(\.\d+)* """), "")
}
