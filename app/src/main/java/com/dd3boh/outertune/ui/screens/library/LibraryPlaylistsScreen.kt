package com.dd3boh.outertune.ui.screens.library

import android.content.pm.PackageManager
import android.util.Log
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Input
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.runtime.mutableStateListOf
import com.dd3boh.outertune.constants.PlaylistsOrderLockKey
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.ui.component.button.IconButton
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyGridState
import sh.calvin.reorderable.rememberReorderableLazyListState
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.dd3boh.outertune.LocalMenuState
import com.dd3boh.outertune.LocalPlayerAwareWindowInsets
import com.dd3boh.outertune.MainActivity
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.CONTENT_TYPE_HEADER
import com.dd3boh.outertune.constants.CONTENT_TYPE_PLAYLIST
import com.dd3boh.outertune.constants.GridThumbnailHeight
import com.dd3boh.outertune.constants.LibraryViewType
import com.dd3boh.outertune.constants.LibraryViewTypeKey
import com.dd3boh.outertune.constants.LocalLibraryEnableKey
import com.dd3boh.outertune.constants.PlaylistFilter
import com.dd3boh.outertune.constants.PlaylistFilterKey
import com.dd3boh.outertune.constants.PlaylistSortDescendingKey
import com.dd3boh.outertune.constants.PlaylistSortType
import com.dd3boh.outertune.constants.PlaylistSortTypeKey
import com.dd3boh.outertune.constants.PlaylistViewTypeKey
import com.dd3boh.outertune.constants.ShowLikedAndDownloadedPlaylist
import com.dd3boh.outertune.db.entities.Playlist
import com.dd3boh.outertune.db.entities.PlaylistEntity
import com.dd3boh.outertune.ui.component.HideOnScrollFAB
import com.dd3boh.outertune.ui.component.ChipsRow
import com.dd3boh.outertune.ui.component.EmptyPlaceholder
import com.dd3boh.outertune.ui.component.LazyColumnScrollbar
import com.dd3boh.outertune.ui.component.LazyVerticalGridScrollbar
import com.dd3boh.outertune.ui.component.LibraryPlaylistGridItem
import com.dd3boh.outertune.ui.component.LibraryPlaylistListItem
import com.dd3boh.outertune.ui.component.OrderMoves
import com.dd3boh.outertune.ui.component.ScrollToTopManager
import com.dd3boh.outertune.ui.component.SortHeader
import com.dd3boh.outertune.ui.component.StoragePermissionBanner
import com.dd3boh.outertune.ui.component.items.AutoPlaylistGridItem
import com.dd3boh.outertune.ui.component.items.AutoPlaylistListItem
import com.dd3boh.outertune.ui.dialog.CreatePlaylistDialog
import com.dd3boh.outertune.ui.dialog.ImportM3uDialog
import com.dd3boh.outertune.ui.menu.ActionDropdown
import com.dd3boh.outertune.ui.menu.DropdownItem
import com.dd3boh.outertune.ui.utils.MEDIA_PERMISSION_LEVEL
import com.dd3boh.outertune.utils.rememberEnumPreference
import com.dd3boh.outertune.utils.rememberPreference
import com.dd3boh.outertune.viewmodels.LibraryPlaylistsViewModel
import com.dd3boh.outertune.ui.utils.LocalLandscape
import com.dd3boh.outertune.ui.screens.walkthrough.Tour
import com.dd3boh.outertune.ui.screens.walkthrough.tourTarget
import com.dd3boh.outertune.ui.utils.SameTextSize
import com.dd3boh.outertune.ui.utils.SideBySide
import com.dd3boh.outertune.ui.utils.LocalBannerInPlace
import com.dd3boh.outertune.ui.component.LibraryStorageBanner
import com.dd3boh.outertune.ui.utils.itemsInColumns
import com.dd3boh.outertune.ui.utils.rememberListColumns
import com.dd3boh.outertune.ui.utils.QuietPullToRefreshBox

