/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.viewmodels

import com.dd3boh.outertune.constants.QuickPicksSource
import com.dd3boh.outertune.db.entities.Song
import com.zionhuang.innertube.models.Album
import com.zionhuang.innertube.models.Artist
import com.zionhuang.innertube.models.BrowseEndpoint
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.models.WatchEndpoint
import com.zionhuang.innertube.pages.HomePage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File

/**
 * The row Quick picks showed last, kept in a small file so the next start shows it at once (Unreleased.KEPT_QUICK_PICKS,
 * his word of 4 Dec 2026: "the quick picks loading is painfully slow and just shows the shadow layout"). The row is
 * built again underneath, as it always was, and takes the place of this one only when its cards differ, with no finger
 * on Home (HomeScreen). The skeleton is left for a phone that has never shown a row, or a source or an account that has
 * not.
 *
 * YouTube's shelf is kept whole, its songs being nowhere else on the phone; a row of the library's songs (the library,
 * the engine, Try both) as its ids, read back from the database, whose songs they are, covers and files included. The
 * account is a number made from the sign-in, never the address, so a row is never shown to another account.
 */
object KeptQuickPicks {
    const val FILE = "quick_picks_kept.json"
    const val VERSION = 1

    /**
     * A row as it was on screen. [shownSource] is the one Quick picks records its builds under: 1 YouTube's shelf, 0 a
     * row of the library's songs, 2 the engine's own row, 3 Try both's. [engineFallback] is what the engine had fallen
     * back to then, for the heading's word.
     */
    data class Saved(
        val source: String,
        val account: Int,
        val shownSource: Int,
        val engineFallback: Int,
        val savedAt: Long,
        val yt: List<SongItem>?,
        val localIds: List<String>?,
    ) {
        val ids: List<String> get() = yt?.map { it.id } ?: localIds.orEmpty()
    }

    /** A kept row ready for the screen: YouTube's songs, or the library's as the database has them now. */
    data class Row(val yt: List<SongItem>?, val local: List<Song>, val shownSource: Int, val engineFallback: Int) {
        val size: Int get() = yt?.size ?: local.size
    }

    /** 0 signed out; otherwise a number for the account, the same for its every sign-in, which tells two apart. */
    fun accountOf(cookie: String, dataSyncId: String, email: String): Int {
        if ("SAPISID" !in cookie) return 0
        val who = dataSyncId.ifEmpty { email }.ifEmpty { "signed in" }
        return who.hashCode().let { if (it == 0) 1 else it }
    }

    /**
     * Shown again only under the source and the account the row was built for, and only a row with songs in it. Not on
     * the library's own source, whose row comes from the phone in a moment and is drawn afresh at each load: a kept one
     * would only be replaced by another under the reader's eyes.
     */
    fun usable(saved: Saved?, source: QuickPicksSource, account: Int): Boolean =
        saved != null && keeps(source) && saved.source == source.name && saved.account == account && saved.ids.isNotEmpty()

    /** The sources whose row waits on YouTube or on the engine's build, which a kept row stands in for. */
    fun keeps(source: QuickPicksSource): Boolean = source != QuickPicksSource.OFF && source != QuickPicksSource.LIBRARY

    /**
     * Whether the grid on screen takes [next] now: at once when it shows nothing, when the cards are the same (a kept
     * row the new one confirms) or when the skeleton comes back; a different row only with no finger on Home and
     * nothing scrolling, so a tap never lands on a song that was not under it.
     */
    fun swapsNow(shown: List<String>?, next: List<String>?, held: Boolean): Boolean =
        shown == null || next == null || shown == next || !held

    /**
     * Whether a pull's circle turns: while the load says so ([loading], HomeViewModel.refreshIndicator), and after a
     * pull ([pulled]) for as long as the row it brought ([next]) still waits to take the place of the one on screen
     * ([shown]), under a finger on Home or a list moving ([swapsNow]). So the circle ends with the new row on screen,
     * never before it (8 Dec 2026, his "the spinner spins, goes away and then 5s later the new things appear").
     */
    fun circleTurns(loading: Boolean, pulled: Boolean, shown: List<String>?, next: List<String>?): Boolean =
        loading || (pulled && shown != next)

    private val json = Json { ignoreUnknownKeys = true }

    fun encode(saved: Saved): String = buildJsonObject {
        put("v", VERSION)
        put("source", saved.source)
        put("account", saved.account)
        put("shownSource", saved.shownSource)
        put("engineFallback", saved.engineFallback)
        put("savedAt", saved.savedAt)
        saved.yt?.let { songs -> put("yt", buildJsonArray { songs.forEach { add(songJson(it)) } }) }
        saved.localIds?.let { ids -> put("local", buildJsonArray { ids.forEach { add(JsonPrimitive(it)) } }) }
    }.toString()

    private fun songJson(song: SongItem) = buildJsonObject {
        put("id", song.id)
        put("title", song.title)
        put("artists", buildJsonArray { song.artists.forEach { a -> add(buildJsonObject { put("name", a.name); put("id", a.id) }) } })
        song.album?.let { a -> put("album", buildJsonObject { put("name", a.name); put("id", a.id) }) }
        song.duration?.let { put("duration", it) }
        put("thumbnail", song.thumbnail)
        put("explicit", song.explicit)
        song.endpoint?.let { put("endpoint", json.encodeToJsonElement(WatchEndpoint.serializer(), it)) }
        song.setVideoId?.let { put("setVideoId", it) }
        song.musicVideoType?.let { put("musicVideoType", it) }
    }

