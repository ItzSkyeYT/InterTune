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
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.LibraryAddCheck
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.RemoveDone
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.dd3boh.outertune.LocalDatabase
import com.dd3boh.outertune.LocalDownloadUtil
import com.dd3boh.outertune.LocalPlayerConnection
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.ListThumbnailSize
import com.dd3boh.outertune.constants.PlayOrigin
import com.dd3boh.outertune.constants.SyncMode
import com.dd3boh.outertune.constants.ThumbnailCornerRadius
import com.dd3boh.outertune.constants.YtmSyncModeKey
import com.dd3boh.outertune.db.entities.Event
import com.dd3boh.outertune.db.entities.Playlist
import com.dd3boh.outertune.db.entities.PlaylistSong
import com.dd3boh.outertune.extensions.toMediaItem
import com.dd3boh.outertune.models.MediaMetadata
import com.dd3boh.outertune.podcasts.Episodes
import com.dd3boh.outertune.podcasts.PodcastLibrary
import com.dd3boh.outertune.ui.component.button.IconButton
import com.dd3boh.outertune.ui.component.items.ItemThumbnail
import com.dd3boh.outertune.ui.component.items.ListItem
import com.dd3boh.outertune.ui.dialog.AddToPlaylistDialog
import com.dd3boh.outertune.ui.dialog.AddToQueueDialog
import com.dd3boh.outertune.ui.player.likeName
import com.dd3boh.outertune.utils.ShareLink
import com.dd3boh.outertune.utils.joinByBullet
import com.dd3boh.outertune.utils.makeTimeString
import com.dd3boh.outertune.utils.rememberEnumPreference
import com.dd3boh.outertune.utils.removeFromYouTubePlaylist
import com.dd3boh.outertune.utils.syncCoroutine
import com.zionhuang.innertube.YouTube
import com.zionhuang.innertube.models.PlaylistItem
import com.zionhuang.innertube.pages.PodcastPage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * A podcast episode's menu (Unreleased.PODCASTS), in place of a song's wherever one is shown: YouTube Music's own
 * episode menu (Play next, Add to queue, Add to playlist, Download by hand, Share), with Mark as played or unplayed as
 * the podcast apps have it. No new like, no library, no radio: an episode is played and marked. What it had before
 * podcasts came can always be undone here: its like, its place in the library, in a playlist ([playlistSong] in
 * [playlist], as a song's menu has it) and in History ([event]). Nothing here is noted for the engine.
 *
 * [onItsPage] leaves Go to podcast out, on the podcast's own page.
 */
@Composable
fun EpisodeMenu(
    episode: MediaMetadata,
    navController: NavController,
    onDismiss: () -> Unit,
    onItsPage: Boolean = false,
    playlistSong: PlaylistSong? = null,
    playlist: Playlist? = null,
    event: Event? = null,
) {
    val database = LocalDatabase.current
    val downloadUtil = LocalDownloadUtil.current
    val playerConnection = LocalPlayerConnection.current ?: return
    // Known as an episode from here on, so nothing done about it from this menu is noted for the engine (ActivityLog).
    LaunchedEffect(episode.id) { playerConnection.service.episodes.know(episode.id) }
    val shareLink = rememberShareLink()
    val played by rememberEpisodePlayed(episode.id)
    // Its song row, when it has one, as stored now: a like or a library place to take back.
    val stored by remember(episode.id) { database.song(episode.id) }.collectAsState(initial = null)
    val liked = stored?.song?.liked == true
    val download by remember(episode.id) { downloadUtil.getDownload(episode.id) }.collectAsState(initial = null)
    val syncMode by rememberEnumPreference(key = YtmSyncModeKey, defaultValue = SyncMode.RW)
    // As a song's menu has it: rememberCoroutineScope is gone with the menu before a removal from YouTube returns.
    val coroutineScope = remember { CoroutineScope(syncCoroutine) }
    var showChooseQueueDialog by rememberSaveable { mutableStateOf(false) }
    var showChoosePlaylistDialog by rememberSaveable { mutableStateOf(false) }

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
        // A like it had before podcasts came, to take back: an episode gets no new one, so no heart otherwise.
        trailingContent = {
            if (liked) {
                IconButton(onClick = { playerConnection.service.toggleLike(episode.id) }) {
                    Icon(
                        painter = painterResource(R.drawable.favorite),
                        tint = MaterialTheme.colorScheme.error,
                        contentDescription = likeName(true),
                    )
                }
            }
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
        // Into a playlist and downloaded by hand, as YouTube Music's episode menu has them: never by itself.
        GridMenuItem(
            icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
            title = R.string.add_to_playlist
        ) {
            showChoosePlaylistDialog = true
        }
        if (playlistSong != null && (playlist?.playlist?.isLocal == true || playlistSong.song.song.isLocal || syncMode == SyncMode.RW)) {
            GridMenuItem(
                icon = Icons.Rounded.PlaylistRemove,
                title = R.string.remove_from_playlist
            ) {
                // By the row's id, as a song's menu removes it (SongMenu).
                database.transaction { removeFromPlaylist(playlistSong.map.id) }
                coroutineScope.launch { removeFromYouTubePlaylist(playlist?.playlist?.browseId, playlistSong.map) }
                onDismiss()
            }
        }
        DownloadGridMenu(
            localDateTime = download,
            onDownload = {
                // The download is written on its row: an episode picked from a page may have none yet.
                database.transaction { insert(episode) }
                downloadUtil.download(episode)
            },
            onRemoveDownload = { downloadUtil.removeDownload(episode.id) }
        )
        episodeMarkItem(played) { mark ->
            playerConnection.markEpisode(episode.id, Episodes.showOf(episode), mark)
            onDismiss()
        }
        // Put among the songs before podcasts came: it can still come out, never go back in (MusicService.toggleLibrary).
        if (stored?.song?.inLibrary != null) {
            GridMenuItem(
                icon = Icons.Rounded.LibraryAddCheck,
                title = R.string.remove_from_library
            ) {
                playerConnection.service.toggleLibrary(episode.id)
                onDismiss()
            }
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
        // A play of it as a song, from before podcasts came, can leave History as a song's can.
        if (event != null) {
            GridMenuItem(
                icon = Icons.Rounded.Delete,
                title = R.string.remove_from_history
            ) {
                onDismiss()
                database.query { delete(event) }
            }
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

    if (showChoosePlaylistDialog) {
        AddToPlaylistDialog(
            navController = navController,
            songIds = null,
            onPreAdd = { playlist ->
                // Written before this returns: the add needs the row (#62). Noted nowhere, as an episode never is.
                database.transactionNow { insert(episode) }
                playlist.playlist.browseId?.let { YouTube.addToPlaylist(it, episode.id) }
                listOf(episode.id)
            },
            onDismiss = { showChoosePlaylistDialog = false }
        )
    }
}

/**
 * Whether episode [id] is played, as its row says, followed. Read only for an [episode]: the player's menu asks this
 * of every song it opens on, and a song reads nothing here (Unreleased.PODCASTS off included).
 */
@Composable
fun rememberEpisodePlayed(id: String, episode: Boolean = true): State<Boolean> {
    val database = LocalDatabase.current
    return remember(id, episode) {
        if (episode) database.episodes(listOf(id)).map { rows -> rows.firstOrNull()?.playedAt != null } else flowOf(false)
    }.collectAsState(initial = false)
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
