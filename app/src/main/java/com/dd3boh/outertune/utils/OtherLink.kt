/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import com.dd3boh.outertune.migration.ImportedTrack
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * A song's link from another music service, shared to InterTune or pasted in its search (Unreleased.SHARE_ANY_LINK; his
 * idea of 13 Dec 2026, his yes of 14 Dec): which service and which song, from the link alone. YouTube's own links are
 * YouTubeLink's.
 *
 * What the song is, its title, artists and length, is asked of that service's own public pages, as a browser would, with
 * no key and no sign-in, and never of a service in between that gathers links from them all: nobody but the link's own
 * service learns what was shared. YouTube Music is then searched for it the way the library import does (ImportMatcher).
 */
sealed interface OtherLink {
    data class Spotify(val id: String) : OtherLink
    data class Apple(val id: String, val country: String) : OtherLink
    data class Deezer(val id: String) : OtherLink
    data class SoundCloud(val path: String) : OtherLink
    data class Tidal(val id: String) : OtherLink

    /** A short link (spotify.link, apple.co...): what it leads to is read once followed, to one of the above alone. */
    data class Short(val url: String) : OtherLink

    /** A song of a service that says nothing of it to a browser (Amazon Music): only a search can find it. */
    data object Unreadable : OtherLink

    companion object {
        private val URL = Regex("""https?://[^\s<>"']+""")
        private val SPOTIFY = Regex("""^https?://open\.spotify\.com/(?:intl-[a-z]{2}(?:-[a-z]{2})?/)?track/([A-Za-z0-9]{22})""")
        private val APPLE_I = Regex("""^https?://(?:music|itunes)\.apple\.com/([a-z]{2})/album/[^?#]*\?(?:[^#]*&)?i=(\d{4,})""")
        private val APPLE_SONG = Regex("""^https?://(?:music|itunes)\.apple\.com/([a-z]{2})/song/(?:[^/?#]+/)?(\d{4,})""")
        private val DEEZER = Regex("""^https?://(?:www\.)?deezer\.com/(?:[a-z]{2}/)?track/(\d+)""")
        private val SOUNDCLOUD = Regex("""^https?://(?:www\.|m\.)?soundcloud\.com/([A-Za-z0-9_-]+/[A-Za-z0-9_-]+)/?(?:[?#].*)?$""")
        private val TIDAL = Regex("""^https?://(?:www\.|listen\.)?tidal\.com/(?:browse/)?track/(\d+)""")
        private val AMAZON = Regex("""^https?://music\.amazon\.[a-z.]+/""")

        /** The hosts a short link may lead to and come from: never anywhere else. */
        val SHORT_HOSTS = setOf("spotify.link", "apple.co", "link.deezer.com", "deezer.page.link", "on.soundcloud.com", "tidal.link")

        /** Words that aren't a song: a profile, a playlist, an album, a set. Their links are another's. */
        private val SOUNDCLOUD_NOT_SONGS = setOf("sets", "likes", "reposts", "tracks", "albums", "popular-tracks", "followers", "following", "comments")

        /** The first link in [text] that is a song of another music service; null for none. */
        fun parse(text: String): OtherLink? = URL.findAll(text).firstNotNullOfOrNull { of(it.value.trimEnd('.', ',', ')', '!', '?')) }

        /** [url] alone, read as a song of another service; null for anything else. */
        fun of(url: String): OtherLink? {
            SPOTIFY.find(url)?.let { return Spotify(it.groupValues[1]) }
            APPLE_I.find(url)?.let { return Apple(it.groupValues[2], it.groupValues[1]) }
            APPLE_SONG.find(url)?.let { return Apple(it.groupValues[2], it.groupValues[1]) }
            DEEZER.find(url)?.let { return Deezer(it.groupValues[1]) }
            SOUNDCLOUD.find(url)?.let { m -> return SoundCloud(m.groupValues[1]).takeIf { m.groupValues[1].substringAfter('/') !in SOUNDCLOUD_NOT_SONGS } }
            TIDAL.find(url)?.let { return Tidal(it.groupValues[1]) }
            if (AMAZON.containsMatchIn(url) && ("trackAsin=" in url || "/tracks/" in url)) return Unreadable
            val host = url.substringAfter("://").substringBefore('/').substringBefore('?').lowercase()
            return if (host in SHORT_HOSTS && url.substringAfter(host).trim('/').isNotEmpty()) Short(url) else null
        }
    }
}

/** What another music service says of one of its songs, read from its own public answer. Each null when it says nothing. */
object OtherSong {
    private val json = Json { ignoreUnknownKeys = true }

