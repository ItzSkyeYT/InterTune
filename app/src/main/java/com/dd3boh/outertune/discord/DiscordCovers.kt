/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.discord

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.putJsonArray
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException

/**
 * Covers on the profile. A YouTube song's cover goes to Discord by its address (POST applications/{id}/external-assets,
 * as Kizzy and Metrolist do it), and Discord answers the key the presence names it by ("mp:..."). Only https addresses
 * are asked for, and only of Discord's API; the person's own files never send a picture (the logo stands for them,
 * PresencePlan). Without InterTune's application ([applicationId] empty) nothing is asked at all.
 *
 * The last [KEPT] keys are kept, and an address that has its key is never asked for again. Discord saying "too many"
 * (429) is waited out for as long as it says (Retry-After); any other refusal (4xx) stops the asking for half an hour.
 *
 * The application's own pictures (its logo, the pause sign) go by the numbers Discord gives them in its list ([art]).
 */
class DiscordCovers(
    private val http: Call.Factory,
    private val applicationId: String = DiscordApp.APPLICATION_ID,
    /** Milliseconds that only go forward: a test's own, or the JVM's. */
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private val kept = object : LinkedHashMap<String, String>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > KEPT
    }
    private val asking = HashSet<String>()
    private var notBefore = Long.MIN_VALUE

    /** The application's art assets by name, each the number Discord serves it by: none until its list has come. */
    private var art: Map<String, String>? = null
    private var artAsking = false
    private var artNotBefore = Long.MIN_VALUE

    /** Whether covers can be had at all: not until InterTune's application exists. */
    val enabled: Boolean get() = applicationId.isNotEmpty()

    /** The key Discord gave for [cover], if it has given one. */
    @Synchronized
    fun cached(cover: String): String? = kept[cover]

    /**
     * Asks Discord for [cover]'s key with the sign-in [token]: the key, or null when it can't be had now (no application,
     * not an https address, a wait on, asked already, refused, offline). Blocking: off the main thread.
     */
    fun fetch(cover: String, token: String): String? {
        if (!enabled || !isHttps(cover)) return null
        synchronized(this) {
            kept[cover]?.let { return it }
            if (clock() < notBefore || !asking.add(cover)) return null
        }
        try {
            val address = "${DiscordApp.API}/applications/$applicationId/external-assets"
            if (!DiscordApp.isApi(address)) return null
            val body = buildJsonObject { putJsonArray("urls") { add(cover) } }.toString()
            val request = Request.Builder()
                .url(address)
                .header("Authorization", token)
                .header("User-Agent", DiscordApp.USER_AGENT)
                .post(body.toRequestBody(JSON))
                .build()
            http.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val key = keyOf(response.body?.string(), cover) ?: return null
                    synchronized(this) { kept[cover] = key }
                    return key
                }
                when (response.code) {
                    429 -> waitFor(retryAfterMs(response))
                    in 400..499 -> waitFor(REFUSED_WAIT_MS)
                }
                return null
            }
        } catch (e: IOException) {
            return null
        } finally {
            synchronized(this) { asking.remove(cover) }
        }
    }

    private fun waitFor(ms: Long) {
        synchronized(this) { notBefore = clock() + ms }
    }

    /**
     * The number Discord serves the application's art asset [name] (DiscordApp.LOGO_ASSET, DiscordApp.PAUSED_ASSET) by,
     * once its list has come; null before. A presence sent on the sign-in's line names a picture by that number: Discord's
     * app loads app-assets/{application}/{what the presence names}.png, and under a name there is nothing (17 Dec 2026, his
     * profile: the pause sign an empty circle; Discord answered 404 by name, 200 by number).
     */
    @Synchronized
    fun art(name: String): String? = art?.get(name)

    /**
     * Asks Discord for the application's art list (GET oauth2/applications/{id}/assets, the list Discord's own app reads,
     * open to anyone, so no sign-in goes with it): true once it has come. A 429 is waited out as for covers, and any other
     * refusal for half an hour. Blocking: off the main thread.
     */
    fun fetchArt(): Boolean {
        if (!enabled) return false
        synchronized(this) {
            if (art != null) return true
            if (clock() < artNotBefore || artAsking) return false
            artAsking = true
        }
        try {
            val address = "${DiscordApp.API}/oauth2/applications/$applicationId/assets"
            if (!DiscordApp.isApi(address)) return false
            val request = Request.Builder()
                .url(address)
                .header("User-Agent", DiscordApp.USER_AGENT)
                .get()
                .build()
            http.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val list = artOf(response.body?.string())
                    if (list == null) {
                        artWaitFor(REFUSED_WAIT_MS)
                        return false
                    }
                    synchronized(this) { art = list }
                    return true
                }
                when (response.code) {
                    429 -> artWaitFor(retryAfterMs(response))
                    in 400..499 -> artWaitFor(REFUSED_WAIT_MS)
                }
                return false
            }
        } catch (e: IOException) {
            return false
        } finally {
            synchronized(this) { artAsking = false }
        }
    }

    private fun artWaitFor(ms: Long) {
        synchronized(this) { artNotBefore = clock() + ms }
    }

    companion object {
        const val KEPT = 128
        const val REFUSED_WAIT_MS = 30L * 60 * 1000
        private const val DEFAULT_RETRY_MS = 5_000L
        private val JSON = "application/json".toMediaType()

        private fun isHttps(address: String): Boolean = address.toHttpUrlOrNull()?.isHttps == true

        /** How long a 429 asks to wait: its Retry-After in seconds, or the retry_after of its body, or a few seconds. */
        private fun retryAfterMs(response: Response): Long {
            val seconds = response.header("Retry-After")?.toDoubleOrNull()
                ?: runCatching {
                    (Json.parseToJsonElement(response.body?.string().orEmpty()) as? JsonObject)?.get("retry_after")?.jsonPrimitive?.doubleOrNull
                }.getOrNull()
            return seconds?.takeIf { it.isFinite() && it > 0 }?.let { (it * 1_000).toLong() } ?: DEFAULT_RETRY_MS
        }

        /**
         * The key in Discord's answer for [cover]: its list of addresses, each with the path Discord keeps it under, named
         * as the presence names it, "mp:" and the path. Null for an answer that has none, or one too long to use.
         */
        internal fun keyOf(answer: String?, cover: String): String? = runCatching {
            val items = Json.parseToJsonElement(answer ?: return null) as? JsonArray ?: return null
            val objects = items.mapNotNull { it as? JsonObject }
            val item = objects.firstOrNull { (it["url"] as? JsonPrimitive)?.content == cover } ?: objects.singleOrNull()
            val path = (item?.get("external_asset_path") as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
            path?.takeIf { it.isNotEmpty() && it.none(Char::isWhitespace) }?.let { "mp:$it" }?.takeIf { it.length <= PresencePlan.IMAGE_KEY_MAX }
        }.getOrNull()

        /**
         * The art assets in Discord's list of an application's, each name with its number. Null for an answer that is no
         * such list; an entry without a name or a number of digits is left out.
         */
        internal fun artOf(answer: String?): Map<String, String>? = runCatching {
            val items = Json.parseToJsonElement(answer ?: return null) as? JsonArray ?: return null
            items.mapNotNull { it as? JsonObject }.mapNotNull { item ->
                val name = (item["name"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
                val number = (item["id"] as? JsonPrimitive)?.content?.trim()
                if (name.isNullOrEmpty() || number.isNullOrEmpty() || !number.all(Char::isDigit)) null else name to number
            }.toMap()
        }.getOrNull()
    }
}
