/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.listenbrainz

import com.dd3boh.listenbrainz.models.ErrorResponse
import com.dd3boh.listenbrainz.models.MadeForYou
import com.dd3boh.listenbrainz.models.PlaylistTrack
import com.dd3boh.listenbrainz.models.Recommended
import com.dd3boh.listenbrainz.models.RecommendedRecording
import com.dd3boh.listenbrainz.models.RecordingName
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.content.TextContent
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import java.io.IOException
import java.net.URLEncoder
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset

/**
 * What ListenBrainz makes for one of its users out of their listens, read so a player can show it:
 * the playlists it makes for them (Daily Jams, Weekly Jams, Weekly Exploration and the yearly ones),
 * and the recordings its own recommender picked for them, with their names.
 *
 * All of it is public on ListenBrainz ("Createdfor playlists are all public, so no Authorization
 * is needed for this call", and the same for the rest), so no token goes with any of it: the
 * account's name, in the address, is all that says whose it is.
 *
 * Every request takes its turn at the same [Gate] as the listens ([Gate.shared] by default), so the
 * app as a whole keeps to ListenBrainz's one request a second and to the windows it says are spent.
 * Failures are [ListenBrainzException]s, as the listens' are: none of them is worth more than
 * trying again later.
 *
 * Read from ListenBrainz's API documentation (listenbrainz.readthedocs.io, users/api: playlist,
 * recommendation, metadata) and from its answers, asked on 23 Nov 2026 (ListenBrainzRecommendationsTest).
 */
