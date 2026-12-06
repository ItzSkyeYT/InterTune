/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recognition

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dd3boh.outertune.constants.PlaylistFilter
import com.dd3boh.outertune.constants.PlaylistSortType
import com.dd3boh.outertune.db.MusicDatabase
import com.dd3boh.outertune.db.entities.Playlist
import com.dd3boh.outertune.db.entities.PlaylistEntity
import com.dd3boh.outertune.db.entities.PlaylistSongMap
import com.dd3boh.outertune.models.toMediaMetadata
import com.dd3boh.outertune.utils.ErrorText
import com.dd3boh.outertune.utils.QueueToPlaylist
import com.zionhuang.innertube.YouTube
import com.zionhuang.innertube.models.SongItem
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import javax.inject.Inject

/**
 * A window onto [RecognitionEngine], plus saving what it heard as a playlist.
 *
 * The loop deliberately does not live here. A run has to survive the sheet being dismissed and the
 * screen going off, and a view model survives neither, so this only starts and stops the service
 * and passes the engine's state through to the sheet. Saving is here rather than in the engine
 * because it is a person's choice made on a screen, not part of listening.
 */
@HiltViewModel
class RecognitionViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val engine: RecognitionEngine,
    private val history: RecognitionHistory,
    private val later: RecogniseLater,
    private val database: MusicDatabase,
) : ViewModel() {

    val state = engine.state
    val added = engine.added
    val continuous = engine.continuous
    val running = engine.running
    val skipped = engine.skipped
    val startedAt = engine.startedAt
    val nowPlaying = engine.nowPlaying
    val recognised = engine.recognised

    /** When Keep listening next asks Shazam, while it waits out a run of failures. */
    val retryAt = engine.retryAt

    /** Keep listening is keeping what it hears with no connection ([RecognitionEngine.keepingOffline]). */
    val keepingOffline = engine.keepingOffline

    /** Everything ever heard, across restarts, newest first. */
    val heard = history.entries

    /** Listens kept with no connection, waiting to be named, oldest first ([RecogniseLater]). */
    val waiting = later.waiting

    /** The songs [songOnYouTube] found, by video: a menu opened again opens at once. */
    private val onYouTube = HashMap<String, SongItem>()

    /**
     * YouTube's own song for [videoId], for its menu in What you have heard when the library does
     * not hold it, or null with no answer. The entry cannot stand in: it keeps what Shazam called
     * the song, and a like or an add from its menu would put that name in the library for good.
     * Asked when the menu is opened, not for the whole list: two hundred songs' worth of YouTube's
     * answers for a page that may only be looked at.
     */
    suspend fun songOnYouTube(videoId: String): SongItem? {
        onYouTube[videoId]?.let { return it }
        return withContext(Dispatchers.IO) { YouTube.queue(listOf(videoId)) }
            .onFailure { Log.w(TAG, "Could not look up $videoId for its menu", ErrorText.forLog(it)) }
            .getOrNull()
            // Only the video asked for: another under its name would give the menu another song.
            ?.firstOrNull { it.id == videoId }
            ?.also { onYouTube[videoId] = it }
    }

    /** The playlist new songs are going into, once the list was saved as one or added to one. */
    val following = engine.following

    /** Mashups and edits it could not pin down, each with the uploads it could be, newest first. */
    val mixChoices = engine.mixChoices

    fun acceptMix(choice: RecognitionEngine.MixChoice, song: SongItem) = engine.acceptMix(choice, song)

    fun dismissMix(choice: RecognitionEngine.MixChoice) = engine.dismissMix(choice)

    /**
     * A name for the playlist that no playlist in the library already has.
     *
     * The rule the queue sheet uses when it saves itself, so a second save on the same day gets a
     * " (2)" rather than becoming a second playlist nobody can tell from the first.
     */
    suspend fun proposePlaylistName(base: String): String = withContext(Dispatchers.IO) {
        val names = database.playlists(PlaylistFilter.LIBRARY, PlaylistSortType.NAME, true)
            .first().map { it.playlist.name }
        QueueToPlaylist.defaultName(base, names, base)
    }

    /**
     * Saves [songs] as a new local playlist, in the order given, and says whether it worked.
     *
     * The same writes the queue sheet makes when it saves itself as a playlist, and local for the
     * same reason: it is a record kept on this phone, and nothing here asks to put it on YouTube.
     */
    suspend fun saveAsPlaylist(name: String, songs: List<SongItem>): Boolean = withContext(Dispatchers.IO) {
        val playlist = PlaylistEntity(
            name = name,
            browseId = null,
            bookmarkedAt = LocalDateTime.now(),
            isEditable = true,
            isLocal = true,
        )
        runCatching {
            database.transactionNow {
                // Found by a YouTube search while listening, so most of these have never been in
                // the song table, and the map's foreign key needs them there first. insert skips
                // any that already are.
                songs.forEach { insert(it.toMediaMetadata()) }
                insert(playlist)
                val at = System.currentTimeMillis()
                QueueToPlaylist.positions(songs.map { it.id }).forEach { (songId, position) ->
                    insert(PlaylistSongMap(playlistId = playlist.id, songId = songId, position = position, addedAt = at))
                }
            }
        }.onFailure {
            Log.w(TAG, "Could not save the recognised songs as a playlist", it)
        }.onSuccess {
            // A new playlist, so every row in it is this save's.
            engine.follow(playlist, songs.map { it.id })
        }.isSuccess
    }

    /**
     * For the playlist picker: puts [songs] in the song table, which the playlist's foreign key
     * needs and a YouTube search result has never been in, and hands back the ids for the picker to
     * add. Its own duplicate check then deals with any already there. Following waits for [follow],
     * which the picker calls only once it has added: a cancelled duplicates prompt used to leave a
     * playlist followed that had received none of the list.
     */
    suspend fun prepareForPlaylist(playlist: Playlist, songs: List<SongItem>): List<String> =
        withContext(Dispatchers.IO) {
            val ids = songs.map { it.id }
            database.transactionNow { songs.forEach { insert(it.toMediaMetadata()) } }
            // Only the ones not there already are the picker's to write, and so this run's to take
            // out again should one turn out to be a piece of a mashup.
            pickerWrote = ids - database.playlistDuplicates(playlist.id, ids).toSet()
            ids
        }

    /**
     * For the picker on one candidate: puts [song] in the song table, which the playlist's foreign
     * key needs and a search result has never been in, and hands back its id for the picker to add.
     * Written before it returns, so the add that follows finds the row (#62).
     */
    suspend fun prepareSong(song: SongItem): List<String> = withContext(Dispatchers.IO) {
        database.transactionNow { insert(song.toMediaMetadata()) }
        listOf(song.id)
    }

    private var pickerWrote: List<String> = emptyList()

    /** Sends every song recognised from now on into [playlist] too. Once the picker has added. */
    fun follow(playlist: PlaylistEntity) = engine.follow(playlist, pickerWrote)

    /** New songs stay in the list but stop going into the playlist. */
    fun stopFollowing() = engine.follow(null)

    /**
     * The one guarded way in.
     *
     * The check lives here rather than at each screen so that no caller can start the microphone
     * without it, and so the two entry points cannot drift apart on the one thing that must not.
     * Refusing quietly is right: both screens ask for the permission themselves and only reach
     * this once it has been given, so arriving here without it means something else went wrong.
     */
    fun start(playlist: Playlist?) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) return

        // The service first. From Android 12 the microphone may only be opened while the process
        // holds foreground importance, so starting the loop before the service is up gets the
        // recording killed a moment later for no visible reason.
        RecognitionService.start(context)
        engine.start(playlist, continuous.value)
    }

    /**
     * As [start], listening to the phone's own sound instead of the microphone (PhoneAudio):
     * [resultCode] and [data] are Android's answer to "Start recording or casting?". The service
     * takes the projection, and the engine starts once it is held; when Android gives none, the
     * listen does not start and the service goes.
     */
    fun startOnPhone(playlist: Playlist?, resultCode: Int, data: android.content.Intent) {
        if (!PhoneAudio.supported) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) return
        PhoneAudio.awaitingStart = true
        RecognitionService.startOnPhone(context, resultCode, data)
        viewModelScope.launch {
            val projection = kotlinx.coroutines.withTimeoutOrNull(PROJECTION_WAIT_MS) {
                PhoneAudio.projection.first { it != null }
            }
            if (projection == null) {
                Log.w("RecognitionViewModel", "No projection from Android: the listen of the phone's sound does not start")
                PhoneAudio.awaitingStart = false
                RecognitionService.stop(context)
                return@launch
            }
            engine.start(playlist, continuous.value)
            PhoneAudio.awaitingStart = false
        }
    }

    /**
     * What the playlist sheet opened on [playlist], or the What's playing? screen given null, finds
     * the engine doing: see [SheetRun].
     *
     * Asked again rather than kept, since which playlist a run is for is not a flow. Both ask
     * whenever a run starts or stops, passing the [running] they have seen so the two agree, and the
     * sheet once more as it closes.
     */
    fun sheetRun(playlist: Playlist?, running: Boolean = this.running.value): SheetRun {
        val run = engine.runPlaylist
        return SheetRun.of(running, run?.id, run?.title, playlist?.id)
    }

    /**
     * Stops the run that is going and starts one for [playlist] in its place, or the What's playing?
     * screen's given null. For the playlist sheet opened while the screen or another playlist was
     * listening, and the screen while a playlist was, and only from the button each shows for that.
     *
     * Not [stop] and then [start]. [stop] also sends the service its stop, which arrives after the
     * new run has begun and ends that one as well. Only the engine is stopped here, and started
     * again in the same moment, so the service carries on as it would through one long run. Should
     * the start be refused, the service sees the engine stopped and goes, as after any stop. The
     * engine's stop waits for whatever the old run was doing with an answer that had just come back,
     * so none of that reaches the new run: see [RecognitionEngine.stop].
     *
     * [keepGoing] is set only once the other run has stopped, so it is never that run's mode that
     * changes. The sheet keeps the mode that was running, and the screen asks for its own.
     */
    fun listenInstead(playlist: Playlist?, keepGoing: Boolean = continuous.value) {
        engine.stop()
        setContinuous(keepGoing)
        start(playlist)
    }

    /** Picked by hand from the candidate list. */
    fun accept(song: SongItem, playlist: Playlist?) {
        engine.add(song)
        // Through the guarded entry point, not straight to the engine, so picking a candidate
        // by hand cannot reopen the microphone on a permission that has since been revoked.
        if (continuous.value) start(playlist) else stop()
    }

    fun setContinuous(value: Boolean) {
        engine.continuous.value = value
    }

    fun stop() {
        engine.stop()
        RecognitionService.stop(context)
    }

    fun reset() {
        engine.reset()
        RecognitionService.stop(context)
    }

    /** Empties the screen's list of recognised songs. Only the screen and Settings ask for this. */
    fun clearRecognised() = engine.clearRecognised()

    /**
     * Separate from [reset], which only empties this session.
     *
     * Clearing what the app remembers hearing is a different act from clearing the current
     * session, and the settings entry that says it clears history should do the one it says. What
     * was heard with no connection and waits to be named goes too: it is part of what was heard.
     */
    fun clearHistory() {
        viewModelScope.launch {
            history.clear()
            runCatching { later.clear() }.onFailure { Log.w(TAG, "Could not forget the listens kept for later", it) }
        }
    }

    private companion object {
        const val TAG = "RecognitionViewModel"
    }
}

