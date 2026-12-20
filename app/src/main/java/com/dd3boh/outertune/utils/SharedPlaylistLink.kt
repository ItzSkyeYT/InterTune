/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import java.io.ByteArrayOutputStream

/** One song of a playlist shared as a link (SharedPlaylistLink). */
sealed interface SharedSong {
    /** A song YouTube has, by its 11-character id. */
    data class Id(val id: String) : SharedSong

    /**
     * A song from a file, which has no id: its name, for whoever opens the link to find it by, and its length in seconds
     * (0 when not known), without which YouTube Music's search is never sure it found the same recording.
     */
    data class File(val title: String, val artist: String, val seconds: Int = 0) : SharedSong
}

/** A playlist as its link carries it: its name and its songs, in their order. */
data class SharedPlaylist(val name: String, val songs: List<SharedSong>)

/**
 * A playlist shared with its songs in the link itself (his pick of 20 Dec 2026, option A in
 * experiments/features/share-playlist/NOTES.md): no account, nothing kept anywhere, and it works for every playlist,
 * songs from files too. Everything is after the #, which browsers never send, so the site never learns the songs.
 *
 *     https://intertune.app/s/#t=Road%20trip&f=Song~Artist~208&p=dQw4w9WgXcQ~BSTsnWoslP4
 *
 * t= the name. p= the songs in their order: each YouTube song its 11-character id, each song from a file a ~ that
 * stands for the next f=, which holds that song's title, artist and length in seconds (the names percent-encoded, a ~
 * between the three, the length left out when not known). p= comes
 * last, so a chat app that leaves out a full stop or a bracket at the end of a link never takes a piece of a name.
 * The app reads the same keys from its own scheme's query (intertune://shared?t=...&p=...), which the share page
 * hands it, and so does the page (site/s/index.html).
 *
 * A link is untrusted: [read] takes only well-formed ids, at most [MAX_SONGS] songs, names cut to their length with no
 * control or direction characters, and nothing from a part after the # longer than [MAX_KEYS].
 */
object SharedPlaylistLink {
    /** The most songs a link carries, and the most read from one: what YouTube Music answers for in one request. */
    const val MAX_SONGS = 1000

    /** The longest part after the # that is read at all: WhatsApp's longest message, longer than any other chat app's. */
    const val MAX_KEYS = 65_536

    /** The playlist's name, as the share page keeps a song's (200 characters). */
    const val MAX_NAME = 200

    /** A file's title, and its artists, each. */
    const val MAX_FILE_PART = 100

    /** The longest length a song from a file is said to have: a day. A longer one is no length at all. */
    const val MAX_SECONDS = 24 * 60 * 60

    /** In p=, where the next song from a file (f=) goes. Never in a YouTube id, and never encoded by browsers or chat apps. */
    const val FILE_MARK = '~'

    private const val ID_LENGTH = 11
    private val ID = Regex("[A-Za-z0-9_-]{11}")

    /** The keys after the #, in their order: t=, each f=, then p=. The songs after the first [MAX_SONGS] are left out. */
    fun keys(playlist: SharedPlaylist): String {
        val songs = playlist.songs.filter { song ->
            when (song) {
                is SharedSong.Id -> ID.matches(song.id)
                is SharedSong.File -> clean(song.title, MAX_FILE_PART).isNotEmpty()
            }
        }.take(MAX_SONGS)
        return buildString {
            append("t=").append(encode(clean(playlist.name, MAX_NAME)))
            for (song in songs) if (song is SharedSong.File) {
                append("&f=").append(encode(clean(song.title, MAX_FILE_PART)))
                append(FILE_MARK).append(encode(clean(song.artist, MAX_FILE_PART)))
                if (song.seconds in 1..MAX_SECONDS) append(FILE_MARK).append(song.seconds)
            }
            append("&p=")
            for (song in songs) when (song) {
                is SharedSong.Id -> append(song.id)
                is SharedSong.File -> append(FILE_MARK)
            }
        }
    }

    /** The link to [page] (ShareLinks.PAGE, ending with a slash) that carries [playlist]. */
    fun link(page: String, playlist: SharedPlaylist): String = page + "#" + keys(playlist)

