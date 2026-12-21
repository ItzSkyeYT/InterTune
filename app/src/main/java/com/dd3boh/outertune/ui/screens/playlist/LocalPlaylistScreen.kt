package com.dd3boh.outertune.ui.screens.playlist

import com.dd3boh.outertune.mix.edit.SongPair
import com.dd3boh.outertune.mix.pill.PairPlanner
import com.dd3boh.outertune.ui.screens.mix.MixPillLine
import com.dd3boh.outertune.ui.screens.mix.MixRow
import com.dd3boh.outertune.ui.screens.mix.pillSong
import com.dd3boh.outertune.ui.screens.mix.rememberMixBlocker
import com.dd3boh.outertune.ui.screens.mix.rememberMixOn
import com.dd3boh.outertune.ui.screens.mix.rememberMixPlanner
import com.dd3boh.outertune.ui.screens.mix.rememberSavedTransitions
import com.dd3boh.outertune.ui.component.KeptSelection
import com.dd3boh.outertune.ui.component.ScreenBackHandler
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastAny
import androidx.compose.ui.util.fastSumBy
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import com.dd3boh.outertune.LocalDatabase
import com.dd3boh.outertune.constants.PlayOrigin
import com.dd3boh.outertune.LocalDownloadUtil
import com.dd3boh.outertune.LocalMenuState
import com.dd3boh.outertune.LocalNetworkConnected
import com.dd3boh.outertune.LocalPlayerAwareWindowInsets
import com.dd3boh.outertune.LocalPlayerConnection
import com.dd3boh.outertune.LocalSnackbarHostState
import com.dd3boh.outertune.LocalSyncUtils
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.AlbumCornerRadius
import com.dd3boh.outertune.constants.AlbumThumbnailSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import com.dd3boh.outertune.ui.component.items.YouTubeListItem
import com.dd3boh.outertune.ui.component.RecognitionSheet
import com.dd3boh.outertune.constants.CONTENT_TYPE_HEADER
import com.dd3boh.outertune.constants.CONTENT_TYPE_SONG
import com.dd3boh.outertune.constants.ListThumbnailSize
import com.dd3boh.outertune.constants.PlaylistEditLockKey
import com.dd3boh.outertune.constants.PlaylistSearchSourceKey
import com.dd3boh.outertune.constants.SearchSource
import com.dd3boh.outertune.constants.PlaylistSongSortDescendingKey
import com.dd3boh.outertune.constants.PlaylistSongSortType
import com.dd3boh.outertune.constants.PlaylistSongSortTypeKey
import com.dd3boh.outertune.constants.SwipeToQueueKey
import com.dd3boh.outertune.constants.SyncMode
import com.dd3boh.outertune.constants.YtmSyncModeKey
import com.dd3boh.outertune.db.entities.Playlist
import com.dd3boh.outertune.db.entities.PlaylistSong
import com.dd3boh.outertune.extensions.move
import com.dd3boh.outertune.extensions.toMediaItem
import com.dd3boh.outertune.models.toMediaMetadata
import com.dd3boh.outertune.playback.queues.ListQueue
import com.dd3boh.outertune.playback.SmartShuffle
import com.dd3boh.outertune.playback.queues.YouTubeQueue
import com.dd3boh.outertune.ui.menu.YouTubeSongMenu
import com.dd3boh.outertune.ui.menu.rememberSharePlaylist
import com.dd3boh.outertune.ui.component.AutoResizeText
import com.dd3boh.outertune.ui.component.EmptyPlaceholder
import com.dd3boh.outertune.ui.component.FloatingFooter
import com.dd3boh.outertune.ui.component.FloatingTopBar
import com.dd3boh.outertune.ui.utils.backToMain
import com.dd3boh.outertune.ui.component.FontSizeRange
import com.dd3boh.outertune.ui.component.LazyColumnScrollbar
import com.dd3boh.outertune.ui.component.ScrollToTopManager
import com.dd3boh.outertune.ui.component.SelectHeader
import com.dd3boh.outertune.ui.component.SortHeader
import com.dd3boh.outertune.ui.component.TopBarActions
import com.dd3boh.outertune.ui.component.TopBarSearchField
import com.dd3boh.outertune.ui.component.TopBarTitle
import com.dd3boh.outertune.ui.component.rememberHeaderGone
import com.dd3boh.outertune.ui.component.TopBarTitleOnScroll
import com.dd3boh.outertune.ui.component.button.IconButton
import com.dd3boh.outertune.ui.component.items.PlaylistThumbnail
import com.dd3boh.outertune.ui.component.items.SongListItem
import com.dd3boh.outertune.ui.component.items.LocalPlainHearts
import com.dd3boh.outertune.ui.dialog.DefaultDialog
import com.dd3boh.outertune.ui.dialog.PlaylistCoverEditor
import com.dd3boh.outertune.ui.dialog.PlaylistCoverSheet
import com.dd3boh.outertune.ui.dialog.TextFieldDialog
import com.dd3boh.outertune.ui.player.named
import com.dd3boh.outertune.ui.utils.getNSongsString
import com.dd3boh.outertune.utils.PlaylistCovers
import com.dd3boh.outertune.utils.getDownloadState
import com.dd3boh.outertune.utils.makeTimeString
import com.dd3boh.outertune.utils.mayPushToYouTube
import com.dd3boh.outertune.utils.rememberEnumPreference
import com.dd3boh.outertune.utils.rememberPreference
import com.dd3boh.outertune.utils.syncCoroutine
import com.dd3boh.outertune.viewmodels.LocalPlaylistViewModel
import com.zionhuang.innertube.YouTube
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import kotlin.math.roundToInt
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.ui.platform.LocalConfiguration
import com.dd3boh.outertune.constants.ThumbnailCornerRadius
import com.dd3boh.outertune.ui.screens.BigCoverHeader
import com.dd3boh.outertune.ui.screens.CoverColours
import com.dd3boh.outertune.ui.screens.CoverPageBackground
import com.dd3boh.outertune.ui.screens.CoverPageTheme
import com.dd3boh.outertune.ui.screens.StatsFormat
import com.dd3boh.outertune.ui.screens.headerScrolled
import com.dd3boh.outertune.ui.screens.rememberCoverColours
import com.dd3boh.outertune.ui.screens.rememberCoverPageBackdrop
import com.dd3boh.outertune.ui.screens.coverFacts
import com.dd3boh.outertune.ui.utils.HeaderBesideList
import com.dd3boh.outertune.ui.utils.HeaderTop
import com.dd3boh.outertune.ui.utils.LocalHeaderRoom
import com.dd3boh.outertune.ui.utils.LocalLandscape
import com.dd3boh.outertune.ui.utils.paneInsets
import com.dd3boh.outertune.ui.utils.rememberHeaderBeside
import com.dd3boh.outertune.ui.utils.rememberHeaderPaneWidth
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.savedtwice.SavedTwicePlace
import com.dd3boh.outertune.savedtwice.playlistCopies
import com.dd3boh.outertune.ui.screens.SavedTwiceButton
import com.dd3boh.outertune.ui.screens.rememberSavedTwiceCount

