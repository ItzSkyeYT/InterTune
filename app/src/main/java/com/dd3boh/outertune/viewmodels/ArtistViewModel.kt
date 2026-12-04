package com.dd3boh.outertune.viewmodels

import com.dd3boh.outertune.models.ArtistCredit
import com.dd3boh.outertune.models.ContentFilter
import com.dd3boh.outertune.models.withoutBlocked
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dd3boh.outertune.db.ArtistPicture
import com.dd3boh.outertune.db.MusicDatabase
import com.dd3boh.outertune.utils.reportException
import com.dd3boh.outertune.utils.ContentLocale
import com.dd3boh.outertune.utils.PageMemory
import com.dd3boh.outertune.constants.Unreleased
import com.zionhuang.innertube.YouTube
import com.zionhuang.innertube.pages.ArtistPage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ArtistViewModel @Inject constructor(
    private val database: MusicDatabase,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    val artistId = savedStateHandle.get<String>("artistId")!!

    /** The page as YouTube sent it, kept so that a block or an unblock while it is open shows at once. */
    private val pageAsSent = MutableStateFlow<ArtistPage?>(null)

    /** The page without what the switches and the blocked artists keep out (ContentFilter). */
    var artistPage by mutableStateOf<ArtistPage?>(null)
        private set
    val libraryArtist = database.artist(artistId)
        .stateIn(viewModelScope, SharingStarted.Lazily, null)
    val librarySongs = database.artistSongsPreview(artistId).withoutBlocked()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val libraryAlbums = database.artistAlbumsPreview(artistId).withoutBlocked()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val isLoading = MutableStateFlow(true)

    init {
        viewModelScope.launch {
            combine(pageAsSent, ContentFilter.changes) { page, filter -> page?.let(filter::artist) }
                .collect { artistPage = it }
        }
        fetchArtistsFromYTM()
        // Another language for YouTube (the app's, or the YouTube Music rows): the page loads again in it.
        viewModelScope.launch { ContentLocale.changes.collect { fetchArtistsFromYTM() } }
    }

    fun fetchArtistsFromYTM() {
        // An id made up here, for an artist YouTube gave no page (So What) or a file's: there is nothing to ask
        // YouTube for, and the page opens on the songs in the library (ArtistScreen).
        if (ArtistCredit.isMadeUp(artistId)) {
            isLoading.value = false
            return
        }
        viewModelScope.launch {
            isLoading.value = true
            // Opened again while the app runs: the page as it came last time, at once, the request below bringing it up
            // to date (Unreleased.PAGES_KEPT). Set before the request, in the same frame as the page's first.
            val key = PageMemory.key(artistId)
            val kept = if (Unreleased.PAGES_KEPT && artistPage == null) PageMemory.artists.get(key) else null
            if (kept != null) {
                artistPage = ContentFilter.current.artist(kept)
                pageAsSent.value = kept
            }
            YouTube.artist(artistId)
                .onSuccess {
                    // Shown at once, not a turn later through the collector above, so that the
                    // loading shimmer never gives way to a page with nothing on it.
                    artistPage = ContentFilter.current.artist(it)
                    pageAsSent.value = it
                    if (Unreleased.PAGES_KEPT) PageMemory.artists.put(key, it)
                    // A row with no picture, as one made from a song's credits, takes the page's: an artist
                    // liked before the heart gave it shows in Library > Artists from now on (ArtistPicture).
                    ArtistPicture.fromPage(it)?.let { picture -> database.query { fillArtistPicture(artistId, picture) } }
                }.onFailure {
                    reportException(it)
                }

            isLoading.value = false
        }
    }
}