/**
 * Import from another app from the Library: the screen Settings > Backup and restore opens, for more
 * playlists after the ones brought over in setup. After setup it was only in Settings, where two
 * people with a CSV for more playlists never looked (#340). Null in a build without the import
 * (Unreleased.LIBRARY_IMPORT), whose graph has no such screen to go to.
 */
internal fun libraryImport(navController: NavController): (() -> Unit)? =
    if (Unreleased.LIBRARY_IMPORT) ({ navController.navigate("settings/backup/import") }) else null

/** The Library's way to Import from another app where it has no playlists: setup's kind of button for it. */
@Composable
private fun ImportButton(onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
        Icon(Icons.Rounded.LibraryAdd, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Text(stringResource(R.string.import_library_title))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryPlaylistsScreen(
    navController: NavController,
    viewModel: LibraryPlaylistsViewModel = hiltViewModel(),
    libraryFilterContent: @Composable() (() -> Unit)? = null,
) {
    Log.v("LibraryPlaylistsScreen", "LP_RC-1")
    val context = LocalContext.current
    val menuState = LocalMenuState.current
    val coroutineScope = rememberCoroutineScope()

    // Not forced to Library when shown inside the Library tab any more. That write ran on every
    // composition, so Filter > Downloaded there flipped straight back; the Albums and Artists
    // lists leave their filter to the same menu.
    var filter by rememberEnumPreference(PlaylistFilterKey, PlaylistFilter.LIBRARY)
    val localLibEnable by rememberPreference(LocalLibraryEnableKey, defaultValue = true)

    var playlistViewType by rememberEnumPreference(PlaylistViewTypeKey, LibraryViewType.GRID)
    val libraryViewType by rememberEnumPreference(LibraryViewTypeKey, LibraryViewType.GRID)
    val viewType = if (libraryFilterContent != null) libraryViewType else playlistViewType

    val (storedSortType, onSortTypeChange) = rememberEnumPreference(PlaylistSortTypeKey, PlaylistSortType.CREATE_DATE)
    // A stored Custom order reads as Date added where it is not offered (Unreleased.PLAYLIST_ORDER).
    val sortType = if (storedSortType == PlaylistSortType.CUSTOM && !Unreleased.PLAYLIST_ORDER) PlaylistSortType.CREATE_DATE else storedSortType
    val (sortDescending, onSortDescendingChange) = rememberPreference(PlaylistSortDescendingKey, true)
    // Custom order: the playlists are dragged by their handles as a playlist's songs are, with the
    // same lock; only the whole library's list, and one row to a line.
    val customOrder = Unreleased.PLAYLIST_ORDER && sortType == PlaylistSortType.CUSTOM
    var orderLocked by rememberPreference(PlaylistsOrderLockKey, defaultValue = false)
    val canDrag = customOrder && !orderLocked && filter == PlaylistFilter.LIBRARY
    val (showLikedAndDownloadedPlaylist) = rememberPreference(ShowLikedAndDownloadedPlaylist, true)

    val playlists by viewModel.allPlaylists.collectAsState()
    val isSyncingRemotePlaylists by viewModel.isSyncingRemotePlaylists.collectAsState()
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
    val lazyGridState = rememberLazyGridState()

    // The playlists as they are dragged, and the database's between drags, as a playlist's songs.
    val dragged = remember { mutableStateListOf<Playlist>() }
    // The order just dropped, until the list read back from the preferences has it.
    var droppedOrder by remember { mutableStateOf<List<String>?>(null) }
    var wasDragging by remember { mutableStateOf(false) }
    val moveRow: (Any?, Any?) -> Unit = { fromKey, toKey ->
        // By key, not place: the headers and the three automatic playlists sit above the rows.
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
                keepShown(droppedOrder ?: playlists.orEmpty().map { it.id })
            }
        }
    }
    LaunchedEffect(playlists, dragging) {
        if (dragging) {
            wasDragging = true
            return@LaunchedEffect
        }
        val listed = playlists ?: return@LaunchedEffect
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
    val shownPlaylists: List<Playlist>? = if (customOrder && dragged.isNotEmpty()) dragged else playlists

    var showImportM3uDialog by rememberSaveable { mutableStateOf(false) }
    var showCreatePlaylistDialog by rememberSaveable { mutableStateOf(false) }
    // Beside every way to make a playlist here: the plus's dialog, the menu, and the page with none.
    val importPlaylists = remember(navController) { libraryImport(navController) }

    LaunchedEffect(Unit) { viewModel.syncPlaylists() }

    if (showCreatePlaylistDialog) {
        CreatePlaylistDialog(
            onDismiss = { showCreatePlaylistDialog = false },
            onImport = importPlaylists,
        )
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
                        PlaylistFilter.LIBRARY to stringResource(R.string.filter_library),
                        PlaylistFilter.DOWNLOADED to stringResource(R.string.filter_downloaded)
                    ),
                    currentValue = filter,
                    onValueUpdate = {
                        filter = it
                        if (it == PlaylistFilter.LIBRARY) viewModel.syncPlaylists()
                    },
                    isLoading = { filter ->
                        filter == PlaylistFilter.LIBRARY && isSyncingRemotePlaylists
                    }
                )
            }
        }
    }

    // TODO: full migration to flow row?
    val headerContent = @Composable {
        FlowRow(
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 16.dp, end = 8.dp, bottom = 16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SortHeader(
                    sortType = sortType,
                    sortDescending = sortDescending,
                    onSortTypeChange = onSortTypeChange,
                    onSortDescendingChange = onSortDescendingChange,
                    sortTypeText = { sortType ->
                        when (sortType) {
                            PlaylistSortType.CREATE_DATE -> R.string.sort_by_create_date
                            PlaylistSortType.NAME -> R.string.sort_by_name
                            PlaylistSortType.SONG_COUNT -> R.string.sort_by_song_count
                            PlaylistSortType.CUSTOM -> R.string.sort_by_custom
                        }
                    },
                    offered = { it != PlaylistSortType.CUSTOM || Unreleased.PLAYLIST_ORDER },
                    // Where What's new's "Your library in your own order" leads: Custom order is chosen here.
                    modifier = Modifier.tourTarget(Tour.PLAYLISTS_SORT),
                )
                // The playlist's own lock, beside the sort as there: whether the rows can be dragged.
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
                playlists?.let { playlists ->
                    Text(
                        text = pluralStringResource(R.plurals.n_playlist, playlists.size, playlists.size),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
                Spacer(Modifier.width(4.dp))
                ActionDropdown(
                    actions = listOfNotNull(
                        DropdownItem(
                            title = stringResource(R.string.library_filter),
                            leadingIcon = { Icon(Icons.Rounded.FilterAlt, null) },
                            action = {},
                            secondaryDropdown =
                                listOf(
                                    DropdownItem(
                                        title = stringResource(R.string.filter_library),
                                        leadingIcon = null,
                                        action = { filter = PlaylistFilter.LIBRARY }
                                    ),
                                    DropdownItem(
                                        title = stringResource(R.string.filter_downloaded),
                                        leadingIcon = null,
                                        action = { filter = PlaylistFilter.DOWNLOADED }
                                    ),
                                )
                        ),
                        DropdownItem(
                            title = stringResource(R.string.create_playlist),
                            leadingIcon = { Icon(Icons.Rounded.Add, null) },
                            action = { showCreatePlaylistDialog = true }
                        ),
                        // Under the name of the screen it opens, with the icon of its row in Settings.
                        importPlaylists?.let { open ->
                            DropdownItem(
                                title = stringResource(R.string.import_library_title),
                                leadingIcon = { Icon(Icons.Rounded.LibraryAdd, null) },
                                action = open
                            )
                        },
                        DropdownItem(
                            title = stringResource(R.string.import_playlist),
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Input, null) },
                            action = { showImportM3uDialog = true }
                        ),
                    ),
                )
            }
        }
    }

    // The pull stands aside while Android takes a long screenshot, whose scrolling it took for a pull, in a box of
    // its own so that nothing else is composed again as one starts (LongScreenshots.kt). The indicator is the screen's.
    QuietPullToRefreshBox(
        isRefreshing = isSyncingRemotePlaylists,
        onRefresh = {
            viewModel.syncPlaylists(true)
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

                    // On its side these three are gathered into the list below, so that they run
                    // two abreast with the playlists and not one to a line above them.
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

                    shownPlaylists?.let { playlists ->
                        if (playlists.isEmpty() && !showLikedAndDownloadedPlaylist) {
                            item {
                                EmptyPlaceholder(
                                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                                    text = stringResource(R.string.library_playlist_empty),
                                    modifier = Modifier.animateItem(),
                                    action = importPlaylists?.let { open -> { ImportButton(open) } },
                                )
                            }
                        }
                        val gathered: List<Any> =
                            if (showLikedAndDownloadedPlaylist && columns > 1) autoPlaylists + playlists
                            else playlists
                        itemsInColumns(
                            items = gathered,
                            columns = columns,
                            key = { _, row -> if (row is Playlist) row.id else (row as PlaylistEntity).id },
                            contentType = { _, _ -> CONTENT_TYPE_PLAYLIST }
                        ) { _, row ->
                            when (row) {
                                is Playlist -> if (canDrag && columns == 1) {
                                    ReorderableItem(state = reorderableListState, key = row.id) {
                                        LibraryPlaylistListItem(
                                            navController = navController,
                                            menuState = menuState,
                                            coroutineScope = coroutineScope,
                                            playlist = row,
                                            dragHandle = Modifier.draggableHandle(),
                                            moves = movesOf(row.id),
                                        )
                                    }
                                } else {
                                    LibraryPlaylistListItem(
                                        navController = navController,
                                        menuState = menuState,
                                        coroutineScope = coroutineScope,
                                        playlist = row,
                                        modifier = Modifier.animateItem()
                                    )
                                }

                                is PlaylistEntity -> AutoPlaylistListItem(
                                    playlist = row,
                                    thumbnail = autoPlaylistIcons.getValue(row.id),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            navController.navigate("auto_playlist/${row.id}")
                                        }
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

                    shownPlaylists?.let { playlists ->
                        if (playlists.isEmpty() && !showLikedAndDownloadedPlaylist) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                EmptyPlaceholder(
                                    icon = R.drawable.queue_music,
                                    text = stringResource(R.string.library_playlist_empty),
                                    modifier = Modifier.animateItem(),
                                    action = importPlaylists?.let { open -> { ImportButton(open) } },
                                )
                            }
                        }
                        items(
                            items = playlists,
                            key = { it.id },
                            contentType = { CONTENT_TYPE_PLAYLIST }
                        ) { playlist ->
                            if (canDrag) {
                                ReorderableItem(state = reorderableGridState, key = playlist.id) {
                                    LibraryPlaylistGridItem(
                                        navController = navController,
                                        menuState = menuState,
                                        coroutineScope = coroutineScope,
                                        playlist = playlist,
                                        dragHandle = Modifier.draggableHandle(),
                                        moves = movesOf(playlist.id),
                                    )
                                }
                            } else {
                                LibraryPlaylistGridItem(
                                    navController = navController,
                                    menuState = menuState,
                                    coroutineScope = coroutineScope,
                                    playlist = playlist,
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

        /**
         * Dialog
         */

        if (showImportM3uDialog) {
            ImportM3uDialog(
                navController = navController,
                onDismiss = { showImportM3uDialog = false }
            )
        }

        // The same plus as the combined library view. It used to live only in the overflow menu,
        // which is two taps and a read behind a button that does not look like it makes anything.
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

        Indicator(
            isRefreshing = isSyncingRemotePlaylists,
            state = pullRefreshState,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(LocalPlayerAwareWindowInsets.current.asPaddingValues()),
        )

    }
}