@OptIn(ExperimentalMaterial3Api::class, FlowPreview::class)
@Composable
fun LocalPlaylistScreen(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
    viewModel: LocalPlaylistViewModel = hiltViewModel(),
) {
    Log.v("LocalPlaylistScreen", "P_RC-1")
    val context = LocalContext.current
    val density = LocalDensity.current
    val menuState = LocalMenuState.current
    val database = LocalDatabase.current
    val downloadUtil = LocalDownloadUtil.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val snackbarHostState = LocalSnackbarHostState.current
    // Share beside Search (Unreleased.SHARE_PLAYLIST): the songs in the link. Null where there is no such Share.
    val sharePlaylist = rememberSharePlaylist()

    val playlistWithSongs by viewModel.playlistWithSongs.collectAsState()
    val addQuery by viewModel.addQuery.collectAsState()
    val currentPlaylist = playlistWithSongs.first
    val addResults by viewModel.addResults.collectAsState()
    val addSearching by viewModel.addSearching.collectAsState()
    val justAdded by viewModel.justAdded.collectAsState()

    /**
     * Whether the screen is currently the add-songs screen rather than the playlist.
     *
     * Latched on rather than derived from the song count. Deriving it meant the search closed the
     * instant the first song landed, which is the one moment somebody is most likely to want a
     * second one. It stays until Done, or until the screen is left.
     */
    var addMode by rememberSaveable { mutableStateOf(false) }
    var showRecognition by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(playlistWithSongs.first?.songCount) {
        if (playlistWithSongs.first?.songCount == 0) addMode = true
    }

    val isPlaying by playerConnection.isPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val mutableSongs = remember { mutableStateListOf<PlaylistSong>() }

    val (sortType, onSortTypeChange) = rememberEnumPreference(PlaylistSongSortTypeKey, PlaylistSongSortType.CUSTOM)
    val (sortDescending, onSortDescendingChange) = rememberPreference(PlaylistSongSortDescendingKey, true)
    var locked by rememberPreference(PlaylistEditLockKey, defaultValue = false)
    val swipeEnabled by rememberPreference(SwipeToQueueKey, true)
    val syncMode by rememberEnumPreference(key = YtmSyncModeKey, defaultValue = SyncMode.RW)
    // Mix: the playlist's switch, its saved changes and what keeps every change plain, read only
    // with the flag, where the pills can show.
    val mixOn = Unreleased.AUTOMIX_EDITOR && rememberMixOn(viewModel.playlistId)
    val savedMixes = if (Unreleased.AUTOMIX_EDITOR && mixOn) rememberSavedTransitions() else emptyMap()
    val mixBlocker = if (Unreleased.AUTOMIX_EDITOR && mixOn) rememberMixBlocker() else null
    val mixPlanner = if (Unreleased.AUTOMIX_EDITOR && mixOn) rememberMixPlanner(mutableSongs.map { it.song.pillSong() }) else null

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
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(isSearching) {
        if (isSearching) {
            focusRequester.requestFocus()
        }
    }

    LaunchedEffect(query) {
        snapshotFlow { searchQuery }.debounce { 300L }.collectLatest {
            if (searchQuery.text != query.text) {
                searchQuery = query
            }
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

    val editable: Boolean =
        playlistWithSongs.first?.playlist?.isLocal == true || (playlistWithSongs.first?.playlist?.isEditable == true && syncMode == SyncMode.RW)

    // Where the search looks (Unreleased.PLAYLIST_YT_SEARCH): the playlist, or YouTube Music, by the switch at the
    // end of the pill, kept as the library search keeps its own. YouTube Music's songs come from the search the
    // empty playlist has (addQuery), fed the pill's words; the add mode keeps its own field for it.
    var searchSource by rememberEnumPreference(PlaylistSearchSourceKey, SearchSource.LOCAL)
    val searchSwitch = PlaylistSearch.offered(Unreleased.PLAYLIST_YT_SEARCH, editable, addMode)
    val searchOnline = isSearching && PlaylistSearch.online(searchSwitch, searchSource)
    val addAnswered by viewModel.addAnswered.collectAsState()
    val addFailed by viewModel.addFailed.collectAsState()
    LaunchedEffect(searchOnline, query.text) {
        if (searchOnline) viewModel.addQuery.value = query.text
        else if (!addMode) viewModel.addQuery.value = ""
    }
    // No selection while the list shows YouTube Music's songs: the bar's Select all and Remove from playlist act on
    // the playlist's rows, none of them on screen then (Select all, then Remove, emptied the playlist, on YouTube
    // Music too when synced). Opening the search there ends it as the switch's tap does, and so does a screen
    // brought back after Android closed the app; the bar is not drawn for the frame before.
    LaunchedEffect(searchOnline, inSelectMode) {
        if (searchOnline && inSelectMode) onExitSelectionMode()
    }

    // Songs in the playlist more than once, for the button beside Play and Shuffle (issue #47).
    // Only where the playlist can be changed: a copy cannot be taken out of one that cannot.
    val savedTwice = if (Unreleased.SAVED_TWICE) {
        rememberSavedTwiceCount(editable, playlistWithSongs.second) {
            if (editable) playlistCopies(playlistWithSongs.second) else emptyList()
        }
    } else 0
    val onSavedTwice = { navController.navigate(SavedTwicePlace.Playlist(viewModel.playlistId).route) }

    // Rebuilt from the playlist whenever it changes, during a search as well. A search used to be
    // filtered only when its text changed, so its rows kept the positions they were drawn with: a
    // song removed from the results stayed listed, and the next removal from them moved whichever
    // song had since shifted into the old position, usually one the search was hiding.
    LaunchedEffect(playlistWithSongs.second, isSearching, searchQuery.text) {
        mutableSongs.apply {
            clear()
            addAll(
                if (isSearching) playlistSearchResults(playlistWithSongs.second, searchQuery.text)
                else playlistWithSongs.second
            )
        }
    }

    var showEditDialog by remember {
        mutableStateOf(false)
    }

    // The choice of the cover is only for a playlist of one's own, and only with the flag on
    // (PlaylistCovers.canChoose). Where it is not, Edit playlist keeps its pencil and the cover in
    // the header is a picture and nothing more.
    val coverChoosable = currentPlaylist != null && PlaylistCovers.canChoose()
    var showCoverSheet by remember { mutableStateOf(false) }
    val onChangeCover: (() -> Unit)? = if (coverChoosable) ({ showCoverSheet = true }) else null
    // Here and not in the sheet, so that a photo picked still reaches the playlist when the sheet
    // has gone, or the activity was made again while the picker was up.
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.coverPhoto(uri)
    }

    if (showRecognition && currentPlaylist != null) {
        RecognitionSheet(
            playlist = currentPlaylist,
            onDismiss = { showRecognition = false },
        )
    }

    if (showEditDialog) {
        playlistWithSongs.first?.let { editing ->
            val playlistEntity = editing.playlist
            TextFieldDialog(
                icon = {
                    if (onChangeCover != null) {
                        // The keyboard goes down first, so that the sheet does not come up behind it.
                        val focus = LocalFocusManager.current
                        val keyboard = LocalSoftwareKeyboardController.current
                        PlaylistCoverEditor(
                            playlist = editing,
                            onChange = {
                                keyboard?.hide()
                                focus.clearFocus()
                                onChangeCover()
                            }
                        )
                    } else {
                        Icon(imageVector = Icons.Rounded.Edit, contentDescription = null)
                    }
                },
                title = { Text(text = stringResource(R.string.edit_playlist)) },
                onDismiss = { showEditDialog = false },
                initialTextFieldValue = TextFieldValue(playlistEntity.name, TextRange(playlistEntity.name.length)),
                onDone = { name ->
                    // The name alone, so that a cover still being written as OK is tapped stays.
                    database.query {
                        setPlaylistName(playlistEntity.id, name)
                    }

                    viewModel.viewModelScope.launch(syncCoroutine) {
                        if (context.mayPushToYouTube()) {
                            playlistEntity.browseId?.let { YouTube.renamePlaylist(it, name) }
                        }
                    }
                }
            )
        }
    }

    // After the edit dialog, so that it comes up over it when opened from there.
    if (showCoverSheet && coverChoosable) {
        playlistWithSongs.first?.let { editing ->
            PlaylistCoverSheet(
                playlist = editing,
                songs = playlistWithSongs.second,
                onAutomatic = viewModel::coverAutomatic,
                onPhoto = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                onSong = viewModel::coverSong,
                syncedWithYouTube = editing.playlist.browseId != null,
                onDismiss = { showCoverSheet = false },
            )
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
                    text = stringResource(R.string.remove_download_playlist_confirm, playlistWithSongs.first?.playlist!!.name),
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
                        // Downloads only, as the dialog says. For a playlist that cannot be edited
                        // here this also emptied the playlist.
                        playlistWithSongs.second.forEach { song ->
                            downloadUtil.removeDownload(song.song.id)
                        }
                    }
                ) {
                    Text(text = stringResource(android.R.string.ok))
                }
            }
        )
    }

    var showDeletePlaylistDialog by remember {
        mutableStateOf(false)
    }

    if (showDeletePlaylistDialog) {
        DefaultDialog(
            onDismiss = { showDeletePlaylistDialog = false },
            content = {
                Text(
                    text = stringResource(R.string.delete_playlist_confirm, playlistWithSongs.first?.playlist!!.name),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 18.dp)
                )
            },
            buttons = {
                TextButton(
                    onClick = {
                        showDeletePlaylistDialog = false
                    }
                ) {
                    Text(text = stringResource(android.R.string.cancel))
                }

                TextButton(
                    onClick = {
                        showDeletePlaylistDialog = false
                        val files = context.filesDir
                        database.query {
                            playlistWithSongs.first?.let {
                                delete(it.playlist)
                                // The photo kept for its cover goes with it.
                                PlaylistCovers.forget(files, it.playlist.id)
                            }
                        }

                        // Signed out or in "Read only" this removes the copy here and nothing
                        // else. It used to delete the playlist from the YouTube Music account
                        // whatever the setting said, which cannot be undone.
                        viewModel.viewModelScope.launch(Dispatchers.IO) {
                            if (context.mayPushToYouTube()) {
                                playlistWithSongs.first?.playlist?.let { playlist ->
                                    val browseId = playlist.browseId ?: return@let
                                    // Someone else's playlist cannot be deleted, only taken out
                                    // of the library, as the heart does.
                                    if (playlist.isEditable) YouTube.deletePlaylist(browseId)
                                    else YouTube.likePlaylist(browseId, false)
                                }
                            }
                        }

                        navController.popBackStack()
                    }
                ) {
                    Text(text = stringResource(android.R.string.ok))
                }
            }
        )
    }

    val lazyListState = rememberLazyListState()
    // Each search of YouTube Music starts at its best match, and its wheel can be seen. The list keeps the row it
    // showed first in its place, by its key, so the wheel and a new best match came in above it, under the search box
    // (found by a tester on 29 Nov 2026). By the words answered and not by the songs: a block from a song's menu
    // changes those alone, and the list stays where it is.
    val addWaiting = PlaylistSearch.waiting(query.text, addAnswered, addSearching)
    LaunchedEffect(searchOnline, addWaiting, addAnswered) {
        if (searchOnline) lazyListState.scrollToItem(0)
    }
    var dragInfo by remember {
        mutableStateOf<Pair<Int, Int>?>(null)
    }
    val reorderableState = rememberReorderableLazyListState(
        lazyListState = lazyListState,
//        scrollThresholdPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues()
    ) { from, to ->
        // The library hands back positions in the whole LazyColumn, not in the song list. They
        // used to be turned into song positions by taking off a fixed 2, for the playlist header
        // and the sort row, but that only holds on the plain playlist screen. With the add-songs
        // panel open the header, the search field and every search result all sit above the
        // songs, so a drag there moved the wrong rows and wrote that to the database, or ran off
        // the end of the list and crashed. Looking each song up by its key gives its real place
        // whatever is drawn above it. Only ReorderableItems can be drop targets, so both keys are
        // songs; the check is for the list being refilled from the database mid-drag.
        val fromSongIndex = mutableSongs.indexOfFirst { it.map.id == from.key }
        val toSongIndex = mutableSongs.indexOfFirst { it.map.id == to.key }
        if (fromSongIndex >= 0 && toSongIndex >= 0) {
            val currentDragInfo = dragInfo
            dragInfo = if (currentDragInfo == null) {
                fromSongIndex to toSongIndex
            } else {
                currentDragInfo.first to toSongIndex
            }

            mutableSongs.move(fromSongIndex, toSongIndex)
        }
    }

    LaunchedEffect(reorderableState.isAnyItemDragging) {
        if (!reorderableState.isAnyItemDragging) {
            dragInfo?.let { (from, to) ->
                // The moves for YouTube Music are worked out here, from the order on screen, before
                // the local move is even queued. They used to come from reading the database back
                // afterwards on the assumption that it still held the old order, but the move runs
                // on Room's own thread and nothing waited for it, so the read could land on either
                // side of it. Landing after, it picked out whichever song had shifted into the
                // dragged one's old place and moved that on YouTube, in front of the wrong song.
                val youTubeMoves = if (playlistWithSongs.first?.playlist?.isLocal == false) {
                    youTubeMovesAfterDrag(mutableSongs.map { it.map.setVideoId }, from, to)
                } else {
                    emptyList()
                }
                // With a blocked artist's rows left out (ArtistBlock), a place on screen is not
                // a position in the playlist: the dragged row goes beside the row it now follows.
                val positions = if (from == to) {
                    null
                } else if (viewModel.hidesRows.value) {
                    moveAround(mutableSongs.map { it.map.position }, to)
                } else {
                    from to to
                }
                if (positions != null) database.transaction {
                    move(viewModel.playlistId, positions.first, positions.second)
                }
                if (youTubeMoves.isNotEmpty()) {
                    viewModel.viewModelScope.launch(Dispatchers.IO) {
                        viewModel.youTubeMoveLock.withLock {
                            playlistWithSongs.first?.playlist?.browseId?.let { browseId ->
                                youTubeMoves.forEach { (setVideoId, successorSetVideoId) ->
                                    YouTube.moveSongPlaylist(browseId, setVideoId, successorSetVideoId)
                                }
                            }
                        }
                    }
                }
                dragInfo = null
            }
        }
    }

    // Once the header has left the screen, not as soon as it is under the bar (rememberHeaderGone).
    val showTopBarTitle by rememberHeaderGone(lazyListState)
    // Under its big cover (Unreleased.COVER_PAGES): in the cover's colours, on its gradient, and on the player's own
    // background while one of its songs plays (CoverPage), as an album's page.
    val coverColours = if (Unreleased.COVER_PAGES) {
        val files = context.filesDir
        val first = playlistWithSongs.first
        rememberCoverColours(first?.let { PlaylistCovers.model(files, it.playlist.thumbnailUrl, it.thumbnails.firstOrNull(), 100) })
    } else CoverColours.NONE
    val backdrop = if (Unreleased.COVER_PAGES) rememberCoverPageBackdrop() else null
    CoverPageTheme(coverColours.seed) {
    // Under its big cover, the hearts of its rows in the colour of the icons beside them, as #289 asks (LocalPlainHearts).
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
                playing = mediaMetadata?.takeIf { playing -> playlistWithSongs.second.any { it.song.id == playing.id } },
                known = playlistWithSongs.first != null,
            )
        }
        Log.v("LocalPlaylistScreen", "P_RC-2.1")
        ScrollToTopManager(navController, lazyListState)
        // On a phone on its side the header is not the first row of the list, where it was all
        // the window showed, but stands beside the list in a half of its own (Landscape.kt).
        val twoPanes = rememberHeaderBeside()
        val listContent: LazyListScope.() -> Unit = listContent@{
            Log.v("LocalPlaylistScreen", "P_RC-2.2")
            playlistWithSongs.first?.let { playlist ->
                if (playlist.songCount == 0 || addMode) {
                    // An empty playlist used to be one line of text over nothing, with the header
                    // not even drawn, so it did not say which playlist you had just made and
                    // offered no way to put anything in it. The header stays, and the rest of the
                    // screen becomes the search for the first song.
                    if (!twoPanes) item(
                        key = "playlist header",
                        contentType = CONTENT_TYPE_HEADER
                    ) {
                        LocalPlaylistHeader(
                            onIdentifySong = { showRecognition = true },
                            playlist = playlist,
                            songs = playlistWithSongs.second,
                            onShowEditDialog = { showEditDialog = true },
                            onShowRemoveDownloadDialog = { showRemoveDownloadDialog = true },
                            snackbarHostState = snackbarHostState,
                            onChangeCover = onChangeCover,
                            modifier = Modifier,
                            navController = navController,
                            bigCover = Unreleased.COVER_PAGES,
                        )
                    }

                    item(key = "add songs field", contentType = CONTENT_TYPE_HEADER) {
                        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp, bottom = 12.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.playlist_empty_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                if (playlist.songCount > 0) {
                                    TextButton(onClick = {
                                        addMode = false
                                        viewModel.addQuery.value = ""
                                    }) {
                                        Text(stringResource(R.string.playlist_empty_done))
                                    }
                                }
                            }
                            TextField(
                                value = addQuery,
                                onValueChange = { viewModel.addQuery.value = it },
                                placeholder = { Text(stringResource(R.string.playlist_empty_search_hint)) },
                                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                                singleLine = true,
                                shape = RoundedCornerShape(28.dp),
                                colors = TextFieldDefaults.colors(
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent,
                                    disabledIndicatorColor = Color.Transparent,
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )

                            // The other way to fill a playlist: hold the phone up. Sits beside the
                            // search rather than behind a menu, because it is the whole point of
                            // the feature and nobody hunts for a microphone in an overflow.
                            OutlinedButton(
                                onClick = { showRecognition = true },
                                modifier = Modifier.padding(top = 12.dp)
                            ) {
                                Icon(Icons.Rounded.GraphicEq, null, modifier = Modifier.size(18.dp))
                                Text(
                                    text = stringResource(R.string.recognition_identify_song),
                                    modifier = Modifier.padding(start = 8.dp)
                                )
                            }
                        }
                    }

                    if (addSearching) {
                        item(key = "add searching") {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(32.dp)
                            ) {
                                CircularProgressIndicator()
                            }
                        }
                    }

                    items(items = addResults, key = { "add_" + it.id }) { song ->
                        val added = song.id in justAdded
                        YouTubeListItem(
                            item = song,
                            isActive = false,
                            isPlaying = false,
                            trailingContent = {
                                // Stays as a tick rather than disappearing. A row that vanishes
                                // under the finger loses your place in the results.
                                IconButton(
                                    enabled = !added,
                                    onClick = { viewModel.addSong(playlist, song) }
                                ) {
                                    Icon(
                                        imageVector = if (added) Icons.Rounded.Check else Icons.Rounded.Add,
                                        // TalkBack said only "Button" here (the walks of 19 Nov 2026).
                                        contentDescription = stringResource(
                                            if (added) R.string.duplicates_description_single else R.string.add_to_playlist
                                        ),
                                    )
                                }
                            },
                            modifier = Modifier.clickable { if (!added) viewModel.addSong(playlist, song) }
                        )
                    }

                    // The prompt to add a first song only belongs above an empty playlist. The
                    // songs already in it are listed below this panel, so showing "add your first
                    // song" over two of them read as the app having lost them.
                    if (!addSearching && addResults.isEmpty()) {
                        if (addQuery.isNotBlank()) {
                            item(key = "add no results") {
                                EmptyPlaceholder(
                                    icon = Icons.Rounded.MusicNote,
                                    text = stringResource(R.string.playlist_empty_no_results),
                                )
                            }
                        } else if (playlist.songCount == 0) {
                            item(key = "add empty hint") {
                                EmptyPlaceholder(
                                    icon = Icons.Rounded.MusicNote,
                                    text = stringResource(R.string.playlist_empty_hint),
                                )
                            }
                        }
                    }
                } else {
                    // playlist header
                    if (!isSearching && !twoPanes) {
                        item(
                            key = "playlist header",
                            contentType = CONTENT_TYPE_HEADER
                        ) {
                            LocalPlaylistHeader(
                                onIdentifySong = { showRecognition = true },
                                playlist = playlist,
                                songs =  playlistWithSongs.second,
                                onShowEditDialog = { showEditDialog = true },
                                onShowRemoveDownloadDialog = { showRemoveDownloadDialog = true },
                                snackbarHostState = snackbarHostState,
                                savedTwice = savedTwice,
                                onSavedTwice = onSavedTwice,
                                onChangeCover = onChangeCover,
                                modifier = Modifier, // .animateItem()
                                navController = navController,
                                bigCover = Unreleased.COVER_PAGES,
                            )
                        }
                    }

                    // Not over YouTube Music's songs, which the playlist's order and lock are nothing to.
                    if (!searchOnline) item(
                        key = "action header",
                        contentType = CONTENT_TYPE_HEADER
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 16.dp)
                        ) {
                            SortHeader(
                                sortType = sortType,
                                sortDescending = sortDescending,
                                onSortTypeChange = onSortTypeChange,
                                onSortDescendingChange = onSortDescendingChange,
                                sortTypeText = { sortType ->
                                    when (sortType) {
                                        PlaylistSongSortType.CUSTOM -> R.string.sort_by_custom
                                        PlaylistSongSortType.NAME -> R.string.sort_by_name
                                        PlaylistSongSortType.ARTIST -> R.string.sort_by_artist
                                        PlaylistSongSortType.ADDED_DATE -> R.string.sort_by_create_date
                                        PlaylistSongSortType.MODIFIED_DATE -> R.string.sort_by_date_modified
                                        PlaylistSongSortType.RELEASE_DATE -> R.string.sort_by_date_released
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )

                            // Only in the order of your own, which is what the lock is for: with another order picked the
                            // rows are not dragged at all, and the lock could be tapped and did nothing (15 Nov 2026). The
                            // Library's lists hide theirs the same way.
                            if (editable && sortType == PlaylistSongSortType.CUSTOM && !(inSelectMode || isSearching)) {
                                IconButton(
                                    onClick = { locked = !locked },
                                    modifier = Modifier.padding(horizontal = 6.dp)
                                ) {
                                    Icon(
                                        imageVector = if (locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                        // Said as it stands, like the picture: whether the songs can be dragged.
                                        contentDescription = stringResource(if (locked) R.string.playlist_order_locked else R.string.playlist_order_unlocked)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // YouTube Music's songs in the playlist's place while the search looks there (PlaylistYouTubeSearch).
            if (searchOnline) {
                val playlistIds = playlistWithSongs.second.mapTo(HashSet()) { it.song.id }
                playlistYouTubeResults(
                    query = query.text,
                    results = addResults,
                    waiting = PlaylistSearch.waiting(query.text, addAnswered, addSearching),
                    failed = addFailed,
                    inPlaylist = { PlaylistSearch.inPlaylist(it, playlistIds, justAdded) },
                    playingId = mediaMetadata?.id,
                    isPlaying = isPlaying,
                    onAdd = { song -> playlistWithSongs.first?.let { viewModel.addSong(it, song) } },
                    onPlay = { song ->
                        if (song.id == mediaMetadata?.id) {
                            playerConnection.togglePlayPause()
                        } else {
                            // As a tap on a search result: the song's radio, not every other song the search found.
                            playerConnection.playQueue(
                                YouTubeQueue.radio(song.toMediaMetadata()),
                                isRadio = true,
                                replace = true,
                                origin = PlayOrigin.SEARCH,
                            )
                        }
                    },
                    onMenu = { song ->
                        menuState.show {
                            YouTubeSongMenu(
                                song = song,
                                navController = navController,
                                onDismiss = menuState::dismiss
                            )
                        }
                    },
                    onSignIn = { navController.navigate("login") },
                    onRetry = viewModel::retryAdd,
                )
                return@listContent
            }

            // songs
            val thumbnailSize = (ListThumbnailSize.value * density.density).roundToInt()
            // Mix's line between two songs names a pair that really plays: only with the switch
            // on, in the playlist's own order, and not over search results or a selection.
            val showPills = Unreleased.AUTOMIX_EDITOR && mixOn && sortType == PlaylistSongSortType.CUSTOM &&
                !isSearching && !inSelectMode && !addMode
            itemsIndexed(
                items = mutableSongs,
                key = { _, song -> song.map.id },
                contentType = { _, song -> CONTENT_TYPE_SONG },
            ) { index, song ->
                ReorderableItem(
                    state = reorderableState,
                    key = song.map.id,
                    enabled = editable
                ) { isDragging ->
                    // The item lays its content over itself, so a column: Mix's line sits under
                    // the row and moves with it.
                    Column {
                        SongListItem(
                            song = song.song,
                            thumbnailSize = thumbnailSize,
                            playlistSong = song,
                            playlist =  playlistWithSongs.first,
                            navController = navController,
                            snackbarHostState = snackbarHostState,

                            isActive = song.song.id == mediaMetadata?.id,
                            isPlaying = isPlaying,
                            swipeEnabled = swipeEnabled,
                            // A row is picked by its own place in the playlist, not by its song: a song
                            // in the playlist twice is two rows, and picking one picked both, and
                            // Remove from playlist took every copy.
                            onSelectedChange = {
                                inSelectMode = true
                                if (it) {
                                    selection.add(song.map.id.toString())
                                } else {
                                    selection.remove(song.map.id.toString())
                                }
                            },
                            inSelectMode = inSelectMode,
                            isSelected = selection.contains(song.map.id.toString()),

                            onPlay = {
                                playerConnection.playQueue(
                                    ListQueue(
                                        title =  playlistWithSongs.first!!.playlist.name,
                                        items = mutableSongs.map { it.song.toMediaMetadata() },
                                        startIndex = index,
                                        playlistId =  playlistWithSongs.first?.playlist?.browseId,
                                        mixPlaylistId = playlistWithSongs.first?.id?.takeIf { Unreleased.AUTOMIX_EDITOR },
                                        songPicked = true,
                                        smartList = playlistWithSongs.first?.id?.let { SmartShuffle.playlistList(it) }?.takeIf { Unreleased.SMART_SHUFFLE },
                                    ),
                                    origin = PlayOrigin.PLAYLIST,
                                )
                            },
                            dragHandleModifier = if (sortType == PlaylistSongSortType.CUSTOM && !locked && !isSearching && editable) Modifier.draggableHandle() else null,
                            // On nothing over the picture behind a page under its big cover, but while it is dragged.
                            swipeFill = if (backdrop != null) Color.Transparent else MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (backdrop != null && !isDragging) Color.Transparent else MaterialTheme.colorScheme.background),
                        )
                        val next = mutableSongs.getOrNull(index + 1)
                        if (showPills && next != null) {
                            MixPillLine(
                                from = song.song.pillSong(),
                                to = next.song.pillSong(),
                                fromTitle = song.song.title,
                                toTitle = next.song.title,
                                saved = savedMixes[SongPair(song.song.id, next.song.id)],
                                blocker = mixBlocker,
                                planner = mixPlanner ?: PairPlanner.NOT_YET,
                                navController = navController,
                                modifier = Modifier.background(MaterialTheme.colorScheme.background),
                            )
                        }
                    }
                }
            }
        }
        if (twoPanes) {
            // Not while searching in the playlist: the list has the whole width then, as its
            // header is gone from above it upright.
            val playlist = playlistWithSongs.first?.takeIf { it.songCount == 0 || addMode || !isSearching }
            HeaderBesideList(
                header = playlist?.let {
                    {
                        LocalPlaylistHeader(
                            onIdentifySong = { showRecognition = true },
                            playlist = it,
                            songs = playlistWithSongs.second,
                            onShowEditDialog = { showEditDialog = true },
                            onShowRemoveDownloadDialog = { showRemoveDownloadDialog = true },
                            snackbarHostState = snackbarHostState,
                            savedTwice = savedTwice,
                            onSavedTwice = onSavedTwice,
                            onChangeCover = onChangeCover,
                            modifier = Modifier,
                            navController = navController,
                            bigCover = Unreleased.COVER_PAGES,
                        )
                    }
                },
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
                        // Where it looks, as the library search says it: the playlist, or YouTube Music.
                        placeholder = stringResource(if (searchOnline) R.string.search_yt_music else R.string.search),
                        // In brackets: after else, an annotated lambda reads as a block.
                        trailing = if (searchSwitch) (@Composable {
                            PlaylistSearchSwitch(online = searchSource == SearchSource.ONLINE) { online ->
                                searchSource = if (online) SearchSource.ONLINE else SearchSource.LOCAL
                                // YouTube Music's songs are not rows of the playlist to pick.
                                onExitSelectionMode()
                            }
                        }) else null,
                    )
                } else if (!twoPanes) {
                    // Not beside the header, which says the name already and never scrolls away.
                    TopBarTitleOnScroll(playlistWithSongs.first?.playlist?.name.orEmpty(), showTopBarTitle)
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
                if (!isSearching) {
                    TopBarActions {
                        // Share beside Search, one pane of two as a YouTube playlist's page has: Search stays where it was.
                        val shareable = playlistWithSongs.first?.takeIf { playlistWithSongs.second.isNotEmpty() }
                        if (sharePlaylist != null && shareable != null) {
                            IconButton(
                                onClick = {
                                    sharePlaylist(shareable.playlist.name, playlistWithSongs.second.map { it.song }, shareable.playlist.shareLink) {}
                                }
                            ) {
                                Icon(
                                    Icons.Rounded.Share,
                                    contentDescription = stringResource(R.string.share)
                                )
                            }
                        }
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

        FloatingFooter(inSelectMode && !searchOnline) {
            // While searching, mutableSongs holds just the results, and Select all must not reach
            // songs the search is hiding. Outside a search it is the whole playlist, as before. Over
            // YouTube Music's songs none: the bar can still be tapped while it slides away.
            val shownSongs = if (searchOnline) emptyList<PlaylistSong>() else if (isSearching) mutableSongs else playlistWithSongs.second
            SelectHeader(
                navController = navController,
                selectedItems = selection.mapNotNull { id ->
                    playlistWithSongs.second.find { it.map.id.toString() == id }?.song
                }.map { it.toMediaMetadata() },
                totalItemCount = shownSongs.size,
                onSelectAll = {
                    selection.clear()
                    selection.addAll(shownSongs.map { it.map.id.toString() })
                },
                onDeselectAll = { selection.clear() },
                menuState = menuState,
                onDismiss = onExitSelectionMode,
                onRemoveFromPlaylist = if (!editable) null else {
                    {
                        // Snapshot the maps before touching the db, since removing a row renumbers
                        // the ones after it. Descending position order means each removal only
                        // shifts rows we have already handled, so the captured positions stay valid.
                        val doomed = playlistWithSongs.second
                            .filter { it.map.id.toString() in selection }
                            .sortedByDescending { it.map.position }

                        database.transaction {
                            doomed.forEach { playlistSong ->
                                move(playlistSong.map.playlistId, playlistSong.map.position, Int.MAX_VALUE)
                                delete(playlistSong.map.copy(position = Int.MAX_VALUE))
                            }
                        }

                        viewModel.viewModelScope.launch(Dispatchers.IO) {
                            playlistWithSongs.first?.playlist?.browseId?.let { playlistId ->
                                doomed.forEach { playlistSong ->
                                    playlistSong.map.setVideoId?.let { setVideoId ->
                                        YouTube.removeFromPlaylist(
                                            playlistId, playlistSong.map.songId, setVideoId
                                        )
                                    }
                                }
                            }
                        }
                        // The rows picked are gone: the bar stayed up saying "0/1 selected" (Pixel 5,
                        // 5 Nov 2026), as the Songs tab's did after Remove all from library.
                        onExitSelectionMode()
                    }
                }
            )
        }
    }
    }
    }
}


@Composable
fun LocalPlaylistHeader(
    onIdentifySong: () -> Unit = {},
    playlist: Playlist,
    songs: List<PlaylistSong>,
    onShowEditDialog: () -> Unit,
    onShowRemoveDownloadDialog: () -> Unit,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier,
    /** Songs in the playlist more than once: the Saved twice button shows while above nought. */
    savedTwice: Int = 0,
    onSavedTwice: () -> Unit = {},
    /** Opens the choice of the cover when a tap on it should (PlaylistCovers.canChoose), else null and the cover is a picture. */
    onChangeCover: (() -> Unit)? = null,
    navController: NavController? = null,
    /** Under a big cover, as an album's page (Unreleased.COVER_PAGES, BigCoverHeader). */
    bigCover: Boolean = false,
) {
    Log.v("LocalPlaylistScreen", "P_H_RC-1")
    val playerConnection = LocalPlayerConnection.current ?: return
    val context = LocalContext.current
    val database = LocalDatabase.current
    val isNetworkConnected = LocalNetworkConnected.current
    val scope = rememberCoroutineScope()
    val syncUtils = LocalSyncUtils.current

    val playlistLength = remember(songs) {
        songs.fastSumBy { it.song.song.duration }
    }

    val downloadUtil = LocalDownloadUtil.current
    var downloadState by remember {
        mutableIntStateOf(Download.STATE_STOPPED)
    }

    // Worked out again, as PlaylistMenu does. Upstream commented this out in a refactor
    // (25d504fe1), and the button below was then always Download: never the pin that removes the
    // playlist's downloads, never the spinner that cancels them, and a tap over a downloaded
    // playlist did nothing.
    LaunchedEffect(songs) {
        val songs = songs.filterNot { it.song.song.isLocal }
        if (songs.isEmpty()) {
            downloadState = Download.STATE_STOPPED
            return@LaunchedEffect
        }
        downloadUtil.downloads.collect { downloads ->
            downloadState = getDownloadState(songs.map { downloads[it.song.id] })
        }
    }

    // Beside its list (Landscape.kt) the header has half the page, and on most phones that is
    // less than the cover and the row of buttons take together. The cover gives way there and
    // the column keeps to what is left, so that the two stay on one line and Play stays in
    // sight. Upright there is no such width, and both are what they were.
    val paneWidth = rememberHeaderPaneWidth()
    val buttons = 2 + (if (playlist.playlist.browseId != null) 1 else 0) +
            (if (songs.any { !it.song.song.isLocal }) 2 else 0)
    // The paddings either side and the gap between the two come to 36dp.
    val coverRoom = paneWidth - 36.dp - 48.dp * buttons
    val coverSize = LocalLandscape.current.headerCover(upright = AlbumThumbnailSize, room = coverRoom)
    val onOneLine = coverRoom.isSpecified && coverSize <= coverRoom

    // The cover, a tap on it choosing another where it may.
    val cover: @Composable (Dp, androidx.compose.ui.graphics.Shape) -> Unit = { size, shape ->
        val picture: @Composable () -> Unit = {
            PlaylistThumbnail(
                playlist = playlist.playlist,
                thumbnails = playlist.thumbnails,
                size = size,
                shape = shape,
                iconPadding = size / 16,
                iconTint = LocalContentColor.current.copy(alpha = 0.8f),
                // The first song's cover is stored at its row's size: asked again at the header's.
                sharp = true,
            )
        }
        if (onChangeCover != null) {
            Box(
                modifier = Modifier
                    .clip(shape)
                    .clickable(onClick = onChangeCover)
                    .named(stringResource(R.string.playlist_cover_change))
            ) { picture() }
        } else {
            picture()
        }
    }
    // Edit, identify a song, sync, download: beside the title, or under it below the big cover.
    val actions: @Composable RowScope.() -> Unit = {
        IconButton(
            onClick = onShowEditDialog
        ) {
            Icon(
                imageVector = Icons.Rounded.Edit,
                contentDescription = stringResource(R.string.edit_playlist)
            )
        }

        // On every playlist, not only empty ones: recognising something playing near
        // you is how you fill a playlist you already started, not just a new one.
        IconButton(onClick = onIdentifySong) {
            Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = stringResource(R.string.recognition_identify_song),
            )
        }

        if (playlist.playlist.browseId != null) {
            IconButton(
                onClick = {
                    scope.launch {
                        val synced = syncUtils.syncPlaylist(playlist.playlist.browseId, playlist.id)
                        snackbarHostState.showSnackbar(
                            message = context.getString(
                                if (synced) R.string.playlist_synced else R.string.playlist_sync_failed
                            ),
                            withDismissAction = true
                        )
                    }
                },
                enabled = isNetworkConnected
            ) {
                Icon(
                    imageVector = Icons.Rounded.Sync,
                    contentDescription = stringResource(R.string.action_sync)
                )
            }
        }

        if (songs.any { !it.song.song.isLocal }) {
            when (downloadState) {
                Download.STATE_COMPLETED -> {
                    IconButton(
                        onClick = onShowRemoveDownloadDialog
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.OfflinePin,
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
                            downloadUtil.download(songs.map { it.song.toMediaMetadata() })
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = stringResource(R.string.action_download)
                        )
                    }
                }
            }
        }
    }
    // Play, Shuffle, and Saved twice while there are songs in it twice.
    val playButtons: @Composable RowScope.() -> Unit = {
        Button(
            onClick = {
                playerConnection.playQueue(
                    ListQueue(
                        title = playlist.playlist.name,
                        items = songs.map { it.song.toMediaMetadata() }.toList(),
                        mixPlaylistId = playlist.id.takeIf { Unreleased.AUTOMIX_EDITOR },
                        smartList = SmartShuffle.playlistList(playlist.id).takeIf { Unreleased.SMART_SHUFFLE },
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
                        title = playlist.playlist.name,
                        items = songs.map { it.song.toMediaMetadata() },
                        startShuffled = true,
                        mixPlaylistId = playlist.id.takeIf { Unreleased.AUTOMIX_EDITOR },
                        smartList = SmartShuffle.playlistList(playlist.id).takeIf { Unreleased.SMART_SHUFFLE },
                    ),
                    origin = PlayOrigin.PLAYLIST,
                )
            },
            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = Icons.Rounded.Shuffle,
                contentDescription = null,
                modifier = Modifier.size(ButtonDefaults.IconSize)
            )
            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.shuffle))
        }

        if (savedTwice > 0) {
            SavedTwiceButton(savedTwice, onClick = onSavedTwice)
        }
    }

    if (bigCover) {
        // #289's way (Unreleased.COVER_PAGES): the cover big and centred, as an album's, so the two match.
        val configuration = LocalConfiguration.current
        val format = remember(configuration) { StatsFormat(context.resources, configuration.locales[0], false) }
        BigCoverHeader(
            cover = { side -> cover(side, RoundedCornerShape(ThumbnailCornerRadius * 2)) },
            title = playlist.playlist.name,
            byline = null,
            // As an album's line, and like it broken only between two facts.
            facts = coverFacts(
                year = null,
                genre = null,
                songs = getNSongsString(songs.size, playlist.downloadCount),
                seconds = playlistLength.toLong(),
                format = format,
            ),
            actions = actions,
            buttons = playButtons,
            modifier = modifier,
            below = {
                if (Unreleased.AUTOMIX_EDITOR && navController != null) {
                    MixRow(playlistId = playlist.id, songCount = songs.size)
                }
            },
        )
        return
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.padding(12.dp)
    ) {
        // The cover at [side], as 0.14 draws it (a tap on it chooses another where one can be chosen).
        val coverAt: @Composable (Dp) -> Unit = { side -> cover(side, RoundedCornerShape(AlbumCornerRadius)) }
        // The name, the counts and the buttons beside the cover, or under it on a tablet.
        val info: @Composable ColumnScope.() -> Unit = {
                AutoResizeText(
                    text = playlist.playlist.name,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    fontSizeRange = FontSizeRange(16.sp, 22.sp)
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (playlist.downloadCount > 0) {
                        Icon(
                            imageVector = Icons.Rounded.OfflinePin,
                            contentDescription = null,
                            modifier = Modifier
                                .size(18.dp)
                                .padding(end = 2.dp)
                        )
                    }

                    Text(
                        text = getNSongsString(songs.size, playlist.downloadCount),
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
                    actions()
                }
        }

        // Play and Shuffle (Saved twice beside them), then Mix's row: under the title upright, and on a tablet under it
        // too, where the cover leaves them the room they take as laid out (HeaderTop).
        val below: @Composable ColumnScope.() -> Unit = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                playButtons()
            }

            if (Unreleased.AUTOMIX_EDITOR && navController != null) {
                MixRow(playlistId = playlist.id, songCount = songs.size)
            }
        }

        if (LocalHeaderRoom.current != null) {
            // On a tablet beside the list (HeaderBesideList): the cover large above the rest, as the music apps do.
            HeaderTop(upright = coverSize, gap = 12.dp, cover = coverAt, info = info, below = below)
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                coverAt(coverSize)
                Column(
                    verticalArrangement = Arrangement.Center,
                    modifier = if (onOneLine) Modifier.widthIn(max = paneWidth - 36.dp - coverSize) else Modifier,
                ) { info() }
            }
            below()
        }
    }
}

