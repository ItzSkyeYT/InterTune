/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.playlist

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.dd3boh.outertune.LocalMenuState
import com.dd3boh.outertune.LocalPlayerAwareWindowInsets
import com.dd3boh.outertune.LocalPlayerConnection
import com.dd3boh.outertune.LocalSnackbarHostState
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.AlbumThumbnailSize
import com.dd3boh.outertune.constants.ListThumbnailSize
import com.dd3boh.outertune.constants.PlayOrigin
import com.dd3boh.outertune.constants.SwipeToQueueKey
import com.dd3boh.outertune.constants.ThumbnailCornerRadius
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.extensions.toMediaItem
import com.dd3boh.outertune.models.MediaMetadata
import com.dd3boh.outertune.playback.queues.ListQueue
import com.dd3boh.outertune.ui.component.AutoResizeText
import com.dd3boh.outertune.ui.component.EmptyPlaceholder
import com.dd3boh.outertune.ui.component.FailedNote
import com.dd3boh.outertune.ui.component.FloatingTopBar
import com.dd3boh.outertune.ui.component.FontSizeRange
import com.dd3boh.outertune.ui.component.LazyColumnScrollbar
import com.dd3boh.outertune.ui.component.ScreenBackHandler
import com.dd3boh.outertune.ui.component.ScrollToTopManager
import com.dd3boh.outertune.ui.component.SwipeToQueueBox
import com.dd3boh.outertune.ui.component.TopBarActions
import com.dd3boh.outertune.ui.component.TopBarSearchField
import com.dd3boh.outertune.ui.component.TopBarTitleOnScroll
import com.dd3boh.outertune.ui.component.button.IconButton
import com.dd3boh.outertune.ui.component.items.ListItem
import com.dd3boh.outertune.ui.component.items.LocalPlainHearts
import com.dd3boh.outertune.ui.component.items.MediaMetadataListItem
import com.dd3boh.outertune.ui.component.rememberHeaderGone
import com.dd3boh.outertune.ui.component.shimmer.ListItemPlaceHolder
import com.dd3boh.outertune.ui.component.shimmer.ShimmerHost
import com.dd3boh.outertune.ui.menu.SelectionMediaMetadataMenu
import com.dd3boh.outertune.ui.menu.SongMenu
import com.dd3boh.outertune.ui.menu.YouTubeSongMenu
import com.dd3boh.outertune.ui.menu.sendText
import com.dd3boh.outertune.ui.player.likeName
import com.dd3boh.outertune.ui.screens.BigCover
import com.dd3boh.outertune.ui.screens.BigCoverHeader
import com.dd3boh.outertune.ui.screens.BigCoverPlaceholder
import com.dd3boh.outertune.ui.screens.CoverColours
import com.dd3boh.outertune.ui.screens.CoverPageBackground
import com.dd3boh.outertune.ui.screens.CoverPageTheme
import com.dd3boh.outertune.ui.screens.StatsFormat
import com.dd3boh.outertune.ui.screens.headerScrolled
import com.dd3boh.outertune.ui.screens.rememberCoverColours
import com.dd3boh.outertune.ui.screens.rememberCoverPageBackdrop
import com.dd3boh.outertune.ui.utils.HeaderBesideList
import com.dd3boh.outertune.ui.utils.HeaderTop
import com.dd3boh.outertune.ui.utils.artSizeBucket
import com.dd3boh.outertune.ui.utils.backToMain
import com.dd3boh.outertune.ui.utils.paneInsets
import com.dd3boh.outertune.ui.utils.rememberHeaderBeside
import com.dd3boh.outertune.ui.utils.resize
import com.dd3boh.outertune.utils.BuiltInKeys
import com.dd3boh.outertune.utils.ShareLinks
import com.dd3boh.outertune.utils.SharedPlaylist
import com.dd3boh.outertune.utils.SharedPlaylistLink
import com.dd3boh.outertune.utils.joinByBullet
import com.dd3boh.outertune.utils.makeTimeString
import com.dd3boh.outertune.utils.rememberPreference
import com.dd3boh.outertune.utils.urlEncode
import com.dd3boh.outertune.viewmodels.SharedPlaylistViewModel
import com.dd3boh.outertune.viewmodels.SharedRow

/** The shared playlist's page (Unreleased.SHARE_PLAYLIST): the playlist's keys, as its link carries them, in the route. */
const val SHARED_PLAYLIST_ROUTE = "shared_playlist?keys={keys}"

