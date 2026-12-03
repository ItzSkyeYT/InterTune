/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.listenbrainz

import android.content.Context
import android.net.ConnectivityManager
import android.util.Log
import com.dd3boh.listenbrainz.ListenBrainz
import com.dd3boh.listenbrainz.ListenBrainzRecommendations
import com.dd3boh.listenbrainz.models.MadeForYou
import com.dd3boh.listenbrainz.models.PlaylistTrack
import com.dd3boh.listenbrainz.models.Recommended
import com.dd3boh.listenbrainz.models.RecordingName
import com.dd3boh.outertune.BuildConfig
import com.dd3boh.outertune.constants.Links
import com.dd3boh.outertune.constants.ListenBrainzTokenKey
import com.dd3boh.outertune.constants.ListenBrainzUserKey
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.db.MusicDatabase
import com.dd3boh.outertune.migration.ImportMatcher
import com.dd3boh.outertune.migration.ImportSearch
import com.dd3boh.outertune.migration.ImportedTrack
import com.dd3boh.outertune.migration.Outcome
import com.dd3boh.outertune.migration.SearchRefused
import com.dd3boh.outertune.migration.SearchUnavailable
import com.dd3boh.outertune.migration.normalise
import com.dd3boh.outertune.models.toMediaMetadata
import com.dd3boh.outertune.playback.BatteryUse
import com.dd3boh.outertune.playback.batteryModeNow
import com.dd3boh.outertune.utils.Throttle
import com.dd3boh.outertune.utils.dataStore
import com.dd3boh.outertune.utils.get
import com.zionhuang.innertube.models.Album
import com.zionhuang.innertube.models.Artist
import com.zionhuang.innertube.models.SongItem
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** One playlist ListenBrainz made for the listener, ready to play: its songs found on YouTube Music, in its order. */
data class RecsPlaylist(
    val mbid: String,
    /** ListenBrainz's own name for it, without whom it is for: "Daily Jams", "Top Discoveries of 2025". */
    val name: String,
    val songs: List<SongItem>,
    /** Its songs with no confident match on YouTube Music: left out, and said on the card. */
    val missing: Int,
)

/**
 * ListenBrainz's own picks for the account connected to it (Unreleased.LB_RECS): the playlists it makes for the
 * listener, for Home's From ListenBrainz shelf, and the recordings its recommender picked that they never listened
 * to, for the end of Discover something new.
 *
 * What goes out, and when. Only while an account is connected, and nothing at all once it is disconnected: the kept
 * file goes then too. To ListenBrainz, read through its public pages (ListenBrainzRecommendations), the account's
 * name and nothing else: no token, no listen, nothing about the phone. At most every [LbRecs.LIST_EVERY_MS] the list
 * of its playlists (one request), once each new playlist's songs (one request each), and at most once a day the
 * recordings it recommends with the names of those not seen before (two requests); each request takes its turn at
 * the gate the listens use, one a second for the whole app. To YouTube Music, each song not looked for before, as the
 * import searches (ImportSearch: signed out, one search every 0.4 s, none while YouTube is turning the app away),
 * at most [LbRecs.LOOKUPS_PER_RUN] a run; a song is looked for once, remembered by its MusicBrainz id for as long as
 * a playlist or the picks hold it and a month after. With Battery use on Saver, nothing goes on a metered network.
 *
 * Asked as Home loads ([refresh]): whatever is due goes, in the background, one run at a time. What it finds is kept
 * in the app's files that are not backed up, so Home shows it again at once after a restart.
 *
 * What a new ListenBrainz account sees: nothing, the shelf hidden and Discover as before. ListenBrainz makes
 * recommendations from the listens of its last 180 days when it trains its recommender, the weekly playlists on
 * Monday mornings from them, and Daily Jams every morning only for those who follow its troi-bot account
 * (listenbrainz.readthedocs.io, general/data-update-intervals). On 23 Nov 2026 its own status said the weekly
 * playlists were last made 91 days before (late August), and the recommendations of the account looked at were from
 * 25 Aug; only Daily Jams were fresh.
 */
