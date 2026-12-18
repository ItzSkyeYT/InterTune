/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.models

import android.util.Log
import com.zionhuang.innertube.YouTube
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * YouTube Music's own label on AI-made songs, read for the AI filter (his "do it now for 0.14", 18 Dec 2026). Found by
 * Metrolist (docs/innertube.md and YouTubeAiLabel.kt of MetrolistGroup/Metrolist, GPL-3.0): the label is in no search or
 * queue answer, only among the player's badges in the Android Music app's /next. A song is labelled when one of its
 * subtitle badges opens YouTube's help page on altered or synthetic content (answer 15447836), the same link in every
 * language. The request asks for the current video's id and that link alone (the fields mask), signed out.
 * Probed 18 Dec 2026 (experiments/features/ai-filter/label-1218): three of The Velvet Sundown's songs labelled, two
 * ordinary songs not.
 */
object AiLabel {
    const val DISCLOSURE = "//support.google.com/youtube/answer/15447836"
    const val CLIENT_NAME = "ANDROID_MUSIC"
    const val CLIENT_VERSION = "9.49.51"
    const val ADDRESS = "https://music.youtube.com/youtubei/v1/next"
    const val FIELDS = "currentVideoEndpoint/watchEndpoint/videoId,playerOverlays/playerOverlayRenderer/subtitleBadges/" +
        "musicInlineBadgeRenderer/onTap/elementsCommand/showActionSheetCommand/listOption/type/componentType/model/" +
        "musicInfoPanelDetailsModel/infoPanelDetailsViewModel/bodyText/commandRuns/onTap/innertubeCommand/urlEndpoint/url"

    /** The request's body for [videoId], in the listener's language and country when the app has them. */
    fun body(videoId: String, hl: String?, gl: String?): String = buildJsonObject {
        put("videoId", videoId)
        putJsonObject("context") {
            putJsonObject("client") {
                put("clientName", CLIENT_NAME)
                put("clientVersion", CLIENT_VERSION)
                if (!hl.isNullOrBlank()) put("hl", hl)
                if (!gl.isNullOrBlank()) put("gl", gl)
            }
        }
    }.toString()

    /**
     * What [answer], YouTube's /next for [videoId], says: true labelled, false not, null when it is about another song or
     * can't be read, which is no answer at all.
     */
    fun read(answer: String?, videoId: String): Boolean? = runCatching {
        val o = Json.parseToJsonElement(answer ?: return null) as? JsonObject ?: return null
        val current = ((o["currentVideoEndpoint"] as? JsonObject)?.get("watchEndpoint") as? JsonObject)?.get("videoId")
        if ((current as? JsonPrimitive)?.content != videoId) return null
        val overlay = ((o["playerOverlays"] as? JsonObject)?.get("playerOverlayRenderer") as? JsonObject) ?: return null
        val badges = overlay["subtitleBadges"] as? JsonArray ?: return false
        badges.any { badge ->
            val tap = ((badge as? JsonObject)?.get("musicInlineBadgeRenderer") as? JsonObject)?.get("onTap")
            urls(tap).any { it.substringBefore('?').removePrefix("https:") == DISCLOSURE }
        }
    }.getOrNull()

    /** Every urlEndpoint's url under [e]. */
    private fun urls(e: JsonElement?): List<String> = when (e) {
        is JsonObject -> {
            val here = ((e["urlEndpoint"] as? JsonObject)?.get("url") as? JsonPrimitive)?.content
            listOfNotNull(here) + e.entries.filter { it.key != "urlEndpoint" }.flatMap { urls(it.value) }
        }
        is JsonArray -> e.flatMap { urls(it) }
        else -> emptyList()
    }
}

/**
 * The songs YouTube labels as AI-made, asked about in the background while the AI filter is on (AiFilter.labelled).
 * The filter hands over the songs it looks at ([ask]); each not known yet is asked once, two at a time, five seconds
 * at most: a labelled song is kept (saved, [store]), a clean one is not asked again for [CLEAN_FOR_MS], and one that
 * could not be asked stays shown, never hidden on a guess, and is asked again the next time it is looked at. A song may
 * show for a moment before its answer comes; the filter then takes it away. Nothing is asked while the filter is off.
 */
object AiLabels {
    const val CLEAN_FOR_MS = 60 * 60 * 1000L
    const val AT_ONCE = 2
    /** The most labelled songs kept: the oldest go first. */
    const val KEPT = 3000

    private val labelledState = MutableStateFlow<Set<String>>(emptySet())
    /** The songs YouTube labels as AI-made, as far as asked. */
    val labelled: StateFlow<Set<String>> = labelledState

    private val clean = ConcurrentHashMap<String, Long>()
    private val waiting = ConcurrentHashMap.newKeySet<String>()
    private val queue = Channel<String>(capacity = 400, onBufferOverflow = BufferOverflow.DROP_OLDEST) { waiting.remove(it) }
    @Volatile private var started = false
    @Volatile private var store: (Set<String>) -> Unit = {}

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .apply { YouTube.proxy?.let { proxy(it) } }
            .callTimeout(5, TimeUnit.SECONDS)
            .build()
    }
    private val JSON_TYPE = "application/json".toMediaType()

    /** Starts the asking with the songs labelled before ([saved]); [save] keeps the set whenever it grows. Once. */
    @Synchronized
    fun start(scope: CoroutineScope, saved: Set<String>, save: (Set<String>) -> Unit) {
        if (started) return
        started = true
        labelledState.value = saved
        store = save
        repeat(AT_ONCE) {
            scope.launch(Dispatchers.IO) {
                for (id in queue) {
                    val labelled = runCatching { askOne(id) }.getOrNull()
                    waiting.remove(id)
                    when (labelled) {
                        true -> add(id)
                        false -> clean[id] = System.currentTimeMillis()
                        null -> Unit
                    }
                }
            }
        }
    }

    /** The songs [ids] looked at by the filter: each not known yet is asked about. Returns at once. */
    fun ask(ids: Collection<String>) {
        if (!started) return
        val now = System.currentTimeMillis()
        for (id in ids) {
            if (id.length != 11 || id in labelledState.value) continue
            val at = clean[id]
            if (at != null && now - at < CLEAN_FOR_MS) continue
            if (waiting.add(id)) queue.trySend(id)
        }
    }

    private fun add(id: String) {
        val next = (labelledState.value + id).let { if (it.size > KEPT) it.drop(it.size - KEPT).toSet() else it }
        labelledState.value = next
        runCatching { store(next) }.onFailure { Log.w(TAG, "Could not keep the songs YouTube labels as AI", it) }
    }

    private fun askOne(id: String): Boolean? {
        val locale = YouTube.locale
        val url = AiLabel.ADDRESS.toHttpUrl().newBuilder()
            .addQueryParameter("prettyPrint", "false")
            .addEncodedQueryParameter("fields", AiLabel.FIELDS)
            .build()
        val request = Request.Builder().url(url)
            .post(AiLabel.body(id, locale.hl, locale.gl).toRequestBody(JSON_TYPE))
            .build()
        return try {
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) null else AiLabel.read(response.body?.string(), id)
            }
        } catch (_: IOException) {
            null
        }
    }

    private const val TAG = "AiLabels"
}
