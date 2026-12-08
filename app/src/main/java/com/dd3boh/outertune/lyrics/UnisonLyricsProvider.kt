/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics

import com.dd3boh.outertune.constants.Links
import android.content.Context
import com.dd3boh.outertune.constants.EnableUnisonKey
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.utils.dataStore
import com.dd3boh.outertune.utils.get
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Unison (unison.betterlyrics.org, Unreleased.LYRICS_UNISON): lyrics people sync by hand for the Better Lyrics
 * extension, often word by word. Its data licence (the Unison Community License) lets an open-source app that keeps
 * them free use them, and asks for a credit wherever they show, which comes with each answer (UnisonCredit). Reading
 * needs no key; 600 reads a minute per address.
 *
 * Asked by the song's YouTube id first, the way the extension asks it, then by title, artist and length (Unison).
 * Better Lyrics' own API, the source before it, does not serve Unison's lyrics: they are separate services.
 */
object UnisonLyricsProvider : LyricsProvider {
    /** Its id under Lyrics sources (LyricsSources). */
    const val ID = "unison"

    /** [ID] where the flag lets Unison be asked, for LyricsSources.DEFAULT; null in other builds. */
    val sourceId: String? = ID.takeIf { Unreleased.LYRICS_UNISON }

    override val name = "Unison"

    override fun isEnabled(context: Context): Boolean = Unreleased.LYRICS_UNISON && (context.dataStore[EnableUnisonKey] ?: true)

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private object Web : Unison.Requests {
        override suspend fun byVideo(videoId: String): String? = get(Unison.videoAddress(videoId))

        override suspend fun byTitle(title: String, artist: String, durationSec: Int, album: String?): String? =
            get(Unison.titleAddress(title, artist, durationSec, album))

        private fun get(address: HttpUrl): String? {
            val request = Request.Builder().url(address)
                .header("Accept", "application/json")
                .header("User-Agent", Unison.USER_AGENT)
                .build()
            return client.newCall(request).execute().use { response ->
                when (response.code) {
                    200 -> response.body?.string().orEmpty()
                    // Unison was reached and has no lyrics for it: an answer, as LRCLIB's empty list is.
                    404 -> null
                    // Anything else (429 when asked too often, a server down) is not an answer about the song.
                    else -> throw IOException("Unison answered ${response.code}")
                }
            }
        }
    }

    override suspend fun getLyrics(query: LyricsQuery): Result<String> = withContext(Dispatchers.IO) { Unison.lookUp(query, Web) }

    override suspend fun getAllLyrics(query: LyricsQuery, callback: (String) -> Unit) =
        withContext(Dispatchers.IO) { Unison.everything(query, Web, callback) }
}

/** The parts of the Unison lookup that need no network, apart so they can be tested. */
internal object Unison {
    private const val HOST = "unison.betterlyrics.org"

    /** Its README asks an app to name itself with a link. Nothing of the listener's goes in it. */
    val USER_AGENT: String get() = "InterTune (${Links.REPO})"

    /** A YouTube video id, which a song from YouTube is kept under. A song of the phone's own is "LS" and eight letters. */
    private val VIDEO_ID = Regex("^[A-Za-z0-9_-]{11}$")

    /** The lookups made, apart so that their order and the choice between their answers can be tested. */
    interface Requests {
        /** The answer for a video, or null when Unison has no lyrics for it. Not reaching it is thrown. */
        suspend fun byVideo(videoId: String): String?

        /** The answer for a title by an artist within two seconds of a length (any length for -1), or null when it has none. */
        suspend fun byTitle(title: String, artist: String, durationSec: Int, album: String?): String?
    }

    fun videoAddress(videoId: String): HttpUrl = lyrics().addQueryParameter("v", videoId).build()

    fun titleAddress(title: String, artist: String, durationSec: Int, album: String?): HttpUrl =
        lyrics().addQueryParameter("song", title).addQueryParameter("artist", artist)
            .apply {
                if (durationSec > 0) addQueryParameter("duration", durationSec.toString())
                if (!album.isNullOrBlank()) addQueryParameter("album", album)
            }
            .build()

