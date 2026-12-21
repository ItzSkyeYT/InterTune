/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.artistlinks

import com.dd3boh.outertune.BuildConfig
import com.dd3boh.outertune.utils.LbLabs
import com.dd3boh.outertune.utils.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import okhttp3.Call
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * An artist's YouTube ids, as YouTube Music gives them: their [page]'s own, and the channel its [subscribe] button is
 * for, which is another one more often than not (41 pages of 46, 21 Dec 2026). Null for one that is no channel's id: an
 * artist made up here, a file's, or one of the library's uploads.
 */
data class ArtistChannels(val page: String?, val subscribe: String?) {
    val all: List<String> = listOfNotNull(page, subscribe).distinct()

    companion object {
        private val CHANNEL = Regex("UC[A-Za-z0-9_-]{22}")

        fun of(artistId: String?, channelId: String?) =
            ArtistChannels(artistId?.takeIf { CHANNEL.matches(it) }, channelId?.takeIf { CHANNEL.matches(it) })
    }
}

/**
 * An artist's own pages from MusicBrainz, the open music encyclopedia that anyone can add to (Unreleased.ARTIST_LINKS).
 * No key and no account, and nothing about the listener goes to it: only an artist's YouTube ids, and only when somebody
 * opens their Socials and support screen.
 *
 * An artist is found by those ids and never by name ([whose]): people send money by these links, and of two artists
 * called the same a name picks a stranger as easily. An artist MusicBrainz doesn't have by them has no links here.
 *
 * What MusicBrainz asks of every app is kept: one request a second at most, whichever screen asks, the app's name and
 * address in each, and a longer and longer wait when it answers that it has too much to do (503). That is no trouble of
 * its own but an ordinary answer: it has so many for everybody together every two seconds, and at a busy hour none left
 * for the end of them (a request in three on 21 Dec 2026). So it is asked again by itself, as it is after a slip of its
 * own (an answer cut short, errors for some seconds: 3 of 25 artists on the emulator that day), and a failure is only
 * said after [TRIES], or [PATIENCE_MS].
 */
