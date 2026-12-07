/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.viewmodels

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dd3boh.outertune.db.MusicDatabase
import com.dd3boh.outertune.db.entities.EpisodeEntity
import com.dd3boh.outertune.db.entities.PodcastEntity
import com.dd3boh.outertune.podcasts.PodcastLibrary
import com.dd3boh.outertune.utils.ContentLocale
import com.dd3boh.outertune.utils.WhyStopped
import com.dd3boh.outertune.utils.YouTubeTrouble
import com.dd3boh.outertune.utils.reportException
import com.zionhuang.innertube.YouTube
import com.zionhuang.innertube.models.PlaylistItem
import com.zionhuang.innertube.pages.PodcastEpisode
import com.zionhuang.innertube.pages.PodcastPage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * A podcast's page (Unreleased.PODCASTS): the show and its episodes from YouTube Music, newest first and a hundred more
 * at a time, each with its place on this phone, followed as it is written. Opened as podcast/{showId}, or as
 * artist/{artistId} with the show's page id (MPSP...), where an episode's show links.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PodcastViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val database: MusicDatabase,
) : ViewModel() {

    /** The show's playlist id. */
    val showId: String = PodcastPage.showId(savedStateHandle.get<String>("showId") ?: savedStateHandle.get<String>("artistId")!!)

    val podcast = MutableStateFlow<PlaylistItem?>(null)
    val description = MutableStateFlow<String?>(null)
    val episodes = MutableStateFlow<List<PodcastEpisode>>(emptyList())

    /** The next hundred episodes' token, or null at the last page. */
    val continuation = MutableStateFlow<String?>(null)
    val isLoading = MutableStateFlow(false)

    /** Why the first page did not come, when that is clear (WhyStopped), for the page's note with Retry. */
    val failedKind = MutableStateFlow<WhyStopped.Kind?>(null)

    /**
     * The next hundred did not come: the list's end says so with Retry in place of its loading rows, which otherwise
     * stayed for as long as the page was open. Not asked again by itself, only by Retry.
     */
    val moreFailed = MutableStateFlow(false)

    /** Its row when it is in the library on this phone, followed. */
    val saved: StateFlow<PodcastEntity?> = database.podcast(showId)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Each episode's place on this phone, by id; one with none is not there. At most 900 ids to a query, SQLite's limit. */
    val places: StateFlow<Map<String, EpisodeEntity>> = episodes
        .map { list -> list.map { it.song.id } }
        .distinctUntilChanged()
        .flatMapLatest { ids ->
            if (ids.isEmpty()) flowOf(emptyMap())
            else combine(ids.chunked(900).map { database.episodes(it) }) { parts -> parts.flatMap { it }.associateBy { it.id } }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private var loadJob: Job? = null

    init {
        load()
        // Another language for YouTube: the page is asked again in it, its dates and lengths in their words.
        viewModelScope.launch { ContentLocale.changes.collect { load() } }
    }

    /** Asks again after the first request failed: the page's Retry. */
    fun retry() {
        if (!isLoading.value && podcast.value == null) load()
    }

    private fun load() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch(Dispatchers.IO) {
            isLoading.value = true
            failedKind.value = null
            moreFailed.value = false
            YouTube.podcast(showId)
                .onSuccess { page ->
                    YouTubeTrouble.answered(asAccount = YouTube.useLoginForBrowse)
                    podcast.value = page.podcast
                    description.value = page.description
                    episodes.value = page.episodes
                    continuation.value = page.continuation
                }.onFailure {
                    reportException(it)
                    YouTubeTrouble.failed(it)
                    if (podcast.value == null) failedKind.value = WhyStopped.kindOf(it)
                }
            isLoading.value = false
        }
    }

    /** The next hundred, as the list nears its end. One page at a time. */
    fun loadMore() {
        if (loadJob?.isActive == true || moreFailed.value) return
        val token = continuation.value ?: return
        val show = podcast.value?.let { PodcastPage.showArtist(showId, it.title) }
        loadJob = viewModelScope.launch(Dispatchers.IO) {
            isLoading.value = true
            YouTube.podcastContinuation(token, show)
                .onSuccess { page ->
                    val known = episodes.value.mapTo(HashSet()) { it.song.id }
                    episodes.value = episodes.value + page.episodes.filterNot { it.song.id in known }
                    // A page that came back empty ends the list rather than being asked for again and again.
                    continuation.value = page.continuation?.takeIf { page.episodes.isNotEmpty() && it != token }
                }
                .onFailure {
                    reportException(it)
                    // Cancelled by the page asked again (another language for YouTube): no failure to show.
                    if (it is CancellationException) return@onFailure
                    YouTubeTrouble.failed(it)
                    moreFailed.value = true
                }
            isLoading.value = false
        }
    }

    /** The list end's Retry, after the next hundred did not come. */
    fun retryMore() {
        moreFailed.value = false
        loadMore()
    }

    /** Add to library, or take it out: on this phone only, nothing sent to the account. */
    fun toggleSaved() {
        val show = podcast.value ?: return
        PodcastLibrary.toggle(database, show, inLibrary = saved.value != null)
    }
}
