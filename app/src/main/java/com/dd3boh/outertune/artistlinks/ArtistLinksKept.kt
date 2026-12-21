/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.artistlinks

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.File

/**
 * What MusicBrainz said of the last [MOST] artists asked about, kept on the phone in one small [file] so that the same
 * artist is not asked for again for [LINKS_MS], a month, or [NONE_MS], a day, when it had no links: somebody may have
 * added some since. The app keeps it in its cache folder, out of every backup, for Android to clear when it wants the
 * room: a file lost or unreadable is an artist asked for again, nothing more.
 */
class ArtistLinksKept(
    private val file: File,
    /** The time in milliseconds: a test's own, or the phone's. */
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private class Entry(val at: Long, val links: ArtistLinks)

    /** The answers by [key], the longest kept first; null until the file has been read. */
    private var entries: LinkedHashMap<String, Entry>? = null

    /** The answer kept for [channels], or null when there is none, or none recent enough. Reads the file the first time. */
    @Synchronized
    fun of(channels: ArtistChannels): ArtistLinks? {
        val entry = read()[key(channels)] ?: return null
        // A clock set back makes it older than none: asked for again, never kept for years.
        val age = clock() - entry.at
        return entry.links.takeIf { age in 0 until if (it.links.isEmpty()) NONE_MS else LINKS_MS }
    }

    @Synchronized
    fun keep(channels: ArtistChannels, links: ArtistLinks) = change { kept ->
        kept.remove(key(channels))
        kept[key(channels)] = Entry(clock(), links)
        while (kept.size > MOST) kept.remove(kept.keys.first())
    }

    /** Asks for this artist again the next time: for one whose page on MusicBrainz was just opened to add a link. */
    @Synchronized
    fun forget(channels: ArtistChannels) {
        if (key(channels) in read()) change { it.remove(key(channels)) }
    }

    /** Both ids, since an artist opened with the page's alone may not be found where the two together are. */
    private fun key(channels: ArtistChannels) = channels.all.joinToString("+")

    private fun read(): LinkedHashMap<String, Entry> = entries ?: runCatching { decode(file.readText()) }.getOrDefault(LinkedHashMap()).also { entries = it }

    private fun change(edit: (LinkedHashMap<String, Entry>) -> Unit) {
        val kept = read()
        edit(kept)
        // Written whole or not at all: a file cut short would be read as no answers.
        runCatching {
            file.parentFile?.mkdirs()
            val part = File(file.path + ".part")
            part.writeText(encode(kept))
            if (!part.renameTo(file)) part.delete()
        }
    }

    private fun encode(kept: Map<String, Entry>): String = buildJsonObject {
        for ((key, entry) in kept) putJsonObject(key) {
            put("at", entry.at)
            put("artist", entry.links.artist)
            putJsonArray("links") { for (link in entry.links.links) addJsonArray { add(link.place.name); add(link.address) } }
        }
    }.toString()

    private fun decode(text: String): LinkedHashMap<String, Entry> {
        val kept = LinkedHashMap<String, Entry>()
        for ((key, value) in Json.parseToJsonElement(text) as JsonObject) {
            val entry = value as? JsonObject ?: continue
            val at = (entry["at"] as? JsonPrimitive)?.longOrNull ?: continue
            val links = (entry["links"] as? JsonArray).orEmpty().mapNotNull { link ->
                val (place, address) = (link as? JsonArray)?.map { (it as? JsonPrimitive)?.content }?.takeIf { it.size == 2 } ?: return@mapNotNull null
                // A place an update no longer has is left out.
                LinkPlace.entries.firstOrNull { it.name == place }?.let { ArtistLink(it, address ?: return@mapNotNull null) }
            }
            kept[key] = Entry(at, ArtistLinks((entry["artist"] as? JsonPrimitive)?.takeIf { it.isString }?.content, links))
        }
        return kept
    }

    companion object {
        /** Thirty days for an artist with links: they change that seldom. */
        const val LINKS_MS = 30L * 24 * 60 * 60 * 1000

        /** One day for an artist with none. */
        const val NONE_MS = 24L * 60 * 60 * 1000

        /** The artists kept, about 100 kB of them. */
        const val MOST = 200
    }
}