class ListenBrainzRecommendations(
    private val app: ListenBrainz.App,
    private val client: HttpClient = ListenBrainz.defaultClient(),
    root: String = ListenBrainz.ROOT,
    private val gate: Gate = Gate.shared,
) {
    private val root = root.trimEnd('/')

    /**
     * The playlists ListenBrainz shows [user] on its own recommendations page, newest first, without
     * their songs: GET /1/user/(user)/playlists/recommendations.
     */
    suspend fun playlists(user: String): Result<List<MadeForYou>> = attempt {
        RecommendationsJson.playlists(read("$root/1/user/${pathPart(user)}/playlists/recommendations") ?: "")
    }

    /** One playlist's songs, in its order: GET /1/playlist/(mbid). */
    suspend fun playlist(mbid: String): Result<List<PlaylistTrack>> = attempt {
        val id = mbid.lowercase().takeIf { RecommendationsJson.isMbid(it) }
            ?: throw ListenBrainzException.Refused(0, "Not a playlist's id")
        RecommendationsJson.tracks(read("$root/1/playlist/$id") ?: "")
    }

    /**
     * The first [count] recordings ListenBrainz's recommender picked for [user], best first:
     * GET /1/cf/recommendation/user/(user)/recording. Null when it has made none for them (204),
     * which is every account it has not yet learnt from.
     */
    suspend fun recordings(user: String, count: Int = 100): Result<Recommended?> = attempt {
        val n = count.coerceIn(1, MAX_ITEMS_PER_GET)
        read("$root/1/cf/recommendation/user/${pathPart(user)}/recording?count=$n")?.let(RecommendationsJson::recommended)
    }

    /**
     * The names of up to [MAX_ITEMS_PER_GET] recordings by their ids: POST /1/metadata/recording/,
     * with the artists and nothing else ("We encourage users to only fetch the data they plan to
     * consume"). A recording ListenBrainz does not know is not in the answer.
     */
    suspend fun names(mbids: List<String>): Result<Map<String, RecordingName>> = attempt {
        val ids = mbids.map { it.lowercase() }.filter { RecommendationsJson.isMbid(it) }.distinct()
        if (ids.isEmpty()) return@attempt emptyMap()
        if (ids.size > MAX_ITEMS_PER_GET) throw ListenBrainzException.Refused(0, "${ids.size} recordings in one request, where ListenBrainz takes $MAX_ITEMS_PER_GET")
        val body = """{"recording_mbids":[${ids.joinToString(",") { "\"$it\"" }}],"inc":"artist"}"""
        RecommendationsJson.names(read("$root/1/metadata/recording/", body) ?: "")
    }

    /** The answer's text, null for 204 (nothing there); any other answer that is not a success throws. */
    private suspend fun read(url: String, json: String? = null): String? {
        val response = gate.pass {
            if (json == null) client.get(url) { identify() }
            else client.post(url) {
                identify()
                setBody(TextContent(json, ContentType.Application.Json))
            }
        }
        if (response.status.value == 204) return null
        val text = response.bodyAsText()
        if (!response.status.isSuccess()) throw refusal(response, text)
        return text
    }

    private fun HttpRequestBuilder.identify() {
        header(HttpHeaders.UserAgent, app.userAgent)
        header(HttpHeaders.Accept, "application/json")
    }

    private fun refusal(response: HttpResponse, text: String): ListenBrainzException {
        val status = response.status.value
        val said = runCatching { ListenBrainz.json.decodeFromString(ErrorResponse.serializer(), text).error }.getOrNull()
            ?.takeIf { it.isNotBlank() }?.take(MESSAGE_LENGTH)
            ?: "HTTP $status"
        return when (status) {
            429 -> ListenBrainzException.RateLimited(Gate.holdAfter(response), said)
            // The question itself: asked again it gets the same answer.
            400 -> ListenBrainzException.Refused(status, said)
            // A user or a playlist it does not know (404), or a server in trouble: tried again later.
            else -> ListenBrainzException.Unavailable(status, said)
        }
    }

    private suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: ListenBrainzException) {
        Result.failure(e)
    } catch (e: IOException) {
        Result.failure(ListenBrainzException.Unreachable(describe(e), slow = ListenBrainz.answeredTooSlowly(e)))
    } catch (e: IllegalArgumentException) {
        // SerializationException is one: JSON that is not JSON, or not shaped as expected.
        Result.failure(ListenBrainzException.Unavailable(200, "ListenBrainz's answer could not be read"))
    } catch (e: Exception) {
        Result.failure(ListenBrainzException.Unavailable(0, describe(e)))
    }

    companion object {
        /** ListenBrainz's MAX_ITEMS_PER_GET. */
        const val MAX_ITEMS_PER_GET = 1000

        private const val MESSAGE_LENGTH = 300

        private fun describe(e: Throwable) = "${e::class.java.simpleName}: ${e.message ?: "no message"}".take(MESSAGE_LENGTH)

        /** A user's name as one part of an address: a name with a space or a slash stays one part. */
        internal fun pathPart(user: String): String {
            val name = user.trim()
            if (name.isEmpty()) throw ListenBrainzException.Refused(0, "No account name")
            return URLEncoder.encode(name, "UTF-8").replace("+", "%20")
        }
    }
}

/**
 * ListenBrainz's answers read into [MadeForYou], [PlaylistTrack], [Recommended] and [RecordingName].
 * By the JSON tree rather than by classes, so a field that comes back as null, or as one string
 * where a list was, loses that field and not the whole answer. An answer with nothing of the
 * expected shape throws [SerializationException], which the caller takes for no answer.
 */
internal object RecommendationsJson {
    private const val PLAYLIST_EXTENSION = "https://musicbrainz.org/doc/jspf#playlist"
    private const val TRACK_EXTENSION = "https://musicbrainz.org/doc/jspf#track"
    private val MBID = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

    fun isMbid(text: String) = MBID.matches(text)

    fun playlists(text: String): List<MadeForYou> {
        val list = (parse(text) as? JsonObject)?.get("playlists") as? JsonArray
            ?: throw SerializationException("No list of playlists")
        return list.mapNotNull { ((it as? JsonObject)?.get("playlist") as? JsonObject)?.let(::summaryOf) }
    }

    private fun summaryOf(p: JsonObject): MadeForYou? {
        val mbid = mbidIn(p.string("identifier")) ?: return null
        val title = p.string("title")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val more = ((p["extension"] as? JsonObject)?.get(PLAYLIST_EXTENSION) as? JsonObject)?.get("additional_metadata") as? JsonObject
        val kind = (more?.get("algorithm_metadata") as? JsonObject)?.string("source_patch")?.trim()?.takeIf { it.isNotEmpty() }
        return MadeForYou(mbid, title, kind, instant(p.string("date")), instant(more?.string("expires_at")))
    }

