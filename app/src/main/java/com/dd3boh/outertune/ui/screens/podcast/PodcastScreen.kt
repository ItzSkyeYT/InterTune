/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.podcast

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.LibraryAddCheck
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.dd3boh.outertune.LocalMenuState
import com.dd3boh.outertune.LocalPlayerAwareWindowInsets
import com.dd3boh.outertune.LocalPlayerConnection
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.AlbumThumbnailSize
import com.dd3boh.outertune.constants.PlayOrigin
import com.dd3boh.outertune.constants.ThumbnailCornerRadius
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.models.toMediaMetadata
import com.dd3boh.outertune.playback.queues.ListQueue
import com.dd3boh.outertune.ui.component.AutoResizeText
import com.dd3boh.outertune.ui.component.EpisodeListItem
import com.dd3boh.outertune.ui.component.FailedNote
import com.dd3boh.outertune.ui.component.FloatingTopBar
import com.dd3boh.outertune.ui.component.FontSizeRange
import com.dd3boh.outertune.ui.component.LazyColumnScrollbar
import com.dd3boh.outertune.ui.component.LoadFailed
import com.dd3boh.outertune.ui.component.RetryWhenSignInChanges
import com.dd3boh.outertune.ui.component.ScrollToTopManager
import com.dd3boh.outertune.ui.component.TopBarTitleOnScroll
import com.dd3boh.outertune.ui.component.button.IconButton
import com.dd3boh.outertune.ui.component.rememberHeaderGone
import com.dd3boh.outertune.ui.component.shimmer.ListItemPlaceHolder
import com.dd3boh.outertune.ui.component.shimmer.ShimmerHost
import com.dd3boh.outertune.ui.component.shimmer.TextPlaceholder
import com.dd3boh.outertune.ui.menu.EpisodeMenu
import com.dd3boh.outertune.ui.menu.podcastLink
import com.dd3boh.outertune.ui.menu.rememberShareLink
import com.dd3boh.outertune.ui.screens.BigCover
import com.dd3boh.outertune.ui.screens.BigCoverHeader
import com.dd3boh.outertune.ui.screens.BigCoverPlaceholder
import com.dd3boh.outertune.ui.utils.artSizeBucket
import com.dd3boh.outertune.ui.utils.linkStylesWithFocus
import com.dd3boh.outertune.ui.utils.resize
import com.dd3boh.outertune.viewmodels.PodcastViewModel
import com.zionhuang.innertube.models.PlaylistItem
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * A podcast's page (Unreleased.PODCASTS), as YouTube Music has it: the playlist page's head (its cover, its name, its
 * maker; under a big cover with COVER_PAGES), what it says about itself on three lines with a tap for the rest, Add to
 * library and Share. No Play and no Shuffle: a podcast is listened to an episode at a time. Then its episodes, newest
 * first, a hundred more as the list nears its end, each with how far you got (EpisodeListItem).
 *
 * An episode tapped plays alone, a queue of its own, from where it stopped (EpisodeProgress); the music queue stays
 * among the queues. Its menu is the episode's (EpisodeMenu).
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun PodcastScreen(
    navController: NavController,
    @Suppress("UNUSED_PARAMETER") scrollBehavior: TopAppBarScrollBehavior,
    viewModel: PodcastViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val shareLink = rememberShareLink()

    val isPlaying by playerConnection.isPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()

    val podcast by viewModel.podcast.collectAsState()
    val description by viewModel.description.collectAsState()
    val episodes by viewModel.episodes.collectAsState()
    val places by viewModel.places.collectAsState()
    val continuation by viewModel.continuation.collectAsState()
    val moreFailed by viewModel.moreFailed.collectAsState()
    val saved by viewModel.saved.collectAsState()
    val failedKind by viewModel.failedKind.collectAsState()
    // Signed in again from the note: the page the old sign-in failed is asked again.
    RetryWhenSignInChanges(failed = failedKind != null, retry = viewModel::retry)

    val lazyListState = rememberLazyListState()
    val showTopBarTitle by rememberHeaderGone(lazyListState)

    // A hundred more as the list nears its end, as YouTube Music loads them.
    LaunchedEffect(lazyListState) {
        snapshotFlow { lazyListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index }
            .distinctUntilChanged()
            .collect { last -> if (last != null && last >= lazyListState.layoutInfo.totalItemsCount - 5) viewModel.loadMore() }
    }

    // The maker, a link to their channel when YouTube says which.
    val makerLine: @Composable (PlaylistItem, Color, TextAlign) -> Unit = { show, color, align ->
        show.author?.let { maker ->
            val linkStyles = linkStylesWithFocus()
            Text(
                buildAnnotatedString {
                    withStyle(MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Normal, color = color).toSpanStyle()) {
                        val id = maker.id
                        if (id != null) withLink(LinkAnnotation.Clickable(id, linkStyles) { navController.navigate("artist/$id") }) { append(maker.name) }
                        else append(maker.name)
                    }
                },
                textAlign = align,
            )
        }
    }
    // Add to library, on this phone only, and Share: YouTube Music's two buttons on a podcast.
    val actions: @Composable RowScope.(PlaylistItem) -> Unit = { show ->
        IconButton(onClick = viewModel::toggleSaved) {
            Icon(
                imageVector = if (saved != null) Icons.Rounded.LibraryAddCheck else Icons.Rounded.LibraryAdd,
                contentDescription = stringResource(if (saved != null) R.string.remove_from_library else R.string.add_to_library),
            )
        }
        IconButton(onClick = { shareLink(podcastLink(show.id, show.title), {}) }) {
            Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.share))
        }
    }
    // What the podcast says about itself, on three lines; a tap shows the rest, another folds it again.
    val about: @Composable (TextAlign) -> Unit = { align ->
        description?.let { text ->
            var open by rememberSaveable { mutableStateOf(false) }
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = align,
                maxLines = if (open) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize()
                    .clickable { open = !open }
                    .padding(vertical = 4.dp),
            )
        }
    }
    val oldHeader: @Composable (PlaylistItem) -> Unit = { show ->
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    model = show.thumbnail,
                    contentDescription = null,
                    modifier = Modifier
                        .size(AlbumThumbnailSize)
                        .clip(RoundedCornerShape(ThumbnailCornerRadius))
                )
                Spacer(Modifier.width(16.dp))
                Column(verticalArrangement = Arrangement.Center) {
                    AutoResizeText(
                        text = show.title,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        fontSizeRange = FontSizeRange(16.sp, 22.sp)
                    )
                    makerLine(show, MaterialTheme.colorScheme.onBackground, TextAlign.Start)
                    Row { actions(show) }
                }
            }
            Spacer(Modifier.height(8.dp))
            about(TextAlign.Start)
        }
    }
    // The big cover's way (Unreleased.COVER_PAGES), as an album's and a playlist's page then are.
    val bigHeader: @Composable (PlaylistItem) -> Unit = { show ->
        val density = LocalDensity.current
        BigCoverHeader(
            cover = { side ->
                val px = artSizeBucket(with(density) { side.roundToPx() })
                BigCover(small = show.thumbnail?.resize(100, 100), sharp = show.thumbnail?.resize(px, px), side = side)
            },
            title = show.title,
            byline = if (show.author != null) { { makerLine(show, MaterialTheme.colorScheme.primary, TextAlign.Center) } } else null,
            facts = null,
            actions = { actions(show) },
            buttons = {},
            below = { about(TextAlign.Start) },
        )
    }
    val header = if (Unreleased.COVER_PAGES) bigHeader else oldHeader

    Box(Modifier.fillMaxSize()) {
        ScrollToTopManager(navController, lazyListState)
        LazyColumn(
            state = lazyListState,
            contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
        ) {
            val show = podcast
            if (show != null) {
                item(key = "header") { header(show) }
                items(items = episodes, key = { it.song.id }) { episode ->
                    val menu: @Composable () -> Unit = {
                        EpisodeMenu(
                            episode = episode.song.toMediaMetadata(),
                            navController = navController,
                            onDismiss = menuState::dismiss,
                            onItsPage = true,
                        )
                    }
                    EpisodeListItem(
                        episode = episode,
                        place = places[episode.song.id],
                        isActive = mediaMetadata?.id == episode.song.id,
                        isPlaying = isPlaying,
                        trailingContent = {
                            IconButton(onClick = { menuState.show { menu() } }) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.options))
                            }
                        },
                        modifier = Modifier
                            .combinedClickable(
                                onClick = {
                                    if (episode.song.id == mediaMetadata?.id) {
                                        playerConnection.togglePlayPause()
                                    } else {
                                        // Alone, in a queue of its own: nothing is added after it, and it ends there.
                                        playerConnection.playQueue(
                                            ListQueue(title = episode.song.title, items = listOf(episode.song.toMediaMetadata())),
                                            origin = PlayOrigin.PLAYLIST,
                                        )
                                    }
                                },
                                onLongClick = { menuState.show { menu() } },
                            )
                            .animateItem()
                    )
                }
                if (continuation != null) {
                    item(key = "loading") {
                        // The next hundred did not come: why, and Retry, never loading rows for good.
                        if (moreFailed) LoadFailed(onRetry = viewModel::retryMore)
                        else ShimmerHost { repeat(2) { ListItemPlaceHolder() } }
                    }
                }
            } else if (failedKind != null) {
                // It did not load: why, when that is clear, and Retry (WhyStopped).
                item(key = "not_loaded") {
                    FailedNote(
                        kind = failedKind,
                        onSignIn = { navController.navigate("login") },
                        onRetry = viewModel::retry,
                    )
                }
            } else {
                item(key = "loading_page") {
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
                                Column(verticalArrangement = Arrangement.Center) {
                                    TextPlaceholder()
                                    TextPlaceholder()
                                }
                            }
                        }
                        repeat(6) { ListItemPlaceHolder() }
                    }
                }
            }
        }
        LazyColumnScrollbar(state = lazyListState)
        FloatingTopBar(
            titleContent = { TopBarTitleOnScroll(podcast?.title.orEmpty(), showTopBarTitle) },
            navController = navController,
        )
    }
}