    /** Null for anything but a whole file of this version: a damaged or older one is simply no row. */
    fun decode(text: String): Saved? = runCatching {
        val o = json.parseToJsonElement(text).jsonObject
        if (o.int("v") != VERSION) return null
        Saved(
            source = o.string("source") ?: return null,
            account = o.int("account") ?: return null,
            shownSource = o.int("shownSource") ?: return null,
            engineFallback = o.int("engineFallback") ?: 0,
            savedAt = (o["savedAt"] as? JsonPrimitive)?.longOrNull ?: return null,
            yt = (o["yt"] as? JsonArray)?.map { songOf(it.jsonObject) },
            localIds = (o["local"] as? JsonArray)?.map { it.jsonPrimitive.content },
        ).takeIf { it.yt != null || it.localIds != null }
    }.getOrNull()

    private fun songOf(o: JsonObject) = SongItem(
        id = o.string("id")!!,
        title = o.string("title")!!,
        artists = o["artists"]!!.jsonArray.map { Artist(name = it.jsonObject.string("name")!!, id = it.jsonObject.string("id")) },
        album = (o["album"] as? JsonObject)?.let { Album(name = it.string("name")!!, id = it.string("id")!!) },
        duration = o.int("duration"),
        thumbnail = o.string("thumbnail")!!,
        explicit = (o["explicit"] as? JsonPrimitive)?.booleanOrNull ?: false,
        endpoint = (o["endpoint"] as? JsonObject)?.let { json.decodeFromJsonElement(WatchEndpoint.serializer(), it) },
        setVideoId = o.string("setVideoId"),
        musicVideoType = o.string("musicVideoType"),
    )

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

    fun read(dir: File): Saved? = runCatching { File(dir, FILE).takeIf { it.isFile }?.readText()?.let(::decode) }.getOrNull()

    /** Whole or not at all: written beside, then renamed over the last one, which a phone switched off halfway keeps. */
    fun write(dir: File, saved: Saved) {
        val tmp = File(dir, "$FILE.tmp")
        tmp.writeText(encode(saved))
        if (!tmp.renameTo(File(dir, FILE))) tmp.delete()
    }

    fun clear(dir: File) {
        File(dir, FILE).delete()
    }

    // ---- The feed's mood chips (Podcasts, Energize, Relax...), drawn above Quick picks. They came with the feed, a
    // second after the kept row, and pushed it down (132 px on the Pixel 5, 4 Dec 2026); kept beside it, the last feed's
    // are on screen from Home's first frame until this one's take their place, in the same height.

    const val CHIPS_FILE = "home_chips_kept.json"

    /** The chips as the last feed sent them, under the account and the language and country it was asked in. */
    data class Chips(val account: Int, val language: String, val chips: List<HomePage.Chip>)

    fun chipsUsable(kept: Chips?, account: Int, language: String): Boolean =
        kept != null && kept.account == account && kept.language == language && kept.chips.isNotEmpty()

    fun encodeChips(kept: Chips): String = buildJsonObject {
        put("v", VERSION)
        put("account", kept.account)
        put("language", kept.language)
        put("chips", buildJsonArray {
            kept.chips.forEach { c ->
                add(buildJsonObject {
                    put("title", c.title)
                    c.endpoint?.let { put("endpoint", json.encodeToJsonElement(BrowseEndpoint.serializer(), it)) }
                    c.deselectEndPoint?.let { put("deselect", json.encodeToJsonElement(BrowseEndpoint.serializer(), it)) }
                })
            }
        })
    }.toString()

    fun decodeChips(text: String): Chips? = runCatching {
        val o = json.parseToJsonElement(text).jsonObject
        if (o.int("v") != VERSION) return null
        Chips(
            account = o.int("account") ?: return null,
            language = o.string("language") ?: return null,
            chips = (o["chips"] as? JsonArray ?: return null).map {
                val c = it.jsonObject
                HomePage.Chip(
                    title = c.string("title")!!,
                    endpoint = (c["endpoint"] as? JsonObject)?.let { e -> json.decodeFromJsonElement(BrowseEndpoint.serializer(), e) },
                    deselectEndPoint = (c["deselect"] as? JsonObject)?.let { e -> json.decodeFromJsonElement(BrowseEndpoint.serializer(), e) },
                )
            },
        )
    }.getOrNull()

    fun readChips(dir: File): Chips? = runCatching { File(dir, CHIPS_FILE).takeIf { it.isFile }?.readText()?.let(::decodeChips) }.getOrNull()

    fun writeChips(dir: File, kept: Chips) {
        val tmp = File(dir, "$CHIPS_FILE.tmp")
        tmp.writeText(encodeChips(kept))
        if (!tmp.renameTo(File(dir, CHIPS_FILE))) tmp.delete()
    }

    fun clearChips(dir: File) {
        File(dir, CHIPS_FILE).delete()
    }
}
