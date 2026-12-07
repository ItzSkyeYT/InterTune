package com.dd3boh.outertune.ui.screens.library

import com.dd3boh.outertune.ui.component.KeptSelection
import com.dd3boh.outertune.ui.component.ScreenBackHandler
import android.content.pm.PackageManager
import android.util.Log
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEachReversed
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.dd3boh.outertune.LocalMenuState
import com.dd3boh.outertune.constants.PlayOrigin
import com.dd3boh.outertune.LocalPlayerAwareWindowInsets
import com.dd3boh.outertune.LocalPlayerConnection
import com.dd3boh.outertune.LocalSnackbarHostState
import com.dd3boh.outertune.MainActivity
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.CONTENT_TYPE_HEADER
import com.dd3boh.outertune.constants.CONTENT_TYPE_SONG
import com.dd3boh.outertune.constants.ListThumbnailSize
import com.dd3boh.outertune.constants.LocalLibraryEnableKey
import com.dd3boh.outertune.constants.SongFilter
import com.dd3boh.outertune.constants.SongFilterKey
import com.dd3boh.outertune.constants.SongSortDescendingKey
import com.dd3boh.outertune.constants.SongSortType
import com.dd3boh.outertune.constants.SongSortTypeKey
import com.dd3boh.outertune.constants.SwipeToQueueKey
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.db.entities.Song
import com.dd3boh.outertune.savedtwice.SavedTwicePlace
import com.dd3boh.outertune.savedtwice.libraryCopies
import com.dd3boh.outertune.savedtwice.likedCopies
import com.dd3boh.outertune.ui.screens.SavedTwiceButton
import com.dd3boh.outertune.ui.screens.rememberSavedTwiceCount
import com.dd3boh.outertune.models.toMediaMetadata
import com.dd3boh.outertune.playback.queues.ListQueue
import com.dd3boh.outertune.ui.component.ChipsRow
import com.dd3boh.outertune.ui.component.EmptyPlaceholder
import com.dd3boh.outertune.ui.component.FloatingFooter
import com.dd3boh.outertune.ui.component.LazyColumnScrollbar
import com.dd3boh.outertune.ui.component.ScrollToTopManager
import com.dd3boh.outertune.ui.component.SelectHeader
import com.dd3boh.outertune.ui.component.SortHeader
import com.dd3boh.outertune.ui.component.StoragePermissionBanner
import com.dd3boh.outertune.ui.component.items.SongListItem
import com.dd3boh.outertune.ui.menu.ActionDropdown
import com.dd3boh.outertune.ui.menu.DropdownItem
import com.dd3boh.outertune.ui.utils.itemsInColumns
import com.dd3boh.outertune.ui.utils.rememberListColumns
import com.dd3boh.outertune.ui.utils.MEDIA_PERMISSION_LEVEL
import com.dd3boh.outertune.utils.rememberEnumPreference
import com.dd3boh.outertune.utils.rememberPreference
import com.dd3boh.outertune.viewmodels.LibrarySongsViewModel
import kotlin.math.roundToInt
import com.dd3boh.outertune.ui.utils.LocalLandscape
import com.dd3boh.outertune.ui.utils.SideBySide
import com.dd3boh.outertune.ui.utils.QuietPullToRefreshBox

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun LibrarySongsScreen(
    navController: NavController,
    viewModel: LibrarySongsViewModel = hiltViewModel(),
    libraryFilterContent: @Composable (() -> Unit)? = null
) {
    Log.v("LibrarySongsScreen", "S_RC-1")
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val menuState = LocalMenuState.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val snackbarHostState = LocalSnackbarHostState.current

    var filter by rememberEnumPreference(SongFilterKey, SongFilter.LIKED)
    val localLibEnable by rememberPreference(LocalLibraryEnableKey, defaultValue = true)
    val (sortType, onSortTypeChange) = rememberEnumPreference(SongSortTypeKey, SongSortType.CREATE_DATE)
    val (sortDescending, onSortDescendingChange) = rememberPreference(SongSortDescendingKey, true)
    val swipeEnabled by rememberPreference(SwipeToQueueKey, true)

    val songs by viewModel.allSongs.collectAsState()
    val isPlaying by playerConnection.isPlaying.collectAsState()
    val isSyncingRemoteLikedSongs by viewModel.isSyncingRemoteLikedSongs.collectAsState()
    val isSyncingRemoteSongs by viewModel.isSyncingRemoteSongs.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val pullRefreshState = rememberPullToRefreshState()

    val lazyListState = rememberLazyListState()

    // multiselect
    var inSelectMode by rememberSaveable { mutableStateOf(false) }
    val selection = rememberSaveable(saver = KeptSelection.saver<String>()) { mutableStateListOf() }
    val onExitSelectionMode = {
        inSelectMode = false
        selection.clear()
    }
    // A selection too large to keep (KeptSelection) comes back empty, and select mode goes with it.
    LaunchedEffect(Unit) { if (inSelectMode && selection.isEmpty()) inSelectMode = false }
    // A selection whose songs have all left the list (taken out of the library, unliked) leaves
    // nothing to pick: out of the mode, not a "0/0 selected" bar over an empty list (5 Nov 2026).
    LaunchedEffect(inSelectMode, songs?.isEmpty()) {
        if (inSelectMode && songs?.isEmpty() == true) onExitSelectionMode()
    }
    if (inSelectMode) {
        ScreenBackHandler(onBack = onExitSelectionMode)
    }

    LaunchedEffect(songs) {
        selection.fastForEachReversed { songId ->
            if (songs?.find { it.id == songId } == null) {
                selection.remove(songId)
            }
        }
    }

    // Songs in the list more than once, for the button beside the count (issue #47): Liked and
    // Library only, which each have a way to take a song out. Downloaded has none.
    val savedTwicePlace = when (filter) {
        SongFilter.LIKED -> SavedTwicePlace.Liked
        SongFilter.LIBRARY -> SavedTwicePlace.Library
        SongFilter.DOWNLOADED -> null
    }.takeIf { Unreleased.SAVED_TWICE }
    val savedTwice = if (Unreleased.SAVED_TWICE) {
        rememberSavedTwiceCount(savedTwicePlace, songs) {
            val list = songs.orEmpty()
            when (savedTwicePlace) {
                SavedTwicePlace.Liked -> likedCopies(list)
                SavedTwicePlace.Library -> libraryCopies(list)
                else -> emptyList()
            }
        }
    } else 0

    LaunchedEffect(Unit) {
        when (filter) {
            SongFilter.LIKED -> viewModel.syncLikedSongs()
            SongFilter.LIBRARY -> viewModel.syncLibrarySongs()
            else -> return@LaunchedEffect
        }
    }

    // On a phone on its side the chips and the sort row share a line, a half each (Landscape.kt).
    val oneHeaderLine = LocalLandscape.current.active
    val filterContent = @Composable {
        ChipsRow(
            chips = listOf(
                SongFilter.LIKED to stringResource(R.string.filter_liked),
                SongFilter.LIBRARY to stringResource(R.string.filter_library),
                SongFilter.DOWNLOADED to stringResource(R.string.filter_downloaded)
            ),
            currentValue = filter,
            onValueUpdate = {
                filter = it
                if (it == SongFilter.LIKED) viewModel.syncLikedSongs()
                else if (it == SongFilter.LIBRARY) viewModel.syncLibrarySongs()
            },
            isLoading = { filter ->
                (filter == SongFilter.LIKED && isSyncingRemoteLikedSongs) || (filter == SongFilter.LIBRARY && isSyncingRemoteSongs)
            }
        )
    }

    val headerContent = @Composable {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(16.dp)
        ) {
            SortHeader(
                sortType = sortType,
                sortDescending = sortDescending,
                onSortTypeChange = onSortTypeChange,
                onSortDescendingChange = onSortDescendingChange,
                sortTypeText = { sortType ->
                    when (sortType) {
                        SongSortType.CREATE_DATE -> if (filter == SongFilter.LIKED) R.string.sort_by_like_date else R.string.sort_by_create_date
                        SongSortType.MODIFIED_DATE -> R.string.sort_by_date_modified
                        SongSortType.RELEASE_DATE -> R.string.sort_by_date_released
                        SongSortType.NAME -> R.string.sort_by_name
                        SongSortType.ARTIST -> R.string.sort_by_artist
                        SongSortType.PLAY_COUNT -> R.string.sort_by_play_count
                    }
                },
                modifier = Modifier.weight(1f)
            )

            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                songs?.let { songs ->
                    Text(
                        text = pluralStringResource(R.plurals.n_song, songs.size, songs.size),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.secondary,
                        maxLines = 1
                    )
                    if (savedTwice > 0 && savedTwicePlace != null) {
                        Spacer(Modifier.width(12.dp))
                        SavedTwiceButton(savedTwice, onClick = { navController.navigate(savedTwicePlace.route) })
                    }
                    Spacer(Modifier.width(4.dp))
                    ActionDropdown(
                        actions = listOf(
                            DropdownItem(
                                title = stringResource(R.string.library_filter),
                                leadingIcon = { Icon(Icons.Rounded.FilterAlt, null) },
                                action = {},
                                secondaryDropdown =
                                    listOf(
                                        DropdownItem(
                                            title = stringResource(R.string.filter_liked),
                                            leadingIcon = null,
                                            action = { filter = SongFilter.LIKED }
                                        ),
                                        DropdownItem(
                                            title = stringResource(R.string.filter_library),
                                            leadingIcon = null,
                                            action = { filter = SongFilter.LIBRARY }
                                        ),
                                        DropdownItem(
                                            title = stringResource(R.string.filter_downloaded),
                                            leadingIcon = null,
                                            action = { filter = SongFilter.DOWNLOADED }
                                        ),
                                    )
                            ),
                            DropdownItem(
                                title = stringResource(R.string.queue_all_songs),
                                leadingIcon = { Icon(Icons.Rounded.PlayArrow, null) },
                                action = {
                                    playerConnection.playQueue(
                                        ListQueue(
                                            title = context.getString(R.string.queue_all_songs),
                                            items = songs.map { it.toMediaMetadata() },
                                            startShuffled = false,
                                        ),
                                        origin = PlayOrigin.LIBRARY,
                                    )
                                }
                            ),
                            DropdownItem(
                                title = stringResource(R.string.shuffle),
                                leadingIcon = { Icon(Icons.Rounded.Shuffle, null) },
                                action = {
                                    playerConnection.playQueue(
                                        ListQueue(
                                            title = context.getString(R.string.queue_all_songs),
                                            items = songs.map { it.toMediaMetadata() },
                                            startShuffled = true,
                                        ),
                                        origin = PlayOrigin.LIBRARY,
                                    )
                                }
                            ),
                        ),
                    )
                }
            }
        }
    }

    // The pull stands aside while Android takes a long screenshot, whose scrolling it took for a pull, in a box of
    // its own so that nothing else is composed again as one starts (LongScreenshots.kt). The indicator is the screen's.
    QuietPullToRefreshBox(
        isRefreshing = isSyncingRemoteLikedSongs || isSyncingRemoteSongs,
        onRefresh = {
            when (filter) {
                SongFilter.LIKED -> viewModel.syncLikedSongs(true)
                SongFilter.LIBRARY -> viewModel.syncLibrarySongs(true)
                else -> return@QuietPullToRefreshBox
            }
        },
        modifier = Modifier.fillMaxSize(),
        state = pullRefreshState,
        indicator = {},
    ) {
        ScrollToTopManager(navController, lazyListState)
        // Two rows abreast when the phone is on its side, one otherwise (Landscape.kt).
        val columns = rememberListColumns()
        LazyColumn(
            state = lazyListState,
            contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
            modifier = Modifier.padding(bottom = if (inSelectMode) 64.dp else 0.dp)
        ) {
            item(
                key = "filter",
                contentType = CONTENT_TYPE_HEADER
            ) {
                Column(
                    modifier = Modifier.background(MaterialTheme.colorScheme.background)
                ) {
                    var showStoragePerm by remember {
                        mutableStateOf(context.checkSelfPermission(MEDIA_PERMISSION_LEVEL) != PackageManager.PERMISSION_GRANTED)
                    }
                    if (localLibEnable && showStoragePerm) {
                        StoragePermissionBanner(
                            onClick = {
                                showStoragePerm =
                                    false // allow user to hide error when clicked. This also makes the code a lot nicer too...
                                (context as MainActivity).permissionLauncher.launch(MEDIA_PERMISSION_LEVEL)
                            }
                        )
                    }
                    if (oneHeaderLine) {
                        SideBySide({ libraryFilterContent?.let { it() } ?: filterContent() }, { headerContent() })
                    } else {
                        libraryFilterContent?.let { it() } ?: filterContent()
                    }
                }
            }

            if (!oneHeaderLine) item(
                key = "header",
                contentType = CONTENT_TYPE_HEADER
            ) {
                headerContent()
            }

            songs?.let { songs ->
                if (songs.isEmpty()) {
                    item {
                        EmptyPlaceholder(
                            icon = Icons.Rounded.MusicNote,
                            // Said for the list picked above: "Library songs" under Liked read as if the library were empty.
                            text = stringResource(
                                when (filter) {
                                    SongFilter.LIKED -> R.string.library_song_empty_liked
                                    SongFilter.DOWNLOADED -> R.string.library_song_empty_downloaded
                                    SongFilter.LIBRARY -> R.string.library_song_empty
                                }
                            ),
                            modifier = Modifier.animateItem()
                        )
                    }
                }
                val thumbnailSize = (ListThumbnailSize.value * density.density).roundToInt()
                itemsInColumns(
                    items = songs,
                    columns = columns,
                    key = { _, item -> item.id },
                    contentType = { _, _ -> CONTENT_TYPE_SONG }
                ) { index, song ->
                    SongListItem(
                        song = song,
                        navController = navController,
                        snackbarHostState = snackbarHostState,

                        isActive = song.song.id == mediaMetadata?.id,
                        // Only the playing row hears of play and pause, so a tap on either composes
                        // that row and not every row on the page.
                        isPlaying = song.song.id == mediaMetadata?.id && isPlaying,
                        inSelectMode = inSelectMode,
                        isSelected = selection.contains(song.id),
                        onSelectedChange = {
                            inSelectMode = true
                            if (it) {
                                selection.add(song.id)
                            } else {
                                selection.remove(song.id)
                            }
                        },
                        swipeEnabled = swipeEnabled,

                        thumbnailSize = thumbnailSize,
                        onPlay = {
                            playerConnection.playQueue(
                                ListQueue(
                                    title = context.getString(R.string.queue_all_songs),
                                    items = songs.map { it.toMediaMetadata() },
                                    startIndex = index,
                                    songPicked = true,
                                ),
                                origin = PlayOrigin.LIBRARY,
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem()
                    )
                }
            }
        }
        LazyColumnScrollbar(
            state = lazyListState,
        )

        Indicator(
            isRefreshing = isSyncingRemoteLikedSongs || isSyncingRemoteSongs,
            state = pullRefreshState,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(LocalPlayerAwareWindowInsets.current.asPaddingValues()),
        )
        FloatingFooter(visible = inSelectMode && songs != null) {
            val s: List<Song> = (songs as Iterable<Song>).toList()
            SelectHeader(
                navController = navController,
                selectedItems = selection.mapNotNull { songId ->
                    s.find { it.id == songId }
                }.map { it.toMediaMetadata() },
                totalItemCount = s.size,
                onSelectAll = {
                    selection.clear()
                    selection.addAll(s.map { it.id })
                },
                onDeselectAll = { selection.clear() },
                menuState = menuState,
                onDismiss = onExitSelectionMode
            )
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .windowInsetsPadding(LocalPlayerAwareWindowInsets.current)
                .align(Alignment.BottomCenter)
        )
    }
}
