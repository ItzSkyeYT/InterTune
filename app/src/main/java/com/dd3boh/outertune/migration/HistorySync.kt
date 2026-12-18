/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.migration

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.edit
import com.dd3boh.outertune.constants.ListenBrainzPlaysSinceKey
import com.dd3boh.outertune.constants.ListenBrainzUserKey
import com.dd3boh.outertune.db.MusicDatabase
import com.dd3boh.outertune.db.entities.Event
import com.dd3boh.outertune.listenbrainz.ListenBrainzSender
import com.dd3boh.outertune.models.toMediaMetadata
import com.dd3boh.outertune.utils.dataStore
import com.dd3boh.outertune.utils.get
import com.zionhuang.innertube.models.SongItem
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Brings a person's ListenBrainz plays into InterTune's history: Bring my plays into InterTune, under the connected account
 * (his rule of 16 Dec 2026, a switch that keeps bringing new plays in; a Last.fm history comes through ListenBrainz, since
 * every Last.fm read needs Pro for the key). A run reads the plays since the last one page by page (HistoryPages), leaves
 * out InterTune's own (its listens, and its plays found again by title: HistoryEvents), finds the most played on YouTube
 * Music, sure matches only (ImportMatcher), each looked up once and kept in [CACHE_FILE], and writes each play once.
 */
class HistorySync(
    private val context: Context,
    private val database: MusicDatabase,
    private val sender: ListenBrainzSender,
) {
    /** What a run did: plays written, songs they are of, and songs not found on YouTube Music (looked up this run or before). */
    data class Done(val plays: Int, val songs: Int, val notFound: Int)

    /** One run, from where the last stopped. Null with no account; a failure of ListenBrainz's ends it with what it had. */
    suspend fun run(now: Long = System.currentTimeMillis()): Done? {
        val user = context.dataStore.get(ListenBrainzUserKey, "").takeIf { it.isNotBlank() } ?: return null
        val since = context.dataStore.get(ListenBrainzPlaysSinceKey, 0L)
        val gathered = HistoryPages.gather(first = null, sinceMs = since, most = if (since == 0L) FIRST_MOST else MOST) { maxTs ->
            sender.client.listens(user, maxTs).getOrNull()?.let { PastPlays.listenBrainzPage(it, ownClient = ListenBrainzSender.CLIENT_NAME) }
        }
        if (gathered.plays.isEmpty()) return Done(0, 0, 0)

        val cache = MatchCache(File(context.filesDir, CACHE_FILE))
        val matcher = ImportMatcher(search = ImportSearch::songs, answered = ImportSearch::answered)
        val matched = HashMap<String, MatchedSong>()
        val items = HashMap<String, SongItem>()
        var notFound = 0
        for (song in PastPlays.mostPlayed(gathered.plays, MAX_SONGS)) {
            val key = PastPlays.key(song.track)
            if (cache.has(key)) {
                cache.get(key)?.let { matched[key] = it } ?: notFound++
                continue
            }
            val outcome = try {
                matcher.resolve(song.track)
            } catch (e: SearchRefused) {
                break            // YouTube asks to slow down: the next run goes on from the cache
            } catch (e: SearchUnavailable) {
                break
            }
            val item = (outcome as? Outcome.Matched)?.best?.candidate
            val found = item?.let { MatchedSong(it.id, it.duration?.takeIf { d -> d > 0 }?.let { d -> d * 1000L }) }
            cache.put(key, found)
            if (found == null) notFound++ else {
                matched[key] = found
                items[found.id] = item
            }
        }
        cache.save()

        // What the history holds from a day before the oldest play on: by song, and by title and first artist.
        val zone = ZoneId.systemDefault()
        val from = LocalDateTime.ofInstant(Instant.ofEpochMilli(gathered.plays.first().startedAtMs - DAY_MS), zone)
        val here = database.playsSince(from)
        val already = here.groupBy({ it.songId }) { it.timestamp.atZone(zone).toInstant().toEpochMilli() }
        val own = here.groupBy({ PastPlays.key(ImportedTrack(it.title, listOfNotNull(it.artist))) }) { it.timestamp.atZone(zone).toInstant().toEpochMilli() }
        val plays = HistoryEvents.toWrite(gathered.plays, matched, already, now, own)

        database.transactionNow {
            plays.map { it.songId }.distinct().forEach { id -> items[id]?.let { insert(it.toMediaMetadata()) } }
            // Into the active profile's history (Unreleased.PROFILES), which `here` above was read from.
            val profileId = activeProfileId()
            plays.forEach { insert(Event(songId = it.songId, timestamp = LocalDateTime.ofInstant(Instant.ofEpochMilli(it.endedAtMs), zone), playTime = it.playTimeMs, profileId = profileId)) }
        }
        gathered.newestStartMs?.let { newest -> context.dataStore.edit { it[ListenBrainzPlaysSinceKey] = maxOf(since, newest) } }
        Log.i(TAG, "brought in ${plays.size} plays of ${plays.map { it.songId }.distinct().size} songs; not found: $notFound")
        return Done(plays.size, plays.map { it.songId }.distinct().size, notFound)
    }

    /** Songs looked up before, by PastPlays.key: found, with the id and length, or not found (null). */
    private class MatchCache(private val file: File) {
        private val kept: JSONObject = runCatching { JSONObject(file.readText()) }.getOrDefault(JSONObject())

        fun has(key: String) = kept.has(key)

        fun get(key: String): MatchedSong? = kept.optJSONObject(key)?.let { o ->
            o.optString("id").takeIf { it.isNotEmpty() }?.let { MatchedSong(it, o.optLong("ms").takeIf { ms -> ms > 0 }) }
        }

        fun put(key: String, song: MatchedSong?) {
            kept.put(key, if (song == null) JSONObject.NULL else JSONObject().put("id", song.id).put("ms", song.lengthMs ?: 0L))
        }

        fun save() = runCatching { file.writeText(kept.toString()) }
    }

    companion object {
        private const val TAG = "HistorySync"
        const val CACHE_FILE = "history-matches.json"

        /** The first run reads this many plays at most, the newest; later runs this many since the last. */
        const val FIRST_MOST = 10_000
        const val MOST = 5_000

        /** Songs looked up a run at most, the most played first: about one search a second. */
        const val MAX_SONGS = 300

        private const val DAY_MS = 24 * 60 * 60 * 1000L
    }
}