    fun tracks(text: String): List<PlaylistTrack> {
        val playlist = (parse(text) as? JsonObject)?.get("playlist") as? JsonObject
            ?: throw SerializationException("No playlist")
        return (playlist["track"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(::trackOf) }
    }

    private fun trackOf(t: JsonObject): PlaylistTrack? {
        val title = t.string("title")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val more = ((t["extension"] as? JsonObject)?.get(TRACK_EXTENSION) as? JsonObject)?.get("additional_metadata") as? JsonObject
        val listed = (more?.get("artists") as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonObject)?.string("artist_credit_name")?.trim()?.takeIf { name -> name.isNotEmpty() } }
        val artists = listed.ifEmpty { listOfNotNull(t.string("creator")?.trim()?.takeIf { it.isNotEmpty() }) }
        if (artists.isEmpty()) return null
        // A list of addresses in the answers seen; a single one is the older shape of the same field.
        val addresses = when (val id = t["identifier"]) {
            is JsonArray -> id.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            is JsonPrimitive -> listOfNotNull(id.contentOrNull)
            else -> emptyList()
        }
        val mbid = addresses.firstNotNullOfOrNull { if ("/recording/" in it) mbidIn(it) else null }
        return PlaylistTrack(mbid, title, artists, t.string("album")?.trim()?.takeIf { it.isNotEmpty() }, t.long("duration")?.takeIf { it > 0 })
    }

    fun recommended(text: String): Recommended {
        val payload = (parse(text) as? JsonObject)?.get("payload") as? JsonObject
            ?: throw SerializationException("No payload")
        val rows = payload["mbids"] as? JsonArray ?: throw SerializationException("No recordings")
        val recordings = rows.mapNotNull { row ->
            val o = row as? JsonObject ?: return@mapNotNull null
            val mbid = o.string("recording_mbid")?.lowercase()?.takeIf { isMbid(it) } ?: return@mapNotNull null
            RecommendedRecording(mbid, o.double("score") ?: 0.0, o.string("latest_listened_at")?.takeIf { it.isNotBlank() })
        }
        return Recommended(payload.long("last_updated") ?: 0L, payload.long("total_mbid_count")?.toInt() ?: recordings.size, recordings)
    }

    fun names(text: String): Map<String, RecordingName> {
        val all = parse(text) as? JsonObject ?: throw SerializationException("Not recordings by id")
        return all.entries.mapNotNull { (id, value) ->
            val mbid = id.lowercase().takeIf { isMbid(it) } ?: return@mapNotNull null
            val o = value as? JsonObject ?: return@mapNotNull null
            val recording = o["recording"] as? JsonObject ?: return@mapNotNull null
            val title = recording.string("name")?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val artist = o["artist"] as? JsonObject
            val listed = (artist?.get("artists") as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonObject)?.string("name")?.trim()?.takeIf { name -> name.isNotEmpty() } }
            val artists = listed.ifEmpty { listOfNotNull(artist?.string("name")?.trim()?.takeIf { it.isNotEmpty() }) }
            if (artists.isEmpty()) return@mapNotNull null
            mbid to RecordingName(mbid, title, artists, recording.long("length")?.takeIf { it > 0 })
        }.toMap()
    }

    /**
     * A time as ListenBrainz writes it, in milliseconds since the epoch: with its offset
     * ("2026-11-22T23:02:57.778110+00:00", a playlist's date) or without, which is UTC
     * ("2026-12-06T23:02:51.268054", when a Daily Jams goes). Null for anything else.
     */
    fun instant(text: String?): Long? {
        val t = text?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { OffsetDateTime.parse(t).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { LocalDateTime.parse(t).toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull()
    }

    private fun parse(text: String): JsonElement = ListenBrainz.json.parseToJsonElement(text)

    private fun mbidIn(text: String?): String? = text?.lowercase()?.let { MBID.find(it)?.value }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.long(key: String): Long? =
        (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.let { it.longOrNull ?: it.doubleOrNull?.toLong() }

    private fun JsonObject.double(key: String): Double? = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
}
