/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.viewmodels

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dd3boh.outertune.constants.PlaylistFilter
import com.dd3boh.outertune.constants.PlaylistSortType
import com.dd3boh.outertune.db.MusicDatabase
import com.dd3boh.outertune.db.entities.PlaylistEntity
import com.dd3boh.outertune.db.entities.PlaylistSongMap
import com.dd3boh.outertune.db.entities.Song
import com.dd3boh.outertune.migration.ImportMatcher
import com.dd3boh.outertune.migration.ImportSearch
import com.dd3boh.outertune.migration.ImportedTrack
import com.dd3boh.outertune.migration.Outcome
import com.dd3boh.outertune.models.MediaMetadata
import com.dd3boh.outertune.models.toMediaMetadata
import com.dd3boh.outertune.utils.PlaylistCovers
import com.dd3boh.outertune.utils.QueueToPlaylist
import com.dd3boh.outertune.utils.SharedPlaylist
import com.dd3boh.outertune.utils.SharedPlaylistLink
import com.dd3boh.outertune.utils.SharedSong
import com.dd3boh.outertune.utils.Throttle
import com.dd3boh.outertune.utils.WhyStopped
import com.dd3boh.outertune.utils.YouTubeTrouble
import com.dd3boh.outertune.utils.reportException
import com.zionhuang.innertube.YouTube
import com.zionhuang.innertube.models.SongItem
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import javax.inject.Inject

/** One row of a shared playlist's page (SharedPlaylistScreen), in the link's order. */
sealed interface SharedRow {
    /** A song found on YouTube Music: by its id, or a song from someone's files found there by its name. */
    data class Online(val item: SongItem) : SharedRow

    /** A song from someone's files found among this phone's own files. */
    data class OnPhone(val local: Song) : SharedRow

    /** A song from someone's files found nowhere: its name, to search for. */
    data class Missing(val file: SharedSong.File) : SharedRow

    /** What plays, and what a copy keeps: nothing for a song not found. */
    val song: MediaMetadata?
        get() = when (this) {
            is Online -> item.toMediaMetadata()
            is OnPhone -> local.toMediaMetadata()
            is Missing -> null
        }
}

/**
 * A playlist shared with its songs in the link (Unreleased.SHARE_PLAYLIST): its songs asked of YouTube Music by their
 * ids, all in one request (the link holds a thousand at most), and each song from a file looked for by its name among
 * this phone's own files, then on YouTube Music. Nothing is kept until the heart is tapped: then a copy, a playlist of
 * the listener's own, and the heart again takes that copy away.
 */
