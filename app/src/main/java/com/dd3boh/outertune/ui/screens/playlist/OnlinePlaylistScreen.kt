package com.dd3boh.outertune.ui.screens.playlist

import com.dd3boh.outertune.ui.utils.LoadTimingShown
import com.dd3boh.outertune.ui.component.ScreenBackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastAny
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import coil3.compose.AsyncImage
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
import com.dd3boh.outertune.constants.SwipeToQueueKey
import com.dd3boh.outertune.constants.ThumbnailCornerRadius
import com.dd3boh.outertune.db.entities.PlaylistEntity
import com.dd3boh.outertune.db.entities.PlaylistSongMap
import com.dd3boh.outertune.extensions.toMediaItem
import com.dd3boh.outertune.models.toMediaMetadata
import com.dd3boh.outertune.playback.queues.ListQueue
import com.dd3boh.outertune.playback.SmartShuffle
import com.dd3boh.outertune.playback.queues.YouTubePlaylistPlay
import com.dd3boh.outertune.ui.component.AutoResizeText
import com.dd3boh.outertune.ui.component.FloatingFooter
import com.dd3boh.outertune.ui.component.FailedNote
import com.dd3boh.outertune.ui.component.FloatingTopBar
import com.dd3boh.outertune.ui.component.RetryWhenSignInChanges
import com.dd3boh.outertune.ui.utils.HeaderBesideList
import com.dd3boh.outertune.ui.utils.HeaderTop
import com.dd3boh.outertune.ui.utils.backToMain
import com.dd3boh.outertune.ui.utils.linkStylesWithFocus
import com.dd3boh.outertune.ui.utils.paneInsets
import com.dd3boh.outertune.ui.utils.rememberHeaderBeside
import com.dd3boh.outertune.ui.component.FontSizeRange
import com.dd3boh.outertune.ui.component.LazyColumnScrollbar
import com.dd3boh.outertune.ui.component.ScrollToTopManager
import com.dd3boh.outertune.ui.component.SelectHeader
import com.dd3boh.outertune.ui.component.SwipeToQueueBox
import com.dd3boh.outertune.ui.component.TopBarActions
import com.dd3boh.outertune.ui.component.TopBarSearchField
import com.dd3boh.outertune.ui.component.TopBarTitle
import com.dd3boh.outertune.ui.component.rememberHeaderGone
import com.dd3boh.outertune.ui.component.TopBarTitleOnScroll
import com.dd3boh.outertune.ui.component.button.IconButton
import com.dd3boh.outertune.ui.component.items.YouTubeListItem
import com.dd3boh.outertune.ui.component.items.LocalPlainHearts
import com.dd3boh.outertune.ui.component.shimmer.ButtonPlaceholder
import com.dd3boh.outertune.ui.component.shimmer.ListItemPlaceHolder
import com.dd3boh.outertune.ui.component.shimmer.ShimmerHost
import com.dd3boh.outertune.ui.component.shimmer.TextPlaceholder
import com.dd3boh.outertune.ui.dialog.DefaultDialog
import com.dd3boh.outertune.ui.menu.YouTubePlaylistMenu
import com.dd3boh.outertune.ui.menu.YouTubeSongMenu
import com.dd3boh.outertune.ui.player.likeName
import com.dd3boh.outertune.ui.player.named
import com.dd3boh.outertune.utils.getDownloadState
import com.dd3boh.outertune.utils.rememberPreference
import com.dd3boh.outertune.viewmodels.OnlinePlaylistViewModel
import com.zionhuang.innertube.models.PlaylistItem
import com.zionhuang.innertube.models.SongItem
import androidx.compose.foundation.layout.RowScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.ui.screens.BigCover
import com.dd3boh.outertune.ui.screens.BigCoverPlaceholder
import com.dd3boh.outertune.ui.screens.BigCoverHeader
import com.dd3boh.outertune.ui.screens.CoverPageBackground
import com.dd3boh.outertune.ui.screens.CoverPageTheme
import com.dd3boh.outertune.ui.screens.StatsFormat
import com.dd3boh.outertune.ui.screens.headerScrolled
import com.dd3boh.outertune.ui.screens.rememberCoverColours
import com.dd3boh.outertune.ui.screens.rememberCoverPageBackdrop
import com.dd3boh.outertune.ui.utils.artSizeBucket
import com.dd3boh.outertune.ui.utils.resize
import com.dd3boh.outertune.ui.screens.coverFacts
import com.dd3boh.outertune.ui.screens.CoverColours
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class, FlowPreview::class)
@Composable
fun OnlinePlaylistScreen(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
    viewModel: OnlinePlaylistViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val menuState = LocalMenuState.current
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current ?: return

    val swipeEnabled by rememberPreference(SwipeToQueueKey, true)

    val isPlaying by playerConnection.isPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()

    val playlist by viewModel.playlist.collectAsState()
    val songs by viewModel.playlistSongs.collectAsState()
    val mutableSongs = remember { mutableStateListOf<SongItem>() }

    val isLoading by viewModel.isLoading.collectAsState()
    LoadTimingShown("playlist", ready = playlist != null)
    val failedKind by viewModel.failedKind.collectAsState()
    // Signed in again from the note: the page the old sign-in failed is asked again.
    RetryWhenSignInChanges(failed = failedKind != null, retry = viewModel::retry)

    // multiselect
    var inSelectMode by rememberSaveable { mutableStateOf(false) }
    val selection = rememberSaveable(
        saver = listSaver<MutableList<Int>, Int>(
            save = { it.toList() },
            restore = { it.toMutableStateList() }
        )
    ) { mutableStateListOf() }
    val onExitSelectionMode = {
        inSelectMode = false
        selection.clear()
    }

    // A selection that outlived the list it indexes is dropped rather than restored.
    //
    // selection holds positions, and both it and inSelectMode are rememberSaveable, so they come
    // back after the process is killed. songs does not: it is collected from the view model and is
    // empty until the playlist is fetched again. Restoring one without the other gave indices into
    // an empty list, which crashed on dereference, and once the fetch returned they would have
    // pointed into a list that can legitimately come back in a different order, quietly selecting
    // songs the person never picked. Neither state is worth keeping.
    LaunchedEffect(songs.isEmpty()) {
        if (songs.isEmpty() && selection.isNotEmpty()) onExitSelectionMode()
    }

    // search
    var isSearching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue())
    }
    var searchQuery by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue())
    }
    val filteredSongs = remember(songs, searchQuery) {
        if (searchQuery.text.isEmpty()) songs.mapIndexed { index, song -> index to song }
        else songs
            .mapIndexed { index, song -> index to song }
            .filter { (_, song) ->
                song.title.contains(searchQuery.text, ignoreCase = true) ||
                        song.artists.fastAny { it.name.contains(searchQuery.text, ignoreCase = true) }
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

    val dbPlaylist by viewModel.dbPlaylist.collectAsState()

    val lazyListState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = LocalSnackbarHostState.current

    // Once the header has left the screen, not as soon as it is under the bar (rememberHeaderGone).
    val showTopBarTitle by rememberHeaderGone(lazyListState)

    val downloadUtil = LocalDownloadUtil.current
    var downloadState by remember {
        mutableStateOf(Download.STATE_STOPPED)
    }

    val syncUtils = LocalSyncUtils.current

    LaunchedEffect(songs) {
        mutableSongs.apply {
            clear()
            addAll(songs)
        }
        if (songs.isEmpty()) return@LaunchedEffect
        downloadUtil.downloads.collect { downloads ->
            downloadState = getDownloadState(songs.map { downloads[it.id] })
        }
    }

    var showRemoveDownloadDialog by remember {
        mutableStateOf(false)
    }

    if (showRemoveDownloadDialog) {
        DefaultDialog(
            onDismiss = { showRemoveDownloadDialog = false },
            content = {
                Text(
                    text = stringResource(R.string.remove_download_playlist_confirm, playlist?.title!!),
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
                        // Downloads only, as the dialog says. This also emptied the saved copy of
                        // the playlist, and account sync does not refill a saved playlist that is
                        // not the account's own.
                        songs.forEach { song ->
                            downloadUtil.removeDownload(song.id)
                        }
                    }
                ) {
                    Text(text = stringResource(android.R.string.ok))
                }
            }
        )
    }

    // dynamically load playlist
    LaunchedEffect(lazyListState) {
        snapshotFlow { lazyListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index }.debounce { 100L }
            .collectLatest { lastVisibleIndex ->
                if (lastVisibleIndex != null && lastVisibleIndex >= songs.size - 5) {
                    viewModel.loadMoreSongs()
                }
            }
    }

    // Under its big cover (Unreleased.COVER_PAGES): in the cover's colours, on its gradient, and on the player's own
    // background while one of its songs plays (CoverPage), as an album's page.
    val coverColours = if (Unreleased.COVER_PAGES) rememberCoverColours(playlist?.thumbnail?.resize(100, 100)) else CoverColours.NONE
    val backdrop = if (Unreleased.COVER_PAGES) rememberCoverPageBackdrop() else null
    CoverPageTheme(coverColours.seed) {
    // Under its big cover, its hearts in the colour of the icons beside them, as #289 asks (LocalPlainHearts).
    CompositionLocalProvider(LocalPlainHearts provides Unreleased.COVER_PAGES) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(if (Unreleased.COVER_PAGES) Modifier.background(MaterialTheme.colorScheme.surface) else Modifier)
    ) {
        if (Unreleased.COVER_PAGES) {
            CoverPageBackground(
                style = backdrop,
                colours = coverColours,
                scrolled = { lazyListState.headerScrolled() },
                playing = mediaMetadata?.takeIf { playing -> songs.any { it.id == playing.id } },
                known = playlist != null,
            )
        }
        ScrollToTopManager(navController, lazyListState)
        // On a phone on its side the header is not the first row of the list, where it was all
        // the window showed, but stands beside the list in a half of its own (Landscape.kt).
        val twoPanes = rememberHeaderBeside()
        // The author, a link to their page when YouTube says who.
        val authorLine: @Composable (PlaylistItem, androidx.compose.ui.graphics.Color, TextAlign) -> Unit = { playlist, color, align ->
            playlist.author?.let { artist ->
                val linkStyles = linkStylesWithFocus()
                val annotatedString = buildAnnotatedString {
                    withStyle(
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Normal,
                            color = color
                        ).toSpanStyle()
                    ) {
                        if (artist.id != null) {
                            withLink(
                                LinkAnnotation.Clickable(artist.id!!, linkStyles) {
                                    navController.navigate("artist/${artist.id}")
                                }
                            ) { append(artist.name) }
                        } else append(artist.name)
                    }
                }

                Text(annotatedString, textAlign = align)
            }
        }
        // Like, download, load the rest, the menu: beside the title, or under it below the big cover.
        val playlistActions: @Composable RowScope.(PlaylistItem) -> Unit = { playlist ->
            if (playlist.id != "LM") {
                IconButton(
                    onClick = {
                        if (dbPlaylist?.playlist == null) {
                            val playlistEntity = PlaylistEntity(
                                // A playlist with no Music header parses with a blank
                                // title (see YouTube.playlist()); saving that gives an
                                // unnamed row in Library.
                                name = playlist.title.ifEmpty { playlist.id },
                                browseId = playlist.id,
                                isEditable = playlist.isEditable,
                                playEndpointParams = playlist.playEndpoint?.params,
                                shuffleEndpointParams = playlist.shuffleEndpoint?.params,
                                radioEndpointParams = playlist.radioEndpoint?.params
                            ).toggleLike()
                            database.transaction {
                                insert(playlistEntity)
                                songs.map(SongItem::toMediaMetadata)
                                    .onEach(::insert)
                                    .mapIndexed { index, song ->
                                        PlaylistSongMap(
                                            songId = song.id,
                                            playlistId = playlistEntity.id,
                                            position = index
                                        )
                                    }
                                    .forEach(::insert)
                            }
                            // The songs above are only the pages loaded so far,
                            // about a hundred, and a saved playlist opens from the
                            // database from then on. Fetch the whole of it, on
                            // SyncUtils' own scope: viewModelScope goes as soon as
                            // this screen is popped, which used to cut the fetch
                            // short and leave the saved copy at its first page for
                            // good. The transaction above is also queued first on
                            // the same executor, so syncPlaylist's own clear and
                            // insert cannot run before this playlist and its first
                            // page exist to be synced.
                            syncUtils.syncPlaylistDetached(playlist.id, playlistEntity.id)
                        } else {
                            database.transaction {
                                update(dbPlaylist!!.playlist.toggleLike())
                            }
                        }
                    }
                ) {
                    Icon(
                        painter = painterResource(
                            if (dbPlaylist?.playlist?.bookmarkedAt != null) R.drawable.favorite else R.drawable.favorite_border
                        ),
                        contentDescription = likeName(dbPlaylist?.playlist?.bookmarkedAt != null),
                        // In the colour of the icons beside it under the big cover (LocalPlainHearts), else red.
                        tint = if (dbPlaylist?.playlist?.bookmarkedAt != null && !LocalPlainHearts.current) MaterialTheme.colorScheme.error else LocalContentColor.current
                    )
                }
            }

            if (dbPlaylist != null) {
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
                                    downloadUtil.removeDownload(song.id)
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
                                viewModel.viewModelScope.launch(Dispatchers.IO) {
                                    syncUtils.syncPlaylist(
                                        playlist.id,
                                        dbPlaylist!!.id
                                    )
                                }
                                val _songs = songs.map { it.toMediaMetadata() }
                                downloadUtil.download(_songs)
                            }
                        ) {
                            Icon(
                                Icons.Rounded.Download,
                                contentDescription = stringResource(R.string.action_download)
                            )
                        }
                    }
                }
            }

            // Allow the user to load the entire playlist
            // Actions such as play, menu, etc will not fetch the entire playlist. By
            // design, this will be at the user's discretion
            IconButton(
                onClick = {
                    viewModel.loadRemainingSongs()
                },
                enabled = !isLoading,
                // On the button, not on its picture, which gives way to a wheel while it loads.
                modifier = Modifier.named(stringResource(R.string.playlist_load_all)),
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Sync,
                        contentDescription = null
                    )
                }
            }

            IconButton(
                onClick = {
                    menuState.show {
                        YouTubePlaylistMenu(
                            navController = navController,
                            playlist = playlist,
                            songs = songs,
                            coroutineScope = coroutineScope,
                            onDismiss = menuState::dismiss
                        )
                    }
                }
            ) {
                Icon(
                    Icons.Rounded.MoreVert,
                    contentDescription = stringResource(R.string.options)
                )
            }
        }
        // Play and Shuffle.
        val playlistButtons: @Composable RowScope.(PlaylistItem) -> Unit = { playlist ->
            // Whenever there are songs (YouTubePlaylistPlay): each was drawn only with the
            // endpoint the page gave for it, and a page read without them had neither.
            if (YouTubePlaylistPlay.showsPlay(playlist, songs.isNotEmpty())) {
                Button(
                    onClick = {
                        playerConnection.playQueue(
                            ListQueue(
                                playlistId = YouTubePlaylistPlay.queuePlaylistId(playlist),
                                title = playlist.title,
                                items = songs.map { it.toMediaMetadata() },
                                smartList = SmartShuffle.onlineList(playlist.id).takeIf { Unreleased.SMART_SHUFFLE },
                            ),
                            origin = PlayOrigin.PLAYLIST,
                        )
                    },
                    contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize)
                    )
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.play))
                }
            }

            if (YouTubePlaylistPlay.showsShuffle(playlist, songs.isNotEmpty())) {
                OutlinedButton(
                    onClick = {
                        playerConnection.playQueue(
                            ListQueue(
                                // Play's, else Shuffle's, else the playlist's own: a page can give
                                // Shuffle without Play, or neither, and `!!` here closed the app.
                                playlistId = YouTubePlaylistPlay.queuePlaylistId(playlist),
                                title = playlist.title,
                                items = songs.map { it.toMediaMetadata() },
                                startShuffled = true,
                                smartList = SmartShuffle.onlineList(playlist.id).takeIf { Unreleased.SMART_SHUFFLE },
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
            }
        }
        val oldHeader: @Composable (PlaylistItem) -> Unit = { playlist ->
            Column(
                modifier = Modifier.padding(12.dp)
            ) {
                // The cover and, beside it, the title and its buttons: on a tablet the cover large above them (HeaderTop).
                HeaderTop(
                    upright = AlbumThumbnailSize,
                    gap = 16.dp,
                    cover = { side ->
                        AsyncImage(
                            model = playlist.thumbnail,
                            contentDescription = null,
                            modifier = Modifier
                                .size(side)
                                .clip(RoundedCornerShape(ThumbnailCornerRadius))
                        )
                    },
                    info = {
                        AutoResizeText(
                            text = playlist.title,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            fontSizeRange = FontSizeRange(16.sp, 22.sp)
                        )

                        authorLine(playlist, MaterialTheme.colorScheme.onBackground, TextAlign.Start)

                        playlist.songCountText?.let { songCountText ->
                            Text(
                                text = songCountText,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Normal
                            )
                        }

                        Row {
                            playlistActions(playlist)
                        }
                    },
                    // Play and Shuffle across the column, under the title.
                    below = {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            playlistButtons(playlist)
                        }
                    },
                )
            }
        }
        // #289's way (Unreleased.COVER_PAGES): the cover big and centred, as an album's, so the two match.
        val configuration = LocalConfiguration.current
        val statsFormat = remember(configuration) { StatsFormat(context.resources, configuration.locales[0], false) }
        val bigHeader: @Composable (PlaylistItem) -> Unit = { playlist ->
            val density = LocalDensity.current
            BigCoverHeader(
                cover = { side ->
                    val px = artSizeBucket(with(density) { side.roundToPx() })
                    BigCover(small = playlist.thumbnail?.resize(100, 100), sharp = playlist.thumbnail?.resize(px, px), side = side)
                },
                title = playlist.title,
                byline = if (playlist.author != null) { { authorLine(playlist, MaterialTheme.colorScheme.primary, TextAlign.Center) } } else null,
                // As an album's line, and like it broken only between two facts. The length once every song is loaded.
                facts = coverFacts(
                    year = null,
                    genre = null,
                    songs = playlist.songCountText,
                    seconds = if (viewModel.continuation == null) songs.sumOf { (it.duration ?: 0).toLong() } else 0L,
                    format = statsFormat,
                ),
                actions = { playlistActions(playlist) },
                buttons = { playlistButtons(playlist) },
            )
        }
        val header = if (Unreleased.COVER_PAGES) bigHeader else oldHeader
        val listContent: LazyListScope.() -> Unit = {
            playlist.let { playlist ->
                if (playlist != null) {
                    if (!isSearching && !twoPanes) {
                        item {
                            header(playlist)
                        }
                    }

                    items(
                        items = filteredSongs,
                        key = { (index, _) -> index },
                    ) { (index, song) ->
                        val onCheckedChange: (Boolean) -> Unit = {
                            haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                            if (it) {
                                selection.add(index)
                            } else {
                                selection.remove(index)
                            }
                        }

                        SwipeToQueueBox(
                            item = song.toMediaItem(),
                            swipeEnabled = swipeEnabled,
                            snackbarHostState = snackbarHostState,
                            fill = if (backdrop != null) Color.Transparent else MaterialTheme.colorScheme.surface,
                        ) {
                            YouTubeListItem(
                                item = song,
                                isActive = mediaMetadata?.id == song.id,
                                isPlaying = isPlaying,
                                trailingContent = {
                                    if (inSelectMode) {
                                        Checkbox(
                                            checked = index in selection,
                                            onCheckedChange = onCheckedChange
                                        )
                                    } else {
                                        IconButton(
                                            onClick = {
                                                menuState.show {
                                                    YouTubeSongMenu(
                                                        song = song,
                                                        navController = navController,
                                                        onDismiss = menuState::dismiss
                                                    )
                                                }
                                            }
                                        ) {
                                            Icon(
                                                Icons.Rounded.MoreVert,
                                                contentDescription = stringResource(R.string.options)
                                            )
                                        }
                                    }
                                },
                                isSelected = inSelectMode && index in selection,
                                modifier = Modifier
                                    .combinedClickable(
                                        onClick = {
                                            if (inSelectMode) {
                                                onCheckedChange(index !in selection)
                                            } else if (song.id == mediaMetadata?.id) {
                                                playerConnection.togglePlayPause()
                                            } else {
                                                playerConnection.playQueue(
                                                    ListQueue(
                                                        playlistId = playlist.id,
                                                        title = playlist.title,
                                                        items = filteredSongs.map { it.second.toMediaMetadata() },
                                                        // index is the song's place in the whole playlist, but
                                                        // the queue holds only the rows on screen, so while
                                                        // searching the start is found among those.
                                                        startIndex = filteredSongs
                                                            .indexOfFirst { it.first == index }
                                                            .coerceAtLeast(0),
                                                        songPicked = true,
                                                        smartList = SmartShuffle.onlineList(playlist.id).takeIf { Unreleased.SMART_SHUFFLE },
                                                    ),
                                                    origin = PlayOrigin.PLAYLIST,
                                                )
                                            }
                                        },
                                        onLongClick = {
                                            if (!inSelectMode) {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                inSelectMode = true
                                                onCheckedChange(true)
                                            }
                                        }
                                    )
                                    .animateItem()
                            )
                        }
                    }

                    if (viewModel.continuation != null && songs.isNotEmpty() && !isSearching) {
                        item {
                            ShimmerHost {
                                repeat(2) {
                                    ListItemPlaceHolder()
                                }
                            }
                        }
                    }
                } else if (failedKind != null) {
                    // It did not load: why, when that is clear, and Retry (WhyStopped). This was
                    // the shimmer below, for as long as the page stayed open.
                    item(key = "not_loaded") {
                        FailedNote(
                            kind = failedKind,
                            onSignIn = { navController.navigate("login") },
                            onRetry = viewModel::retry,
                        )
                    }
                } else {
                    item {
                        ShimmerHost {
                            if (Unreleased.COVER_PAGES) BigCoverPlaceholder() else Column(Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Spacer(
                                        modifier = Modifier
                                            .size(AlbumThumbnailSize)
                                            .clip(RoundedCornerShape(ThumbnailCornerRadius))
                                            .background(MaterialTheme.colorScheme.onSurface)
                                    )

                                    Spacer(Modifier.width(16.dp))

                                    Column(
                                        verticalArrangement = Arrangement.Center,
                                    ) {
                                        TextPlaceholder()
                                        TextPlaceholder()
                                        TextPlaceholder()
                                    }
                                }

                                Spacer(Modifier.padding(8.dp))

                                Row {
                                    ButtonPlaceholder(Modifier.weight(1f))

                                    Spacer(Modifier.width(12.dp))

                                    ButtonPlaceholder(Modifier.weight(1f))
                                }
                            }

                            repeat(6) {
                                ListItemPlaceHolder()
                            }
                        }
                    }
                }
            }
        }
        if (twoPanes) {
            // Not while searching in the playlist, nor while it loads: the list has the whole
            // width then.
            val shown = playlist?.takeIf { !isSearching }
            HeaderBesideList(
                header = shown?.let { { header(it) } },
                stacked = true,
            ) { half ->
                LazyColumn(
                    state = lazyListState,
                    contentPadding = paneInsets().union(WindowInsets.ime).asPaddingValues(),
                    modifier = half.padding(bottom = if (inSelectMode) 64.dp else 0.dp),
                    content = listContent,
                )
            }
        } else {
            LazyColumn(
                state = lazyListState,
                contentPadding = LocalPlayerAwareWindowInsets.current.union(WindowInsets.ime).asPaddingValues(),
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
                    TopBarTitleOnScroll(playlist?.title.orEmpty(), showTopBarTitle)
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
                            onClick = { isSearching = true }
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

        FloatingFooter(inSelectMode) {
            SelectHeader(
                navController = navController,
                // getOrNull because these are indices into a list that need not still exist.
                // selection and inSelectMode are both rememberSaveable and survive process death;
                // songs comes from the view model and does not, so coming back to a backgrounded
                // selection indexed an empty list and threw. See the effect above, which drops a
                // selection that outlived its list; this is the guard for the frame before it runs.
                selectedItems = selection.mapNotNull {
                    songs.getOrNull(it)
                }.map { it.toMediaMetadata() },
                // The rows on screen, not the whole playlist: while searching, Select all must
                // not reach songs the search is hiding.
                totalItemCount = filteredSongs.size,
                onSelectAll = {
                    selection.clear()
                    selection.addAll(filteredSongs.map { it.first })
                },
                onDeselectAll = { selection.clear() },
                menuState = menuState,
                onDismiss = onExitSelectionMode
            )
        }
    }
    }
    }
}
