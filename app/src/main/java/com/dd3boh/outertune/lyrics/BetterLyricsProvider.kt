/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics

import android.content.Context
import com.dd3boh.outertune.constants.EnableBetterLyricsKey
import com.dd3boh.outertune.utils.dataStore
import com.dd3boh.outertune.utils.get
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Better Lyrics: lyrics timed word by word, looked up by title, artist, length and album. It
 * answers with TTML, which the app's parser already reads with its word timings and second voices
 * (SemanticLyrics' parseTtml), so the answer is handed on as it comes.
 */
object BetterLyricsProvider : LyricsProvider {
    override val name = "Better Lyrics"

    override fun isEnabled(context: Context): Boolean = context.dataStore[EnableBetterLyricsKey] ?: true

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Its answer, refused when its length says it is another recording (see [BetterLyrics.checked]):
     * it used to be taken unchecked, and IU's "Good day" came with the words of its Japanese version.
     */
    override suspend fun getLyrics(query: LyricsQuery): Result<String> =
        fetch(query).mapCatching { BetterLyrics.checked(it, query) }

    /** The lyrics search offers its answer whatever its length, as it does LRCLIB's: the listener chooses. */
    override suspend fun getAllLyrics(query: LyricsQuery, callback: (String) -> Unit) {
        fetch(query).onSuccess(callback)
    }

    private suspend fun fetch(query: LyricsQuery): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val address = BetterLyrics.address(query.searchTitle, query.artists.firstOrNull() ?: query.artist, query.duration, query.album)
            val request = Request.Builder().url(address).header("Accept", "application/json").header("User-Agent", "InterTune").build()
            client.newCall(request).execute().use { response ->
                when (response.code) {
                    200 -> BetterLyrics.ttmlOf(response.body?.string().orEmpty()) ?: throw NoSuchElementException("Better Lyrics has no lyrics for this song")
                    // Better Lyrics was reached and said it has none: an answer, as LRCLIB's empty list is.
                    404 -> throw NoSuchElementException("Better Lyrics has no lyrics for this song")
                    // Anything else is the service not working, which is not an answer about the song.
                    else -> throw IOException("Better Lyrics answered ${response.code}")
                }
            }
        }
    }
}

/** The parts of the Better Lyrics lookup that need no network, apart so they can be tested. */
internal object BetterLyrics {
    private const val HOST = "lyrics-api.boidu.dev"

    fun address(title: String, artist: String, durationSec: Int, album: String?): HttpUrl =
        HttpUrl.Builder().scheme("https").host(HOST).addPathSegment("getLyrics")
            .addQueryParameter("s", title)
            .addQueryParameter("a", artist)
            .apply {
                if (durationSec > 0) addQueryParameter("d", durationSec.toString())
                if (!album.isNullOrBlank()) addQueryParameter("al", album)
            }
            .build()

    /** The TTML in an answer, or null when it has none or is not what was expected. */
    fun ttmlOf(json: String): String? = runCatching {
        Json.parseToJsonElement(json).jsonObject["ttml"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    /**
     * [ttml] when it is the song asked for as far as its length tells, or a failure that says it is
     * another recording: timed lyrics more than [LyricsMatch.SYNCED_TOLERANCE_SEC] off the song, the
     * rule every other source's timed lyrics follow. Its answer names no title or artist, only the
     * length on its body, which 106 of the 107 answers of the 23 Nov 2026 measurement had; 13 were
     * more than 3 s off, IU's "Good day" 11 s (the Japanese version), and LRCLIB had 11 of those
     * timed at the right length. With no length on either side there is nothing to hold against it.
     */
    fun checked(ttml: String, query: LyricsQuery): String {
        val length = lengthOf(ttml)
        if (query.knowsDuration && length != null && abs(length - query.duration) > LyricsMatch.SYNCED_TOLERANCE_SEC) {
            throw NoSuchElementException("Better Lyrics has another recording of this song: ${"%.1f".format(Locale.ROOT, length)} s, not ${query.duration} s")
        }
        return ttml
    }

    /** The length of the song the TTML is for, in seconds, from its body (`<body dur="4:05.506">`), or null when it gives none. */
    fun lengthOf(ttml: String): Double? = BODY_DUR.find(ttml)?.groupValues?.get(1)?.let(::seconds)

    private val BODY_DUR = Regex("""<body\b[^>]*?\sdur="([^"]+)"""")
    private val CLOCK = Regex("""(?:(\d+):)?(\d+):(\d+(?:\.\d+)?)""")
    private val OFFSET = Regex("""(\d+(?:\.\d+)?)(h|ms|m|s)?""")

    /** A TTML time: "4:05.506" and "00:03:43.950" as Apple Music writes them, or "245.5s". */
    private fun seconds(time: String): Double? {
        val t = time.trim()
        CLOCK.matchEntire(t)?.let { m ->
            return (m.groupValues[1].toIntOrNull() ?: 0) * 3600.0 + m.groupValues[2].toInt() * 60.0 + m.groupValues[3].toDouble()
        }
        OFFSET.matchEntire(t)?.let { m ->
            val unit = when (m.groupValues[2]) { "h" -> 3600.0; "m" -> 60.0; "ms" -> 0.001; else -> 1.0 }
            return m.groupValues[1].toDouble() * unit
        }
        return null
    }
}