@HiltViewModel
class SharedPlaylistViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    savedStateHandle: SavedStateHandle,
    private val database: MusicDatabase,
) : ViewModel() {
    /** What the link says, read again from the route as from any link: null when it says nothing. */
    val playlist: SharedPlaylist? = SharedPlaylistLink.read(savedStateHandle.get<String>("keys"))

    /** The songs found so far, and the songs from files found nowhere, in the link's order. */
    val rows = MutableStateFlow<List<SharedRow>>(emptyList())

    /** Whether the songs are still being asked for. */
    val isLoading = MutableStateFlow(true)

    /** What asking YouTube Music came to when it failed with nothing found, null otherwise (FailedNote). */
    val failedKind = MutableStateFlow<WhyStopped.Kind?>(null)

    /**
     * The copy the heart kept on this page, while it is there: its id. Only one made here: a playlist of the listener's
     * that happens to hold the same songs (their own, shared and opened on their own phone) is never taken for one, so
     * the heart never deletes it. Kept with the page's state, so it outlives Android closing the app.
     */
    val kept: StateFlow<String?> = savedStateHandle.getStateFlow(KEPT, null)
    private val state = savedStateHandle

    private var loadJob: Job? = null
    private var keepJob: Job? = null

    init {
        load()
    }

    /** Asks again after it failed: the note's Retry. */
    fun retry() {
        if (loadJob?.isActive != true) load()
    }

    private fun load() {
        val shared = playlist ?: run { isLoading.value = false; return }
        loadJob = viewModelScope.launch(Dispatchers.IO) {
            isLoading.value = true
            failedKind.value = null
            val found = HashMap<String, SongItem>()
            val files = HashMap<SharedSong.File, SharedRow>()
            fun show() {
                rows.value = shared.songs.mapNotNull { song ->
                    when (song) {
                        is SharedSong.Id -> found[song.id]?.let { SharedRow.Online(it) }
                        is SharedSong.File -> files[song]
                    }
                }
            }

            val ids = shared.songs.filterIsInstance<SharedSong.Id>().map { it.id }.distinct()
            var failure: Throwable? = null
            for (chunk in ids.chunked(YouTube.MAX_GET_QUEUE_SIZE)) {
                YouTube.queue(chunk)
                    .onSuccess { items ->
                        YouTubeTrouble.answered(asAccount = YouTube.useLoginForBrowse)
                        for (item in items) found.putIfAbsent(item.id, item)
                    }
                    .onFailure {
                        if (it is CancellationException) throw it
                        reportException(it)
                        YouTubeTrouble.failed(it)
                        failure = it
                    }
                if (failure != null) break
            }
            show()

            // The songs from files: on this phone first, then on YouTube Music by their names, one search at a time.
            val matcher = ImportMatcher(search = ImportSearch::songs, backingOff = { Throttle.isBlocked }, answered = ImportSearch::answered)
            var searches = 0
            for (file in shared.songs.filterIsInstance<SharedSong.File>().distinct()) {
                val onPhone = onThisPhone(file)
                files[file] = when {
                    onPhone != null -> SharedRow.OnPhone(onPhone)
                    failure != null || searches >= MAX_FILE_SEARCHES -> SharedRow.Missing(file)
                    else -> {
                        searches++
                        val outcome = try {
                            matcher.resolve(
                                ImportedTrack(file.title, listOfNotNull(file.artist.takeIf { it.isNotEmpty() }), durationSeconds = file.seconds.takeIf { it > 0 })
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            reportException(e)
                            null
                        }
                        // Only a song it is sure of, which takes the length: the nearest one taken for it would play as if
                        // it were right.
                        if (outcome is Outcome.Matched) SharedRow.Online(outcome.best.candidate) else SharedRow.Missing(file)
                    }
                }
                show()
            }

            if (rows.value.none { it !is SharedRow.Missing }) failure?.let { failedKind.value = WhyStopped.kindOf(it) }
            isLoading.value = false
        }
    }

    /** A song from a file among this phone's own: the same title, and the same artist when the link names one. */
    private suspend fun onThisPhone(file: SharedSong.File): Song? = runCatching {
        database.searchPhoneSongs(file.title, previewSize = 20).first().firstOrNull { song ->
            song.song.title.trim().equals(file.title, ignoreCase = true) && (
                file.artist.isEmpty() ||
                    song.artists.joinToString(", ") { it.name.trim() }.equals(file.artist, ignoreCase = true) ||
                    song.artists.any { it.name.trim().equals(file.artist, ignoreCase = true) }
                )
        }
    }.onFailure(::reportException).getOrNull()

    /** The songs a copy keeps, in their order: every one found. */
    private fun songsToKeep(): List<MediaMetadata> = rows.value.mapNotNull { it.song }

    /**
     * The heart: a copy as a playlist of the listener's own, named as the link names it ([fallback] with no name, a
     * number after a name already taken), with every song found; or, kept already, that copy taken away.
     */
    fun toggleKeep(fallback: String) {
        val shared = playlist ?: return
        if (keepJob?.isActive == true) return
        val copy = kept.value
        if (copy != null) {
            state[KEPT] = null
            val files = context.filesDir
            // On the transaction's own executor, after the copy's own writes: by its id, which is all a delete reads.
            database.transaction {
                delete(PlaylistEntity(id = copy, name = ""))
                PlaylistCovers.forget(files, copy)
            }
            return
        }
        val songs = songsToKeep()
        if (songs.isEmpty()) return
        // Its id at once, on the main thread, so the heart is lit at the tap and a second tap takes this very copy away.
        val id = PlaylistEntity.generatePlaylistId()
        state[KEPT] = id
        keepJob = viewModelScope.launch(Dispatchers.IO) {
            val taken = database.playlists(PlaylistFilter.LIBRARY, PlaylistSortType.NAME, true).first().map { it.playlist.name }
            val made = PlaylistEntity(
                id = id,
                name = QueueToPlaylist.defaultName(shared.name, taken, fallback),
                browseId = null,
                bookmarkedAt = LocalDateTime.now(),
                isEditable = true,
                isLocal = true,
            )
            database.transaction {
                // Songs from YouTube Music most of which this phone has never stored: the playlist's rows need them
                // first. insert leaves a song already there as it is.
                songs.forEach { if (!it.isLocal) insert(it) }
                insert(made)
                QueueToPlaylist.positions(songs.map { it.id }).forEach { (songId, position) ->
                    insert(PlaylistSongMap(playlistId = made.id, songId = songId, position = position))
                }
            }
        }
    }

    companion object {
        /** The songs from files looked for on YouTube Music when a link is opened, one search each, at most. */
        const val MAX_FILE_SEARCHES = 200

        private const val KEPT = "kept"
    }
}
