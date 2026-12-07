/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.menu

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.LibraryAddCheck
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.RemoveDone
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.dd3boh.outertune.LocalDatabase
import com.dd3boh.outertune.LocalPlayerConnection
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.ListThumbnailSize
import com.dd3boh.outertune.constants.PlayOrigin
import com.dd3boh.outertune.constants.ThumbnailCornerRadius
import com.dd3boh.outertune.extensions.toMediaItem
import com.dd3boh.outertune.models.MediaMetadata
import com.dd3boh.outertune.podcasts.Episodes
import com.dd3boh.outertune.podcasts.PodcastLibrary
import com.dd3boh.outertune.ui.component.items.ItemThumbnail
import com.dd3boh.outertune.ui.component.items.ListItem
import com.dd3boh.outertune.ui.dialog.AddToQueueDialog
import com.dd3boh.outertune.utils.ShareLink
import com.dd3boh.outertune.utils.joinByBullet
import com.dd3boh.outertune.utils.makeTimeString
import com.zionhuang.innertube.models.PlaylistItem
import com.zionhuang.innertube.pages.PodcastPage
import kotlinx.coroutines.flow.map

/**
 * A podcast episode's menu (Unreleased.PODCASTS), in place of a song's wherever one is shown: YouTube Music's own
 * episode menu, without Download and Save to playlist for now, and with Mark as played or unplayed as the podcast apps
 * have it. No like, no library, no radio: an episode is played and marked. Nothing here is noted for the engine.
 *
 * [onItsPage] leaves Go to podcast out, on the podcast's own page.
 */
@Composable
fun EpisodeMenu(
    episode: MediaMetadata,
    navController: NavController,
    onDismiss: () -> Unit,
    onItsPage: Boolean = false,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    // Known as an episode from here on, so nothing done about it from this menu is noted for the engine (ActivityLog).
    LaunchedEffect(episode.id) { playerConnection.service.episodes.know(episode.id) }
    val shareLink = rememberShareLink()
    val played by rememberEpisodePlayed(episode.id)
    var showChooseQueueDialog by rememberSaveable { mutableStateOf(false) }

    ListItem(
        title = episode.title,
        subtitle = joinByBullet(
            episode.artists.joinToString { it.name },
            episode.duration.takeIf { it > 0 }?.let { makeTimeString(it * 1000L) },
        ),
        thumbnailContent = {
            ItemThumbnail(
                thumbnailUrl = episode.thumbnailUrl,
                isActive = false,
                isPlaying = false,
                shape = RoundedCornerShape(ThumbnailCornerRadius),
                modifier = Modifier.size(ListThumbnailSize),
            )
        },
    )

    HorizontalDivider()

    // A song's kind: the entries a listener hid in songs' menus (MENU_CHOICES) stay hidden here, Share among them.
    GridMenu(
        kind = MenuKind.SONG,
        contentPadding = PaddingValues(
            start = 8.dp,
            top = 8.dp,
            end = 8.dp,
            bottom = 8.dp + WindowInsets.systemBars.asPaddingValues().calculateBottomPadding()
        )
    ) {
        GridMenuItem(
            icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
            title = R.string.play_next
        ) {
            playerConnection.enqueueNext(episode.toMediaItem())
            onDismiss()
        }
        GridMenuItem(
            icon = Icons.AutoMirrored.Rounded.QueueMusic,
            title = R.string.add_to_queue
        ) {
            showChooseQueueDialog = true
        }
        episodeMarkItem(played) { mark ->
            playerConnection.markEpisode(episode.id, Episodes.showOf(episode), mark)
            onDismiss()
        }
        if (!onItsPage) {
            goToPodcastItem(episode) { route ->
                navController.navigate(route)
                onDismiss()
            }
        }
        GridMenuItem(
            icon = Icons.Rounded.Share,
            title = R.string.share
        ) {
            shareLink(episodeLink(episode), onDismiss)
        }
    }

    if (showChooseQueueDialog) {
        AddToQueueDialog(
            songs = { listOf(episode) },
            onAdd = { queueName ->
                playerConnection.service.queueBoard.addQueue(
                    queueName, listOf(episode),
                    forceInsert = true, delta = false, origin = PlayOrigin.QUEUE
                )?.let { playerConnection.service.queueBoard.setCurrQueue(it) }
            },
            onDismiss = { showChooseQueueDialog = false }
        )
    }
}