class MusicBrainz(
    private val http: Call.Factory,
    private val userAgent: String = LbLabs.userAgent(BuildConfig.VERSION_NAME),
    /** Milliseconds that only go forward: a test's own, or the JVM's. */
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
    private val pause: suspend (Long) -> Unit = { delay(it) },
) {
    /** MusicBrainz said it has too much to do, [TRIES] times in a row or for longer than [PATIENCE_MS]. */
    class Busy : IOException("MusicBrainz is busy")

    /** MusicBrainz answered with an error: its [code]. */
    class Refused(val code: Int) : IOException("MusicBrainz answered $code")

    private val gate = Mutex()

    /** Before when nothing more is asked, on [now]'s clock. */
    private var next: Long? = null

    /**
     * What MusicBrainz has for the artist of [channels]: [ArtistLinks.NONE] when it knows nobody by them. [name] is the
     * artist's in the app, and stays in it ([whose], LinkRules.choose). Throws [Busy], or another IOException when
     * nothing that makes sense came back, which is no answer about the artist.
     */
    suspend fun linksOf(channels: ArtistChannels, name: String): ArtistLinks {
        if (channels.all.isEmpty()) return ArtistLinks.NONE
        val at = get(lookup(channels))?.let(::artistsAt) ?: return ArtistLinks.NONE
        val artist = whose(at, channels, name) ?: return ArtistLinks.NONE
        val filed = get(links(artist))?.let(::filed).orEmpty()
        return ArtistLinks(artist, LinkRules.choose(filed, name, channels.all))
    }

    /** The answer to [url], or null when MusicBrainz has nothing there (404). */
    private suspend fun get(url: HttpUrl): String? = gate.withLock {
        val until = now() + PATIENCE_MS
        var failure: IOException = Busy()
        repeat(TRIES) { attempt ->
            val from = maxOf(now(), next ?: now())
            // Told to stay away for longer, or the tries so far took that long: saying so beats a page that keeps on looking.
            if (from > until) throw failure
            if (from > now()) pause(from - now())
            next = now() + SPACING_MS
            val reply = try {
                send(url)
            } catch (e: IOException) {
                Reply(0, "", null).also { failure = e }
            }
            when (reply.code) {
                200 -> return@withLock reply.body
                404 -> return@withLock null
                0 -> Unit
                503, 429 -> failure = Busy()
                in 500..599 -> failure = Refused(reply.code)
                // Our own question is what it doesn't take, and it would say the same again.
                else -> throw Refused(reply.code)
            }
            next = now() + backOff(attempt + 1, reply.retryAfter)
        }
        throw failure
    }

    /** What came back: its [code], 0 for nothing at all. */
    private class Reply(val code: Int, val body: String, val retryAfter: Long?)

    /** Off the main thread with its closing: OkHttp reads what is left of an answer as it closes it. */
    private suspend fun send(url: HttpUrl): Reply = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("Accept", "application/json").header("User-Agent", userAgent).build()
        http.newCall(request).await().use { response ->
            Reply(response.code, if (response.code == 200) response.body.string() else "", response.header("Retry-After")?.toLongOrNull())
        }
    }

    /** An artist at an address: their id on MusicBrainz, their name there and the one it sorts them by. */
    internal data class Person(val id: String, val name: String, val sortName: String)

    companion object {
        /** One request a second at the most, from the start of one to the start of the next. */
        const val SPACING_MS = 1_000L

        /** Requests for one answer before it is said that none came: the sixth goes some twelve seconds after the first. */
        const val TRIES = 6

        /** The longest anyone is made to wait before another request goes: past it, it is said, and Retry asks again. */
        const val PATIENCE_MS = 12_000L

        private const val HOST = "musicbrainz.org"
        private val MBID = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

        /** What MusicBrainz files an artist's own channel under: YouTube Music's address of it, and YouTube's. */
        private val CHANNEL_TYPES = setOf("youtube music", "youtube")
        private val json = Json { ignoreUnknownKeys = true }

        /** The client the app asks with. An answer is a few kB, so a silent one is given up soon. */
        fun http(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .build()

        /** The addresses a channel can be filed at, the one MusicBrainz has for more artists first (45 to 21, the same day). */
        private fun addressesOf(channel: String) =
            listOf("https://music.youtube.com/channel/$channel", "https://www.youtube.com/channel/$channel")

        /** Who is at the channels' addresses: all of them in one request, which MusicBrainz takes. */
        fun lookup(channels: ArtistChannels): HttpUrl = address("url").apply {
            channels.all.flatMap(::addressesOf).forEach { addQueryParameter("resource", it) }
            addQueryParameter("inc", "artist-rels")
        }.build()

        /** Everything it has for the artist [id]. */
        fun links(id: String): HttpUrl = address("artist").addPathSegment(id).addQueryParameter("inc", "url-rels").build()

        private fun address(what: String) = HttpUrl.Builder().scheme("https").host(HOST).addPathSegments("ws/2/$what").addQueryParameter("fmt", "json")

        /** The artist's page there, where a missing link is added. */
        fun page(id: String): String = "https://$HOST/artist/$id"

        /** MusicBrainz's search for artists called [name], to open in the browser: for one it doesn't have by their channel. */
        fun search(name: String): String = HttpUrl.Builder().scheme("https").host(HOST).addPathSegment("search")
            .addQueryParameter("query", name).addQueryParameter("type", "artist").addQueryParameter("method", "indexed").build().toString()

        /**
         * How long to stay away after the [attempt]th request that got no answer: as long as it says ([retryAfter], in
         * seconds), then longer. Busy, it says one second, and that is exact: the end of its two seconds with no answers
         * left is under a second long, so a second later is always in the next two. The waits after it, for an hour
         * busier than that, each land in another part of them; two seconds would land in the same one again.
         */
        internal fun backOff(attempt: Int, retryAfter: Long?): Long = (retryAfter ?: 1).coerceIn(1, 3_600) * when (attempt) {
            1 -> 1_000L
            2 -> 1_500L
            else -> 3_000L
        }

        /** Each address in the [answer] to a [lookup] that MusicBrainz knows, with the artists it belongs to now. */
        internal fun artistsAt(answer: String): Map<String, List<Person>> {
            val root = read(answer)
            // Several addresses asked for: a list of the ones it has. One alone comes as itself.
            val urls = (root["urls"] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: listOf(root)
            return urls.mapNotNull { url ->
                val people = relations(url).filter { it.text("type") in CHANNEL_TYPES }.mapNotNull { (it["artist"] as? JsonObject)?.let(::person) }
                url.text("resource")?.let { it to people.distinct() }
            }.toMap()
        }

        private fun person(artist: JsonObject): Person? {
            val id = artist.text("id")?.takeIf { MBID.matches(it) } ?: return null
            return Person(id, artist.text("name").orEmpty(), artist.text("sort-name").orEmpty())
        }

        /**
         * Whose links to show, of the artists found [at] the channels' addresses: the one the page's own channel belongs
         * to. The Subscribe button's channel finds 8 more artists in 46 and is not always the artist's: YOASOBI's is
         * filed as Ayase's, half of the duo (21 Dec 2026, one of the 28 found by it). So by that one, and out of several
         * at one address, only an artist whose name is the page's: [name] can turn an artist down, and never finds one.
         * Null for nobody.
         */
        internal fun whose(at: Map<String, List<Person>>, channels: ArtistChannels, name: String): String? {
            fun people(channel: String?) = channel?.let(::addressesOf).orEmpty().firstNotNullOfOrNull { address -> at[address]?.takeIf { it.isNotEmpty() } }.orEmpty()
            val own = people(channels.page)
            own.singleOrNull()?.let { return it.id }
            return (own + people(channels.subscribe)).filter { LinkRules.sameName(name, it.name, it.sortName) }.distinctBy { it.id }.singleOrNull()?.id
        }

        /** The addresses in the [answer] to [links], the ones that are over (a closed account, an old site) left out. */
        internal fun filed(answer: String): List<FiledLink> = relations(read(answer)).mapNotNull { relation ->
            val address = (relation["url"] as? JsonObject)?.text("resource")
            val type = relation.text("type")
            if (address == null || type == null) null else FiledLink(type, address)
        }

        private fun relations(of: JsonObject): List<JsonObject> = (of["relations"] as? JsonArray).orEmpty()
            .mapNotNull { it as? JsonObject }.filter { (it["ended"] as? JsonPrimitive)?.booleanOrNull != true }

        /** An answer as an object. One that is not (a page of a hotel's Wi-Fi in its place) is no answer, and says so. */
        private fun read(answer: String): JsonObject =
            runCatching { json.parseToJsonElement(answer) as? JsonObject }.getOrNull() ?: throw IOException("MusicBrainz answered something unexpected")

        private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
    }
}
