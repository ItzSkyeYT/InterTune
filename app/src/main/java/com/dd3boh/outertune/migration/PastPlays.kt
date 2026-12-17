/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.migration

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.longOrNull
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * One play from another service's listening history: the song, when it began, and how long it played where that is known
 * (Spotify says; Last.fm and ListenBrainz only say that it was played, and when it began).
 */
data class PastPlay(val track: ImportedTrack, val startedAtMs: Long, val playedMs: Long? = null)

/** A song of a history and how often it was played, its last play first among equals. */
data class PlayedSong(val track: ImportedTrack, val plays: Int, val lastStartedAtMs: Long)

/**
 * Listening history from other services, read for the history import (his ask, 16 Dec 2026: "import history/stuff from
 * spotify/listenbrainz/last.fm"): Spotify's own files from its privacy page, and Last.fm's and ListenBrainz's public
 * answers for a username. Plain Kotlin and no network, so the shared core can take it as it is (memory kmp-shared-core).
 * A play under [MIN_PLAY_MS] is a skip, as Spotify counts it, and is left out; so is a podcast's episode.
 */
object PastPlays {
    const val MIN_PLAY_MS = 30_000L

    private val json = Json { ignoreUnknownKeys = true }

    /** One page of an answer: its plays, and where the next page begins (Last.fm's page number, ListenBrainz's max_ts), null at the end. */
    data class Page(val plays: List<PastPlay>, val next: Long?)

    /**
     * Spotify's Extended streaming history (Streaming_History_Audio_*.json): every stream since the account began, with
     * "ts" (ISO time it ended, so it began "ms_played" before), "ms_played", "master_metadata_track_name", "master_metadata_album_artist_name",
     * "master_metadata_album_album_name". A row with no track name is a podcast's or an audiobook's.
     */
    fun spotifyExtended(text: String): List<PastPlay> = rows(text).mapNotNull { row ->
        val title = row.text("master_metadata_track_name") ?: return@mapNotNull null
        val artist = row.text("master_metadata_album_artist_name") ?: return@mapNotNull null
        val played = row.number("ms_played") ?: return@mapNotNull null
        if (played < MIN_PLAY_MS) return@mapNotNull null
        val ended = row.text("ts")?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: return@mapNotNull null
        PastPlay(ImportedTrack(title, listOf(artist), row.text("master_metadata_album_album_name")), ended - played, played)
    }

    /** Spotify's year of account data (StreamingHistory_music_*.json): "endTime" ("2026-01-02 13:45", UTC), "artistName", "trackName", "msPlayed". */
    fun spotifyYear(text: String): List<PastPlay> = rows(text).mapNotNull { row ->
        val title = row.text("trackName") ?: return@mapNotNull null
        val artist = row.text("artistName") ?: return@mapNotNull null
        val played = row.number("msPlayed") ?: return@mapNotNull null
        if (played < MIN_PLAY_MS) return@mapNotNull null
        val ended = row.text("endTime")?.let { runCatching { LocalDateTime.parse(it, YEAR_TIME).toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull() }
            ?: return@mapNotNull null
        PastPlay(ImportedTrack(title, listOf(artist)), ended - played, played)
    }

    /**
     * One page of Last.fm's user.getRecentTracks, its "uts" the time a play began: the song playing now has no date and is
     * left out; [Page.next] is the next page's number. Anything that is not such a page is an empty last one.
     */
    fun lastFmPage(text: String): Page {
        val recent = (parse(text) as? JsonObject)?.get("recenttracks") as? JsonObject ?: return Page(emptyList(), null)
        val plays = (recent["track"] as? JsonArray).orEmpty().mapNotNull { element ->
            val row = element as? JsonObject ?: return@mapNotNull null
            val title = row.text("name") ?: return@mapNotNull null
            val artist = (row["artist"] as? JsonObject)?.text("#text") ?: (row["artist"] as? JsonObject)?.text("name") ?: return@mapNotNull null
            val at = (row["date"] as? JsonObject)?.text("uts")?.toLongOrNull() ?: return@mapNotNull null
            PastPlay(ImportedTrack(title, listOf(artist), (row["album"] as? JsonObject)?.text("#text")), at * 1000)
        }
        val attr = recent["@attr"] as? JsonObject
        val page = attr?.text("page")?.toLongOrNull()
        val pages = attr?.text("totalPages")?.toLongOrNull()
        return Page(plays, if (page != null && pages != null && page < pages) page + 1 else null)
    }

    /**
     * One page of ListenBrainz's /1/user/<name>/listens, its "listened_at" the time a play began: [Page.next] is the max_ts
     * that asks for the plays before these. A listen sent by [ownClient] (its "submission_client") is InterTune's own, in
     * the history already, and is left out. Anything that is not such a page is an empty last one.
     */
    fun listenBrainzPage(text: String, ownClient: String? = null): Page {
        val payload = (parse(text) as? JsonObject)?.get("payload") as? JsonObject ?: return Page(emptyList(), null)
        val listens = (payload["listens"] as? JsonArray).orEmpty()
        val plays = listens.mapNotNull { element ->
            val row = element as? JsonObject ?: return@mapNotNull null
            val meta = row["track_metadata"] as? JsonObject ?: return@mapNotNull null
            if (ownClient != null && (meta["additional_info"] as? JsonObject)?.text("submission_client") == ownClient) return@mapNotNull null
            val title = meta.text("track_name") ?: return@mapNotNull null
            val artist = meta.text("artist_name") ?: return@mapNotNull null
            val at = row.number("listened_at") ?: return@mapNotNull null
            val seconds = ((meta["additional_info"] as? JsonObject)?.number("duration_ms"))?.let { (it / 1000).toInt() }
            PastPlay(ImportedTrack(title, listOf(artist), meta.text("release_name"), seconds), at * 1000)
        }
        val oldest = listens.mapNotNull { (it as? JsonObject)?.number("listened_at") }.minOrNull()
        return Page(plays, if (listens.isEmpty()) null else oldest)
    }

    /**
     * The [limit] songs played most, the same song by any spelling of its title's case and spaces and its first artist
     * counted as one: what is matched on YouTube Music first, so a history of years costs hundreds of searches, not thousands.
     */
    fun mostPlayed(plays: List<PastPlay>, limit: Int): List<PlayedSong> =
        plays.groupBy { key(it.track) }.values
            .map { same -> PlayedSong(same.maxBy { it.startedAtMs }.track, same.size, same.maxOf { it.startedAtMs }) }
            .sortedWith(compareByDescending<PlayedSong> { it.plays }.thenByDescending { it.lastStartedAtMs })
            .take(limit.coerceAtLeast(0))

    /** What makes two plays one song: its title and first artist, whatever their case and spaces. */
    fun key(t: ImportedTrack) =
        t.title.lowercase().replace(SPACES, " ").trim() + "\u0000" + (t.artists.firstOrNull() ?: "").lowercase().replace(SPACES, " ").trim()

    private val SPACES = Regex("""\s+""")
    private val YEAR_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    private fun parse(text: String) = runCatching { json.parseToJsonElement(text) }.getOrNull()

    private fun rows(text: String): List<JsonObject> =
        runCatching { json.parseToJsonElement(text).jsonArray.mapNotNull { it as? JsonObject } }.getOrDefault(emptyList())

    private fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

    private fun JsonObject.number(name: String): Long? = (this[name] as? JsonPrimitive)?.let { it.longOrNull ?: it.contentOrNull?.toLongOrNull() }
}