/** Whether episode [id] is played, as its row says, followed. */
@Composable
fun rememberEpisodePlayed(id: String): State<Boolean> {
    val database = LocalDatabase.current
    return remember(id) { database.episodes(listOf(id)).map { rows -> rows.firstOrNull()?.playedAt != null } }
        .collectAsState(initial = false)
}

/** Mark as played, or Mark as unplayed on a played episode. */
fun LazyGridScope.episodeMarkItem(played: Boolean, onMark: (played: Boolean) -> Unit) = GridMenuItem(
    icon = if (played) Icons.Rounded.RemoveDone else Icons.Rounded.CheckCircle,
    title = if (played) R.string.podcast_mark_unplayed else R.string.podcast_mark_played,
) {
    onMark(!played)
}

/** Go to podcast: its show's page, from the show standing as its artist. Not there when no show is known. */
fun LazyGridScope.goToPodcastItem(episode: MediaMetadata, open: (route: String) -> Unit) {
    val show = Episodes.showOf(episode) ?: return
    GridMenuItem(
        icon = Icons.Rounded.Podcasts,
        title = R.string.podcast_go_to
    ) {
        open("podcast/$show")
    }
}

/** An episode's link: YouTube Music's own, as its share does. Never the song page, which is for music. */
fun episodeLink(episode: MediaMetadata) =
    ShareLink("https://music.youtube.com/watch?v=${episode.id}", null, episode.title)

/**
 * A podcast's menu in a list (Unreleased.PODCASTS): YouTube Music's own two, Add to library (on this phone) and Share.
 * Its page opens with a tap on its row.
 */
@Composable
fun PodcastMenu(
    podcast: PlaylistItem,
    @Suppress("UNUSED_PARAMETER") navController: NavController,
    onDismiss: () -> Unit,
) {
    val database = LocalDatabase.current
    val shareLink = rememberShareLink()
    val saved by remember(podcast.id) { database.podcast(PodcastPage.showId(podcast.id)) }.collectAsState(initial = null)

    ListItem(
        title = podcast.title,
        subtitle = podcast.author?.name,
        thumbnailContent = {
            ItemThumbnail(
                thumbnailUrl = podcast.thumbnail,
                isActive = false,
                isPlaying = false,
                shape = RoundedCornerShape(ThumbnailCornerRadius),
                modifier = Modifier.size(ListThumbnailSize),
            )
        },
    )

    HorizontalDivider()

    // A playlist's kind: a podcast is a playlist to YouTube, and its menu's entries are hidden as a playlist's are.
    GridMenu(
        kind = MenuKind.PLAYLIST,
        contentPadding = PaddingValues(
            start = 8.dp,
            top = 8.dp,
            end = 8.dp,
            bottom = 8.dp + WindowInsets.systemBars.asPaddingValues().calculateBottomPadding()
        )
    ) {
        GridMenuItem(
            icon = if (saved != null) Icons.Rounded.LibraryAddCheck else Icons.Rounded.LibraryAdd,
            title = if (saved != null) R.string.remove_from_library else R.string.add_to_library,
        ) {
            PodcastLibrary.toggle(database, podcast, inLibrary = saved != null)
            onDismiss()
        }
        GridMenuItem(
            icon = Icons.Rounded.Share,
            title = R.string.share
        ) {
            shareLink(podcastLink(podcast.id, podcast.title), onDismiss)
        }
    }
}

/** A podcast's link: YouTube Music's own, its playlist's, as its Share gives it. */
fun podcastLink(showId: String, title: String) =
    ShareLink("https://music.youtube.com/playlist?list=${PodcastPage.showId(showId)}", null, title)