/**
 * The songs a search of a playlist shows: those with [query] in the title or in an artist's name,
 * ignoring case, in the playlist's own order. An empty query shows the whole playlist, as the
 * search does when it first opens.
 *
 * A function of the playlist as it is now, so the screen can rebuild the results every time the
 * playlist changes rather than only when the query does.
 */
fun playlistSearchResults(songs: List<PlaylistSong>, query: String): List<PlaylistSong> =
    if (query.isEmpty()) songs
    else songs.filter { song ->
        song.song.title.contains(query, ignoreCase = true) || song.song.artists.fastAny {
            it.name.contains(query, ignoreCase = true)
        }
    }

/**
 * What to send YouTube Music after a drag: pairs of a song's set-video id and the set-video id of
 * the song it should now sit directly in front of, in the order they are to be sent.
 *
 * [setVideoIds] is the playlist in its order after the drag, the order on screen, with the song
 * dragged from [from] now at [to]. Working from that rather than from the database is the point:
 * the local move is written on another thread, and a read straight after it could see either the
 * old order or the new one.
 *
 * YouTube Music can only put a song in front of another one. A song dragged to the very end has
 * nothing after it, so it first goes in front of the song that is now last but one, and that song
 * is then put back in front of it. A song with no set-video id, such as one added here and not yet
 * synced back, cannot be named to YouTube, so then nothing is sent at all.
 */