    /** Spotify's embed page: the song is the entity of its own data (open.spotify.com/embed/track/ID). */
    fun fromSpotifyEmbed(page: String): ImportedTrack? {
        val data = Regex("""<script id="__NEXT_DATA__" type="application/json">(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
            .find(page)?.groupValues?.get(1) ?: return null
        val entity = runCatching { json.parseToJsonElement(data) }.getOrNull()?.let(::findTrack) ?: return null
        val title = entity.text("name") ?: entity.text("title") ?: return null
        val artists = (entity["artists"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.text("name") }
        return ImportedTrack(title, artists, durationSeconds = entity.number("duration")?.let { (it / 1000).toInt() })
    }

    /** Apple's public lookup (itunes.apple.com/lookup?id=ID&country=CC). */
    fun fromAppleLookup(answer: String): ImportedTrack? {
        val song = runCatching { json.parseToJsonElement(answer).jsonObject["results"]?.jsonArray?.firstOrNull()?.jsonObject }.getOrNull() ?: return null
        val title = song.text("trackName") ?: return null
        return ImportedTrack(
            title, listOfNotNull(song.text("artistName")), album = song.text("collectionName"),
            durationSeconds = song.number("trackTimeMillis")?.let { (it / 1000).toInt() },
        )
    }

    /** Deezer's public API (api.deezer.com/track/ID): every artist apart, and the ISRC. */
    fun fromDeezer(answer: String): ImportedTrack? {
        val song = runCatching { json.parseToJsonElement(answer).jsonObject }.getOrNull() ?: return null
        if (song["error"] != null) return null
        val title = song.text("title") ?: return null
        val main = (song["artist"] as? JsonObject)?.text("name")
        val all = (song["contributors"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.text("name") }
        return ImportedTrack(
            title, (listOfNotNull(main) + all).distinct(), album = (song["album"] as? JsonObject)?.text("title"),
            durationSeconds = song.number("duration")?.toInt(), isrc = song.text("isrc"),
        )
    }

    /** SoundCloud's page: the song is the "sound" of the data it is drawn from, its artist the publisher's or the account. */
    fun fromSoundCloudPage(page: String): ImportedTrack? {
        val data = Regex("""window\.__sc_hydration = (\[.*?\]);</script>""", RegexOption.DOT_MATCHES_ALL).find(page)?.groupValues?.get(1)
        val sound = data?.let { runCatching { json.parseToJsonElement(it).jsonArray }.getOrNull() }
            ?.firstOrNull { (it as? JsonObject)?.text("hydratable") == "sound" }?.jsonObject?.get("data") as? JsonObject
        val title = sound?.text("title") ?: metaOf(page, "og:title") ?: return null
        val artist = (sound?.get("publisher_metadata") as? JsonObject)?.text("artist")?.takeIf { it.isNotBlank() }
            ?: (sound?.get("user") as? JsonObject)?.text("username")
        val ms = sound?.number("full_duration") ?: sound?.number("duration")
        return ImportedTrack(title, listOfNotNull(artist), durationSeconds = ms?.let { (it / 1000).toInt() })
    }

    /** Tidal's page: "Artist - Title" in its title, and "Listen to Title on TIDAL" to tell the two apart. */
    fun fromTidalPage(page: String): ImportedTrack? {
        val both = metaOf(page, "og:title") ?: return null
        val title = metaOf(page, "og:description")?.let { Regex("""^Listen to (.+) on TIDAL$""").find(it)?.groupValues?.get(1) }
        return if (title != null && both.endsWith(" - $title")) ImportedTrack(title, listOf(both.removeSuffix(" - $title")))
        else both.split(" - ", limit = 2).takeIf { it.size == 2 }?.let { (artist, name) -> ImportedTrack(name, listOf(artist)) }
    }

    /** The first object in [element] that is a track with a name: Spotify's page data nests it deep and moves it about. */
    private fun findTrack(element: JsonElement): JsonObject? = when (element) {
        is JsonObject ->
            if (element.text("type") == "track" && (element.text("name") ?: element.text("title")) != null) element
            else element.values.firstNotNullOfOrNull(::findTrack)
        is JsonArray -> element.firstNotNullOfOrNull(::findTrack)
        else -> null
    }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

    private fun JsonObject.number(key: String): Long? = (this[key] as? JsonPrimitive)?.let { it.longOrNull ?: it.doubleOrNull?.toLong() }?.takeIf { it > 0 }

    /** A page's meta tag [name], its words unescaped. */
    fun metaOf(page: String, name: String): String? {
        val tag = Regex("""<meta\s[^>]*(?:property|name)="${Regex.escape(name)}"[^>]*>""").find(page)?.value ?: return null
        return Regex("""content="([^"]*)"""").find(tag)?.groupValues?.get(1)?.let(::unescape)?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun unescape(text: String): String = Regex("""&(#x[0-9a-fA-F]+|#\d+|amp|quot|apos|lt|gt|#39);""").replace(text) { m ->
        when (val e = m.groupValues[1]) {
            "amp" -> "&"; "quot" -> "\""; "apos", "#39" -> "'"; "lt" -> "<"; "gt" -> ">"
            else -> runCatching { String(Character.toChars(if (e.startsWith("#x")) e.drop(2).toInt(16) else e.drop(1).toInt())) }.getOrDefault(m.value)
        }
    }
}

