package com.dd3boh.outertune.viewmodels

import com.dd3boh.outertune.models.withoutBlocked
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.db.MusicDatabase
import com.dd3boh.outertune.db.entities.Album
import com.dd3boh.outertune.db.entities.Artist
import com.dd3boh.outertune.db.entities.LibrarySearchHistory
import com.dd3boh.outertune.db.entities.LocalItem
import com.dd3boh.outertune.db.entities.Playlist
import com.dd3boh.outertune.db.entities.Song
import com.dd3boh.outertune.search.LibrarySearch
import com.dd3boh.outertune.ui.screens.search.LocalFilesSearch
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LocalSearchViewModel @Inject constructor(
    database: MusicDatabase,
) : ViewModel() {
    val query = MutableStateFlow("")
    val filter = MutableStateFlow(LocalFilter.ALL)

    /** On this phone lit, at the end of the chips (Unreleased.LOCAL_FILES_SEARCH). Kept while the app runs, as the kind is. */
    val onPhone = MutableStateFlow(false)

    /**
     * Whether the library holds a music file of the phone, for On this phone to be offered at all (LocalFilesSearch).
     * Never asked without the flag.
     */
    val phoneFiles: StateFlow<Boolean> = (if (Unreleased.LOCAL_FILES_SEARCH) database.hasPhoneSongs() else flowOf(false))
        .stateIn(viewModelScope, SharingStarted.Lazily, false)

    /**
     * The library search's own history (LibrarySearchHistory), newest first, while nothing is typed: as YouTube Music's
     * search shows its own. None while typing, where the results come in as the words do.
     */
    val history: StateFlow<List<LibrarySearchHistory>> = query
        .map { it.isEmpty() }
        .distinctUntilChanged()
        .flatMapLatest { empty -> if (empty) database.librarySearchHistory() else flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    /** The library's five searches. */
    private val inLibrary = Searches(
        songs = { term, n -> database.searchSongs(term, n) },
        albums = { term, n -> database.searchAlbums(term, n) },
        artists = { term, n -> database.searchArtists(term, n) },
        artistSongs = { term, n -> database.searchArtistSongs(term, n) },
        playlists = { term, n -> database.searchPlaylists(term, n) },
    )

    /** The same five under On this phone: the files on the phone, and the albums, artists and playlists that hold one. */
    private val onThePhone = Searches(
        songs = { term, n -> database.searchPhoneSongs(term, n) },
        albums = { term, n -> database.searchPhoneAlbums(term, n) },
        artists = { term, n -> database.searchPhoneArtists(term, n) },
        artistSongs = { term, n -> database.searchPhoneArtistSongs(term, n) },
        playlists = { term, n -> database.searchPhonePlaylists(term, n) },
    )

    val result = combine(query, filter, onPhone, phoneFiles) { query, filter, lit, files ->
        Triple(query, filter, LocalFilesSearch.phoneOnly(Unreleased.LOCAL_FILES_SEARCH, lit, files))
    }.flatMapLatest { (query, filter, phoneOnly) ->
        if (query.isEmpty()) {
            flowOf(LocalSearchResult("", filter, emptyMap(), phoneOnly))
        } else {
            val searches = if (phoneOnly) onThePhone else inLibrary
            // Several words are looked for apart (LibrarySearch): each asked of the database, the best
            // few hundred rows of each, and only what has every word kept, so the overview cuts them
            // short here. Lone letters are asked together, as typed, like one word.
            val apart = LibrarySearch.apart(query)
            val asked = LibrarySearch.asked(query)
            val preview = LibrarySearch.limit(query, PREVIEW_SIZE)
            val listed = LibrarySearch.limit(query, Int.MAX_VALUE)
            // With words apart the phrase as typed is asked too, with the limit one word has: an artist with more songs
            // than the per-word cap still comes whole under Songs ("taylor swift"), as before the words were split.
            fun found(perWord: Int, phrase: Int, search: (String, Int) -> Flow<List<LocalItem>>): Flow<List<LocalItem>> =
                if (asked.size == 1) search(asked.single(), perWord)
                else combine(asked.map { search(it, perWord) } + search(query.trim(), phrase)) { lists -> lists.flatMap { it } }
            when (filter) {
                LocalFilter.ALL -> combine(
                    found(preview, PREVIEW_SIZE, searches.songs),
                    found(preview, PREVIEW_SIZE, searches.albums),
                    found(preview, PREVIEW_SIZE, searches.artists),
                    found(preview, PREVIEW_SIZE, searches.artistSongs),
                    found(preview, PREVIEW_SIZE, searches.playlists),
                ) { songs, albums, artists, artistSongs, playlists ->
                    val list = songs + albums + artists + artistSongs + playlists
                    list.distinctBy { it.id }
                }
                LocalFilter.SONG -> combine(
                    found(listed, Int.MAX_VALUE, searches.songs),
                    found(listed, Int.MAX_VALUE, searches.artistSongs),
                ) { songs, artistSongs ->
                    val list = songs + artistSongs
                    list.distinctBy { it.id }
                }
                LocalFilter.ALBUM -> found(listed, Int.MAX_VALUE, searches.albums).map { list -> list.distinctBy { it.id } }
                LocalFilter.ARTIST -> found(listed, Int.MAX_VALUE, searches.artists).map { list -> list.distinctBy { it.id } }
                LocalFilter.PLAYLIST -> found(listed, Int.MAX_VALUE, searches.playlists).map { list -> list.distinctBy { it.id } }
            }.withoutBlocked().map { list ->
                LocalSearchResult(
                    query = query,
                    filter = filter,
                    // Each kind under its heading in the order it always had; inside one, what
                    // matches best first (LibrarySearch.rank).
                    map = list.groupBy { kindOf(it) }.mapValues { (kind, items) ->
                        val ordered = LibrarySearch.order(query, items, { it.title }, { othersOf(it) })
                        // With words apart the database hands back up to a few hundred of each: the
                        // overview shows as many of each kind as one word does (three, and up to six
                        // songs between their titles and their artists).
                        if (filter == LocalFilter.ALL && apart) ordered.take(if (kind == LocalFilter.SONG) PREVIEW_SIZE * 2 else PREVIEW_SIZE)
                        else ordered
                    }.filterValues { it.isNotEmpty() },
                    onPhone = phoneOnly,
                )
            }
        }
    }
        // What comes back, put together, filtered and ranked off the main thread: on a big library
        // that work held the screen up after each pause in typing, and again at each change to the
        // library while the page was open (a song stored, a like).
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Lazily, LocalSearchResult("", filter.value, emptyMap()))

    companion object {
        const val PREVIEW_SIZE = 3

        private fun kindOf(item: LocalItem) = when (item) {
            is Song -> LocalFilter.SONG
            is Album -> LocalFilter.ALBUM
            is Artist -> LocalFilter.ARTIST
            is Playlist -> LocalFilter.PLAYLIST
        }

        /** Where else a result's words may be: a song's artists and album, an album's artists. */
        private fun othersOf(item: LocalItem): List<String> = when (item) {
            is Song -> item.artists.map { it.name } + listOfNotNull(item.album?.title)
            is Album -> item.artists.map { it.name }
            is Artist, is Playlist -> emptyList()
        }
    }

    /** The searches of each kind, each asked with a word and how many rows it may hand back. */
    private class Searches(
        val songs: (String, Int) -> Flow<List<LocalItem>>,
        val albums: (String, Int) -> Flow<List<LocalItem>>,
        val artists: (String, Int) -> Flow<List<LocalItem>>,
        val artistSongs: (String, Int) -> Flow<List<LocalItem>>,
        val playlists: (String, Int) -> Flow<List<LocalItem>>,
    )
}

enum class LocalFilter {
    ALL, SONG, ALBUM, ARTIST, PLAYLIST
}

data class LocalSearchResult(
    val query: String,
    val filter: LocalFilter,
    val map: Map<LocalFilter, List<LocalItem>>,
    /** Found under On this phone (Unreleased.LOCAL_FILES_SEARCH): what is on the phone only. */
    val onPhone: Boolean = false,
)
