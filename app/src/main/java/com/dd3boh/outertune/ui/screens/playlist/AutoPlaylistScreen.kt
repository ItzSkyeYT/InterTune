package com.dd3boh.outertune.ui.screens.playlist

import com.dd3boh.outertune.ui.component.KeptSelection
import com.dd3boh.outertune.ui.component.ScreenBackHandler
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastAny
import androidx.compose.ui.util.fastSumBy
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import com.dd3boh.outertune.LocalDatabase
import com.dd3boh.outertune.constants.PlayOrigin
import com.dd3boh.outertune.LocalDownloadUtil
import com.dd3boh.outertune.LocalMenuState
import com.dd3boh.outertune.LocalPlayerAwareWindowInsets
import com.dd3boh.outertune.LocalPlayerConnection
import com.dd3boh.outertune.LocalSnackbarHostState
import com.dd3boh.outertune.LocalSyncUtils
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.AlbumThumbnailSize
import com.dd3boh.outertune.constants.CONTENT_TYPE_HEADER
import com.dd3boh.outertune.constants.FavouritesStrictKey
import com.dd3boh.outertune.constants.ListThumbnailSize
import com.dd3boh.outertune.constants.SongSortDescendingKey
import com.dd3boh.outertune.constants.SongSortType
import com.dd3boh.outertune.constants.SongSortTypeKey
import com.dd3boh.outertune.constants.SwipeToQueueKey
import com.dd3boh.outertune.constants.ThumbnailCornerRadius
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.db.entities.PlaylistEntity
import com.dd3boh.outertune.db.entities.Song
import com.dd3boh.outertune.extensions.toMediaItem
import com.dd3boh.outertune.models.toMediaMetadata
import com.dd3boh.outertune.playback.queues.ListQueue
import com.dd3boh.outertune.playback.SmartShuffle
import com.dd3boh.outertune.ui.component.AutoResizeText
import com.dd3boh.outertune.ui.component.DownloadCopiesNote
import com.dd3boh.outertune.ui.component.EmptyPlaceholder
import com.dd3boh.outertune.ui.component.FloatingFooter
import com.dd3boh.outertune.ui.component.FloatingTopBar
import com.dd3boh.outertune.ui.utils.HeaderBesideList
import com.dd3boh.outertune.ui.utils.HeaderTop
import com.dd3boh.outertune.ui.utils.backToMain
import com.dd3boh.outertune.ui.component.FontSizeRange
import com.dd3boh.outertune.ui.component.LazyColumnScrollbar
import com.dd3boh.outertune.ui.component.ScrollToTopManager
import com.dd3boh.outertune.ui.component.SelectHeader
import com.dd3boh.outertune.ui.component.TopBarActions
import com.dd3boh.outertune.ui.component.TopBarSearchField
import com.dd3boh.outertune.ui.component.TopBarTitle
import com.dd3boh.outertune.ui.component.rememberHeaderGone
import com.dd3boh.outertune.ui.component.TopBarTitleOnScroll
import com.dd3boh.outertune.ui.component.button.IconButton
import com.dd3boh.outertune.ui.component.items.SongListItem
import com.dd3boh.outertune.ui.component.items.LocalPlainHearts
import com.dd3boh.outertune.ui.dialog.AddToQueueDialog
import com.dd3boh.outertune.ui.dialog.DefaultDialog
import com.dd3boh.outertune.ui.player.named
import com.dd3boh.outertune.ui.utils.getNSongsString
import com.dd3boh.outertune.utils.getDownloadState
import com.dd3boh.outertune.utils.makeTimeString
import com.dd3boh.outertune.utils.rememberEnumPreference
import com.dd3boh.outertune.utils.rememberPreference
import com.dd3boh.outertune.utils.syncCoroutine
import com.dd3boh.outertune.viewmodels.AutoPlaylistViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import com.dd3boh.outertune.ui.utils.paneInsets
import com.dd3boh.outertune.ui.utils.rememberHeaderBeside
import com.dd3boh.outertune.savedtwice.SavedTwicePlace
import com.dd3boh.outertune.savedtwice.likedCopies
import com.dd3boh.outertune.ui.screens.SavedTwiceButton
import com.dd3boh.outertune.ui.screens.rememberSavedTwiceCount
import com.dd3boh.outertune.ui.screens.BigCover
import com.dd3boh.outertune.ui.screens.BigCoverHeader
import com.dd3boh.outertune.ui.screens.CoverColours
import com.dd3boh.outertune.ui.screens.CoverPageBackground
import com.dd3boh.outertune.ui.screens.CoverPageTheme
import com.dd3boh.outertune.ui.screens.ListPictureTile
import com.dd3boh.outertune.ui.screens.StatsFormat
import com.dd3boh.outertune.ui.screens.coverFacts
import com.dd3boh.outertune.ui.screens.headerScrolled
import com.dd3boh.outertune.ui.screens.rememberCoverPageBackdrop
import com.dd3boh.outertune.utils.Toaster
import com.dd3boh.outertune.ui.utils.QuietPullToRefreshBox

