package com.dd3boh.outertune.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dd3boh.outertune.utils.AccountChannels
import com.dd3boh.outertune.utils.WhyStopped
import com.dd3boh.outertune.utils.YouTubeTrouble
import com.dd3boh.outertune.utils.reportException
import com.dd3boh.outertune.utils.ContentLocale
import com.zionhuang.innertube.YouTube
import com.zionhuang.innertube.models.AlbumItem
import com.zionhuang.innertube.models.ArtistItem
import com.zionhuang.innertube.models.PlaylistItem
import com.zionhuang.innertube.utils.completed
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AccountViewModel @Inject constructor() : ViewModel() {
    val playlists = MutableStateFlow<List<PlaylistItem>?>(null)
    val albums = MutableStateFlow<List<AlbumItem>?>(null)
    val artists = MutableStateFlow<List<ArtistItem>?>(null)
    val isLoading = MutableStateFlow(0)

    /**
     * What the first of the three requests that failed came to, null while none has. The page was
     * empty when all three failed, as they do for a sign-in YouTube no longer accepts: it says why
     * now (WhyStopped), with Retry.
     */
    val failedKind = MutableStateFlow<WhyStopped.Kind?>(null)

    init {
        load()
        // Another language for YouTube (the app's, or the YouTube Music rows): the page loads again in it.
        viewModelScope.launch { ContentLocale.changes.collect { load() } }
        // Another channel of the account, picked in Account settings, which this page's gear leads to: its library.
        viewModelScope.launch { AccountChannels.changes.collect { load() } }
    }

    /** Asks again once the three requests are done: the page's Retry. */
    fun retry() {
        if (isLoading.value >= 3) load()
    }

    private fun failed(failure: Throwable) {
        reportException(failure)
        YouTubeTrouble.failed(failure)
        if (failedKind.value == null) failedKind.value = WhyStopped.kindOf(failure)
        isLoading.value += 1
    }

    private fun load() {
        isLoading.value = 0
        failedKind.value = null
        viewModelScope.launch {
            // Each list is every page joined, and its grid keys by the id: an item YouTube lists twice is shown once (#382).
            YouTube.library("FEmusic_liked_playlists").completed().onSuccess {
                YouTubeTrouble.answered(asAccount = true)
                playlists.value = it.items.filterIsInstance<PlaylistItem>().distinctBy { it.id }
                isLoading.value += 1
            }.onFailure(::failed)
            YouTube.library("FEmusic_liked_albums").completed().onSuccess {
                albums.value = it.items.filterIsInstance<AlbumItem>().distinctBy { it.id }
                isLoading.value += 1
            }.onFailure(::failed)
            YouTube.library("FEmusic_library_corpus_artists").completed().onSuccess {
                artists.value = it.items.filterIsInstance<ArtistItem>().distinctBy { it.id }
                isLoading.value += 1
            }.onFailure(::failed)
        }
    }
}