/**
 * What the playlist sheet, or the What's playing? screen, finds the engine doing, and so what it
 * shows and whether closing the sheet may put the engine down.
 *
 * The sheet used to join whatever run was going. Opened while the What's playing? screen was keeping
 * listening, it showed that run as its own: nothing it heard went into the playlist, Add on one of
 * its answers put the song in the screen's list, and closing the sheet stopped the screen's run.
 * The screen did the same the other way round, with a playlist's run left going when its sheet was
 * left by navigating away: its stop button stopped that run, and its two mode cards changed its mode.
 */
sealed interface SheetRun {
    /**
     * This playlist's run, or the screen's own on the screen, going or stopped with its answer on
     * show. Shown as its own, as it always has been, which is what lets a Keep listening run be left
     * and come back to. On the screen, also before anything has run.
     */
    data object Own : SheetRun

    /**
     * Nothing is running, and whatever is left on show is another run's, or nobody's. The sheet or
     * the screen starts its own and shows none of that meanwhile: an answer the screen stopped on,
     * picked in the sheet, would go into the screen's list.
     */
    data object Idle : SheetRun

    /**
     * Somebody else's run is going: the What's playing? screen's when [playlist] is null, otherwise
     * the one for the playlist of that name. Said plainly rather than joined, and left running when
     * the sheet closes or the screen is left.
     */
    data class Other(val playlist: String?) : SheetRun

    /** Whether closing the sheet may stop the engine and clear it: never over somebody else's run. */
    val resetOnClose: Boolean get() = this !is Other

    companion object {
        /**
         * @param running whether the engine is listening.
         * @param runId the playlist the engine's run adds to, or its last run's once stopped. Null for
         * the screen's, which adds to none, and before anything has run.
         * @param runName that playlist's name, null with [runId].
         * @param sheetId the playlist the sheet was opened on. By id, since two playlists can share a
         * name. Null for the What's playing? screen, whose runs add to none.
         */
        fun of(running: Boolean, runId: String?, runName: String?, sheetId: String?): SheetRun = when {
            runId == sheetId -> Own
            !running -> Idle
            else -> Other(runName)
        }
    }
}

/** How long a listen of the phone's own sound waits for Android to hand over the projection. */
private const val PROJECTION_WAIT_MS = 5_000L
