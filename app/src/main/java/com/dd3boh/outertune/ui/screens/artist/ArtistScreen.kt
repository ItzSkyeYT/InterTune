package com.dd3boh.outertune.ui.screens.artist

import com.dd3boh.outertune.ui.utils.LoadTimingShown
import com.dd3boh.outertune.ui.menu.rememberArtistBlock
import com.dd3boh.outertune.ui.menu.BlockedNote
import com.dd3boh.outertune.ui.menu.BlockArtistIcon
import com.dd3boh.outertune.ui.menu.BlockArtistConfirm
import com.dd3boh.outertune.models.ArtistCredit
import com.dd3boh.outertune.models.BlockedArtist
import com.dd3boh.outertune.constants.Unreleased
import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastForEachIndexed
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.dd3boh.outertune.LocalDatabase
import com.dd3boh.outertune.constants.PlayOrigin
import com.dd3boh.outertune.LocalMenuState
import com.dd3boh.outertune.LocalPlayerAwareWindowInsets
import com.dd3boh.outertune.LocalPlayerConnection
import com.dd3boh.outertune.LocalSnackbarHostState
import com.dd3boh.outertune.R
import com.dd3boh.outertune.artistlinks.ArtistChannels
import com.dd3boh.outertune.constants.AppBarHeight
import com.dd3boh.outertune.constants.ArtistSongSortType
import com.dd3boh.outertune.constants.ListThumbnailSize
import com.dd3boh.outertune.constants.SwipeToQueueKey
import com.dd3boh.outertune.db.ArtistPicture
import com.dd3boh.outertune.db.entities.ArtistEntity
import com.dd3boh.outertune.extensions.toMediaItem
import com.dd3boh.outertune.models.toMediaMetadata
import com.dd3boh.outertune.playback.queues.ListQueue
import com.dd3boh.outertune.playback.queues.YouTubeQueue
import com.dd3boh.outertune.ui.component.AutoResizeText
import com.dd3boh.outertune.ui.component.FloatingTopBar
import com.dd3boh.outertune.ui.component.FontSizeRange
import com.dd3boh.outertune.ui.component.HideOnScrollFAB
import com.dd3boh.outertune.ui.component.LazyColumnScrollbar
import com.dd3boh.outertune.ui.component.NavigationTitle
import com.dd3boh.outertune.ui.component.SwipeToQueueBox
import com.dd3boh.outertune.ui.component.TopBarActions
import com.dd3boh.outertune.ui.component.button.IconButton
import com.dd3boh.outertune.ui.component.items.AlbumGridItem
import com.dd3boh.outertune.ui.component.items.SongListItem
import com.dd3boh.outertune.ui.component.items.YouTubeGridItem
import com.dd3boh.outertune.ui.component.items.YouTubeListItem
import com.dd3boh.outertune.ui.component.shimmer.ArtistPagePlaceholder
import com.dd3boh.outertune.ui.menu.AlbumMenu
import com.dd3boh.outertune.ui.menu.YouTubeAlbumMenu
import com.dd3boh.outertune.ui.menu.YouTubeArtistMenu
import com.dd3boh.outertune.ui.menu.YouTubePlaylistMenu
import com.dd3boh.outertune.ui.menu.YouTubeSongMenu
import com.dd3boh.outertune.ui.player.likeName
import com.dd3boh.outertune.ui.utils.HeaderBesideList
import com.dd3boh.outertune.ui.utils.headerPaneInsets
import com.dd3boh.outertune.ui.utils.Landscape
import com.dd3boh.outertune.ui.utils.fadingEdge
import com.dd3boh.outertune.ui.utils.paneInsets
import com.dd3boh.outertune.ui.utils.rememberHeaderBeside
import com.dd3boh.outertune.ui.utils.resize
import com.dd3boh.outertune.utils.rememberPreference
import com.dd3boh.outertune.utils.shareSheet
import com.dd3boh.outertune.viewmodels.ArtistViewModel
import com.zionhuang.innertube.models.AlbumItem
import com.zionhuang.innertube.models.ArtistItem
import com.zionhuang.innertube.models.PlaylistItem
import com.zionhuang.innertube.models.SongItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * The padding of an artist's list when its first row is the picture, which runs up under the
 * status bar and the top bar: the sides and the bottom of the player-aware [insets], and no top.
 *
 * The top used to be the insets' own, less the status bar and the top bar, and those were two
 * readings of the bar: the insets hold it ignoring whether it shows, read at each measure, and the
 * one taken away was the bar as it showed when the page was last composed. Up to Android 10 the
 * bars slide away over a quarter of a second when the player opens on a screen on its side, and
 * both readings follow them down a frame apart: more was taken away than was left, the top went
 * below zero and the list threw "invalid beforeContentPadding" (#38, a Lenovo tablet on Android
 * 10). Nothing is taken away now, so there is nothing to go below zero.
 */
