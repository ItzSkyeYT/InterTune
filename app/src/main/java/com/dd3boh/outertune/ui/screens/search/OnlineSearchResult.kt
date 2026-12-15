package com.dd3boh.outertune.ui.screens.search

import com.dd3boh.outertune.ui.utils.LoadTimingShown
import com.dd3boh.outertune.ui.utils.dpadOverlay
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.dd3boh.outertune.LocalMenuState
import com.dd3boh.outertune.constants.PlayOrigin
import com.dd3boh.outertune.LocalPlayerAwareWindowInsets
import com.dd3boh.outertune.LocalPlayerConnection
import com.dd3boh.outertune.LocalSnackbarHostState
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.AppBarHeight
import com.dd3boh.outertune.constants.SearchFilterHeight
import com.dd3boh.outertune.constants.SwipeToQueueKey
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.extensions.toMediaItem
import com.dd3boh.outertune.models.toMediaMetadata
import com.dd3boh.outertune.playback.queues.ListQueue
import com.dd3boh.outertune.playback.queues.YouTubeQueue
import com.dd3boh.outertune.ui.component.ChipsRow
import com.dd3boh.outertune.ui.component.EmptyPlaceholder
import com.dd3boh.outertune.ui.component.LazyColumnScrollbar
import com.dd3boh.outertune.ui.component.RegionNoteIfClosed
import com.dd3boh.outertune.utils.YouTubeRegion
import com.dd3boh.outertune.ui.component.NavigationTitle
import com.dd3boh.outertune.ui.component.SwipeToQueueBox
import com.dd3boh.outertune.ui.component.button.IconButton
import com.dd3boh.outertune.ui.component.items.YouTubeListItem
import com.dd3boh.outertune.ui.component.shimmer.ListItemPlaceHolder
import com.dd3boh.outertune.ui.component.shimmer.ShimmerHost
import com.dd3boh.outertune.ui.menu.YouTubeAlbumMenu
import com.dd3boh.outertune.ui.menu.YouTubeArtistMenu
import com.dd3boh.outertune.ui.menu.PodcastMenu
import com.dd3boh.outertune.ui.menu.YouTubePlaylistMenu
import com.dd3boh.outertune.ui.menu.YouTubeSongMenu
import com.dd3boh.outertune.ui.menu.BlockedNote
import com.dd3boh.outertune.utils.rememberPreference
import com.dd3boh.outertune.viewmodels.OnlineSearchViewModel
import com.dd3boh.outertune.ui.component.FailedNote
import com.dd3boh.outertune.ui.component.RetryWhenSignInChanges
import com.zionhuang.innertube.YouTube.SearchFilter.Companion.FILTER_ALBUM
import com.zionhuang.innertube.YouTube.SearchFilter.Companion.FILTER_ARTIST
import com.zionhuang.innertube.YouTube.SearchFilter.Companion.FILTER_COMMUNITY_PLAYLIST
import com.zionhuang.innertube.YouTube.SearchFilter.Companion.FILTER_EPISODE
import com.zionhuang.innertube.YouTube.SearchFilter.Companion.FILTER_FEATURED_PLAYLIST
import com.zionhuang.innertube.YouTube.SearchFilter.Companion.FILTER_PODCAST
import com.zionhuang.innertube.YouTube.SearchFilter.Companion.FILTER_SONG
import com.zionhuang.innertube.YouTube.SearchFilter.Companion.FILTER_VIDEO
import com.zionhuang.innertube.models.AlbumItem
import com.zionhuang.innertube.models.ArtistItem
import com.zionhuang.innertube.models.PlaylistItem
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.models.YTItem
import kotlinx.coroutines.launch
import java.net.URLDecoder
import com.dd3boh.outertune.ui.utils.itemsInColumns
import com.dd3boh.outertune.ui.utils.rememberListColumns
import com.dd3boh.outertune.ui.utils.hiddenWhileScrollCapture

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun OnlineSearchResult(
    navController: NavController,
    viewModel: OnlineSearchViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val menuState = LocalMenuState.current
    val playerConnection = LocalPlayerConnection.current ?: return

    val swipeEnabled by rememberPreference(SwipeToQueueKey, true)

    val isPlaying by playerConnection.isPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()

    val coroutineScope = rememberCoroutineScope()
    val lazyListState = rememberLazyListState()
    val snackbarHostState = LocalSnackbarHostState.current

    val searchFilter by viewModel.filter.collectAsState()
    val searchSummary = viewModel.summaryPage
    // A search for a blocked artist's name: one quiet line and Unblock, no results (ArtistBlock).
    val blockedNamed = viewModel.blockedNamed
    val itemsPage by remember(searchFilter) {
        derivedStateOf {
            searchFilter?.value?.let {
                viewModel.viewStateMap[it]
            }
        }
    }

    LaunchedEffect(lazyListState) {
        snapshotFlow {
            lazyListState.layoutInfo.visibleItemsInfo.any { it.key == "loading" }
        }.collect { shouldLoadMore ->
            if (!shouldLoadMore) return@collect
            viewModel.loadMore()
        }
    }

    val ytItemContent: @Composable LazyItemScope.(YTItem, List<YTItem>) -> Unit =
        { item: YTItem, collection: List<YTItem> ->
            // One menu for the more button and a long-press. The long-press only knew songs, and
            // on an album, artist or playlist it opened an empty sheet.
            val menu: @Composable () -> Unit = {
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

                    // A podcast's own: Add to library and Share (Unreleased.PODCASTS).
                    is PlaylistItem -> if (Unreleased.PODCASTS && item.podcast) PodcastMenu(
                        podcast = item,
                        navController = navController,
                        onDismiss = menuState::dismiss
                    ) else YouTubePlaylistMenu(
                        navController = navController,
                        playlist = item,
                        coroutineScope = coroutineScope,
                        onDismiss = menuState::dismiss
                    )
                }
            }
            val content: @Composable () -> Unit = {
                YouTubeListItem(
                    item = item,
                    isActive = when (item) {
                        is SongItem -> mediaMetadata?.id == item.id
                        is AlbumItem -> mediaMetadata?.album?.id == item.id
                        else -> false
                    },
                    isPlaying = isPlaying,
                    trailingContent = {
                        val haptic = LocalHapticFeedback.current
                        IconButton(
                            onClick = { menuState.show { menu() }
                                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)}
                        ) {
                            Icon(
                                Icons.Rounded.MoreVert,
                                contentDescription = stringResource(R.string.options)
                            )
                        }

                    },
                    modifier = Modifier
                        .combinedClickable(
                            onClick = {
                                when (item) {
                                    is SongItem -> {
                                        if (item.id == mediaMetadata?.id) {
                                            playerConnection.togglePlayPause()
                                        } else if (Unreleased.PODCASTS && item.isEpisode) {
                                            // A podcast episode plays alone, from where it stopped, never a radio of
                                            // songs around it: a queue of its own that ends with it.
                                            playerConnection.playQueue(
                                                ListQueue(title = item.title, items = listOf(item.toMediaMetadata())),
                                                origin = PlayOrigin.SEARCH,
                                            )
                                        } else {
                                            // Radio, not the rest of the search. Tapping a result used to queue every other song the
                                            // search happened to return, so looking up one track left you playing
                                            // unrelated songs that merely matched the same words. This is what the
                                            // browse screen, Quick picks and the long-press "Start radio" already do.
                                            playerConnection.playQueue(
                                                YouTubeQueue.radio(item.toMediaMetadata()),
                                                isRadio = true,
                                                replace = true,
                                                origin = PlayOrigin.SEARCH,
                                            )
                                        }
                                    }

                                    is AlbumItem -> navController.navigate("album/${item.id}")
                                    is ArtistItem -> navController.navigate("artist/${item.id}")
                                    // A podcast opens its own page (Unreleased.PODCASTS).
                                    is PlaylistItem -> navController.navigate(if (Unreleased.PODCASTS && item.podcast) "podcast/${item.id}" else "online_playlist/${item.id}")
                                }
                            },
                            onLongClick = { menuState.show { menu() } }
                        )
                        .animateItem()
                )
            }

            if (item !is SongItem) content()
            else SwipeToQueueBox(
                item = item.toMediaItem(),
                swipeEnabled = swipeEnabled,
                snackbarHostState = snackbarHostState,
                content = { content() },
            )
        }

    // Two rows abreast when the phone is on its side, one otherwise (Landscape.kt).
    val columns = rememberListColumns()
    // A fresh look at where YouTube sees the connection, for the note below: a VPN turned on or
    // off since the app started changes the answer (#68). At most every two minutes, and only
    // on a phone that points to a country with no free plan.
    val regionContext = LocalContext.current
    LaunchedEffect(Unit) { YouTubeRegion.refresh(regionContext) }
    // Signed in again from the note: the search the old sign-in failed is asked again.
    RetryWhenSignInChanges(failed = viewModel.failed[searchFilter?.value ?: OnlineSearchViewModel.SUMMARY] == true, retry = viewModel::retry)
    // Results the AI filter hid from what this filter shows, with Block everywhere. Said, never silent.
    val aiHidden = viewModel.aiHidden[searchFilter?.value ?: OnlineSearchViewModel.SUMMARY] ?: 0
    LoadTimingShown("search", ready = blockedNamed != null || !(searchFilter == null && searchSummary == null || searchFilter != null && itemsPage == null))
    LazyColumn(
        state = lazyListState,
        contentPadding = LocalPlayerAwareWindowInsets.current
            .add(WindowInsets(top = SearchFilterHeight))
            .asPaddingValues()
    ) {
        // Why the results hold videos but no songs where YouTube Music has no free plan (#68).
        item(key = "region_note") {
            RegionNoteIfClosed(modifier = Modifier.animateItem())
        }

        if (Unreleased.AI_FILTER && aiHidden > 0) {
            item(key = "ai_hidden") {
                AiHiddenLine(count = aiHidden, onShow = viewModel::showAiResults, modifier = Modifier.animateItem())
            }
        }

        if (blockedNamed != null) {
            item(key = "blocked") {
                BlockedNote(artist = blockedNamed, modifier = Modifier.animateItem())
            }
        } else if (searchFilter == null) {
            searchSummary?.summaries?.forEach { summary ->
                // YouTube's top result often comes with no heading, and an empty title left a band
                // of nothing above it.
                if (summary.title.isNotBlank()) {
                    item {
                        NavigationTitle(summary.title)
                    }
                }

                itemsInColumns(
                    items = summary.items,
                    columns = columns,
                    key = { _, item -> "${summary.title}/${item.id}" }
                ) { _, item ->
                    ytItemContent(item, summary.items)
                }
            }

            if (searchSummary?.summaries?.isEmpty() == true) {
                item {
                    EmptyPlaceholder(
                        icon = Icons.Rounded.Search,
                        text = stringResource(R.string.no_results_found),
                        modifier = Modifier.animateItem()
                    )
                }
            }
        } else {
            itemsInColumns(
                items = itemsPage?.items.orEmpty(),
                columns = columns,
                key = { _, item -> item.id }
            ) { _, item ->
                ytItemContent(item, itemsPage?.items.orEmpty())
            }

            if (itemsPage?.continuation != null) {
                item(key = "loading") {
                    ShimmerHost {
                        repeat(3) {
                            ListItemPlaceHolder()
                        }
                    }
                }
            }

            if (itemsPage?.items?.isEmpty() == true) {
                item {
                    EmptyPlaceholder(
                        icon = Icons.Rounded.Search,
                        text = stringResource(R.string.no_results_found),
                        modifier = Modifier.animateItem()
                    )
                }
            }
        }

        if (blockedNamed == null && (searchFilter == null && searchSummary == null || searchFilter != null && itemsPage == null)) {
            item {
                val shown = searchFilter?.value ?: OnlineSearchViewModel.SUMMARY
                if (viewModel.failed[shown] == true) {
                    // Why, when it is clear: a sign-in YouTube no longer accepts, or a connection
                    // that does not reach it. "Unknown error" and Retry otherwise, as before. A
                    // closed country is said by the note above the results.
                    FailedNote(
                        kind = viewModel.failedKind[shown],
                        onSignIn = { navController.navigate("login") },
                        onRetry = viewModel::retry,
                        region = false,
                        // Search library beside Retry when it failed for want of a connection: the bar turns
                        // to the library with these words (SearchBarContainer).
                        onSearchLibrary = if (Unreleased.LOCAL_FILES_SEARCH) viewModel::searchLibrary else null,
                    )
                } else {
                    ShimmerHost {
                        repeat(8) {
                            ListItemPlaceHolder()
                        }
                    }
                }
            }
        }
    }
    LazyColumnScrollbar(
        state = lazyListState,
    )

    ChipsRow(
        chips = listOf(
            null to stringResource(R.string.filter_all),
            FILTER_SONG to stringResource(R.string.filter_songs),
            FILTER_VIDEO to stringResource(R.string.filter_videos),
            FILTER_ALBUM to stringResource(R.string.filter_albums),
            FILTER_ARTIST to stringResource(R.string.filter_artists),
            FILTER_COMMUNITY_PLAYLIST to stringResource(R.string.filter_community_playlists),
            FILTER_FEATURED_PLAYLIST to stringResource(R.string.filter_featured_playlists)
        ) + if (Unreleased.PODCASTS) listOf(
            // At the end of the row, as YouTube Music has them.
            FILTER_PODCAST to stringResource(R.string.podcasts),
            FILTER_EPISODE to stringResource(R.string.filter_episodes),
        ) else emptyList(),
        currentValue = searchFilter,
        onValueUpdate = {
            if (viewModel.filter.value != it) {
                viewModel.filter.value = it
            }
            coroutineScope.launch {
                lazyListState.animateScrollToItem(0)
            }
        },
        modifier = Modifier
            // Floats over the results, which scroll up underneath it.
            // Gone from a long screenshot of them (LongScreenshots.kt).
            .hiddenWhileScrollCapture()
            .dpadOverlay()
            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top).add(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal)))
            .padding(top = AppBarHeight)
    )
}