enum class PlaylistType {
    LIKE, DOWNLOAD, FAVOURITES, OTHER
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, FlowPreview::class)
@Composable
fun AutoPlaylistScreen(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
    viewModel: AutoPlaylistViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val menuState = LocalMenuState.current
    val database = LocalDatabase.current
    val syncUtils = LocalSyncUtils.current
    val playerConnection = LocalPlayerConnection.current ?: return

    val (sortType, onSortTypeChange) = rememberEnumPreference(SongSortTypeKey, SongSortType.CREATE_DATE)
    val (sortDescending, onSortDescendingChange) = rememberPreference(SongSortDescendingKey, true)
    val swipeEnabled by rememberPreference(SwipeToQueueKey, true)
    val (favouritesStrict, onFavouritesStrictChange) = rememberPreference(FavouritesStrictKey, true)
    val guestCount by viewModel.guestCount.collectAsState()

    val isPlaying by playerConnection.isPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val songs by viewModel.songs.collectAsState()

    // multiselect
    var inSelectMode by rememberSaveable { mutableStateOf(false) }
    val selection = rememberSaveable(saver = KeptSelection.saver<String>()) { mutableStateListOf() }
    val onExitSelectionMode = {
        inSelectMode = false
        selection.clear()
    }
    // A selection too large to keep (KeptSelection) comes back empty, and select mode goes with it.
    LaunchedEffect(Unit) { if (inSelectMode && selection.isEmpty()) inSelectMode = false }

    // search
    var isSearching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue())
    }
    var searchQuery by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue())
    }
    val filteredSongs = remember(songs, searchQuery) {
        if (searchQuery.text.isEmpty()) songs
        else songs.filter { song ->
            song.song.title.contains(searchQuery.text, ignoreCase = true) || song.artists.fastAny {
                it.name.contains(searchQuery.text, ignoreCase = true)
            }
        }
    }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(isSearching) {
        if (isSearching) {
            focusRequester.requestFocus()
        }
    }

    LaunchedEffect(query) {
        snapshotFlow { searchQuery }.debounce { 300L }.collectLatest {
            searchQuery = query
        }
    }

    if (inSelectMode) {
        ScreenBackHandler(onBack = onExitSelectionMode)
    } else if (isSearching) {
        ScreenBackHandler {
            isSearching = false
            query = TextFieldValue()
        }
    }


    val playlistId = viewModel.playlistId
    val playlistType = when (playlistId) {
        "liked" -> PlaylistType.LIKE
        "downloaded" -> PlaylistType.DOWNLOAD
        "favourites" -> PlaylistType.FAVOURITES
        else -> PlaylistType.OTHER
    }
    // Smart Shuffle's list (Unreleased.SMART_SHUFFLE): Liked songs only, whose plus likes. Downloaded songs, played
    // offline or to save data, and the other lists here keep the shuffle button's two steps.
    val smartList = SmartShuffle.LIKED.takeIf { playlistType == PlaylistType.LIKE }
        .takeIf { Unreleased.SMART_SHUFFLE }
    val playlist = PlaylistEntity(
        id = playlistId,
        name = when (playlistType) {
            PlaylistType.LIKE -> stringResource(id = R.string.liked_songs)
            PlaylistType.DOWNLOAD -> stringResource(id = R.string.downloaded_songs)
            PlaylistType.FAVOURITES -> stringResource(id = R.string.favorite_artists)
            else -> ""
        },
        browseId = when (playlistType) {
            PlaylistType.LIKE -> "LM"
            else -> null
        },
    )

    val isSyncingRemoteLikedSongs by syncUtils.isSyncingRemoteLikedSongs.collectAsState()
    val pullRefreshState = rememberPullToRefreshState()

    val thumbnail by viewModel.thumbnail.collectAsState()
    val mutableSongs = remember { mutableStateListOf<Song>() }

    // Songs liked more than once, for the button beside Play and Shuffle (issue #47).
    val savedTwice = if (Unreleased.SAVED_TWICE && playlistType == PlaylistType.LIKE) {
        rememberSavedTwiceCount(songs) { likedCopies(songs) }
    } else 0

    val snackbarHostState = LocalSnackbarHostState.current
    val lazyListState = rememberLazyListState()

    val playlistLength = remember(songs) {
        songs.fastSumBy { it.song.duration }
    }
    val downloadCount = remember(songs) {
        songs.count { it.song.dateDownload != null }
    }

    val downloadUtil = LocalDownloadUtil.current
    var downloadState by remember {
        mutableIntStateOf(Download.STATE_STOPPED)
    }

    LaunchedEffect(songs) {
        mutableSongs.apply {
            clear()
            addAll(songs)
        }
        val songs = songs.filterNot { it.song.isLocal }
        if (songs.isEmpty()) return@LaunchedEffect
        downloadUtil.downloads.collect { downloads ->
            downloadState = getDownloadState(songs.map { downloads[it.id] })
        }
    }

    LaunchedEffect(Unit) {
        withContext(syncCoroutine) {
            if (playlistType == PlaylistType.LIKE) syncUtils.syncRemoteLikedSongs()
        }
    }

    var showRemoveDownloadDialog by remember {
        mutableStateOf(false)
    }

    // Liked, Downloaded and the other automatic lists have no menu of their own, so the header's
    // queue button is their Add to queue. It asks which queue, as the menus do, and then says what
    // happened, since nothing on this screen changes: where the songs went, and what plays now.
    var showChooseQueueDialog by rememberSaveable { mutableStateOf(false) }

    if (showChooseQueueDialog) {
        AddToQueueDialog(
            songs = { songs.map { it.toMediaMetadata() } },
            onAdd = { queueName ->
                val board = playerConnection.service.queueBoard
                val playing = board.getCurrentQueue()?.title
                val existed = board.getAllQueues().any { it.title == queueName }
                val items = songs.map { it.toMediaMetadata() }
                val q = board.addQueue(queueName, items, forceInsert = true, delta = false, origin = PlayOrigin.QUEUE)
                if (q != null) {
                    board.setCurrQueue(q, origin = PlayOrigin.QUEUE)
                    val n = items.size
                    val words = when {
                        queueName == playing -> context.resources.getQuantityString(R.plurals.list_queued_here, n, n)
                        existed -> context.resources.getQuantityString(R.plurals.list_queued_other, n, n, queueName)
                        else -> context.resources.getQuantityString(R.plurals.list_queued_new, n, n, queueName)
                    }
                    Toaster.show(context, words, Toast.LENGTH_SHORT)
                }
            },
            onDismiss = { showChooseQueueDialog = false }
        )
    }

    if (showRemoveDownloadDialog) {
        DefaultDialog(
            onDismiss = { showRemoveDownloadDialog = false },
            content = {
                Text(
                    text = stringResource(R.string.remove_download_playlist_confirm, playlist.name),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 18.dp)
                )
            },
            buttons = {
                TextButton(
                    onClick = { showRemoveDownloadDialog = false }
                ) {
                    Text(text = stringResource(android.R.string.cancel))
                }

                TextButton(
                    onClick = {
                        showRemoveDownloadDialog = false
                        database.transaction {
                            clearPlaylist(playlist.id)
                        }

                        songs.forEach { song ->
                            downloadUtil.removeDownload(song.song.id)
                        }
                    }
                ) {
                    Text(text = stringResource(android.R.string.ok))
                }
            }
        )
    }

    // Once the header has left the screen, not as soon as it is under the bar (rememberHeaderGone).
    val showTopBarTitle by rememberHeaderGone(lazyListState)

    // Under a big picture (Unreleased.COVER_PAGES): with the player's background behind it while one of its songs plays,
    // as on the other playlists' pages, its rows then drawn on nothing.
    val backdrop = if (Unreleased.COVER_PAGES) rememberCoverPageBackdrop() else null

    // The pull stands aside while Android takes a long screenshot, whose scrolling it took for a pull, in a box of
    // its own so that nothing else is composed again as one starts (LongScreenshots.kt). The indicator is the screen's.
    val page = @Composable {
    QuietPullToRefreshBox(
        isRefreshing = isSyncingRemoteLikedSongs,
        onRefresh = {
            coroutineScope.launch {
                syncUtils.syncRemoteLikedSongs(true)
            }
        },
        modifier = Modifier.fillMaxSize(),
        state = pullRefreshState,
        indicator = {},
    ) {
        ScrollToTopManager(navController, lazyListState)
        // On a phone on its side the header is not the first row of the list, where it was all
        // the window showed, but stands beside the list in a half of its own (Landscape.kt).
        val twoPanes = rememberHeaderBeside()
        // Download and Add to queue: beside the picture, or under the big picture (Unreleased.COVER_PAGES).
        val listActions: @Composable RowScope.() -> Unit = {
            if (songs.isNotEmpty()) {
                when (downloadState) {
                    Download.STATE_COMPLETED -> {
                        IconButton(
                            onClick = {
                                showRemoveDownloadDialog = true
                            }
                        ) {
                            Icon(
                                Icons.Rounded.OfflinePin,
                                contentDescription = stringResource(R.string.remove_download)
                            )
                        }
                    }

                    Download.STATE_DOWNLOADING -> {
                        IconButton(
                            onClick = {
                                songs.forEach { song ->
                                    downloadUtil.removeDownload(song.song.id)
                                }
                            },
                            // The wheel has no words of its own, so the button says what a tap on it does.
                            modifier = Modifier.named(stringResource(R.string.cancel_download))
                        ) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    else -> {
                        IconButton(
                            onClick = {
                                downloadUtil.download(songs.map { it.toMediaMetadata() })
                            }
                        ) {
                            Icon(
                                Icons.Rounded.Download,
                                contentDescription = stringResource(R.string.action_download)
                            )
                        }
                    }
                }

                IconButton(onClick = { showChooseQueueDialog = true }) {
                    Icon(
                        Icons.AutoMirrored.Rounded.QueueMusic,
                        contentDescription = stringResource(R.string.add_to_queue)
                    )
                }
            }
        }
        // Whether similar artists join the favourites. Here, above the buttons that
        // play the list, and not in Settings: it is about this one list, and the list
        // underneath shows at once what it did. The whole row is the switch, so a
        // screen reader says its name with its state.
        val switchShown = playlistType == PlaylistType.FAVOURITES && Unreleased.FAVOURITES_GUESTS && songs.isNotEmpty()
        val favouritesSwitch = @Composable {
            if (switchShown) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(
                            value = favouritesStrict,
                            role = Role.Switch,
                            onValueChange = onFavouritesStrictChange,
                        )
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.favourites_strict),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = stringResource(
                                when {
                                    favouritesStrict -> R.string.favourites_strict_on
                                    guestCount == 0 -> R.string.favourites_strict_off_none
                                    else -> R.string.favourites_strict_off
                                }
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(checked = favouritesStrict, onCheckedChange = null)
                }
            }
        }
        // Play, Shuffle, and Saved twice while songs are liked twice. Liked songs play as Smart Shuffle's list
        // (smartList) under either header.
        val listButtons: @Composable RowScope.() -> Unit = {
            Button(
                onClick = {
                    playerConnection.playQueue(
                        ListQueue(
                            title = playlist.name,
                            items = songs.map { it.toMediaMetadata() },
                            playlistId = playlist.browseId,
                            smartList = smartList,
                        ),
                        origin = PlayOrigin.PLAYLIST,
                    )
                },
                contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(ButtonDefaults.IconSize)
                )
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text(stringResource(R.string.play))
            }

            OutlinedButton(
                onClick = {
                    playerConnection.playQueue(
                        ListQueue(
                            title = playlist.name,
                            items = songs.map { it.toMediaMetadata() },
                            startShuffled = true,
                            playlistId = playlist.browseId,
                            smartList = smartList,
                        ),
                        origin = PlayOrigin.PLAYLIST,
                    )
                },
                contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    Icons.Rounded.Shuffle,
                    contentDescription = null,
                    modifier = Modifier.size(ButtonDefaults.IconSize)
                )
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text(stringResource(R.string.shuffle))
            }

            if (savedTwice > 0) {
                SavedTwiceButton(savedTwice, onClick = { navController.navigate(SavedTwicePlace.Liked.route) })
            }
        }
        val oldHeader = @Composable {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(12.dp)
                ) {
                    // The picture and, beside it, the name and its buttons: on a tablet the picture large above them (HeaderTop).
                    HeaderTop(
                        upright = AlbumThumbnailSize,
                        gap = 12.dp,
                        cover = { side ->
                            Box(
                                modifier = Modifier
                                    .size(side)
                                    .background(
                                        MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp),
                                        shape = RoundedCornerShape(ThumbnailCornerRadius)
                                    )
                            ) {
                                Icon(
                                    imageVector = thumbnail,
                                    contentDescription = null,
                                    tint = LocalContentColor.current.copy(alpha = 0.8f),
                                    modifier = Modifier
                                        .size(side / 2 + 16.dp * (side / AlbumThumbnailSize))
                                        .align(Alignment.Center)
                                )
                            }
                        },
                        info = {
                            AutoResizeText(
                                text = playlist.name,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                fontSizeRange = FontSizeRange(16.sp, 22.sp)
                            )

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (playlistType == PlaylistType.LIKE && isSyncingRemoteLikedSongs) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                }

                                if (playlistType == PlaylistType.LIKE && downloadCount > 0) {
                                    Icon(
                                        imageVector = Icons.Rounded.OfflinePin,
                                        contentDescription = null,
                                        modifier = Modifier
                                            .size(18.dp)
                                            .padding(end = 2.dp)
                                    )
                                }

                                Text(
                                    text = if (playlistType == PlaylistType.LIKE && downloadCount > 0)
                                        getNSongsString(songs.size, downloadCount)
                                    else
                                        getNSongsString(songs.size),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Normal
                                )
                            }

                            Text(
                                text = makeTimeString(playlistLength * 1000L),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Normal
                            )

                            Row {
                                listActions()
                            }
                        },
                        // The favourites' switch between the name and Play, then Play and Shuffle: on a tablet the picture
                        // leaves them the room they take as laid out (the switch's words take one line or two).
                        below = {
                            favouritesSwitch()

                            if (songs.isNotEmpty()) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    listButtons()
                                }
                            }
                        },
                    )
                }
            }
        // #289's way (Unreleased.COVER_PAGES), so these match the other playlists (Niko, 27 Nov 2026): the list's own
        // picture drawn big where a cover would be, its name, its songs and length, its buttons, the switch, then Play.
        val bigHeader = @Composable {
            val configuration = LocalConfiguration.current
            val statsFormat = remember(configuration) { StatsFormat(context.resources, configuration.locales[0], false) }
            BigCoverHeader(
                cover = { side -> BigCover(small = null, sharp = null, side = side, placeholder = { ListPictureTile(thumbnail, side) }) },
                title = playlist.name,
                byline = null,
                facts = coverFacts(
                    year = null,
                    genre = null,
                    songs = getNSongsString(songs.size, if (playlistType == PlaylistType.LIKE) downloadCount else 0),
                    seconds = playlistLength.toLong(),
                    format = statsFormat,
                ),
                actions = {
                    // Liked songs on their way from YouTube Music, as the small header shows it.
                    if (playlistType == PlaylistType.LIKE && isSyncingRemoteLikedSongs) {
                        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        }
                    }
                    listActions()
                },
                buttons = { if (songs.isNotEmpty()) listButtons() },
                aboveButtons = {
                    if (switchShown) Box(Modifier.padding(bottom = 8.dp)) { favouritesSwitch() }
                },
            )
        }
        val header = if (Unreleased.COVER_PAGES) bigHeader else oldHeader
        val listContent: LazyListScope.() -> Unit = {
            if (!twoPanes) {
                item {
                    header()
                }
            }

            // Extra copies of downloads a bug left in the folder, with the button that removes them (DownloadCopiesNote).
            if (playlistType == PlaylistType.DOWNLOAD && Unreleased.DOWNLOAD_COPIES_CLEANUP) {
                item(key = "download_copies") {
                    DownloadCopiesNote()
                }
            }

            if (songs.isNotEmpty()) {
                // Not under the big picture, whose line counts the songs already, as the other playlists' pages do.
                if (!Unreleased.COVER_PAGES) stickyHeader(
                    key = "header",
                    contentType = CONTENT_TYPE_HEADER
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    ) {
                        Text(
                            text = pluralStringResource(R.plurals.n_song, songs.size, songs.size),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            } else {
                item {
                    EmptyPlaceholder(
                        icon = Icons.Rounded.MusicNote,
                        text = stringResource(R.string.playlist_is_empty)
                    )
                }
            }


            val thumbnailSize = (ListThumbnailSize.value * density.density).roundToInt()
            itemsIndexed(
                items = if (isSearching) filteredSongs else mutableSongs,
                key = { _, song -> song.id }
            ) { index, song ->
                SongListItem(
                    song = song,
                    navController = navController,
                    snackbarHostState = snackbarHostState,

                    isActive = song.song.id == mediaMetadata?.id,
                    isPlaying = isPlaying,
                    onSelectedChange = {
                        inSelectMode = true
                        if (it) {
                            selection.add(song.id)
                        } else {
                            selection.remove(song.id)
                        }
                    },
                    inSelectMode = inSelectMode,
                    isSelected = selection.contains(song.id),
                    swipeEnabled = swipeEnabled,

                    showLikedIcon = playlistType != PlaylistType.LIKE,
                    showDownloadIcon = playlistType != PlaylistType.DOWNLOAD,

                    thumbnailSize = thumbnailSize,
                    onPlay = {
                        playerConnection.playQueue(
                            ListQueue(
                                title = playlist.name,
                                items = (if (isSearching) filteredSongs else mutableSongs).map { it.toMediaMetadata() },
                                startIndex = index,
                                playlistId = playlist.browseId,
                                songPicked = true,
                                smartList = smartList,
                            ),
                            origin = PlayOrigin.PLAYLIST,
                        )
                    },
                    swipeFill = if (backdrop != null) Color.Transparent else MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (backdrop != null) Color.Transparent else MaterialTheme.colorScheme.background),
                )
            }
        }
        if (twoPanes) {
            HeaderBesideList(header = header, stacked = true) { half ->
                LazyColumn(
                    state = lazyListState,
                    contentPadding = paneInsets().asPaddingValues(),
                    modifier = half.padding(bottom = if (inSelectMode) 64.dp else 0.dp),
                    content = listContent,
                )
            }
        } else {
            LazyColumn(
                state = lazyListState,
                contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
                modifier = Modifier.padding(bottom = if (inSelectMode) 64.dp else 0.dp),
                content = listContent,
            )
        }
        LazyColumnScrollbar(
            state = lazyListState,
        )

        FloatingTopBar(
            titleContent = {
                if (isSearching) {
                    TopBarSearchField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.focusRequester(focusRequester),
                    )
                } else if (!twoPanes) {
                    // Not beside the header, which says the name already and never scrolls away.
                    TopBarTitleOnScroll(playlist.name, showTopBarTitle)
                }
            },
            navController = navController,
            // Holding back does nothing while searching, as it always did here.
            onLongBack = { if (!isSearching) navController.backToMain() },
            onBack = {
                if (isSearching) {
                    isSearching = false
                    query = TextFieldValue()
                } else {
                    navController.navigateUp()
                }
            },
            actions = {
                // The search bar, and the listen button living in it, only exist on the top level
                // tabs. Somebody deep in a playlist who wants to know what is playing in the room
                // would otherwise have to navigate out to reach it.
                TopBarActions {
                    IconButton(onClick = { navController.navigate("recognition") }) {
                        Icon(
                            Icons.Rounded.GraphicEq,
                            contentDescription = stringResource(R.string.recognise)
                        )
                    }
                    if (!isSearching) {
                        IconButton(
                            onClick = {
                                isSearching = true
                            }
                        ) {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = stringResource(R.string.search)
                            )
                        }
                    }
                }
            },
        )

        Indicator(
            isRefreshing = isSyncingRemoteLikedSongs,
            state = pullRefreshState,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(LocalPlayerAwareWindowInsets.current.asPaddingValues()),
        )
        FloatingFooter(inSelectMode) {
            // While searching, Select all takes the results only, never the songs the search is
            // hiding: here that turned Remove like into unliking every liked song.
            val shownSongs = if (isSearching) filteredSongs else songs
            SelectHeader(
                navController = navController,
                selectedItems = selection.mapNotNull { id ->
                    songs.find { it.song.id == id }
                }.map { it.toMediaMetadata() },
                totalItemCount = shownSongs.size,
                onSelectAll = {
                    selection.clear()
                    selection.addAll(shownSongs.map { it.song.id })
                },
                onDeselectAll = { selection.clear() },
                menuState = menuState,
                onDismiss = onExitSelectionMode
            )
        }
    }
    }

    if (Unreleased.COVER_PAGES) {
        // In the app's own colours, which a list with no cover keeps, and its hearts in the colour of the icons beside
        // them (LocalPlainHearts), as the other playlists' pages under their big cover (CoverPage).
        val playingId = mediaMetadata?.id
        val playingHere = remember(songs, playingId) { playingId != null && songs.any { it.id == playingId } }
        CoverPageTheme(null) {
            CompositionLocalProvider(LocalPlainHearts provides Unreleased.COVER_PAGES) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                    CoverPageBackground(
                        backdrop, CoverColours.NONE, { lazyListState.headerScrolled() }, mediaMetadata?.takeIf { playingHere },
                        known = songs.isNotEmpty(),
                    )
                    page()
                }
            }
        }
    } else {
        page()
    }
}