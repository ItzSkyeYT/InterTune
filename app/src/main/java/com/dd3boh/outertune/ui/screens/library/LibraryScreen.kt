package com.dd3boh.outertune.ui.screens.library

import com.dd3boh.outertune.ui.component.ScreenBackHandler
import android.content.pm.PackageManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarScrollBehavior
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
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import com.dd3boh.outertune.LocalMenuState
import com.dd3boh.outertune.LocalPlayerAwareWindowInsets
import com.dd3boh.outertune.LocalPlayerConnection
import com.dd3boh.outertune.MainActivity
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.CONTENT_TYPE_HEADER
import com.dd3boh.outertune.constants.CONTENT_TYPE_LIST
import com.dd3boh.outertune.constants.CONTENT_TYPE_PLAYLIST
import com.dd3boh.outertune.constants.DEFAULT_ENABLED_FILTERS
import com.dd3boh.outertune.constants.EnabledFiltersKey
import com.dd3boh.outertune.constants.GridThumbnailHeight
import com.dd3boh.outertune.constants.LibraryFilterKey
import com.dd3boh.outertune.constants.LibrarySortDescendingKey
import com.dd3boh.outertune.constants.LibrarySortType
import com.dd3boh.outertune.constants.LibrarySortTypeKey
import com.dd3boh.outertune.constants.PlaylistsOrderLockKey
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.constants.LibraryViewType
import com.dd3boh.outertune.constants.LibraryViewTypeKey
import com.dd3boh.outertune.constants.LocalLibraryEnableKey
import com.dd3boh.outertune.constants.ShowLikedAndDownloadedPlaylist
import com.dd3boh.outertune.db.entities.Album
import com.dd3boh.outertune.db.entities.Artist
import com.dd3boh.outertune.db.entities.Playlist
import com.dd3boh.outertune.db.entities.PlaylistEntity
import com.dd3boh.outertune.ui.component.ChipsLazyRow
import com.dd3boh.outertune.ui.component.EmptyPlaceholder
import com.dd3boh.outertune.ui.component.HideOnScrollFAB
import com.dd3boh.outertune.ui.dialog.CreatePlaylistDialog
import com.dd3boh.outertune.ui.component.LazyColumnScrollbar
import com.dd3boh.outertune.ui.component.LazyVerticalGridScrollbar
import com.dd3boh.outertune.ui.component.LibraryAlbumGridItem
import com.dd3boh.outertune.ui.component.LibraryAlbumListItem
import com.dd3boh.outertune.ui.component.LibraryArtistGridItem
import com.dd3boh.outertune.ui.component.LibraryArtistListItem
import com.dd3boh.outertune.ui.component.LibraryPlaylistGridItem
import com.dd3boh.outertune.ui.component.LibraryPlaylistListItem
import com.dd3boh.outertune.ui.component.OrderMoves
import com.dd3boh.outertune.ui.component.ScrollToTopManager
import com.dd3boh.outertune.ui.component.SortHeader
import com.dd3boh.outertune.ui.component.StoragePermissionBanner
import com.dd3boh.outertune.ui.component.button.IconButton
import com.dd3boh.outertune.ui.component.items.AutoPlaylistGridItem
import com.dd3boh.outertune.ui.component.items.AutoPlaylistListItem
import com.dd3boh.outertune.ui.screens.Screens
import com.dd3boh.outertune.ui.screens.Screens.LibraryFilter
import com.dd3boh.outertune.ui.utils.MEDIA_PERMISSION_LEVEL
import com.dd3boh.outertune.utils.rememberEnumPreference
import com.dd3boh.outertune.utils.rememberPreference
import com.dd3boh.outertune.viewmodels.LibraryViewModel
import com.dd3boh.outertune.ui.utils.LocalLandscape
import com.dd3boh.outertune.ui.utils.SameTextSize
import com.dd3boh.outertune.ui.utils.SideBySide
import com.dd3boh.outertune.ui.utils.LocalBannerInPlace
import com.dd3boh.outertune.ui.component.LibraryStorageBanner
import com.dd3boh.outertune.ui.utils.itemsInColumns
import com.dd3boh.outertune.ui.utils.rememberListColumns
import com.dd3boh.outertune.viewmodels.libraryKey
import com.dd3boh.outertune.ui.utils.QuietPullToRefreshBox
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyGridState
import sh.calvin.reorderable.rememberReorderableLazyListState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val context = LocalContext.current

    val playerConnection = LocalPlayerConnection.current ?: return
    val isPlaying by playerConnection.isPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()

    val coroutineScope = rememberCoroutineScope()

    var viewType by rememberEnumPreference(LibraryViewTypeKey, LibraryViewType.GRID)
    val enabledFilters by rememberPreference(EnabledFiltersKey, defaultValue = DEFAULT_ENABLED_FILTERS)
    var filter by rememberEnumPreference(LibraryFilterKey, LibraryFilter.ALL)
    val localLibEnable by rememberPreference(LocalLibraryEnableKey, defaultValue = true)

    val (storedSortType, onSortTypeChange) = rememberEnumPreference(LibrarySortTypeKey, LibrarySortType.CREATE_DATE)
    // A stored Custom order reads as Date added where it is not offered (Unreleased.PLAYLIST_ORDER).
    val sortType = if (storedSortType == LibrarySortType.CUSTOM && !Unreleased.PLAYLIST_ORDER) LibrarySortType.CREATE_DATE else storedSortType
    val (sortDescending, onSortDescendingChange) = rememberPreference(LibrarySortDescendingKey, true)
    // Custom order: everything here is dragged by its handle, as under Playlists, with the same lock;
    // one row to a line. It is one order with the Playlists page's (LibraryOrder).
    val customOrder = Unreleased.PLAYLIST_ORDER && sortType == LibrarySortType.CUSTOM
    var orderLocked by rememberPreference(PlaylistsOrderLockKey, defaultValue = false)
    val canDrag = customOrder && !orderLocked
    val (showLikedAndDownloadedPlaylist) = rememberPreference(ShowLikedAndDownloadedPlaylist, true)

    // Null until the albums, artists and playlists have all been read (#144): nothing is listed
    // before that, and the page is not called empty before it is known to be.
    val readItems by viewModel.allItems.collectAsState()
    val allItems = readItems.orEmpty()

    val isSyncingRemotePlaylists by viewModel.isSyncingRemotePlaylists.collectAsState()
    val isSyncingRemoteAlbums by viewModel.isSyncingRemoteAlbums.collectAsState()
    val isSyncingRemoteArtists by viewModel.isSyncingRemoteArtists.collectAsState()
    val isSyncingRemoteSongs by viewModel.isSyncingRemoteSongs.collectAsState()
    val isSyncingRemoteLikedSongs by viewModel.isSyncingRemoteLikedSongs.collectAsState()
    val pullRefreshState = rememberPullToRefreshState()

    val likedPlaylist = PlaylistEntity(id = "liked", name = stringResource(id = R.string.liked_songs))
    val downloadedPlaylist = PlaylistEntity(id = "downloaded", name = stringResource(id = R.string.downloaded_songs))
    val favouritesPlaylist = PlaylistEntity(id = "favourites", name = stringResource(id = R.string.favorite_artists))
    // One size for the names on their three tiles, side by side in the grid.
    val autoPlaylistTitles = remember { SameTextSize() }
    // The three in the order they are listed, and the picture of each, for the list view on its side.
    val autoPlaylists = listOf(likedPlaylist, downloadedPlaylist, favouritesPlaylist)
    val autoPlaylistIcons = mapOf(
        likedPlaylist.id to Icons.Rounded.Favorite,
        downloadedPlaylist.id to Icons.Rounded.CloudDownload,
        favouritesPlaylist.id to Icons.Rounded.Shuffle,
    )

    val lazyListState = rememberLazyListState()
    var showCreatePlaylistDialog by rememberSaveable { mutableStateOf(false) }

    if (showCreatePlaylistDialog) {
        // The same dialog as under Playlists, with the same way to Import from another app.
        CreatePlaylistDialog(onDismiss = { showCreatePlaylistDialog = false }, onImport = libraryImport(navController))
    }
    val lazyGridState = rememberLazyGridState()

    // The items as they are dragged, and the database's between drags, as under Playlists.
    val dragged = remember { mutableStateListOf<Any>() }
    // The order just dropped, until the list read back from the preferences has it.
    var droppedOrder by remember { mutableStateOf<List<Any>?>(null) }
    var wasDragging by remember { mutableStateOf(false) }
    val moveItem: (Any?, Any?) -> Unit = { fromKey, toKey ->
        // By key, not place: the headers and the three automatic playlists sit above the rows.
        val from = dragged.indexOfFirst { libraryKey(it) == fromKey }
        val to = dragged.indexOfFirst { libraryKey(it) == toKey }
        if (from >= 0 && to >= 0) dragged.add(to, dragged.removeAt(from))
    }
    val reorderableListState = rememberReorderableLazyListState(lazyListState) { from, to -> moveItem(from.key, to.key) }
    val reorderableGridState = rememberReorderableLazyGridState(lazyGridState) { from, to -> moveItem(from.key, to.key) }
    val dragging = reorderableListState.isAnyItemDragging || reorderableGridState.isAnyItemDragging
    // Where a drag ends, and after each Move up or Move down of TalkBack's: the order shown is kept, unless it is
    // the one [kept] already.
    fun keepShown(kept: List<Any>): Boolean {
        val shown = dragged.map(::libraryKey)
        if (!customOrder || shown == kept || shown.toSet() != kept.toSet()) return false
        droppedOrder = shown
        viewModel.saveCustomOrder(shown.map { it.toString() })
        return true
    }
    // TalkBack's way to arrange them (OrderMoves): one place, as a drag over the neighbour, kept as a drop is.
    val movesOf: (Any) -> OrderMoves = { key ->
        OrderMoves.of(dragged.indexOfFirst { libraryKey(it) == key }, dragged.size) { places ->
            val to = dragged.indexOfFirst { libraryKey(it) == key } + places
            if (to in dragged.indices) {
                moveItem(key, libraryKey(dragged[to]))
                keepShown(droppedOrder ?: allItems.map(::libraryKey))
            }
        }
    }
    LaunchedEffect(allItems, dragging) {
        if (dragging) {
            wasDragging = true
            return@LaunchedEffect
        }
        val keys = allItems.map(::libraryKey)
        if (wasDragging) {
            wasDragging = false
            if (keepShown(keys)) return@LaunchedEffect
        }
        // The rows stay where they were dropped until the order kept comes back, not the old one.
        val waiting = droppedOrder
        if (waiting != null && keys != waiting && keys.toSet() == waiting.toSet()) return@LaunchedEffect
        droppedOrder = null
        dragged.clear()
        dragged.addAll(allItems)
    }
    val shownItems: List<Any> = if (customOrder && dragged.isNotEmpty()) dragged else allItems

    // A row and a tile of the list of everything, with the handle each is dragged by in Custom order and its moves.
    val libraryRow: @Composable (Any, Modifier, Modifier?, OrderMoves?) -> Unit = { item, modifier, dragHandle, moves ->
        when (item) {
            is Album -> LibraryAlbumListItem(
                navController = navController,
                menuState = menuState,
                album = item,
                isActive = item.id == mediaMetadata?.album?.id,
                isPlaying = isPlaying,
                modifier = modifier,
                dragHandle = dragHandle,
                moves = moves,
            )

            is Artist -> LibraryArtistListItem(
                navController = navController,
                menuState = menuState,
                coroutineScope = coroutineScope,
                modifier = modifier,
                artist = item,
                dragHandle = dragHandle,
                moves = moves,
            )

            is Playlist -> LibraryPlaylistListItem(
                navController = navController,
                menuState = menuState,
                coroutineScope = coroutineScope,
                playlist = item,
                modifier = modifier,
                dragHandle = dragHandle,
                moves = moves,
            )

            else -> {}
        }
    }
    val libraryTile: @Composable (Any, Modifier, Modifier?, OrderMoves?) -> Unit = { item, modifier, dragHandle, moves ->
        when (item) {
            is Album -> LibraryAlbumGridItem(
                navController = navController,
                menuState = menuState,
                coroutineScope = coroutineScope,
                album = item,
                isActive = item.id == mediaMetadata?.album?.id,
                isPlaying = isPlaying,
                modifier = modifier,
                dragHandle = dragHandle,
                moves = moves,
            )

            is Artist -> LibraryArtistGridItem(
                navController = navController,
                menuState = menuState,
                coroutineScope = coroutineScope,
                modifier = modifier,
                artist = item,
                dragHandle = dragHandle,
                moves = moves,
            )

            is Playlist -> LibraryPlaylistGridItem(
                navController = navController,
                menuState = menuState,
                coroutineScope = coroutineScope,
                playlist = item,
                modifier = modifier,
                dragHandle = dragHandle,
                moves = moves,
            )

            else -> {}
        }
    }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val scrollToTop = backStackEntry?.savedStateHandle?.getStateFlow("scrollToTop", false)?.collectAsState()

    val filterString = when (filter) {
        LibraryFilter.ALBUMS -> stringResource(R.string.albums)
        LibraryFilter.ARTISTS -> stringResource(R.string.artists)
        LibraryFilter.PLAYLISTS -> stringResource(R.string.playlists)
        LibraryFilter.SONGS -> stringResource(R.string.songs)
        LibraryFilter.FOLDERS -> stringResource(R.string.folders)
        LibraryFilter.CACHED -> stringResource(R.string.filter_cached)
        LibraryFilter.PODCASTS -> stringResource(R.string.podcasts)
        LibraryFilter.ALL -> ""
    }

    val defaultFilter: Collection<Pair<LibraryFilter, String>> = Screens.getFilters(enabledFilters).map {
        when (it) {
            LibraryFilter.ALBUMS -> LibraryFilter.ALBUMS to stringResource(R.string.albums)
            LibraryFilter.ARTISTS -> LibraryFilter.ARTISTS to stringResource(R.string.artists)
            LibraryFilter.PLAYLISTS -> LibraryFilter.PLAYLISTS to stringResource(R.string.playlists)
            LibraryFilter.SONGS -> LibraryFilter.SONGS to stringResource(R.string.songs)
            LibraryFilter.CACHED -> LibraryFilter.CACHED to stringResource(R.string.filter_cached)
            LibraryFilter.FOLDERS -> LibraryFilter.FOLDERS to stringResource(R.string.folders)
            else -> LibraryFilter.ALL to stringResource(R.string.home) // there is no all filter, use as null value
        }
    }.filterNot { it.first == LibraryFilter.ALL } +
        // Podcasts after the others whenever the flag is on (Unreleased.PODCASTS), empty or not, and not in the chips
        // setting yet: it can't be hidden for now.
        if (Unreleased.PODCASTS) listOf(LibraryFilter.PODCASTS to stringResource(R.string.podcasts)) else emptyList()

    val chips = remember { SnapshotStateList<Pair<LibraryFilter, String>>() }

    var filterSelected by remember {
        mutableStateOf(filter)
    }

    LaunchedEffect(Unit) {
        if (filter == LibraryFilter.ALL)
            chips.addAll(defaultFilter)
        else
            chips.add(filter to filterString)
    }

    LaunchedEffect(filter) {
        if (filter == LibraryFilter.ALL) {
            defaultFilter.forEachIndexed { index, it ->
                if (!chips.contains(it)) chips.add(index, it)
            }
            filterSelected = LibraryFilter.ALL
        } else {
            filterSelected = filter
            chips.filter { it.first != filter }
                .onEach {
                    if (chips.contains(it)) chips.remove(it)
                }
        }
    }

    // On its side, a phone or a tablet, the chips and the sort row share a line, a half each (Landscape.kt).
    val oneHeaderLine = LocalLandscape.current.wide
    // The list view runs two rows abreast there, as Songs does.
    val columns = columnsWhileOrdering(rememberListColumns(), canDrag)
    val filterContent = @Composable {
        var showStoragePerm by remember {
            mutableStateOf(context.checkSelfPermission(MEDIA_PERMISSION_LEVEL) != PackageManager.PERMISSION_GRANTED)
        }

        Column {
            // On a tablet the line of chips and sort draws it across the whole width above them (SideBySide).
            if (localLibEnable && showStoragePerm && LocalBannerInPlace.current
            ) {
                StoragePermissionBanner(
                    onClick = {
                        showStoragePerm =
                            false // allow user to hide error when clicked. This also makes the code a lot nicer too...
                        (context as MainActivity).permissionLauncher.launch(MEDIA_PERMISSION_LEVEL)
                    }
                )
            }
            Row {
                ChipsLazyRow(
                    chips = chips,
                    currentValue = filter,
                    onValueUpdate = {
                        filter = if (filter == LibraryFilter.ALL)
                            it
                        else
                            LibraryFilter.ALL
                    },
                    modifier = Modifier.weight(1f),
                    selected = { it == filterSelected },
                    isLoading = { filter ->
                        (filter == LibraryFilter.PLAYLISTS && isSyncingRemotePlaylists)
                                || (filter == LibraryFilter.ALBUMS && isSyncingRemoteAlbums)
                                || (filter == LibraryFilter.ARTISTS && isSyncingRemoteArtists)
                                || (filter == LibraryFilter.SONGS && (isSyncingRemoteSongs || isSyncingRemoteLikedSongs))
                    }
                )

                if (filter != LibraryFilter.SONGS && filter != LibraryFilter.FOLDERS) {
                    IconButton(
                        onClick = {
                            viewType = viewType.toggle()
                        },
                        modifier = Modifier.padding(end = 6.dp)
                    ) {
                        Icon(
                            imageVector =
                                when (viewType) {
                                    LibraryViewType.LIST -> Icons.AutoMirrored.Rounded.List
                                    LibraryViewType.GRID -> Icons.Rounded.GridView
                                },
                            contentDescription = stringResource(if (viewType == LibraryViewType.LIST) R.string.view_as_list else R.string.view_as_grid)
                        )
                    }
                }
            }
        }
    }

    val headerContent = @Composable {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SortHeader(
                sortType = sortType,
                sortDescending = sortDescending,
                onSortTypeChange = onSortTypeChange,
                onSortDescendingChange = onSortDescendingChange,
                sortTypeText = { sortType ->
                    when (sortType) {
                        LibrarySortType.CREATE_DATE -> R.string.sort_by_create_date
                        LibrarySortType.NAME -> R.string.sort_by_name
                        LibrarySortType.CUSTOM -> R.string.sort_by_custom
                    }
                },
                offered = { it != LibrarySortType.CUSTOM || Unreleased.PLAYLIST_ORDER },
                modifier = Modifier.padding(start = 16.dp)
            )
            // The same lock as under Playlists, beside the sort: whether the rows can be dragged.
            if (customOrder) {
                IconButton(
                    onClick = { orderLocked = !orderLocked },
                    modifier = Modifier.padding(horizontal = 6.dp)
                ) {
                    Icon(
                        imageVector = if (orderLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                        contentDescription = stringResource(if (orderLocked) R.string.playlist_order_locked else R.string.playlist_order_unlocked)
                    )
                }
            }
        }
    }

    if (filter != LibraryFilter.ALL) {
        ScreenBackHandler {
            filter = LibraryFilter.ALL
        }
    }

    // A Podcasts chip kept from a build with podcasts, in one without them (Unreleased.PODCASTS): the Library as a whole.
    LaunchedEffect(filter) {
        if (!Unreleased.PODCASTS && filter == LibraryFilter.PODCASTS) filter = LibraryFilter.ALL
    }

    // scroll to top
    LaunchedEffect(scrollToTop?.value) {
        if (scrollToTop?.value == true) {
            when (viewType) {
                LibraryViewType.LIST -> lazyListState.animateScrollToItem(0)
                LibraryViewType.GRID -> lazyGridState.animateScrollToItem(0)
            }
            backStackEntry?.savedStateHandle?.set("scrollToTop", false)
        }
    }

    // The pull stands aside while Android takes a long screenshot, whose scrolling it took for a pull, in a box of
    // its own so that nothing else is composed again as one starts (LongScreenshots.kt). The indicator is the screen's.
    QuietPullToRefreshBox(
        isRefreshing = isSyncingRemotePlaylists || isSyncingRemoteAlbums || isSyncingRemoteArtists
                || isSyncingRemoteSongs || isSyncingRemoteLikedSongs,
        onRefresh = {
            viewModel.syncAll(true)
        },
        modifier = Modifier.fillMaxSize(),
        state = pullRefreshState,
        indicator = {},
    ) {
        when (filter) {
            LibraryFilter.ALBUMS ->
                LibraryAlbumsScreen(
                    navController,
                    libraryFilterContent = filterContent
                )

            LibraryFilter.ARTISTS ->
                LibraryArtistsScreen(
                    navController,
                    libraryFilterContent = filterContent
                )

            LibraryFilter.PLAYLISTS ->
                LibraryPlaylistsScreen(
                    navController,
                    libraryFilterContent = filterContent
                )

            LibraryFilter.SONGS ->
                LibrarySongsScreen(
                    navController,
                    libraryFilterContent = filterContent
                )

            LibraryFilter.CACHED ->
                LibraryCachedScreen(
                    navController,
                    libraryFilterContent = filterContent
                )

            LibraryFilter.FOLDERS ->
                LibraryFoldersScreen(
                    navController,
                    scrollBehavior,
                    filterContent = filterContent
                )

            // Never kept without the flag: see the effect above.
            LibraryFilter.PODCASTS -> if (Unreleased.PODCASTS) {
                LibraryPodcastsScreen(
                    navController,
                    libraryFilterContent = filterContent
                )
            }

            LibraryFilter.ALL -> {
                when (viewType) {
                    LibraryViewType.LIST -> ScrollToTopManager(navController, lazyListState)
                    LibraryViewType.GRID -> ScrollToTopManager(navController, lazyGridState)
                }
                when (viewType) {
                    LibraryViewType.LIST -> {
                        LazyColumn(
                            state = lazyListState,
                            contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues()
                        ) {
                            item(
                                key = "filter",
                                contentType = CONTENT_TYPE_HEADER
                            ) {
                                if (oneHeaderLine) {
                                    SideBySide({ filterContent() }, { headerContent() }, banner = { LibraryStorageBanner() })
                                } else {
                                    filterContent()
                                }
                            }

                            if (!oneHeaderLine) item(
                                key = "header",
                                contentType = CONTENT_TYPE_HEADER
                            ) {
                                headerContent()
                            }

                            // On its side these three are gathered into the list below, so that
                            // they run two abreast with it and not one to a line above it.
                            if (showLikedAndDownloadedPlaylist && columns == 1) {
                                item(
                                    key = likedPlaylist.id,
                                    contentType = { CONTENT_TYPE_PLAYLIST }
                                ) {
                                    AutoPlaylistListItem(
                                        playlist = likedPlaylist,
                                        thumbnail = Icons.Rounded.Favorite,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                navController.navigate("auto_playlist/${likedPlaylist.id}")
                                            }
                                            .animateItem()
                                    )
                                }

                                item(
                                    key = downloadedPlaylist.id,
                                    contentType = { CONTENT_TYPE_PLAYLIST }
                                ) {
                                    AutoPlaylistListItem(
                                        playlist = downloadedPlaylist,
                                        thumbnail = Icons.Rounded.CloudDownload,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                navController.navigate("auto_playlist/${downloadedPlaylist.id}")
                                            }
                                            .animateItem()
                                    )
                                }

                                item(
                                    key = favouritesPlaylist.id,
                                    contentType = { CONTENT_TYPE_PLAYLIST }
                                ) {
                                    AutoPlaylistListItem(
                                        playlist = favouritesPlaylist,
                                        thumbnail = Icons.Rounded.Shuffle,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                navController.navigate("auto_playlist/${favouritesPlaylist.id}")
                                            }
                                            .animateItem()
                                    )
                                }
                            }

                            allItems.let { allItems ->
                                if (readItems != null && allItems.isEmpty() && !showLikedAndDownloadedPlaylist) {
                                    item {
                                        EmptyPlaceholder(
                                            icon = Icons.AutoMirrored.Rounded.List,
                                            text = stringResource(R.string.library_empty),
                                            modifier = Modifier.animateItem()
                                        )
                                    }
                                }

                                // Each item once already (LibraryViewModel.allItems), and known by
                                // what it is rather than by its hash: a row is no longer made anew
                                // when anything about its item changes.
                                val gathered: List<Any> =
                                    if (showLikedAndDownloadedPlaylist && columns > 1) {
                                        autoPlaylists + shownItems
                                    } else {
                                        shownItems
                                    }
                                itemsInColumns(
                                    items = gathered,
                                    columns = columns,
                                    key = { _, item -> if (item is PlaylistEntity) item.id else libraryKey(item) },
                                    contentType = { _, _ -> CONTENT_TYPE_LIST }
                                ) { _, item ->
                                    if (item is PlaylistEntity) {
                                        AutoPlaylistListItem(
                                            playlist = item,
                                            thumbnail = autoPlaylistIcons.getValue(item.id),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    navController.navigate("auto_playlist/${item.id}")
                                                }
                                        )
                                    } else if (canDrag && columns == 1) {
                                        ReorderableItem(state = reorderableListState, key = libraryKey(item)) {
                                            libraryRow(item, Modifier, Modifier.draggableHandle(), movesOf(libraryKey(item)))
                                        }
                                    } else {
                                        libraryRow(item, Modifier.animateItem(), null, null)
                                    }
                                }
                            }
                        }
                        LazyColumnScrollbar(
                            state = lazyListState,
                        )
                    }

                    LibraryViewType.GRID -> {
                        LazyVerticalGrid(
                            state = lazyGridState,
                            columns = GridCells.Adaptive(minSize = GridThumbnailHeight + 24.dp),
                            contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues()
                        ) {
                            item(
                                key = "filter",
                                span = { GridItemSpan(maxLineSpan) },
                                contentType = CONTENT_TYPE_HEADER
                            ) {
                                if (oneHeaderLine) {
                                    SideBySide({ filterContent() }, { headerContent() }, banner = { LibraryStorageBanner() })
                                } else {
                                    filterContent()
                                }
                            }

                            if (!oneHeaderLine) item(
                                key = "header",
                                span = { GridItemSpan(maxLineSpan) },
                                contentType = CONTENT_TYPE_HEADER
                            ) {
                                headerContent()
                            }

                            if (showLikedAndDownloadedPlaylist) {
                                item(
                                    key = likedPlaylist.id,
                                    contentType = { CONTENT_TYPE_PLAYLIST }
                                ) {
                                    AutoPlaylistGridItem(
                                        playlist = likedPlaylist,
                                        thumbnail = Icons.Rounded.Favorite,
                                        fillMaxWidth = true,
                                        titleSize = autoPlaylistTitles,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                navController.navigate("auto_playlist/${likedPlaylist.id}")
                                            }
                                            .animateItem()
                                    )
                                }

                                item(
                                    key = downloadedPlaylist.id,
                                    contentType = { CONTENT_TYPE_PLAYLIST }
                                ) {
                                    AutoPlaylistGridItem(
                                        playlist = downloadedPlaylist,
                                        thumbnail = Icons.Rounded.CloudDownload,
                                        fillMaxWidth = true,
                                        titleSize = autoPlaylistTitles,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                navController.navigate("auto_playlist/${downloadedPlaylist.id}")
                                            }
                                            .animateItem()
                                    )
                                }

                                item(
                                    key = favouritesPlaylist.id,
                                    contentType = { CONTENT_TYPE_PLAYLIST }
                                ) {
                                    AutoPlaylistGridItem(
                                        playlist = favouritesPlaylist,
                                        thumbnail = Icons.Rounded.Shuffle,
                                        fillMaxWidth = true,
                                        titleSize = autoPlaylistTitles,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                navController.navigate("auto_playlist/${favouritesPlaylist.id}")
                                            }
                                            .animateItem()
                                    )
                                }
                            }

                            allItems.let { allItems ->
                                if (readItems != null && allItems.isEmpty() && !showLikedAndDownloadedPlaylist) {
                                    item {
                                        EmptyPlaceholder(
                                            icon = Icons.AutoMirrored.Rounded.List,
                                            text = stringResource(R.string.library_empty),
                                            modifier = Modifier.animateItem()
                                        )
                                    }
                                }

                                items(
                                    items = shownItems,
                                    key = { libraryKey(it) },
                                    contentType = { CONTENT_TYPE_LIST }
                                ) { item ->
                                    if (canDrag) {
                                        ReorderableItem(state = reorderableGridState, key = libraryKey(item)) {
                                            libraryTile(item, Modifier, Modifier.draggableHandle(), movesOf(libraryKey(item)))
                                        }
                                    } else {
                                        libraryTile(item, Modifier.animateItem(), null, null)
                                    }
                                }
                            }
                        }
                        LazyVerticalGridScrollbar(
                            state = lazyGridState,
                        )
                    }
                }
            }
        }

        // Only on the combined view. The Playlists filter draws its own, and the other filters
        // are lists of things a plus button cannot make: a new artist is not a thing to create.
        if (filter == LibraryFilter.ALL) {
            when (viewType) {
                LibraryViewType.LIST -> HideOnScrollFAB(
                    lazyListState = lazyListState,
                    icon = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.create_playlist),
                    onClick = { showCreatePlaylistDialog = true },
                )

                LibraryViewType.GRID -> HideOnScrollFAB(
                    lazyListState = lazyGridState,
                    icon = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.create_playlist),
                    onClick = { showCreatePlaylistDialog = true },
                )
            }
        }

        Indicator(
            isRefreshing = isSyncingRemotePlaylists || isSyncingRemoteAlbums || isSyncingRemoteArtists
                    || isSyncingRemoteSongs || isSyncingRemoteLikedSongs,
            state = pullRefreshState,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(LocalPlayerAwareWindowInsets.current.asPaddingValues()),
        )
    }
}