@Singleton
class ListenBrainzRecs @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
) {
    private val reader by lazy {
        ListenBrainzRecommendations(ListenBrainz.App(ListenBrainzSender.CLIENT_NAME, BuildConfig.VERSION_NAME, Links.REPO))
    }
    private val file get() = File(context.noBackupFilesDir, FILE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = Mutex()
    @Volatile private var kept: RecsState? = null
    @Volatile private var failedAt = 0L
    /** Picks already put in the song table by this process. */
    private val stored: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private val _shelf = MutableStateFlow<List<RecsPlaylist>>(emptyList())

    /** The From ListenBrainz shelf: each playlist once all its songs were looked for and one at least was found. */
    val shelf: StateFlow<List<RecsPlaylist>> = _shelf.asStateFlow()

    private val _picks = MutableStateFlow<List<String>>(emptyList())

    /** The songs it recommends that the listener never played there, best first, by their id in the song table. */
    val picks: StateFlow<List<String>> = _picks.asStateFlow()

    init {
        // Connecting brings it at once; disconnecting, or another account, forgets what was kept.
        if (Unreleased.LB_RECS) scope.launch {
            context.dataStore.data
                .map { debugAccount() ?: connectedOf(it[ListenBrainzTokenKey], it[ListenBrainzUserKey]) }
                .distinctUntilChanged()
                .collect { user -> if (user == null) forget() else refresh() }
        }
    }

    /** Brings what is kept up to date in the background, where anything is due. Nothing without the flag or an account. */
    fun refresh() {
        if (!Unreleased.LB_RECS) return
        scope.launch {
            if (!running.tryLock()) return@launch
            try {
                run(System.currentTimeMillis())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Disconnected) {
                forget()
            } catch (e: Exception) {
                Log.w(TAG, "ListenBrainz picks: stopped, ${e.javaClass.simpleName}")
            } finally {
                running.unlock()
            }
        }
    }

    private suspend fun run(now: Long) {
        val user = connectedUser() ?: return forget()
        var state = (kept ?: read())?.takeIf { it.user == user } ?: RecsState(user)
        publish(state, user)
        // As the library's sync: on Saver, nothing that nobody asked for goes over a metered network.
        if (!BatteryUse.syncAllowed(context.batteryModeNow(), metered())) return
        if (now - failedAt >= LbRecs.COOLDOWN_MS) state = askListenBrainz(state, user, now)
        save(state, user)
        publish(state, user)
        state = lookUp(state, user)
        state = LbRecs.pruned(state, System.currentTimeMillis())
        save(state, user)
        publish(state, user)
    }

    /** Whatever is due from ListenBrainz. A failure keeps what came before it and waits [LbRecs.COOLDOWN_MS]. */
    private suspend fun askListenBrainz(start: RecsState, user: String, now: Long): RecsState {
        var state = start
        if (LbRecs.due(state.listedAt, LbRecs.LIST_EVERY_MS, now)) {
            val made = reader.playlists(user).getOrElse { return failed(state, "its playlists", it) }
            state = LbRecs.listed(state, LbRecs.chosen(made, now), now)
        }
        for (playlist in state.playlists.filter { it.tracks == null }) {
            ensure(user)
            val tracks = reader.playlist(playlist.mbid).getOrElse { return failed(state, "a playlist", it) }
            state = LbRecs.withTracks(state, playlist.mbid, tracks, now)
        }
        if (LbRecs.due(state.askedAt, LbRecs.PICKS_EVERY_MS, now)) {
            ensure(user)
            val recommended = reader.recordings(user, LbRecs.PICKS_ASKED).getOrElse { return failed(state, "its recommendations", it) }
            val wanted = LbRecs.neverHeard(recommended)
            val unnamed = wanted.filter { it !in state.songs }
            val names = if (unnamed.isEmpty()) emptyMap<String, RecordingName>() else {
                ensure(user)
                reader.names(unnamed).getOrElse { return failed(state, "their names", it) }
            }
            state = LbRecs.picked(state, recommended, wanted, names, now)
        }
        return state
    }

    private fun failed(state: RecsState, what: String, e: Throwable): RecsState {
        failedAt = System.currentTimeMillis()
        Log.i(TAG, "ListenBrainz picks: $what not read, ${ListenBrainzSender.said(e)}")
        return state
    }

    /** The songs not looked for yet, found on YouTube Music the import's way: only a confident match counts. */
    private suspend fun lookUp(start: RecsState, user: String): RecsState {
        val waiting = LbRecs.waiting(start)
        if (waiting.isEmpty()) return start
        var state = start
        val matcher = ImportMatcher(search = ImportSearch::songs, backingOff = { Throttle.isBlocked }, answered = ImportSearch::answered)
        var looked = 0
        for (id in waiting.take(LbRecs.LOOKUPS_PER_RUN)) {
            val song = state.songs[id] ?: continue
            val outcome = try {
                matcher.resolve(LbRecs.wanted(song))
            } catch (e: SearchRefused) {
                Log.i(TAG, "ListenBrainz picks: YouTube is turning searches away, $looked looked for")
                break
            } catch (e: SearchUnavailable) {
                Log.i(TAG, "ListenBrainz picks: searches failing, $looked looked for")
                break
            }
            ensure(user)
            state = LbRecs.looked(state, id, LbRecs.foundIn(outcome), System.currentTimeMillis())
            if (++looked % SAVE_EVERY == 0) {
                save(state, user)
                publish(state, user)
            }
        }
        Log.d(TAG, "ListenBrainz picks: $looked looked for on YouTube Music, ${waiting.size - looked} still waiting")
        return state
    }

    /** What is kept, onto Home: the shelf, and the picks in the song table for Discover to read. */
    private fun publish(state: RecsState, user: String) {
        if (connectedUser() != user) return
        kept = state
        _shelf.value = LbRecs.shelf(state)
        val picks = LbRecs.picks(state)
        val fresh = picks.filter { it.id !in stored }
        if (fresh.isNotEmpty()) runCatching {
            // As the import's matches: search results, so most were never in the song table.
            database.transactionNow { fresh.forEach { insert(it.toMediaMetadata()) } }
            fresh.forEach { stored += it.id }
        }.onFailure { Log.w(TAG, "ListenBrainz picks: not stored", it) }
        _picks.value = picks.map { it.id }.filter { it in stored }
    }

    private fun save(state: RecsState, user: String) {
        ensure(user)
        runCatching { LbRecsStore.write(file, state) }.onFailure { Log.w(TAG, "ListenBrainz picks: not saved", it) }
    }

    private fun read(): RecsState? =
        runCatching { LbRecsStore.read(file) }.onFailure { Log.w(TAG, "ListenBrainz picks: what was kept could not be read", it) }.getOrNull()

    /** Disconnected, or another account: nothing kept, nothing shown. */
    private fun forget() {
        kept = null
        stored.clear()
        _shelf.value = emptyList()
        _picks.value = emptyList()
        file.delete()
    }

    private fun connectedUser(): String? =
        debugAccount() ?: connectedOf(context.dataStore[ListenBrainzTokenKey], context.dataStore[ListenBrainzUserKey])

    /**
     * In the debug app only, a public account read in place of the connected one, so the shelf and the picks can be
     * seen on a phone whose account ListenBrainz has made nothing for yet: the account's name in
     * files/[DEBUG_ACCOUNT] (adb shell run-as dev.skye.intertune.debug sh -c 'echo NAME > files/listenbrainz_recs_as.txt',
     * then the app opened again). Deleting the file goes back to the connected account.
     */
    private fun debugAccount(): String? = if (!BuildConfig.DEBUG) null else runCatching {
        File(context.filesDir, DEBUG_ACCOUNT).takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    /** Stops a run whose account is no longer the one connected. */
    private fun ensure(user: String) {
        if (connectedUser() != user) throw Disconnected()
    }

    private class Disconnected : Exception()

    /** Whether the network in use costs the listener data; taken as yes when it cannot be told, as SyncUtils does. */
    private fun metered(): Boolean = runCatching {
        context.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered
    }.getOrDefault(true)

    companion object {
        private const val TAG = "ListenBrainz"

        /** In the app's files that are not backed up: all of it can be asked for again. */
        const val FILE = "listenbrainz_recs.json"

        /** The debug app's stand-in account, see [debugAccount]. */
        private const val DEBUG_ACCOUNT = "listenbrainz_recs_as.txt"

        /** Kept and shown again after this many songs looked for, so a long first run shows its playlists as they fill. */
        private const val SAVE_EVERY = 10

        /** The connected account's name: a token and a name both kept, as ListenBrainzSender keeps them on connecting. */
        internal fun connectedOf(token: String?, user: String?): String? =
            user?.trim()?.takeIf { it.isNotEmpty() && !token.isNullOrBlank() }
    }
}

/** What is kept between runs: whose it is, the playlists chosen, the picks, and every song named so far. */
internal data class RecsState(
    val user: String,
    /** When the list of playlists was last read, 0 never. */
    val listedAt: Long = 0L,
    val playlists: List<KeptPlaylist> = emptyList(),
    /** When the recommended recordings were last asked for, 0 never. */
    val askedAt: Long = 0L,
    /** ListenBrainz's own time for the picks kept, in seconds; 0 when it had made none. */
    val madeAt: Long = 0L,
    /** The never-heard recordings picked, best first, as keys of [songs]. */
    val picks: List<String> = emptyList(),
    /** Every song named so far, by its MusicBrainz id ([LbRecs.songIdOf]). */
    val songs: Map<String, KeptSong> = emptyMap(),
)

internal data class KeptPlaylist(
    val mbid: String,
    val title: String,
    val kind: String?,
    val createdAt: Long?,
    val expiresAt: Long?,
    /** Its songs as keys of [RecsState.songs], in its order; null until they were read. */
    val tracks: List<String>?,
)

internal data class KeptSong(
    val title: String,
    val artists: List<String>,
    val durationMs: Long?,
    /** What the search found; null when nothing confident was, or while it waits ([lookedAt] says which). */
    val found: SongItem?,
    /** When it was looked for on YouTube Music; null while it waits. */
    val lookedAt: Long?,
    /** When a playlist or the picks last held it. */
    val heldAt: Long,
)

/** The parts of [ListenBrainzRecs] that need no network, no database and no Android, apart so they can be tested. */
internal object LbRecs {
    private const val MINUTE = 60_000L
    private const val HOUR = 60 * MINUTE
    private const val DAY = 24 * HOUR

    /** The list of playlists, read again at most this often: Daily Jams come once a day, the weekly ones on Mondays. */
    const val LIST_EVERY_MS = 6 * HOUR

    /** The recommended recordings, asked again at most once a day; ListenBrainz makes them again far less often. */
    const val PICKS_EVERY_MS = DAY

    /** After a request to ListenBrainz failed, nothing more is asked of it for this long. */
    const val COOLDOWN_MS = 30 * MINUTE

    /** A song no playlist and no pick has held for this long is let go, its search with it. */
    const val HELD_MS = 30 * DAY

    /** Recommendations asked for: a fifth to a third of them are songs never listened to (23 Nov 2026: 3 of 60, 275 of 1000). */
    const val PICKS_ASKED = 200

    /** Never-heard picks kept for Discover, best first: enough for a few weeks of its rows. */
    const val PICKS_KEPT = 40

    /** Songs read of one playlist at most. ListenBrainz's have 50. */
    const val TRACKS_MOST = 100

    /** Songs looked for on YouTube Music in one run at most, about 25 s at the import's pace: the rest go next time. */
    const val LOOKUPS_PER_RUN = 60

    /** The Discover row's length, as HomeViewModel takes it. */
    const val DISCOVER_SIZE = 20

    /** ListenBrainz's cards in a Discover row the engine fills: the last column of four. */
    const val DISCOVER_SHARE = 4

    /** The kinds that come back, in the shelf's order: today's first, then the week's. */
    val REGULAR = listOf("daily-jams", "weekly-exploration", "weekly-jams")

    /** The yearly ones, "top-missed-recordings-of-2025" and "top-discoveries-of-2025". */
    private val YEARLY = Regex("^top-(missed-recordings|discoveries)-of-(\\d{4})$")

    fun due(lastAt: Long, every: Long, now: Long): Boolean = lastAt <= 0L || now - lastAt >= every || now < lastAt

    /**
     * The shelf's playlists out of all ListenBrainz shows the listener: the newest of each kind that comes back
     * ([REGULAR], in that order), then the newest year's Top Missed Recordings and Top Discoveries. One past the time
     * ListenBrainz gives it to go is left out: when its weekly ones stopped being made in late August 2026, a Weekly
     * Jams of three months before would have stood on the shelf as this week's.
     */
    fun chosen(all: List<MadeForYou>, now: Long): List<MadeForYou> {
        val current = all.filter { p -> p.expiresAt.let { it == null || it > now } }
        val regular = REGULAR.mapNotNull { kind -> current.filter { it.kind == kind }.maxByOrNull { it.createdAt ?: 0L } }
        val years = current.mapNotNull { p -> p.kind?.let { YEARLY.matchEntire(it) }?.let { it.groupValues[2].toInt() to p } }
        val newest = years.maxOfOrNull { it.first } ?: return regular
        val yearly = years.filter { it.first == newest }.map { it.second }.distinctBy { it.kind }
            .sortedBy { if (it.kind!!.startsWith("top-missed")) 0 else 1 }
        return regular + yearly
    }

    /** ListenBrainz's title without whom and when: "Daily Jams for someone, 2026-11-23 Mon" is "Daily Jams". */
    fun shortName(title: String): String = title.substringBefore(" for ").trim().ifEmpty { title.trim() }

    /** A song's key: its MusicBrainz recording id, or its names where a playlist gives none. */
    fun songIdOf(track: PlaylistTrack): String =
        track.mbid ?: ("~" + normalise(track.title) + "|" + track.artists.joinToString(" ") { normalise(it) })

    /** A new list of playlists: one kept already keeps its songs, a new one waits for them. */
    fun listed(state: RecsState, chosen: List<MadeForYou>, now: Long): RecsState {
        val before = state.playlists.associateBy { it.mbid }
        return state.copy(
            listedAt = now,
            playlists = chosen.map { KeptPlaylist(it.mbid, it.title, it.kind, it.createdAt, it.expiresAt, before[it.mbid]?.tracks) },
        )
    }

    /** A playlist's songs, read: each song named once, so one met before is not looked for again. */
    fun withTracks(state: RecsState, mbid: String, tracks: List<PlaylistTrack>, now: Long): RecsState {
        val songs = state.songs.toMutableMap()
        val ids = tracks.take(TRACKS_MOST).map { track ->
            songIdOf(track).also { id ->
                if (id !in songs) songs[id] = KeptSong(track.title, track.artists, track.durationMs, found = null, lookedAt = null, heldAt = now)
            }
        }.distinct()
        return state.copy(songs = songs, playlists = state.playlists.map { if (it.mbid == mbid) it.copy(tracks = ids) else it })
    }

    /** The recommended recordings never listened to on ListenBrainz, best first, at most [PICKS_KEPT]. */
    fun neverHeard(recommended: Recommended?): List<String> =
        recommended?.recordings.orEmpty().filter { it.lastListened == null }.map { it.mbid }.distinct().take(PICKS_KEPT)

    /** The picks, asked: those with names kept, in order; none when ListenBrainz has made none ([recommended] null). */
    fun picked(state: RecsState, recommended: Recommended?, wanted: List<String>, names: Map<String, RecordingName>, now: Long): RecsState {
        val songs = state.songs.toMutableMap()
        for ((id, name) in names) if (id !in songs) songs[id] = KeptSong(name.title, name.artists, name.durationMs, found = null, lookedAt = null, heldAt = now)
        return state.copy(askedAt = now, madeAt = recommended?.madeAt ?: 0L, picks = wanted.filter { it in songs }, songs = songs)
    }

    /** The search the import makes for a song: its title, its artists, and its length to tell versions apart. */
    fun wanted(song: KeptSong) = ImportedTrack(
        title = song.title,
        artists = song.artists,
        durationSeconds = song.durationMs?.let { ((it + 500) / 1000).toInt() },
    )

    /** Only what the import would have taken without asking: a confident match. A song it would ask about is not found. */
    fun foundIn(outcome: Outcome): SongItem? = (outcome as? Outcome.Matched)?.best?.candidate

    fun looked(state: RecsState, id: String, found: SongItem?, now: Long): RecsState {
        val song = state.songs[id] ?: return state
        return state.copy(songs = state.songs + (id to song.copy(found = found, lookedAt = now)))
    }

    /** What is still to be looked for, in the order it is wanted: the shelf's playlists in theirs, then the picks. */
    fun waiting(state: RecsState): List<String> =
        (state.playlists.flatMap { it.tracks.orEmpty() } + state.picks).distinct().filter { state.songs[it]?.let { s -> s.lookedAt == null } == true }

    fun shelf(state: RecsState): List<RecsPlaylist> = state.playlists.mapNotNull { playlist ->
        val ids = playlist.tracks ?: return@mapNotNull null
        val songs = ids.mapNotNull { state.songs[it] }
        // Shown once every song has its answer: a card that grew while it was looked at would say less than it has.
        if (songs.size < ids.size || songs.any { it.lookedAt == null }) return@mapNotNull null
        val found = songs.mapNotNull { it.found }.distinctBy { it.id }
        if (found.isEmpty()) return@mapNotNull null
        RecsPlaylist(playlist.mbid, shortName(playlist.title), found, missing = songs.count { it.found == null })
    }

    /** The picks found on YouTube Music, best first. */
    fun picks(state: RecsState): List<SongItem> = state.picks.mapNotNull { state.songs[it]?.found }.distinctBy { it.id }

    /** Songs nothing holds now and nothing held for [HELD_MS] let go; the ones held now marked so. */
    fun pruned(state: RecsState, now: Long): RecsState {
        val held = (state.playlists.flatMap { it.tracks.orEmpty() } + state.picks).toSet()
        val songs = state.songs.mapNotNull { (id, song) ->
            when {
                id in held -> id to song.copy(heldAt = now)
                now - song.heldAt < HELD_MS -> id to song
                else -> null
            }
        }.toMap()
        return state.copy(songs = songs)
    }

    /**
     * The Discover row with ListenBrainz's picks after the engine's own, which come from the listener's own listening
     * and keep the first places: in a row the engine fills, ListenBrainz has the last [share] (a column of four); in
     * one it fills less, ListenBrainz fills the rest. Alone it needs a full column to show at all, as the engine needs
     * its minimum.
     */
    fun <T> intoDiscover(engine: List<T>, listenBrainz: List<T>, size: Int = DISCOVER_SIZE, share: Int = DISCOVER_SHARE): List<T> {
        if (listenBrainz.isEmpty()) return engine.take(size)
        if (engine.isEmpty() && listenBrainz.size < share) return emptyList()
        val theirs = listenBrainz.take(maxOf(share, size - engine.size))
        return engine.take(size - theirs.size) + theirs
    }
}

/**
 * [RecsState] as a file: written whole beside it and renamed into place, as the outbox is, so a phone that dies
 * mid-write leaves the last one. By the JSON tree, as ImportStore writes its own: this module has no serialization
 * plugin. A file of another version, or one that cannot be read, is no file: it is all asked for again.
 */
internal object LbRecsStore {
    private const val VERSION = 1
    private const val TEMPORARY = ".new"
    private val json = Json { ignoreUnknownKeys = true }

    fun write(file: File, state: RecsState) {
        file.parentFile?.mkdirs()
        val beside = File(file.path + TEMPORARY)
        try {
            FileOutputStream(beside).use { out ->
                out.write(encode(state).toByteArray(Charsets.UTF_8))
                out.flush()
                runCatching { out.fd.sync() }
            }
            if (!beside.renameTo(file)) throw IOException("Could not put ${file.name} in place")
        } catch (e: Exception) {
            beside.delete()
            throw e
        }
    }

    fun read(file: File): RecsState? = if (!file.isFile) null else decode(file.readText(Charsets.UTF_8))

    fun encode(state: RecsState): String = buildJsonObject {
        put("version", VERSION)
        put("user", state.user)
        put("listedAt", state.listedAt)
        put("askedAt", state.askedAt)
        put("madeAt", state.madeAt)
        put("playlists", JsonArray(state.playlists.map { p ->
            buildJsonObject {
                put("mbid", p.mbid)
                put("title", p.title)
                p.kind?.let { put("kind", it) }
                p.createdAt?.let { put("createdAt", it) }
                p.expiresAt?.let { put("expiresAt", it) }
                p.tracks?.let { tracks -> put("tracks", JsonArray(tracks.map { JsonPrimitive(it) })) }
            }
        }))
        put("picks", JsonArray(state.picks.map { JsonPrimitive(it) }))
        put("songs", buildJsonObject {
            for ((id, song) in state.songs) put(id, buildJsonObject {
                put("title", song.title)
                put("artists", JsonArray(song.artists.map { JsonPrimitive(it) }))
                song.durationMs?.let { put("durationMs", it) }
                song.found?.let { put("found", songJson(it)) }
                song.lookedAt?.let { put("lookedAt", it) }
                put("heldAt", song.heldAt)
            })
        })
    }.toString()

    fun decode(text: String): RecsState? = runCatching {
        val o = json.parseToJsonElement(text) as JsonObject
        if (o.long("version") != VERSION.toLong()) return null
        RecsState(
            user = o.string("user") ?: return null,
            listedAt = o.long("listedAt") ?: 0L,
            askedAt = o.long("askedAt") ?: 0L,
            madeAt = o.long("madeAt") ?: 0L,
            playlists = (o["playlists"] as JsonArray).map { e ->
                val p = e as JsonObject
                KeptPlaylist(
                    mbid = p.string("mbid") ?: throw IOException("A playlist with no id"),
                    title = p.string("title") ?: throw IOException("A playlist with no title"),
                    kind = p.string("kind"),
                    createdAt = p.long("createdAt"),
                    expiresAt = p.long("expiresAt"),
                    tracks = (p["tracks"] as? JsonArray)?.map { (it as JsonPrimitive).content },
                )
            },
            picks = (o["picks"] as JsonArray).map { (it as JsonPrimitive).content },
            songs = (o["songs"] as JsonObject).mapValues { (_, e) ->
                val s = e as JsonObject
                KeptSong(
                    title = s.string("title") ?: throw IOException("A song with no title"),
                    artists = (s["artists"] as JsonArray).map { (it as JsonPrimitive).content },
                    durationMs = s.long("durationMs"),
                    found = (s["found"] as? JsonObject)?.let(::songOf),
                    lookedAt = s.long("lookedAt"),
                    heldAt = s.long("heldAt") ?: 0L,
                )
            },
        )
    }.getOrNull()

    /** A search result with what playing it needs, as ImportStore keeps its own. */
    private fun songJson(song: SongItem) = buildJsonObject {
        put("id", song.id)
        put("title", song.title)
        put("artists", JsonArray(song.artists.map { artist ->
            buildJsonObject {
                put("name", artist.name)
                artist.id?.let { put("id", it) }
            }
        }))
        song.album?.let {
            put("album", buildJsonObject {
                put("name", it.name)
                put("id", it.id)
            })
        }
        song.duration?.let { put("duration", it) }
        put("thumbnail", song.thumbnail)
        if (song.explicit) put("explicit", true)
        song.musicVideoType?.let { put("musicVideoType", it) }
    }

    private fun songOf(o: JsonObject) = SongItem(
        id = o.string("id") ?: throw IOException("A result with no id"),
        title = o.string("title") ?: throw IOException("A result with no title"),
        artists = (o["artists"] as JsonArray).map {
            it as JsonObject
            Artist(name = it.string("name") ?: throw IOException("An artist with no name"), id = it.string("id"))
        },
        album = (o["album"] as? JsonObject)?.let {
            Album(name = it.string("name") ?: throw IOException("An album with no name"), id = it.string("id") ?: throw IOException("An album with no id"))
        },
        duration = (o["duration"] as? JsonPrimitive)?.intOrNull,
        thumbnail = o.string("thumbnail").orEmpty(),
        explicit = (o["explicit"] as? JsonPrimitive)?.booleanOrNull ?: false,
        musicVideoType = o.string("musicVideoType"),
    )

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

    private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull
}