/**
 * The positions a drag moves a row between when a blocked artist's rows are left out of the list
 * on screen (ArtistBlock), so that a place on screen is not a position in the playlist.
 *
 * [positions] are the rows' positions, in the order on screen after the drag, the dragged row now
 * at [to]. It goes just after the row now before it, or, at the top, just before the one after it,
 * and the rows left out keep their places among the others. Null when nothing moves.
 */
fun moveAround(positions: List<Int>, to: Int): Pair<Int, Int>? {
    if (to !in positions.indices || positions.size < 2) return null
    val moved = positions[to]
    val target = if (to > 0) {
        val before = positions[to - 1]
        if (before > moved) before else before + 1
    } else {
        positions[1]
    }
    return if (target == moved) null else moved to target
}

fun youTubeMovesAfterDrag(setVideoIds: List<String?>, from: Int, to: Int): List<Pair<String, String>> {
    if (from == to || from !in setVideoIds.indices || to !in setVideoIds.indices) return emptyList()
    val moved = setVideoIds[to] ?: return emptyList()
    if (to < setVideoIds.lastIndex) {
        val successor = setVideoIds[to + 1] ?: return emptyList()
        return listOf(moved to successor)
    }
    val lastButOne = setVideoIds[to - 1] ?: return emptyList()
    return listOf(moved to lastButOne, lastButOne to moved)
}
