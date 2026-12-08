/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.dd3boh.outertune.LocalDatabase
import com.dd3boh.outertune.LocalMenuState
import com.dd3boh.outertune.LocalPlayerAwareWindowInsets
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.GridThumbnailHeight
import com.dd3boh.outertune.constants.LibrarySortType
import com.dd3boh.outertune.constants.LibraryViewType
import com.dd3boh.outertune.constants.LibraryViewTypeKey
import com.dd3boh.outertune.constants.ListThumbnailSize
import com.dd3boh.outertune.constants.PodcastSortDescendingKey
import com.dd3boh.outertune.constants.PodcastSortTypeKey
import com.dd3boh.outertune.constants.ThumbnailCornerRadius
import com.dd3boh.outertune.db.entities.PodcastEntity
import com.dd3boh.outertune.ui.component.SortHeader
import com.dd3boh.outertune.ui.component.button.IconButton
import com.dd3boh.outertune.ui.component.items.GridItem
import com.dd3boh.outertune.ui.component.items.ItemThumbnail
import com.dd3boh.outertune.ui.component.items.ListItem
import com.dd3boh.outertune.ui.menu.PodcastMenu
import com.dd3boh.outertune.utils.rememberEnumPreference
import com.dd3boh.outertune.utils.rememberPreference
import com.zionhuang.innertube.models.Artist
import com.zionhuang.innertube.models.PlaylistItem

/**
 * Library's Podcasts chip (Unreleased.PODCASTS): the podcasts added on this phone, in the list or the grid as the Library
 * shows everything, by Date added or Name as playlists are sorted there. Empty, one plain line says where they come from.
 * A tap opens the podcast's page; the menu has Add to library (to take it out) and Share, as in search.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryPodcastsScreen(
    navController: NavController,
    libraryFilterContent: @Composable () -> Unit,
) {
    val database = LocalDatabase.current
    val menuState = LocalMenuState.current
    val viewType by rememberEnumPreference(LibraryViewTypeKey, LibraryViewType.GRID)
    // Its own sort, as Albums, Artists and Playlists have theirs: the whole Library's (All) is never touched from here.
    val (storedSortType, onSortTypeChange) = rememberEnumPreference(PodcastSortTypeKey, LibrarySortType.CREATE_DATE)
    val (sortDescending, onSortDescendingChange) = rememberPreference(PodcastSortDescendingKey, true)
    // Custom order is for playlists, and never offered here: a stored one reads as Date added.
    val byName = storedSortType == LibrarySortType.NAME
    val sortType = if (byName) LibrarySortType.NAME else LibrarySortType.CREATE_DATE
    val podcasts by remember(byName) { if (byName) database.podcastsByName() else database.podcastsByDate() }
        .collectAsState(initial = null)
    val shown = podcasts?.let { if (sortDescending) it.reversed() else it }

    val open: (PodcastEntity) -> Unit = { navController.navigate("podcast/${it.id}") }
    val menu: (PodcastEntity) -> Unit = { podcast ->
        menuState.show { PodcastMenu(podcast = podcast.asItem(), navController = navController, onDismiss = menuState::dismiss) }
    }
    val sortRow: @Composable () -> Unit = {
        SortHeader(
            sortType = sortType,
            sortDescending = sortDescending,
            onSortTypeChange = onSortTypeChange,
            onSortDescendingChange = onSortDescendingChange,
            sortTypeText = { type -> if (type == LibrarySortType.NAME) R.string.sort_by_name else R.string.sort_by_create_date },
            offered = { it != LibrarySortType.CUSTOM },
            modifier = Modifier.padding(start = 16.dp),
        )
    }
    val empty: @Composable () -> Unit = {
        if (shown?.isEmpty() == true) {
            Text(
                text = stringResource(R.string.podcasts_empty),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 32.dp),
            )
        }
    }

    Box(Modifier.fillMaxSize()) {
        when (viewType) {
            LibraryViewType.LIST -> LazyColumn(
                state = rememberLazyListState(),
                contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
            ) {
                item(key = "filter") { libraryFilterContent() }
                item(key = "sort") { sortRow() }
                item(key = "empty") { empty() }
                items(shown.orEmpty(), key = { it.id }) { podcast ->
                    ListItem(
                        title = podcast.title,
                        subtitle = podcast.author,
                        thumbnailContent = {
                            ItemThumbnail(
                                thumbnailUrl = podcast.thumbnailUrl,
                                isActive = false,
                                isPlaying = false,
                                shape = RoundedCornerShape(ThumbnailCornerRadius),
                                modifier = Modifier.size(ListThumbnailSize),
                            )
                        },
                        trailingContent = {
                            IconButton(onClick = { menu(podcast) }) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.options))
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(onClick = { open(podcast) }, onLongClick = { menu(podcast) })
                            .animateItem(),
                    )
                }
            }

            LibraryViewType.GRID -> LazyVerticalGrid(
                state = rememberLazyGridState(),
                columns = GridCells.Adaptive(minSize = GridThumbnailHeight + 24.dp),
                contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
            ) {
                item(key = "filter", span = { GridItemSpan(maxLineSpan) }) { libraryFilterContent() }
                item(key = "sort", span = { GridItemSpan(maxLineSpan) }) { sortRow() }
                item(key = "empty", span = { GridItemSpan(maxLineSpan) }) { empty() }
                items(shown.orEmpty(), key = { it.id }) { podcast ->
                    GridItem(
                        title = podcast.title,
                        subtitle = podcast.author.orEmpty(),
                        thumbnailContent = {
                            ItemThumbnail(
                                thumbnailUrl = podcast.thumbnailUrl,
                                isActive = false,
                                isPlaying = false,
                                shape = RoundedCornerShape(ThumbnailCornerRadius),
                            )
                        },
                        fillMaxWidth = true,
                        modifier = Modifier
                            .combinedClickable(onClick = { open(podcast) }, onLongClick = { menu(podcast) })
                            .animateItem(),
                    )
                }
            }
        }
    }
}

/** A podcast as its row was kept, as search gives one: for its menu. */
private fun PodcastEntity.asItem() = PlaylistItem(
    id = id,
    title = title,
    author = author?.let { Artist(name = it, id = authorId) },
    songCountText = null,
    thumbnail = thumbnailUrl,
    playEndpoint = null,
    shuffleEndpoint = null,
    radioEndpoint = null,
    podcast = true,
)