/** Reads a song of another service off the network: one or two requests to that service, never anywhere else. */
object OtherSongs {
    /** A computer's browser: asked as a phone's, SoundCloud sends its mobile site, which has none of the song's data in it. */
    private const val BROWSER = "Mozilla/5.0 (X11; Linux x86_64; rv:140.0) Gecko/20100101 Firefox/140.0"

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            // Redirects only through the short links' own step below, where where they go is checked.
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    /** What [link] is a song of, read off the network; null when the service said nothing to go by. Not on the main thread. */
    fun read(link: OtherLink): ImportedTrack? = when (link) {
        is OtherLink.Spotify -> get("https://open.spotify.com/embed/track/${link.id}")?.let(OtherSong::fromSpotifyEmbed)
        is OtherLink.Apple -> get("https://itunes.apple.com/lookup?id=${link.id}&country=${link.country}")?.let(OtherSong::fromAppleLookup)
        is OtherLink.Deezer -> get("https://api.deezer.com/track/${link.id}")?.let(OtherSong::fromDeezer)
        is OtherLink.SoundCloud -> get("https://soundcloud.com/${link.path}")?.let(OtherSong::fromSoundCloudPage)
        is OtherLink.Tidal -> get("https://tidal.com/track/${link.id}")?.let(OtherSong::fromTidalPage)
        is OtherLink.Short -> follow(link.url)?.let(OtherLink::of)?.takeIf { it !is OtherLink.Short }?.let(::read)
        OtherLink.Unreadable -> null
    }

    /** The page or answer at [url], through a few redirects that stay on the same service (Tidal moved its pages, 15 Dec 2026). */
    private fun get(url: String): String? = runCatching {
        var at = url
        repeat(MOST_STEPS) {
            client.newCall(Request.Builder().url(at).header("User-Agent", BROWSER).header("Accept-Language", "en").build()).execute().use {
                if (it.isSuccessful) return@runCatching it.body.string()
                val next = it.header("Location")?.takeIf { _ -> it.isRedirect } ?: return@runCatching null
                val to = if (next.startsWith("/")) at.substringBefore("://") + "://" + hostOf(at) + next else next
                if (siteOf(hostOf(to)) != siteOf(hostOf(url))) return@runCatching null
                at = to
            }
        }
        null
    }.getOrNull()

    private fun hostOf(url: String) = url.substringAfter("://").substringBefore('/').substringBefore('?').lowercase()

    /** The service a host belongs to: its last two names (m.soundcloud.com and soundcloud.com are one). */
    private fun siteOf(host: String) = host.split('.').takeLast(2).joinToString(".")

    /** Where a short link leads, a few steps at most; null when it leaves the music services' own hosts. */
    private fun follow(start: String): String? {
        var url = start
        repeat(MOST_STEPS) {
            if (OtherLink.of(url).let { it != null && it !is OtherLink.Short }) return url
            val next = runCatching {
                client.newCall(Request.Builder().url(url).header("User-Agent", BROWSER).head().build()).execute().use { it.header("Location") }
            }.getOrNull() ?: runCatching {
                client.newCall(Request.Builder().url(url).header("User-Agent", BROWSER).build()).execute().use { it.header("Location") }
            }.getOrNull() ?: return null
            url = if (next.startsWith("/")) url.substringBefore("://") + "://" + url.substringAfter("://").substringBefore('/') + next else next
            val host = url.substringAfter("://").substringBefore('/').lowercase()
            if (host !in OtherLink.SHORT_HOSTS && OtherLink.of(url) == null && !KNOWN.any { host == it || host.endsWith(".$it") }) return null
        }
        return url.takeIf { OtherLink.of(it).let { l -> l != null && l !is OtherLink.Short } }
    }

    /** The services' own hosts, which a short link passes through. */
    private val KNOWN = setOf("spotify.com", "apple.com", "deezer.com", "soundcloud.com", "tidal.com")
    private const val MOST_STEPS = 4
}
