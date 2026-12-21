/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.viewmodels

import android.content.Context
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dd3boh.outertune.artistlinks.ArtistChannels
import com.dd3boh.outertune.artistlinks.ArtistLinks
import com.dd3boh.outertune.artistlinks.ArtistLinksSource
import com.dd3boh.outertune.artistlinks.MusicBrainz
import com.dd3boh.outertune.extensions.isInternetConnected
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject

/** What the Socials and support screen has of an artist's links. */
sealed interface ArtistLinksState {
    /** The answer kept on the phone is being looked for: an instant, with nothing said of the links yet. */
    data object Opening : ArtistLinksState

    /** MusicBrainz is being asked. */
    data object Asking : ArtistLinksState

    /** What it has, which may be nothing at all. */
    data class Known(val links: ArtistLinks) : ArtistLinksState

    /** An artist with no page on YouTube Music, a file's mostly: MusicBrainz can't be asked, since only a name is known. */
    data object NoChannel : ArtistLinksState

    data class Failed(val why: Why) : ArtistLinksState

    enum class Why {
        /** The phone has no connection. */
        OFFLINE,

        /** MusicBrainz says it has too much to do. */
        BUSY,

        /** Nothing came back, or nothing that makes sense. */
        SILENT;

        companion object {
            /** What to say of [failure], with the phone [online] or not. */
            fun of(failure: IOException, online: Boolean): Why = when {
                !online -> OFFLINE
                failure is MusicBrainz.Busy -> BUSY
                else -> SILENT
            }
        }
    }
}

/**
 * The Socials and support screen of an artist (Unreleased.ARTIST_LINKS). MusicBrainz is asked as the screen opens and at
 * no other time: an artist's page never asks, so MusicBrainz hears of an artist only when somebody wants their links.
 */
@HiltViewModel
class ArtistLinksViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    savedStateHandle: SavedStateHandle,
    private val source: ArtistLinksSource,
) : ViewModel() {
    /** The artist's name and picture, as their page had them. */
    val name: String = savedStateHandle.get<String>("name").orEmpty()
    val picture: String? = savedStateHandle.get<String>("picture")

    private val channels = ArtistChannels.of(savedStateHandle.get<String>("artistId"), savedStateHandle.get<String>("channel"))

    private val _state = MutableStateFlow<ArtistLinksState>(ArtistLinksState.Opening)
    val state: StateFlow<ArtistLinksState> = _state

    private var asking: Job? = null

    init {
        ask()
    }

    /** Asks for the links; Retry too. */
    fun ask() {
        if (asking?.isActive == true) return
        asking = viewModelScope.launch {
            _state.value = kept() ?: asked()
        }
    }

    /** The connection is back: a screen that said there was none asks by itself. */
    fun backOnline() {
        if (_state.value == ArtistLinksState.Failed(ArtistLinksState.Why.OFFLINE)) ask()
    }

    /** Their page on MusicBrainz was opened, to add what is missing: the next visit asks for it, not in a month. */
    fun adding() {
        viewModelScope.launch(Dispatchers.IO) { source.forget(channels) }
    }

    /** What is known without asking anybody, or null when MusicBrainz has to be. */
    private suspend fun kept(): ArtistLinksState? =
        if (channels.all.isEmpty()) ArtistLinksState.NoChannel
        else withContext(Dispatchers.IO) { source.kept(channels) }?.let { ArtistLinksState.Known(it) }

    private suspend fun asked(): ArtistLinksState {
        if (!context.isInternetConnected()) return ArtistLinksState.Failed(ArtistLinksState.Why.OFFLINE)
        _state.value = ArtistLinksState.Asking
        return try {
            ArtistLinksState.Known(source.ask(channels, name))
        } catch (e: IOException) {
            Log.w(TAG, "No answer from MusicBrainz: ${(e as? MusicBrainz.Refused)?.code ?: e.javaClass.simpleName}")
            ArtistLinksState.Failed(ArtistLinksState.Why.of(e, online = context.isInternetConnected()))
        }
    }

    private companion object {
        const val TAG = "ArtistLinks"
    }
}