internal fun artistListInsets(insets: WindowInsets): WindowInsets =
    insets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)

/** The picture at the top of an artist's page, as it is asked for: the same address where it is shown again (ArtistLinksScreen). */
internal fun artistPagePicture(thumbnail: String): String = thumbnail.resize(1200, 900)

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ArtistScreen(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
    viewModel: ArtistViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val density = LocalDensity.current
    val menuState = LocalMenuState.current
    val coroutineScope = rememberCoroutineScope()
    val playerConnection = LocalPlayerConnection.current ?: return

    val swipeEnabled by rememberPreference(SwipeToQueueKey, true)

    val isPlaying by playerConnection.isPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()

    val artistPage = viewModel.artistPage
    val libraryArtist by viewModel.libraryArtist.collectAsState()
    val librarySongs by viewModel.librarySongs.collectAsState()
    val libraryAlbums by viewModel.libraryAlbums.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()

    val lazyListState = rememberLazyListState()
    val snackbarHostState = LocalSnackbarHostState.current
    // From the first frame for an artist whose id was made up here: see isLocalArtist below.
    var showLocal by rememberSaveable { mutableStateOf(ArtistCredit.isMadeUp(viewModel.artistId)) }

    // A blocked artist's page, opened from an old link or a shared one, is blank but for one line
    // and Unblock (ArtistBlock).
    val block = rememberArtistBlock()
    val shownName = artistPage?.artist?.title ?: libraryArtist?.artist?.name
    val blockedHere = if (Unreleased.ARTIST_BLOCK) block.entry(viewModel.artistId, shownName) else null
    if (blockedHere != null) {
        BlockedArtistPage(blockedHere, navController)
        return
    }
    var askingToBlock by rememberSaveable { mutableStateOf(false) }

    val transparentAppBar by remember {
        derivedStateOf {
            lazyListState.firstVisibleItemIndex == 0
        }
    }

    // A local artist opens on the local page. Keyed on that alone, and only ever switching to it:
    // keyed on the artist row, it put the page back online whenever the row changed, a tap on the
    // heart for one, and on every rotation, undoing the switch to the local page.
    // So does an artist YouTube gave no page, whose id was made up here (So What, of "Thread The
    // Needle"): its online page had nothing to load, and it opened on that, empty but for Shuffle and
    // the globe that switches to the songs in the library (27 Nov 2026). Known from its id at once.
    val isLocalArtist = libraryArtist?.artist?.isLocal == true || ArtistCredit.isMadeUp(viewModel.artistId)
    LaunchedEffect(isLocalArtist) {
        if (isLocalArtist) showLocal = true
    }

    // Their own pages, to follow them or pay them directly (Unreleased.ARTIST_LINKS): under About, or where it would be.
    // Nothing is asked for here, MusicBrainz least of all: only the screen it opens does (ArtistLinksViewModel).
    val linksRow: (@Composable () -> Unit)? = if (Unreleased.ARTIST_LINKS && shownName != null) ({
        val channel = artistPage?.artist?.channelId ?: libraryArtist?.artist?.channelId
        val picture = artistPage?.artist?.thumbnail ?: libraryArtist?.artist?.thumbnailUrl
        ArtistLinksRow(
            canBeAsked = ArtistChannels.of(viewModel.artistId, channel).all.isNotEmpty(),
            onClick = { navController.navigate(artistLinksRoute(viewModel.artistId, shownName, picture, channel)) },
        )
    }) else null

    // On a phone on its side the head is not the first row of the list, where its picture was
    // taller than the window, but stands beside the list in a half of its own (Landscape.kt).
    val twoPanes = rememberHeaderBeside()
    val artistHead = @Composable {
        if (artistPage != null || libraryArtist != null) {
            val thumbnail = artistPage?.artist?.thumbnail ?: libraryArtist?.artist?.thumbnailUrl
            val artistName = artistPage?.artist?.title ?: libraryArtist?.artist?.name

            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (thumbnail == null) Modifier
                            else Modifier.aspectRatio(if (twoPanes) Landscape.HeaderPictureRatio else 4f / 3)
                        )
                ) {
                    if (thumbnail != null) {
                        AsyncImage(
                            model = artistPagePicture(thumbnail),
                            contentDescription = null,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .fadingEdge(
                                    top = WindowInsets.systemBars
                                        .asPaddingValues()
                                        .calculateTopPadding() + AppBarHeight,
                                    bottom = 64.dp
                                )
                        )
                    }
                    AutoResizeText(
                        text = artistName
                            ?: "Unknown",
                        style = MaterialTheme.typography.displayLarge,
                        fontSizeRange = FontSizeRange(32.sp, 58.sp),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 48.dp)
                            .then(
                                if (thumbnail == null) {
                                    Modifier.padding(
                                        top = WindowInsets.systemBars
                                            .asPaddingValues()
                                            .calculateTopPadding() + AppBarHeight
                                    )
                                } else {
                                    Modifier
                                }
                            )
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(12.dp)
                ) {
                    Button(
                        onClick = {
                            val watchEndpoint = artistPage?.artist?.shuffleEndpoint ?: artistPage?.artist?.playEndpoint
                            if (!showLocal && watchEndpoint != null) {
                                playerConnection.playQueue(
                                    YouTubeQueue(watchEndpoint),
                                    isRadio = true,
                                    title = artistName
                                )
                            } else {
                                // librarySongs is only the three-song preview on this page, so
                                // shuffling it played three songs. The artist's whole library is
                                // loaded first, as the artist menu does.
                                coroutineScope.launch {
                                    val songs = withContext(Dispatchers.IO) {
                                        database.artistSongs(viewModel.artistId, ArtistSongSortType.CREATE_DATE, true).first()
                                            .map { it.toMediaMetadata() }
                                    }
                                    playerConnection.playQueue(
                                        ListQueue(
                                            title = artistName,
                                            items = songs,
                                            startShuffled = true,
                                        ),
                                        isRadio = true,
                                        title = artistName
                                    )
                                }
                            }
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
                        Text(
                            text = stringResource(R.string.shuffle)
                        )
                    }

                    if (!showLocal) {
                        artistPage?.artist?.radioEndpoint?.let { radioEndpoint ->
                            OutlinedButton(
                                onClick = {
                                    playerConnection.playQueue(
                                        YouTubeQueue(radioEndpoint),
                                        isRadio = true,
                                        title = "Radio: ${artistPage.artist.title}"
                                    )
                                },
                                contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Radio,
                                    contentDescription = null,
                                    modifier = Modifier.size(ButtonDefaults.IconSize)
                                )
                                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                                Text(stringResource(R.string.radio))
                            }
                        }
                    }
                }
            }
        }
    }

    LoadTimingShown("artist", ready = !(isLoading && artistPage == null && !showLocal))
    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        val listContent: LazyListScope.() -> Unit = {
            if (isLoading && artistPage == null && !showLocal) {
                item(key = "shimmer") {
                    ArtistPagePlaceholder()
                }
            } else {
                if (!twoPanes) {
                    item(key = "header") {
                        artistHead()
                    }
                }

                // With no About on the page, right under Shuffle and Radio.
                if (linksRow != null && (showLocal || !hasAbout(artistPage))) {
                    item(key = "links") { linksRow() }
                }

                if (showLocal) {
                    if (librarySongs.isNotEmpty()) {
                        item {
                            NavigationTitle(
                                title = stringResource(R.string.songs),
                                onClick = {
                                    navController.navigate("artist/${viewModel.artistId}/songs")
                                }
                            )
                        }

                        val thumbnailSize = (ListThumbnailSize.value * density.density).roundToInt()
                        itemsIndexed(
                            items = librarySongs,
                            // A song listed twice keeps a key of its own: its place (#53).
                            key = { index, item -> "song:${item.id}#$index" }
                        ) { index, song ->
                            SongListItem(
                                song = song,
                                navController = navController,
                                snackbarHostState = snackbarHostState,

                                isActive = song.song.id == mediaMetadata?.id,
                                isPlaying = isPlaying,
                                inSelectMode = false,
                                isSelected = false,
                                onSelectedChange = { },
                                swipeEnabled = swipeEnabled,

                                thumbnailSize = thumbnailSize,
                                onPlay = {
                                    playerConnection.playQueue(
                                        ListQueue(
                                            title = "Library: ${libraryArtist?.artist?.name}",
                                            items = librarySongs.map { it.toMediaMetadata() },
                                            startIndex = index,
                                            songPicked = true,
                                        ),
                                        origin = PlayOrigin.ARTIST,
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateItem()
                            )

                        }
                    }

                    if (libraryAlbums.isNotEmpty()) {
                        item {
                            NavigationTitle(
                                title = stringResource(R.string.albums),
                                onClick = {
                                    navController.navigate("artist/${viewModel.artistId}/albums")
                                }
                            )
                        }

                        item {
                            // Every card at once, not a lazy row: see the rows of the sections below (#86).
                            Row(Modifier.horizontalScroll(rememberScrollState())) {
                                libraryAlbums.distinctBy { it.id }.forEach { album ->
                                    key(album.id) {
                                        AlbumGridItem(
                                            album = album,
                                            isActive = album.id == mediaMetadata?.album?.id,
                                            isPlaying = isPlaying,
                                            coroutineScope = coroutineScope,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .combinedClickable(
                                                    onClick = {
                                                        navController.navigate("album/${album.id}")
                                                    },
                                                    onLongClick = {
                                                        menuState.show {
                                                            AlbumMenu(
                                                                originalAlbum = album,
                                                                navController = navController,
                                                                onDismiss = menuState::dismiss
                                                            )
                                                        }
                                                    }
                                                )
                                        )
                                    }
                                }
                            }
                        }

                    }
                }

                // Before the songs and short, as YouTube Music has it under the name.
                if (!showLocal && artistPage != null && hasAbout(artistPage)) {
                    item(key = "about") {
                        ArtistAbout(
                            page = artistPage,
                            modifier = Modifier.animateItem(),
                            below = linksRow,
                        )
                    }
                }

                if (!showLocal) artistPage?.sections?.fastForEachIndexed { sectionIndex, section ->
                    val isSongsSection = (section.items.firstOrNull() as? SongItem)?.album != null

                    item {
                        NavigationTitle(
                            title = if (isSongsSection) stringResource(R.string.songs) else section.title,
                            onClick = section.moreEndpoint?.let {
                                {
                                    navController.navigate("artist/${viewModel.artistId}/items?browseId=${it.browseId}?params=${it.params}")
                                }
                            }
                        )
                    }

                    if (isSongsSection) {
                        items(
                            // Played by finding the song in section.items, so a song YouTube lists twice is shown once (#53).
                            items = section.items.distinctBy { it.id },
                            // Keys are the whole list's, and a song in two shelves would have had one key twice.
                            key = { "$sectionIndex:${it.id}" }
                        ) { song ->
                            SwipeToQueueBox(
                                item = (song as SongItem).toMediaItem(),
                                swipeEnabled = swipeEnabled,
                                snackbarHostState = snackbarHostState
                            ) {
                                YouTubeListItem(
                                    item = song,
                                    isActive = mediaMetadata?.id == song.id,
                                    isPlaying = isPlaying,
                                    trailingContent = {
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
                                                imageVector = Icons.Rounded.MoreVert,
                                                contentDescription = stringResource(R.string.options)
                                            )
                                        }
                                    },
                                    modifier = Modifier
                                        .combinedClickable(
                                            onClick = {
                                                if (song.id == mediaMetadata?.id) {
                                                    playerConnection.togglePlayPause()
                                                } else {
                                                    playerConnection.playQueue(
                                                        ListQueue(
                                                            title = "Artist songs (preview): ${artistPage.artist.title}",
                                                            items = section.items.map { (it as SongItem).toMediaMetadata() },
                                                            startIndex = section.items.indexOf(
                                                                song
                                                            ),
                                                            songPicked = true,
                                                        ),
                                                        origin = PlayOrigin.ARTIST,
                                                    )
                                                }
                                            },
                                            onLongClick = {
                                                menuState.show {
                                                    YouTubeSongMenu(
                                                        song = song,
                                                        navController = navController,
                                                        onDismiss = menuState::dismiss
                                                    )
                                                }
                                            }
                                        )
                                        .animateItem()
                                )
                            }

                        }
                    } else {
                        item {
                            // Every card of the section at once, not a lazy row, which is only as tall as the cards on screen: a long album name scrolling in or out made it grow or shrink, and the page under it moved (#86). A section holds a few dozen cards at most.
                            Row(Modifier.horizontalScroll(rememberScrollState())) {
                                section.items.distinctBy { it.id }.forEach { item ->
                                    key(item.id) {
                                        YouTubeGridItem(
                                            item = item,
                                            isActive = when (item) {
                                                is SongItem -> mediaMetadata?.id == item.id
                                                is AlbumItem -> mediaMetadata?.album?.id == item.id
                                                else -> false
                                            },
                                            isPlaying = isPlaying,
                                            coroutineScope = coroutineScope,
                                            modifier = Modifier
                                                .combinedClickable(
                                                    onClick = {
                                                        when (item) {
                                                            is SongItem -> playerConnection.playQueue(
                                                                YouTubeQueue.radio(
                                                                    item.toMediaMetadata()
                                                                ),
                                                                isRadio = true,
                                                                title = artistPage.artist.title
                                                            )

                                                            is AlbumItem -> navController.navigate(
                                                                "album/${item.id}"
                                                            )

                                                            is ArtistItem -> navController.navigate(
                                                                "artist/${item.id}"
                                                            )

                                                            is PlaylistItem -> navController.navigate(
                                                                "online_playlist/${item.id}"
                                                            )
                                                        }
                                                    },
                                                    onLongClick = {
                                                        menuState.show {
                                                            when (item) {
                                                                is SongItem -> YouTubeSongMenu(
                                                                    song = item,
                                                                    navController = navController,
                                                                    onDismiss = menuState::dismiss
                                                                )

                                                                is AlbumItem -> YouTubeAlbumMenu(
                                                                    albumItem = item,
                                                                    navController = navController,
                                                                    onDismiss = menuState::dismiss
                                                                )

                                                                is ArtistItem -> YouTubeArtistMenu(
                                                                    artist = item,
                                                                    onDismiss = menuState::dismiss
                                                                )

                                                                is PlaylistItem -> YouTubePlaylistMenu(
                                                                    navController = navController,
                                                                    playlist = item,
                                                                    coroutineScope = coroutineScope,
                                                                    onDismiss = menuState::dismiss
                                                                )
                                                            }
                                                        }
                                                    }
                                                )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (twoPanes) {
            // The picture runs up under the status bar, as it does upright.
            HeaderBesideList(
                header = if (isLoading && artistPage == null && !showLocal) null else artistHead,
                headerInsets = headerPaneInsets(underTopBar = false),
            ) { half ->
                LazyColumn(
                    state = lazyListState,
                    contentPadding = paneInsets().asPaddingValues(),
                    modifier = half,
                    content = listContent,
                )
            }
        } else {
            LazyColumn(
                state = lazyListState,
                contentPadding = artistListInsets(LocalPlayerAwareWindowInsets.current).asPaddingValues(),
                content = listContent,
            )
        }
        LazyColumnScrollbar(
            state = lazyListState,
        )

        HideOnScrollFAB(
            // Not for an artist with no page online to switch to.
            visible = librarySongs.isNotEmpty() && !isLocalArtist,
            lazyListState = lazyListState,
            icon = if (showLocal) Icons.Rounded.LibraryMusic else Icons.Rounded.Language,
            onClick = {
                showLocal = showLocal.not()
                if (!showLocal && artistPage == null) viewModel.fetchArtistsFromYTM()
            }
        )

        FloatingTopBar(
            // Not beside the head, which says the name already and never scrolls away.
            title = if (!transparentAppBar && !twoPanes) artistPage?.artist?.title else null,
            titleIsName = true,
            navController = navController,
            actions = {
                TopBarActions {
                    // First, so that the heart and share stay where they were.
                    if (Unreleased.ARTIST_BLOCK && shownName != null) {
                        IconButton(onClick = { askingToBlock = true }) {
                            Icon(BlockArtistIcon, contentDescription = stringResource(R.string.menu_block_artist))
                        }
                    }
                    IconButton(
                        onClick = {
                            // The page's picture for a row that has none: a row made from a song's credits has
                            // none, and liked here it stood in Library > Artists as an empty round (ArtistPicture).
                            val picture = artistPage?.let(ArtistPicture::fromPage)
                            database.transaction {
                                val artist = libraryArtist?.artist
                                if (artist != null) {
                                    update(artist.toggleLike().withPictureIfNone(picture))
                                } else {
                                    artistPage?.artist?.let {
                                        insert(
                                            ArtistEntity(
                                                id = it.id,
                                                name = it.title,
                                                channelId = it.channelId,
                                                thumbnailUrl = it.thumbnail,
                                            ).toggleLike()
                                        )
                                    }
                                }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = if (libraryArtist?.artist?.bookmarkedAt != null) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            tint = if (libraryArtist?.artist?.bookmarkedAt != null) MaterialTheme.colorScheme.error else LocalContentColor.current,
                            contentDescription = likeName(libraryArtist?.artist?.bookmarkedAt != null)
                        )
                    }

                    IconButton(
                        onClick = {
                            viewModel.artistPage?.artist?.shareLink?.let { link ->
                                val intent = Intent().apply {
                                    action = Intent.ACTION_SEND
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, link)
                                }
                                context.startActivity(context.shareSheet(intent))
                            }
                        }
                    ) {
                        Icon(
                            Icons.Rounded.Share,
                            contentDescription = stringResource(R.string.share)
                        )
                    }
                }
            },
        )
    }

    if (askingToBlock && shownName != null) {
        BlockArtistConfirm(
            artist = BlockedArtist(
                id = viewModel.artistId,
                name = shownName,
                thumbnail = artistPage?.artist?.thumbnail ?: libraryArtist?.artist?.thumbnailUrl,
            ),
            onDismiss = { askingToBlock = false },
            // The page turns blank by itself, the block being followed above.
            onBlocked = { askingToBlock = false },
        )
    }
}

/** The page of a blocked artist: under the bar with its back button, one quiet line and Unblock. */
@Composable
private fun BlockedArtistPage(artist: BlockedArtist, navController: NavController) {
    Box(modifier = Modifier.fillMaxSize()) {
        // The page's top inset is below the bar already.
        BlockedNote(
            artist = artist,
            modifier = Modifier.windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)),
        )
    }
    FloatingTopBar(title = null, navController = navController)
}