    /**
     * What a link's keys say (the part after the #, or the query of the app's own link), or null when they are no
     * shared playlist's: no p=, a p= with something in it that is no id, or no song at all. Split before anything is
     * decoded, so a name can hold an & or a ~ of its own. Only the first of a key counts, as the page reads it.
     */
    fun read(keys: String?): SharedPlaylist? {
        if (keys.isNullOrEmpty() || keys.length > MAX_KEYS) return null
        var name: String? = null
        var order: String? = null
        val files = ArrayList<SharedSong.File?>()
        for (pair in keys.split('&')) {
            val key = pair.substringBefore('=', missingDelimiterValue = "")
            val value = pair.substringAfter('=', missingDelimiterValue = "")
            when (key) {
                "t" -> if (name == null) name = clean(decode(value), MAX_NAME)
                "p" -> if (order == null) order = value
                // One f= for each ~ in p=. One with no title still takes its place, so the rest keep theirs.
                "f" -> if (files.size < MAX_SONGS) files += file(value)
            }
        }
        // A ~ some copy wrote as an escape is still the mark.
        val p = order?.replace("%7E", "~")?.replace("%7e", "~") ?: return null
        val songs = ArrayList<SharedSong>()
        var next = 0
        var i = 0
        while (i < p.length && songs.size < MAX_SONGS) {
            if (p[i] == FILE_MARK) {
                files.getOrNull(next++)?.let(songs::add)
                i++
                continue
            }
            // A link cut short (a chat's limit, a copy that missed the end): the piece of an id left at its end is dropped.
            if (i + ID_LENGTH > p.length) break
            val id = p.substring(i, i + ID_LENGTH)
            if (!ID.matches(id)) return null
            songs += SharedSong.Id(id)
            i += ID_LENGTH
        }
        if (songs.isEmpty()) return null
        return SharedPlaylist(name.orEmpty(), songs)
    }

    /**
     * An f= value: the title, a ~, the artist, and a ~ and the length in seconds when it is known. Null when there is no
     * title to find the song by. A length that is not one (not digits, 0, past a day) is no length.
     */
    private fun file(value: String): SharedSong.File? {
        val parts = value.split(FILE_MARK)
        val title = clean(decode(parts[0]), MAX_FILE_PART)
        val artist = clean(decode(parts.getOrElse(1) { "" }), MAX_FILE_PART)
        val seconds = parts.getOrNull(2)?.takeIf { it.length in 1..6 && it.all { c -> c in '0'..'9' } }?.toInt()?.takeIf { it in 1..MAX_SECONDS } ?: 0
        return if (title.isEmpty()) null else SharedSong.File(title, artist, seconds)
    }

    /**
     * A name as it may be shown: no control characters (a new line among them) and none of the marks that turn the
     * direction of the text, which could make a name read as something else; spaces run together, at most [most]
     * characters, never half of one.
     */
    fun clean(text: String, most: Int): String {
        val kept = buildString {
            for (c in text) when {
                c.isISOControl() || c.isWhitespace() -> append(' ')
                c in '‎'..'‏' || c in '‪'..'‮' || c in '⁦'..'⁩' || c == '؜' -> {}
                else -> append(c)
            }
        }.replace(Regex(" {2,}"), " ").trim()
        if (kept.length <= most) return kept
        // Not between the two halves of a character outside the BMP (an emoji).
        val end = if (Character.isHighSurrogate(kept[most - 1])) most - 1 else most
        return kept.substring(0, end).trim()
    }

    /** Percent-encoded as UTF-8, letters, digits, - _ and . aside: a ~ or an & in a name never reads as a separator. */
    fun encode(text: String): String = buildString {
        for (byte in text.toByteArray(Charsets.UTF_8)) {
            val b = byte.toInt() and 0xFF
            val c = b.toChar()
            if (c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c == '-' || c == '_' || c == '.') append(c)
            else append('%').append(HEX[b shr 4]).append(HEX[b and 0xF])
        }
    }

    /**
     * Percent-decoded as the page's URLSearchParams decodes: a + is a space, an escape that is not one stays as it
     * is written, and bytes that are no UTF-8 become the replacement character. Never throws, whatever the link holds.
     */
    fun decode(text: String): String {
        val bytes = ByteArrayOutputStream(text.length)
        // What is not an escape, written as UTF-8 a run at a time, so an emoji's two halves stay together.
        val run = StringBuilder()
        fun flush() {
            if (run.isEmpty()) return
            bytes.write(run.toString().toByteArray(Charsets.UTF_8))
            run.setLength(0)
        }
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '%' && i + 2 < text.length) {
                val high = hex(text[i + 1])
                val low = hex(text[i + 2])
                if (high >= 0 && low >= 0) {
                    flush()
                    bytes.write(high * 16 + low)
                    i += 3
                    continue
                }
            }
            run.append(if (c == '+') ' ' else c)
            i++
        }
        flush()
        return bytes.toString(Charsets.UTF_8.name())
    }

    /** A hexadecimal digit's value, ASCII only, or -1. */
    private fun hex(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> -1
    }

    private const val HEX = "0123456789ABCDEF"
}
