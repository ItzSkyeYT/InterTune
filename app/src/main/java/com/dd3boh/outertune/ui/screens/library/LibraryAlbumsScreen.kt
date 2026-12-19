package com.dd3boh.outertune.ui.screens.library

import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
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
import com.dd3boh.outertune.constants.AlbumFilter
import com.dd3boh.outertune.constants.AlbumFilterKey
import com.dd3boh.outertune.constants.AlbumSortDescendingKey
import com.dd3boh.outertune.constants.AlbumSortType
import com.dd3boh.outertune.constants.AlbumSortTypeKey
import com.dd3boh.outertune.constants.AlbumsOrderLockKey
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.db.entities.Album
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyGridState
import sh.calvin.reorderable.rememberReorderableLazyListState
import com.dd3boh.outertune.constants.AlbumViewTypeKey
import com.dd3boh.outertune.constants.CONTENT_TYPE_ALBUM
import com.dd3boh.outertune.constants.CONTENT_TYPE_HEADER
import com.dd3boh.outertune.constants.GridThumbnailHeight
import com.dd3boh.outertune.constants.LibraryViewType
import com.dd3boh.outertune.constants.LibraryViewTypeKey
import com.dd3boh.outertune.constants.LocalLibraryEnableKey
import com.dd3boh.outertune.ui.component.ChipsRow
import com.dd3boh.outertune.ui.component.EmptyPlaceholder
import com.dd3boh.outertune.ui.component.LazyColumnScrollbar
import com.dd3boh.outertune.ui.component.LazyVerticalGridScrollbar
import com.dd3boh.outertune.ui.component.LibraryAlbumGridItem
import com.dd3boh.outertune.ui.component.LibraryAlbumListItem
import com.dd3boh.outertune.ui.component.OrderMoves
import com.dd3boh.outertune.ui.component.ScrollToTopManager
import com.dd3boh.outertune.ui.component.SortHeader
import com.dd3boh.outertune.ui.component.StoragePermissionBanner
import com.dd3boh.outertune.ui.component.button.IconButton
import com.dd3boh.outertune.ui.menu.ActionDropdown
import com.dd3boh.outertune.ui.menu.DropdownItem
import com.dd3boh.outertune.ui.utils.MEDIA_PERMISSION_LEVEL
import com.dd3boh.outertune.utils.rememberEnumPreference
import com.dd3boh.outertune.utils.rememberPreference
import com.dd3boh.outertune.viewmodels.LibraryAlbumsViewModel
import com.dd3boh.outertune.ui.utils.LocalLandscape
import com.dd3boh.outertune.ui.utils.SideBySide
import com.dd3boh.outertune.ui.utils.LocalBannerInPlace
import com.dd3boh.outertune.ui.component.LibraryStorageBanner
import com.dd3boh.outertune.ui.utils.itemsInColumns
import com.dd3boh.outertune.ui.utils.rememberListColumns
import com.dd3boh.outertune.ui.utils.QuietPullToRefreshBox

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryAlbumsScreen(
    navController: NavController,
    viewModel: LibraryAlbumsViewModel = hiltViewModel(),
    libraryFilterContent: @Composable() (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val menuState = LocalMenuState.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val isPlaying by playerConnection.isPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()

    val coroutineScope = rememberCoroutineScope()

    var filter by rememberEnumPreference(AlbumFilterKey, AlbumFilter.LIKED)
    var albumViewType by rememberEnumPreference(AlbumViewTypeKey, LibraryViewType.GRID)
    val libraryViewType by rememberEnumPreference(LibraryViewTypeKey, LibraryViewType.GRID)
    val viewType = if (libraryFilterContent != null) libraryViewType else albumViewType

    val (storedSortType, onSortTypeChange) = rememberEnumPreference(AlbumSortTypeKey, AlbumSortType.CREATE_DATE)
    // A stored Custom order reads as Date added where it is not offered (Unreleased.PLAYLIST_ORDER).
    val sortType = if (storedSortType == AlbumSortType.CUSTOM && !Unreleased.PLAYLIST_ORDER) AlbumSortType.CREATE_DATE else storedSortType
    val (sortDescending, onSortDescendingChange) = rememberPreference(AlbumSortDescendingKey, true)
    // Custom order: the albums are dragged by their handles as the playlists are, with a lock of their
    // own; only the liked ones, which the Library page shows in the same order, and one row to a line.
    val customOrder = Unreleased.PLAYLIST_ORDER && sortType == AlbumSortType.CUSTOM
    var orderLocked by rememberPreference(AlbumsOrderLockKey, defaultValue = false)
    val canDrag = customOrder && !orderLocked && filter == AlbumFilter.LIKED
    val localLibEnable by rememberPreference(LocalLibraryEnableKey, defaultValue = true)

    val albums by viewModel.allAlbums.collectAsState()
    val isSyncingLibraryAlbums by viewModel.isSyncingRemoteAlbums.collectAsState()
    val pullRefreshState = rememberPullToRefreshState()

    val lazyListState = rememberLazyListState()
    val lazyGridState = rememberLazyGridState()

    // The albums as they are dragged, and the database's between drags, as the playlists.
    val dragged = remember { mutableStateListOf<Album>() }
    // The order just dropped, until the list read back from the preferences has it.
    var droppedOrder by remember { mutableStateOf<List<String>?>(null) }
    var wasDragging by remember { mutableStateOf(false) }
    val moveRow: (Any?, Any?) -> Unit = { fromKey, toKey ->
        // By key, not place: the headers sit above the rows.
        val from = dragged.indexOfFirst { it.id == fromKey }
        val to = dragged.indexOfFirst { it.id == toKey }
        if (from >= 0 && to >= 0) dragged.add(to, dragged.removeAt(from))
    }
    val reorderableListState = rememberReorderableLazyListState(lazyListState) { from, to -> moveRow(from.key, to.key) }
    val reorderableGridState = rememberReorderableLazyGridState(lazyGridState) { from, to -> moveRow(from.key, to.key) }
    val dragging = reorderableListState.isAnyItemDragging || reorderableGridState.isAnyItemDragging
    // Where a drag ends, and after each Move up or Move down of TalkBack's: the order shown is kept, unless it is
    // the one [kept] already.
    fun keepShown(kept: List<String>): Boolean {
        val shown = dragged.map { it.id }
        if (!customOrder || shown == kept || shown.toSet() != kept.toSet()) return false
        droppedOrder = shown
        viewModel.saveCustomOrder(shown)
        return true
    }
    // TalkBack's way to arrange them (OrderMoves): one place, as a drag over the neighbour, kept as a drop is.
    val movesOf: (String) -> OrderMoves = { id ->
        OrderMoves.of(dragged.indexOfFirst { it.id == id }, dragged.size) { places ->
            val to = dragged.indexOfFirst { it.id == id } + places
            if (to in dragged.indices) {
                moveRow(id, dragged[to].id)
                keepShown(droppedOrder ?: albums.orEmpty().map { it.id })
            }
        }
    }
    LaunchedEffect(albums, dragging) {
        if (dragging) {
            wasDragging = true
            return@LaunchedEffect
        }
        val listed = albums ?: return@LaunchedEffect
        val ids = listed.map { it.id }
        if (wasDragging) {
            wasDragging = false
            if (keepShown(ids)) return@LaunchedEffect
        }
        // The rows stay where they were dropped until the order kept comes back, not the old one.
        val waiting = droppedOrder
        if (waiting != null && ids != waiting && ids.toSet() == waiting.toSet()) return@LaunchedEffect
        droppedOrder = null
        dragged.clear()
        dragged.addAll(listed)
    }
    val shownAlbums: List<Album>? = if (customOrder && dragged.isNotEmpty()) dragged else albums

    LaunchedEffect(Unit) { viewModel.syncAlbums() }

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
            if (localLibEnable && showStoragePerm && LocalBannerInPlace.current) {
                StoragePermissionBanner(
                    onClick = {
                        showStoragePerm =
                            false // allow user to hide error when clicked. This also makes the code a lot nicer too...
                        (context as MainActivity).permissionLauncher.launch(MEDIA_PERMISSION_LEVEL)
                    }
                )
            }
            Row {
                ChipsRow(
                    chips = listOf(
                        AlbumFilter.LIKED to stringResource(R.string.filter_liked),
                        AlbumFilter.LIBRARY to stringResource(R.string.filter_library),
                        AlbumFilter.DOWNLOADED to stringResource(R.string.filter_downloaded)
                    ),
                    currentValue = filter,
                    onValueUpdate = {
                        filter = it
                        if (it == AlbumFilter.LIBRARY) viewModel.syncAlbums()
                    },
                    modifier = Modifier.weight(1f),
                    isLoading = { filter -> filter == AlbumFilter.LIBRARY && isSyncingLibraryAlbums }
                )

                IconButton(
                    onClick = {
                        albumViewType = albumViewType.toggle()
                    },
                    modifier = Modifier.padding(end = 6.dp)
                ) {
                    Icon(
                        imageVector =
                            when (albumViewType) {
                                LibraryViewType.LIST -> Icons.AutoMirrored.Rounded.List
                                LibraryViewType.GRID -> Icons.Rounded.GridView
                            },
                        contentDescription = stringResource(if (albumViewType == LibraryViewType.LIST) R.string.view_as_list else R.string.view_as_grid)
                    )
                }
            }
        }
    }

    val headerContent = @Composable {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp)
        ) {
            // The sort and, in Custom order, the lock right after it, as on the Playlists page.
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                SortHeader(
                    sortType = sortType,
                    sortDescending = sortDescending,
                    onSortTypeChange = onSortTypeChange,
                    onSortDescendingChange = onSortDescendingChange,
                    sortTypeText = { sortType ->
                        when (sortType) {
                            AlbumSortType.CREATE_DATE -> R.string.sort_by_create_date
                            AlbumSortType.NAME -> R.string.sort_by_name
                            AlbumSortType.ARTIST -> R.string.sort_by_artist
                            AlbumSortType.YEAR -> R.string.sort_by_year
                            AlbumSortType.SONG_COUNT -> R.string.sort_by_song_count
                            AlbumSortType.LENGTH -> R.string.sort_by_length
                            AlbumSortType.CUSTOM -> R.string.sort_by_custom
                        }
                    },
                    offered = { it != AlbumSortType.CUSTOM || Unreleased.PLAYLIST_ORDER },
                )
                // The page's own lock, beside the sort as the playlists' is: whether the rows can be dragged.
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

            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                shownAlbums?.let { albums ->
                    Text(
                        text = pluralStringResource(R.plurals.n_album, albums.size, albums.size),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.secondary,
                        maxLines = 1
                    )
                }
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
                                        action = { filter = AlbumFilter.LIKED }
                                    ),
                                    DropdownItem(
                                        title = stringResource(R.string.filter_library),
                                        leadingIcon = null,
                                        action = { filter = AlbumFilter.LIBRARY }
                                    ),
                                    DropdownItem(
                                        title = stringResource(R.string.filter_downloaded),
                                        leadingIcon = null,
                                        action = { filter = AlbumFilter.DOWNLOADED }
                                    ),
                                ),
                        ),
                    )
                )
            }
        }
    }

    // The pull stands aside while Android takes a long screenshot, whose scrolling it took for a pull, in a box of
    // its own so that nothing else is composed again as one starts (LongScreenshots.kt). The indicator is the screen's.
    QuietPullToRefreshBox(
        isRefreshing = isSyncingLibraryAlbums,
        onRefresh = {
            viewModel.syncAlbums(true)
        },
        modifier = Modifier.fillMaxSize(),
        state = pullRefreshState,
        indicator = {},
    ) {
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
                            SideBySide({ libraryFilterContent?.let { it() } ?: filterContent() }, { headerContent() }, banner = { LibraryStorageBanner() })
                        } else {
                            libraryFilterContent?.let { it() } ?: filterContent()
                        }
                    }

                    if (!oneHeaderLine) item(
                        key = "header",
                        contentType = CONTENT_TYPE_HEADER
                    ) {
                        headerContent()
                    }

                    shownAlbums?.let { albums ->
                        if (albums.isEmpty()) {
                            item {
                                EmptyPlaceholder(
                                    icon = Icons.Rounded.Album,
                                    text = stringResource(R.string.library_album_empty),
                                    modifier = Modifier.animateItem()
                                )
                            }
                        }
                        itemsInColumns(
                            items = albums,
                            columns = columns,
                            key = { _, album -> album.id },
                            contentType = { _, _ -> CONTENT_TYPE_ALBUM }
                        ) { _, album ->
                            if (canDrag && columns == 1) {
                                ReorderableItem(state = reorderableListState, key = album.id) {
                                    LibraryAlbumListItem(
                                        navController = navController,
                                        menuState = menuState,
                                        album = album,
                                        isActive = album.id == mediaMetadata?.album?.id,
                                        isPlaying = isPlaying,
                                        dragHandle = Modifier.draggableHandle(),
                                        moves = movesOf(album.id),
                                    )
                                }
                            } else {
                                LibraryAlbumListItem(
                                    navController = navController,
                                    menuState = menuState,
                                    album = album,
                                    isActive = album.id == mediaMetadata?.album?.id,
                                    isPlaying = isPlaying,
                                    modifier = Modifier.animateItem()
                                )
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
                            SideBySide({ libraryFilterContent?.let { it() } ?: filterContent() }, { headerContent() }, banner = { LibraryStorageBanner() })
                        } else {
                            libraryFilterContent?.let { it() } ?: filterContent()
                        }
                    }

                    if (!oneHeaderLine) item(
                        key = "header",
                        span = { GridItemSpan(maxLineSpan) },
                        contentType = CONTENT_TYPE_HEADER
                    ) {
                        headerContent()
                    }

                    shownAlbums?.let { albums ->
                        if (albums.isEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                EmptyPlaceholder(
                                    icon = Icons.Rounded.Album,
                                    text = stringResource(R.string.library_album_empty),
                                    modifier = Modifier.animateItem()
                                )
                            }
                        }
                        items(
                            items = albums,
                            key = { it.id },
                            contentType = { CONTENT_TYPE_ALBUM }
                        ) { album ->
                            if (canDrag) {
                                ReorderableItem(state = reorderableGridState, key = album.id) {
                                    LibraryAlbumGridItem(
                                        navController = navController,
                                        menuState = menuState,
                                        coroutineScope = coroutineScope,
                                        album = album,
                                        isActive = album.id == mediaMetadata?.album?.id,
                                        isPlaying = isPlaying,
                                        dragHandle = Modifier.draggableHandle(),
                                        moves = movesOf(album.id),
                                    )
                                }
                            } else {
                                LibraryAlbumGridItem(
                                    navController = navController,
                                    menuState = menuState,
                                    coroutineScope = coroutineScope,
                                    album = album,
                                    isActive = album.id == mediaMetadata?.album?.id,
                                    isPlaying = isPlaying,
                                    modifier = Modifier.animateItem()
                                )
                            }
                        }
                    }
                }
                LazyVerticalGridScrollbar(
                    state = lazyGridState,
                )
            }
        }

        Indicator(
            isRefreshing = isSyncingLibraryAlbums,
            state = pullRefreshState,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(LocalPlayerAwareWindowInsets.current.asPaddingValues()),
        )
    }
}