    private fun lyrics() = HttpUrl.Builder().scheme("https").host(HOST).addPathSegment("lyrics")

    /** One lyric as Unison sends it: the song it says it is, the words (TTML, LRC or plain), and who submitted them. */
    data class Answer(
        val videoId: String?,
        val song: String,
        val artist: String,
        val lyrics: String,
        val submitter: String?,
        val submitterKey: String?,
    )

    /** The lyric in an answer, or null when it has none or is not what was expected. */
    fun answerOf(json: String): Answer? = runCatching {
        val data = Json.parseToJsonElement(json).jsonObject["data"] as? JsonObject ?: return null
        val submitter = data["submitter"] as? JsonObject
        Answer(
            videoId = data.text("videoId"),
            song = data.text("song").orEmpty(),
            artist = data.text("artist").orEmpty(),
            lyrics = data.text("lyrics")?.trim() ?: return null,
            submitter = submitter?.text("displayName"),
            submitterKey = submitter?.text("keyId"),
        )
    }.getOrNull()

    private fun JsonObject.text(name: String): String? = this[name]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }

    /**
     * The length an answer gives itself, in seconds: a TTML document's `<body dur>`. LRC and plain words give none.
     * Unison holds a title's answer to within two seconds of the length asked, and a video's is that video's.
     */
    fun lengthOf(answer: Answer): Double? {
        if (!LyricsMatch.isTtml(answer.lyrics)) return null
        return BODY_DUR.find(answer.lyrics)?.groupValues?.get(1)?.let(::seconds)
    }

    private val BODY_DUR = Regex("""<body\b[^>]*\bdur="([^"]+)"""")

    /** "3:33.240", "00:03:33.240", "213.24" or "213.24s" in seconds; null for anything else. */
    private fun seconds(time: String): Double? {
        val parts = time.trim().removeSuffix("s").split(':')
        if (parts.size > 3 || parts.any { it.isEmpty() }) return null
        var total = 0.0
        for (part in parts) total = total * 60 + (part.toDoubleOrNull() ?: return null)
        return total
    }

    /**
     * Whether [answer] is the song asked for, by the app's own rules (LyricsMatch.ranked): the same title, recorded the
     * same way, by one of its artists, and near its length when the answer gives one. Unison's own title match leaves
     * out what is in brackets, so it hands the studio recording to a live upload, and a video can be linked to a
     * lyric made for another edit of the song, whose TTML says how long it is.
     */
    fun fits(answer: Answer, query: LyricsQuery): Boolean {
        val length = lengthOf(answer)
        val asked = if (length == null) query.copy(duration = -1) else query
        val tolerance = if (LyricsMatch.isSynced(answer.lyrics)) LyricsMatch.SYNCED_TOLERANCE_SEC else LyricsMatch.PLAIN_TOLERANCE_SEC
        return LyricsMatch.ranked(listOf(answer), asked, tolerance, title = { it.song }, artist = { it.artist }, duration = { length })
            .isNotEmpty()
    }

    /** The words of [answer] as the app reads them ([readable]), with its credit at their end (UnisonCredit). */
    fun lyricsOf(answer: Answer): String = UnisonCredit(answer.videoId, answer.submitter, answer.submitterKey).appendTo(readable(answer.lyrics))

    /**
     * Unison's TTML in a form the app's reader (parseTtml) takes, word timings and all. LRC and plain words are read as
     * they come.
     *
     * Its documents time every line and word from the start of the song, as Apple's do. The reader takes that from
     * Apple's namespace or Composer's (isComposerTtml); one with neither, hours in its times and nothing else, had each
     * word's time read as counted from its line's start, so Apple's namespace is declared there. And an agent with no
     * id, `<ttm:agent type="person">Queen</ttm:agent>`, or one named in its own text, stopped the reader: one with no
     * id, which no line can name, is dropped, and the text is taken out of the others.
     */
    fun readable(lyrics: String): String {
        if (!LyricsMatch.isTtml(lyrics)) return lyrics
        var ttml = AGENT_WITHOUT_ID.replace(lyrics, "")
        ttml = AGENT_NAMED_IN_TEXT.replace(ttml) { it.groupValues[1] + it.groupValues[3] }
        val root = TT_START.find(ttml) ?: return ttml
        if (APPLE_TIMED.none { it in root.value }) {
            val declared = root.value.removeSuffix(">") + " xmlns:$APPLE_PREFIX=\"$APPLE_INTERNAL\">"
            ttml = ttml.replaceRange(root.range, declared)
        }
        return ttml
    }

    private val AGENT_WITHOUT_ID = Regex("""<ttm:agent\b(?![^>]*\bxml:id=)[^>]*?(?:/>|>.*?</ttm:agent>)""", RegexOption.DOT_MATCHES_ALL)
    private val AGENT_NAMED_IN_TEXT = Regex("""(<ttm:agent\b(?:[^>]*[^/>])?>)([^<]+)(</ttm:agent>)""")
    private val TT_START = Regex("""<tt\b[^>]*>""")
    private const val APPLE_INTERNAL = "http://music.apple.com/lyric-ttml-internal"
    private const val APPLE_PREFIX = "itunesInternal"

    // What the reader times the Apple way: Apple's internal namespace (or lrc.red's copy of it), its extensions, Composer's.
    private val APPLE_TIMED = listOf(
        "/lyric-ttml-internal\"", "http://itunes.apple.com/lyric-ttml-extensions\"",
        "https://composer.betterlyrics.org/ttml", "https://composer.boidu.dev/ttml",
    )

    private fun videoIdOf(query: LyricsQuery): String? = query.id.takeIf { VIDEO_ID.matches(it) }

    /**
     * The lyrics for the song playing: the lyric of its own video first, then the title's at its length, each taken only
     * when it [fits]. Plain words from the video's lyric are kept aside while the title is asked, which may have the
     * song timed. With no length known the title is not asked: its answer could be any recording of the song.
     */
    suspend fun lookUp(query: LyricsQuery, requests: Requests): Result<String> = runCatching {
        var plain: String? = null
        videoIdOf(query)?.let { id ->
            requests.byVideo(id)?.let(::answerOf)?.takeIf { fits(it, query) }?.let { answer ->
                val lyrics = lyricsOf(answer)
                if (LyricsMatch.isSynced(lyrics)) return@runCatching lyrics
                plain = lyrics
            }
        }
        val artist = query.artists.firstOrNull { it.isNotBlank() }
        if (query.knowsDuration && artist != null) {
            requests.byTitle(query.searchTitle, artist, query.duration, query.album)?.let(::answerOf)?.takeIf { fits(it, query) }?.let { answer ->
                val lyrics = lyricsOf(answer)
                if (plain == null || LyricsMatch.isSynced(lyrics)) return@runCatching lyrics
            }
        }
        plain ?: throw NoSuchElementException("Unison has no lyrics for this song")
    }

    /**
     * Everything Unison has for the lyrics search, for the listener to choose from: the lyric of the song's own video,
     * and the title's, with each spelling of the artists until one has it. Nothing is checked by name or length here,
     * since the listener is the judge. A failure is thrown only when nothing was found.
     */
    suspend fun everything(query: LyricsQuery, requests: Requests, found: (String) -> Unit) {
        var failure: Exception? = null
        suspend fun ask(request: suspend () -> String?): Boolean {
            val answer = try {
                request()?.let(::answerOf)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure = e
                null
            } ?: return false
            found(lyricsOf(answer))
            return true
        }

        var any = videoIdOf(query)?.let { id -> ask { requests.byVideo(id) } } ?: false
        for (artist in query.searchArtists) {
            if (artist.isBlank()) continue
            if (ask { requests.byTitle(query.searchTitle, artist, -1, null) }) {
                any = true
                break
            }
        }
        if (!any) failure?.let { throw it }
    }
}