/** The route to [playlist]'s page, its keys written again from what was read: never the link as it came. */
fun sharedPlaylistRoute(playlist: SharedPlaylist): String = "shared_playlist?keys=" + Uri.encode(SharedPlaylistLink.keys(playlist))

/**
 * A playlist someone shared with its songs in the link (Unreleased.SHARE_PLAYLIST, SharedPlaylistLink), opened like a
 * playlist that isn't yours yet: its cover (its first song's, as a playlist with none of its own has), its songs,
 * Play, Shuffle, the heart and the menu, as a YouTube playlist's page has them, with no Mix and no drag handles.
 * Nothing is kept until the heart: then a copy, a playlist of the listener's own. Share sends the same link on.
 */
@Composable
fun SharedPlaylistScreen(
    navController: NavController,
    viewModel: SharedPlaylistViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val menuState = LocalMenuState.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val snackbarHostState = LocalSnackbarHostState.current
    val swipeEnabled by rememberPreference(SwipeToQueueKey, true)

    val isPlaying by playerConnection.isPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()

    val shared = viewModel.playlist
    val rows by viewModel.rows.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val failedKind by viewModel.failedKind.collectAsState()
    val kept by viewModel.kept.collectAsState()

    val untitled = stringResource(R.string.share_playlist_untitled)
    val name = shared?.name?.ifBlank { null } ?: untitled
    // What plays, and its order: every song found, the ones from files found nowhere left out.
    val songs: List<MediaMetadata> = remember(rows) { rows.mapNotNull { it.song } }

    // search
    var isSearching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(isSearching) {
        if (isSearching) focusRequester.requestFocus()
    }
    if (isSearching) {
        ScreenBackHandler {
            isSearching = false
            query = TextFieldValue()
        }
    }
    val shownRows = remember(rows, query.text) {
        val words = query.text.trim()
        if (words.isEmpty()) rows
        else rows.filter { row ->
            when (row) {
                is SharedRow.Missing -> row.file.title.contains(words, true) || row.file.artist.contains(words, true)
                else -> row.song?.let { song ->
                    song.title.contains(words, true) || song.artists.any { it.name.contains(words, true) }
                } == true
            }
        }
    }

    /** Play or Shuffle: the whole list. */
    fun play(shuffled: Boolean = false) {
        val list = rows.mapNotNull { it.song }
        if (list.isEmpty()) return
        playerConnection.playQueue(ListQueue(title = name, items = list, startShuffled = shuffled), origin = PlayOrigin.PLAYLIST)
    }

    /** A tap on the row at [shownIndex]: from that song, the others after it in the list's order. */
    fun playFrom(shownIndex: Int) {
        val source = if (isSearching) shownRows else rows
        val list = source.mapNotNull { it.song }
        if (list.isEmpty()) return
        playerConnection.playQueue(
            ListQueue(
                title = name,
                items = list,
                startIndex = source.take(shownIndex).count { it.song != null },
                songPicked = true,
            ),
            origin = PlayOrigin.PLAYLIST,
        )
    }

    // Share sends the same playlist on, as Share on a playlist made here sends it: the page's link, its line above it.
    // In InterTune's own build only, which alone has the page (BuiltInKeys.official).
    val onShare: (() -> Unit)? = if (shared != null && BuiltInKeys.official) ({
        val again = SharedPlaylist(name, shared.songs)
        val carried = again.songs.size
        val caption = "$name · " + context.resources.getQuantityString(R.plurals.n_song, carried, carried)
        context.sendText(caption + "\n" + SharedPlaylistLink.link(ShareLinks.PAGE, again))
    }) else null

    val lazyListState = rememberLazyListState()
    val showTopBarTitle by rememberHeaderGone(lazyListState)
    val thumbnailSize = with(LocalDensity.current) { ListThumbnailSize.roundToPx() }

    // The cover: the first song's, as the app shows a playlist with no cover of its own.
    val coverUrl = songs.firstOrNull()?.thumbnailUrl
    val coverColours = if (Unreleased.COVER_PAGES) rememberCoverColours(coverUrl?.let { if (it.startsWith("http")) it.resize(100, 100) else it }) else CoverColours.NONE
    val backdrop = if (Unreleased.COVER_PAGES) rememberCoverPageBackdrop() else null

    // The heart and the menu: beside the title, or under it below the big cover.
    val actions: @Composable RowScope.() -> Unit = {
        IconButton(
            onClick = { viewModel.toggleKeep(untitled) },
            enabled = kept != null || songs.isNotEmpty(),
        ) {
            Icon(
                painter = painterResource(if (kept != null) R.drawable.favorite else R.drawable.favorite_border),
                contentDescription = likeName(kept != null),
                // In the colour of the icons beside it under the big cover (LocalPlainHearts), else red.
                tint = if (kept != null && !LocalPlainHearts.current) MaterialTheme.colorScheme.error else LocalContentColor.current,
            )
        }
        IconButton(
            onClick = {
                menuState.show {
                    SelectionMediaMetadataMenu(
                        navController = navController,
                        selection = songs,
                        onDismiss = menuState::dismiss,
                        clearAction = {},
                    )
                }
            },
            enabled = songs.isNotEmpty(),
        ) {
            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.options))
        }
    }
    // Play and Shuffle.
    val buttons: @Composable RowScope.() -> Unit = {
        Button(
            onClick = { play() },
            enabled = songs.isNotEmpty(),
            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.play))
        }
        OutlinedButton(
            onClick = { play(shuffled = true) },
            enabled = songs.isNotEmpty(),
            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.size(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.shuffle))
        }
    }
    val count = if (shared == null) 0 else songs.size
    val seconds = songs.sumOf { it.duration.toLong().coerceAtLeast(0) }
    val configuration = LocalConfiguration.current
    val statsFormat = remember(configuration) { StatsFormat(context.resources, configuration.locales[0], false) }
    val countText = context.resources.getQuantityString(R.plurals.n_song, count, count)
    val header: @Composable () -> Unit = {
        if (Unreleased.COVER_PAGES) {
            val density = LocalDensity.current
            BigCoverHeader(
                cover = { side ->
                    val px = artSizeBucket(with(density) { side.roundToPx() })
                    val web = coverUrl?.startsWith("http") == true
                    BigCover(small = if (web) coverUrl?.resize(100, 100) else coverUrl, sharp = if (web) coverUrl?.resize(px, px) else coverUrl, side = side)
                },
                title = name,
                byline = null,
                facts = joinByBullet(countText, seconds.takeIf { it > 0 && !isLoading }?.let { statsFormat.duration(it * 1000L) }),
                actions = actions,
                buttons = buttons,
            )
        } else {
            Column(Modifier.padding(12.dp)) {
                HeaderTop(
                    upright = AlbumThumbnailSize,
                    gap = 16.dp,
                    cover = { side ->
                        AsyncImage(
                            model = coverUrl,
                            contentDescription = null,
                            modifier = Modifier
                                .size(side)
                                .clip(RoundedCornerShape(ThumbnailCornerRadius))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                        )
                    },
                    info = {
                        AutoResizeText(
                            text = name,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            fontSizeRange = FontSizeRange(16.sp, 22.sp),
                        )
                        Text(text = countText, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Normal)
                        if (seconds > 0 && !isLoading) {
                            Text(text = makeTimeString(seconds * 1000L), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Normal)
                        }
                        Row { actions() }
                    },
                    below = {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { buttons() }
                    },
                )
            }
        }
    }

    CoverPageTheme(coverColours.seed) {
    // Under its big cover, its hearts in the colour of the icons beside them, as on every playlist's page (LocalPlainHearts).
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
                    known = songs.isNotEmpty(),
                )
            }
            ScrollToTopManager(navController, lazyListState)
            val twoPanes = rememberHeaderBeside()
            val listContent: LazyListScope.() -> Unit = listContent@{
                if (shared == null) {
                    item(key = "nothing") {
                        EmptyPlaceholder(icon = Icons.Rounded.MusicNote, text = stringResource(R.string.link_open_failed))
                    }
                    return@listContent
                }
                // The header's place is there from the first frame, its stand-in while nothing has come back: the list keeps
                // its first row where it is, and a header put in above a stand-in of its own scrolled the page down.
                if (!isSearching && !twoPanes) {
                    item(key = "header") {
                        if (rows.isNotEmpty() || !isLoading) header()
                        else if (Unreleased.COVER_PAGES) ShimmerHost { BigCoverPlaceholder() }
                    }
                }
                itemsIndexed(items = shownRows, key = { index, _ -> index }) { index, row ->
                    when (row) {
                        is SharedRow.Missing -> ListItem(
                            title = row.file.title,
                            subtitle = joinByBullet(row.file.artist.ifEmpty { null }, stringResource(R.string.share_playlist_not_found)),
                            // A song from a file has no picture: the note, as the share page draws it.
                            thumbnailContent = {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(ListThumbnailSize)
                                        .clip(RoundedCornerShape(ThumbnailCornerRadius))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                ) {
                                    Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            },
                            trailingContent = {
                                IconButton(onClick = { navController.navigate("search/${missingWords(row).urlEncode()}") }) {
                                    Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.search))
                                }
                            },
                            modifier = Modifier
                                .alpha(0.6f)
                                .clickable { navController.navigate("search/${missingWords(row).urlEncode()}") },
                        )

                        else -> {
                            val song = row.song ?: return@itemsIndexed
                            SwipeToQueueBox(
                                item = song.toMediaItem(),
                                swipeEnabled = swipeEnabled,
                                snackbarHostState = snackbarHostState,
                                fill = if (backdrop != null) Color.Transparent else MaterialTheme.colorScheme.surface,
                            ) {
                                MediaMetadataListItem(
                                    mediaMetadata = song,
                                    isActive = song.id == mediaMetadata?.id,
                                    isPlaying = isPlaying,
                                    preferredSize = thumbnailSize,
                                    trailingContent = {
                                        IconButton(
                                            onClick = {
                                                menuState.show {
                                                    when (row) {
                                                        is SharedRow.Online -> YouTubeSongMenu(song = row.item, navController = navController, onDismiss = menuState::dismiss)
                                                        is SharedRow.OnPhone -> SongMenu(originalSong = row.local, navController = navController, onDismiss = menuState::dismiss)
                                                        is SharedRow.Missing -> {}
                                                    }
                                                }
                                            }
                                        ) {
                                            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.options))
                                        }
                                    },
                                    modifier = Modifier.clickable {
                                        if (song.id == mediaMetadata?.id) playerConnection.togglePlayPause() else playFrom(shownIndex = index)
                                    },
                                )
                            }
                        }
                    }
                }
                if (rows.isEmpty() && failedKind != null) {
                    item(key = "not_loaded") {
                        FailedNote(kind = failedKind, onSignIn = { navController.navigate("login") }, onRetry = viewModel::retry)
                    }
                } else if (isLoading) {
                    item(key = "loading") {
                        ShimmerHost {
                            repeat(if (rows.isEmpty()) 6 else 2) { ListItemPlaceHolder() }
                        }
                    }
                } else if (rows.isEmpty()) {
                    item(key = "none") {
                        EmptyPlaceholder(icon = Icons.Rounded.MusicNote, text = stringResource(R.string.link_open_failed))
                    }
                }
            }
            if (twoPanes) {
                HeaderBesideList(
                    header = if (shared != null && !isSearching) header else null,
                    stacked = true,
                ) { half ->
                    LazyColumn(
                        state = lazyListState,
                        contentPadding = paneInsets().union(WindowInsets.ime).asPaddingValues(),
                        modifier = half,
                        content = listContent,
                    )
                }
            } else {
                LazyColumn(
                    state = lazyListState,
                    contentPadding = LocalPlayerAwareWindowInsets.current.union(WindowInsets.ime).asPaddingValues(),
                    content = listContent,
                )
            }
            LazyColumnScrollbar(state = lazyListState)

            FloatingTopBar(
                titleContent = {
                    if (isSearching) {
                        TopBarSearchField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier.focusRequester(focusRequester),
                        )
                    } else if (!twoPanes) {
                        TopBarTitleOnScroll(name, showTopBarTitle)
                    }
                },
                navController = navController,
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
                        // Share beside Search, one pane of two, as on the playlist's own page.
                        TopBarActions {
                            if (onShare != null) {
                                IconButton(onClick = onShare) {
                                    Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.share))
                                }
                            }
                            IconButton(onClick = { isSearching = true }) {
                                Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.search))
                            }
                        }
                    }
                },
            )
        }
    }
    }
}

/** What a song from a file found nowhere is searched by: its title and its artist. */
private fun missingWords(row: SharedRow.Missing): String = listOf(row.file.title, row.file.artist).filter { it.isNotEmpty() }.joinToString(" ")
