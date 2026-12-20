/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import com.dd3boh.outertune.constants.Unreleased
import java.net.URI
import java.net.URLDecoder

/** A YouTube or YouTube Music link the app can open itself, or the share page's, which carries one. */
sealed interface YouTubeLink {
    data class Playlist(val id: String) : YouTubeLink
    data class Channel(val id: String) : YouTubeLink
    /**
     * A song. A link from outside (the share page, a friend's message, the search box) opens it for
     * the listener to choose what to do with it ([playNow] false); only the app's own play link,
     * which the phone's search hands over for a tapped result, plays it at once.
     */
    data class Video(val id: String, val playlistId: String?, val playNow: Boolean = false) : YouTubeLink
    /** An album's page, by the id YouTube Music browses it under ("MPREb_..."). */
    data class Album(val id: String) : YouTubeLink
    /** A playlist shared with its songs in the link (SharedPlaylistLink, Unreleased.SHARE_PLAYLIST). */
    data class SharedList(val playlist: SharedPlaylist) : YouTubeLink

    companion object {
        private val HOSTS = setOf("youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com")
        private const val SHORT_HOST = "youtu.be"

        /**
         * The app's own links, which the share page (intertune.app/s/) opens it with: the same pages
         * as YouTube's, the page's name where the host would be (intertune://watch?v=...,
         * intertune://playlist?list=...). Brave refuses a page's link to a YouTube address while it
         * keeps YouTube's links for itself ("Open YouTube links in Brave", brave-browser#46614), and
         * the share page fell on an error there.
         */
        const val OWN_SCHEME = "intertune"

        /**
         * The share page's site. A link to the page tapped in a chat opens the app (the manifest's
         * verified filter for intertune.app/s), and only the page is a link to open: the rest of
         * the site is not. Where the address book says the page is, and where it was before a move
         * (AddressBook.sharePages), each with or without www.: the host, and the page's folders on it.
         */
        private fun sharePagesOn(host: String, pages: List<String>): List<List<String>> =
            pages.mapNotNull { page ->
                val uri = runCatching { URI(page) }.getOrNull() ?: return@mapNotNull null
                val site = uri.host?.lowercase() ?: return@mapNotNull null
                if (host != site && host != "www.$site") null
                else uri.rawPath.orEmpty().split('/').filter { it.isNotEmpty() }.map(::decode)
            }

        /**
         * The characters of YouTube's ids. Anything else is not one, and would not survive a route. Nor would the
         * word null, which Navigation reads in a route as no value at all: a link with list=null in it opened
         * online_playlist/null, and the app closed (#244).
         */
        private val ID = Regex("(?!null$)[A-Za-z0-9_-]+")

        /** The share page's own rules for its ids (site/s/index.html): a song's has 11 characters, a list's 10 to 80. */
        private val PAGE_SONG = Regex("[A-Za-z0-9_-]{11}")
        private val PAGE_LIST = Regex("[A-Za-z0-9_-]{10,80}")

        /** A video's id, as YouTube makes them: 11 characters. The addresses with the id in the path take only that. */
        private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")

        /** The YouTube app's own scheme, which the manifest takes as well: vnd.youtube:<id>, or a YouTube address after it. */
        private val APP_SCHEMES = setOf("vnd.youtube", "vnd.youtube.launch")

        /** A web address inside other words. What closes a bracket or a quote around it is not part of it. */
        private val LINK_IN_TEXT = Regex("""https?://[^\s<>"'()\[\]{}]+""", RegexOption.IGNORE_CASE)

        /** The end of a sentence after an address, which no YouTube address ends with. */
        private val SENTENCE_END = charArrayOf('.', ',', ';', ':', '!', '?')

        /**
         * The link in [text], or null when it is not one.
         *
         * Everything typed into the search went through here, and plain words were taken for
         * links: "watch" parsed as a path with no video id, "c" and "channel" as a channel page,
         * "playlist" as a playlist with no id, and the search did nothing or opened a blank page.
         * Only an http or https address on a YouTube host, or the share page's, counts now.
         *
         * With words around it (the title another app's Share puts before its link, "look at this",
         * brackets, a full stop), the first address in them that opens something. The whole text was
         * taken for the address, which it is not, and nothing opened and nothing was said.
         *
         * [lists]: a shared playlist's link opens one (Unreleased.SHARE_PLAYLIST); without it, nothing, as before.
         */
        fun parse(text: String, sharePages: List<String> = AddressBook.sharePages, lists: Boolean = Unreleased.SHARE_PLAYLIST): YouTubeLink? {
            return candidates(text).firstNotNullOfOrNull { address(it, sharePages, lists) }
        }

        /** What [parse] tries, in its order: the whole text, then each web address in it. */
        private fun candidates(text: String): Sequence<String> = sequenceOf(text.trim()) + addressesIn(text)

        /** The web addresses in [text], in their order, each without the end of a sentence after it. */
        fun addressesIn(text: String): Sequence<String> = LINK_IN_TEXT.findAll(text.trim()).map { it.value.trimEnd(*SENTENCE_END) }

        /**
         * Where the link [parse] opens in [text] starts the video, in seconds (Unreleased.YOUTUBE_LINKS): YouTube's t= (90,
         * 90s, 1m30s, 1h2m3s), the start= of a video in another site's page, time_continue=, or YouTube's own #t=. Only on
         * YouTube's hosts, youtu.be and the YouTube app's links: on the share page #t= is the song's name, and the app's own
         * links carry no time. Null with no time, a time of 0, one that is no time, or one over a day.
         */
        fun startIn(text: String, sharePages: List<String> = AddressBook.sharePages): Int? =
            candidates(text).firstOrNull { address(it, sharePages) != null }?.let(::timeOn)

        /** The first web address in [text], found as [parse] finds them, or null. */
        fun webAddressIn(text: String): String? = addressesIn(text).firstOrNull()

        /**
         * The web address in [text] that the app opens nothing for (Unreleased.YOUTUBE_LINKS): a channel's @handle, a YouTube
         * search, another site's page, which is told so and never searched as words. Null with none, and for the app's own
         * site ([ownPages]: the share page's and the rooms' hosts, with or without www.), whose links it opens itself.
         */
        fun notOpenedIn(text: String, ownPages: List<String> = AddressBook.sharePages + AddressBook.roomPages): String? {
            val address = webAddressIn(text) ?: return null
            val host = hostOf(address) ?: return address
            return address.takeIf { ownPages.mapNotNull(::hostOf).none { site -> host == site || host == "www.$site" } }
        }

        private fun hostOf(address: String): String? = runCatching { URI(address).host?.lowercase() }.getOrNull()

        /** The longest start a link can ask for: a day. */
        private const val MAX_START_S = 24 * 60 * 60

        /** A time as YouTube writes one in a link: 90, 90s, 1m30s, 1h2m3s. */
        private val TIME = Regex("""(?:(\d{1,6})h)?(?:(\d{1,6})m)?(?:(\d{1,6})s?)?""")

        /** The time [text], one address, asks to start at: see [startIn]. */
        private fun timeOn(text: String): Int? {
            val uri = runCatching { URI(text) }.getOrNull() ?: return null
            val scheme = uri.scheme?.lowercase()
            if (scheme in APP_SCHEMES) {
                // vnd.youtube:<id>?t=90, or a YouTube address after the scheme.
                val part = uri.rawSchemeSpecificPart.orEmpty().removePrefix("//")
                val id = part.substringBefore('?').substringBefore('&').substringBefore('#').substringBefore('/')
                if (id.matches(VIDEO_ID)) return timeIn(part.substring(id.length).trimStart('?', '&'), uri.rawFragment)
                return if ('/' in part) timeOn("https://$part") else null
            }
            if (scheme != "http" && scheme != "https") return null
            val host = uri.host?.lowercase() ?: return null
            if (host != SHORT_HOST && host !in HOSTS) return null
            return timeIn(uri.rawQuery, uri.rawFragment)
        }

        /** The time in a link's query, else in its fragment, YouTube's #t=1m30s. */
        private fun timeIn(query: String?, fragment: String?): Int? {
            val keys = pairs(query).toMap()
            val asked = keys["t"] ?: keys["start"] ?: keys["time_continue"] ?: pairs(fragment).toMap()["t"] ?: return null
            val parts = TIME.matchEntire(asked.trim().lowercase())?.groupValues ?: return null
            if (parts.drop(1).all { it.isEmpty() }) return null
            val (hours, minutes, seconds) = parts.drop(1).map { it.toLongOrNull() ?: 0L }
            val total = hours * 3600 + minutes * 60 + seconds
            return total.takeIf { it in 1..MAX_START_S }?.toInt()
        }

        /** What one address opens, or null. */
        private fun address(text: String, sharePages: List<String>, lists: Boolean = false): YouTubeLink? {
            val uri = runCatching { URI(text) }.getOrNull() ?: return null
            val scheme = uri.scheme?.lowercase()
            if (scheme in APP_SCHEMES) return youtubeApp(uri.rawSchemeSpecificPart, sharePages)
            if (scheme != OWN_SCHEME && scheme !in setOf("http", "https")) return null
            val host = uri.host?.lowercase() ?: return null
            val path = uri.rawPath.orEmpty().split('/').filter { it.isNotEmpty() }.map(::decode)
            val query = pairs(uri.rawQuery).toMap()
            val list = query["list"]?.takeIf { it.matches(ID) }

            if (scheme != OWN_SCHEME && host == SHORT_HOST) {
                return path.singleOrNull()?.takeIf { it.matches(ID) }?.let { Video(it, list) }
            }
            if (scheme != OWN_SCHEME) sharePagesOn(host, sharePages).takeIf { it.isNotEmpty() }?.let { return sharePage(it, path, uri.rawFragment, lists) }
            if (scheme != OWN_SCHEME && host !in HOSTS) return null
            // On the app's own links the page's name stands where YouTube's host would be.
            val segments = if (scheme == OWN_SCHEME) listOf(host) + path else path
            return when (segments.firstOrNull()) {
                "playlist" -> list?.let(::Playlist)
                "channel", "c" -> segments.getOrNull(1)?.takeIf { it.matches(ID) }?.let(::Channel)
                "watch" -> query["v"]?.takeIf { it.matches(ID) }?.let { Video(it, list) }
                "play" -> if (scheme != OWN_SCHEME) null else query["v"]?.takeIf { it.matches(ID) }?.let { Video(it, list, playNow = true) }
                // A shared playlist, which the share page hands the app under its own scheme, the page's keys in the
                // query: intertune://shared?t=...&p=... (Unreleased.SHARE_PLAYLIST).
                "shared" -> if (scheme != OWN_SCHEME || !lists) null else SharedPlaylistLink.read(uri.rawQuery)?.let(::SharedList)
                // A Short, a live's own page, and the old player's address: the video's id comes next. Only YouTube's,
                // and the manifest hands the app /v/ and /embed/ links: they opened Home and nothing else.
                "shorts", "live", "v" -> if (scheme == OWN_SCHEME) null else idAfter(segments)?.let { Video(it, list) }
                // A video in another site's page; the whole of a list in one is the list.
                "embed" -> when {
                    scheme == OWN_SCHEME -> null
                    segments.getOrNull(1) == "videoseries" -> list?.let(::Playlist)
                    else -> idAfter(segments)?.let { Video(it, list) }
                }
                // Only an album's: the other pages YouTube Music browses have links of their own above.
                "browse" -> segments.getOrNull(1)?.takeIf { it.matches(ID) && it.startsWith("MPRE") }?.let(::Album)
                else -> null
            }
        }

        /** The video's id in the part after the page's name. The old player's addresses put their options after an &. */
        private fun idAfter(segments: List<String>): String? =
            segments.getOrNull(1)?.substringBefore('&')?.takeIf { it.matches(VIDEO_ID) }

        /**
         * The YouTube app's links (vnd.youtube:<id>, vnd.youtube://<id>), which the manifest takes and which opened
         * nothing: the video, or the YouTube address one carries after the scheme.
         */
        private fun youtubeApp(rest: String?, sharePages: List<String>): YouTubeLink? {
            val part = rest.orEmpty().removePrefix("//")
            val id = part.substringBefore('?').substringBefore('&').substringBefore('#').substringBefore('/')
            if (id.matches(VIDEO_ID)) return Video(id, null)
            return if ('/' in part) address("https://$part", sharePages) else null
        }

        /**
         * The share page's link (ShareLinks.song and .album make them): a song's id in the path since
         * the version after 0.12.6 (intertune.app/s/v/<id>#t=...), before that after the #
         * (intertune.app/s/#v=...), in the page's own keys, v= a song and l= a list, an album's for
         * one. The name, the artists, the length and the kind beside them (t=, a=, d=, k=) are for
         * the page to show. With both, it is the song, as on the page. With neither, a shared
         * playlist's songs (p=, SharedPlaylistLink) when [lists] says so.
         */
        private fun sharePage(pages: List<List<String>>, whole: List<String>, fragment: String?, lists: Boolean): YouTubeLink? {
            // The path after the page's own folder (s/ on intertune.app), the longest that fits.
            val path = pages.sortedByDescending { it.size }.firstOrNull { whole.size >= it.size && whole.subList(0, it.size) == it }
                ?.let { whole.drop(it.size) } ?: return null
            if (path.size == 2 && path[0] == "v") return path[1].takeIf { it.matches(PAGE_SONG) }?.let { Video(it, null) }
            if (path.isNotEmpty()) return null
            // Split before anything is decoded: a name can hold an & or an = of its own.
            val keys = pairs(fragment)
            // The first of a key, as the page's URLSearchParams.get takes it.
            fun key(name: String) = keys.firstOrNull { it.first == name }?.second
            val song = key("v")?.takeIf { it.matches(PAGE_SONG) }
            val list = key("l")?.takeIf { it.matches(PAGE_LIST) }
            return when {
                song != null -> Video(song, null)
                list != null -> Playlist(list)
                lists -> SharedPlaylistLink.read(fragment)?.let(::SharedList)
                else -> null
            }
        }

        /** The names and values of "a=1&b=2", each decoded. A part with no = in it is left out. */
        private fun pairs(raw: String?): List<Pair<String, String>> = raw.orEmpty().split('&').mapNotNull { pair ->
            val name = pair.substringBefore('=')
            if (name.isEmpty() || '=' !in pair) null else decode(name) to decode(pair.substringAfter('='))
        }

        private fun decode(part: String): String = runCatching { URLDecoder.decode(part, "UTF-8") }.getOrDefault(part)
    }
}
