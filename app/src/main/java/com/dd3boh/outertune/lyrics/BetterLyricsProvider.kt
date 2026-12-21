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
import java.util.concurrent.TimeUnit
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

    override suspend fun getLyrics(query: LyricsQuery): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            var saidNone = false
            for ((title, artist) in BetterLyrics.forms(query)) {
                val address = BetterLyrics.address(title, artist, query.duration, query.album)
                val request = Request.Builder().url(address).header("Accept", "application/json").header("User-Agent", "InterTune").build()
                val found = client.newCall(request).execute().use { response ->
                    when (response.code) {
                        200 -> BetterLyrics.ttmlOf(response.body?.string().orEmpty()).also { if (it == null) saidNone = true }
                        // Better Lyrics was reached and said it has none under these names: an answer, as LRCLIB's
                        // empty list is, though another form of the names may still find the song.
                        404 -> null.also { saidNone = true }
                        // Not in its cache under these names, and it fetches a song afresh only for a key, which it
                        // gives out to nobody now (BetterLyrics.forms): the next form is asked.
                        401 -> null
                        // Anything else is the service not working, which is not an answer about the song.
                        else -> throw IOException("Better Lyrics answered ${response.code}")
                    }
                }
                if (found != null) return@runCatching found
            }
            if (saidNone) throw NoSuchElementException("Better Lyrics has no lyrics for this song")
            // Never an answer about the song: it may be cached tomorrow, once someone plays it with the extension.
            throw LyricsLookup.NoWord("Better Lyrics hasn't got this song in its cache, and it fetches new ones only for a key")
        }
    }
}

/** The parts of the Better Lyrics lookup that need no network, apart so they can be tested. */
internal object BetterLyrics {
    /** Its address in its own documentation since the move from lyrics-api.boidu.dev, which still answered on 8 Dec 2026. */
    private const val HOST = "api.betterlyrics.org"

    /**
     * The names to ask for a song by, most likely first, each pair of title and artist once. Since 8 Dec 2026 Better
     * Lyrics answers only what it has cached (anything else is 401: its keys are given out to nobody now), and what it
     * has is cached under the names YouTube Music gives a song, as its browser extension saw it played: the whole
     * title and every artist. The app's own form, the title with its version tags taken off and the first artist,
     * was all it was asked before and comes last. On 200 public songs (experiments/features/better-lyrics/keys-1208)
     * the whole title found word timing where the cleaned one found line timing or nothing ("Dreams (2004
     * Remaster)" against "Dreams"), and every artist found songs the first one alone did not.
     */
    fun forms(query: LyricsQuery): List<Pair<String, String>> {
        val title = query.title.trim()
        val first = query.artists.firstOrNull()?.trim().orEmpty().ifEmpty { query.artist }
        return listOf(title to query.artist, title to first, query.searchTitle to first)
            .filter { it.first.isNotBlank() }
            .distinctBy { (t, a) -> t.lowercase() to a.trim().lowercase() }
    }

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
}
