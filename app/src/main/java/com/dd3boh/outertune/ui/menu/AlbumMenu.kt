package com.dd3boh.outertune.ui.menu

import com.dd3boh.outertune.utils.ActivityLog
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.systemBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.LibraryAddCheck
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.offline.Download.STATE_STOPPED
import androidx.navigation.NavController
import com.dd3boh.outertune.LocalDatabase
import com.dd3boh.outertune.LocalDownloadUtil
import com.dd3boh.outertune.LocalNetworkConnected
import com.dd3boh.outertune.LocalPlayerConnection
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.PlayOrigin
import com.dd3boh.outertune.db.entities.Album
import com.dd3boh.outertune.db.entities.Song
import com.dd3boh.outertune.extensions.toMediaItem
import com.dd3boh.outertune.models.toMediaMetadata
import com.dd3boh.outertune.ui.component.button.IconButton
import com.dd3boh.outertune.ui.component.items.AlbumListItem
import com.dd3boh.outertune.ui.dialog.AddToPlaylistDialog
import com.dd3boh.outertune.ui.dialog.AddToQueueDialog
import com.dd3boh.outertune.ui.dialog.ArtistDialog
import com.dd3boh.outertune.utils.ShareLinks
import com.dd3boh.outertune.utils.getDownloadState
import com.zionhuang.innertube.YouTube
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import androidx.compose.ui.platform.LocalHapticFeedback
import com.dd3boh.outertune.ui.component.tapTick
import com.dd3boh.outertune.ui.player.likeName

@Composable
fun AlbumMenu(
    originalAlbum: Album,
    navController: NavController,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val shareLink = rememberShareLink()
    val database = LocalDatabase.current
    val downloadUtil = LocalDownloadUtil.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val isNetworkConnected = LocalNetworkConnected.current
    val scope = rememberCoroutineScope()
    val libraryAlbum by remember(originalAlbum.id) { database.album(originalAlbum.id) }.collectAsState(initial = originalAlbum)
    val album = libraryAlbum ?: originalAlbum
    var songs by remember {
        mutableStateOf(emptyList<Song>())
    }
    val allInLibrary = remember(songs) {
        songs.all { it.song.inLibrary != null }
    }

//    for when local albums are a thing
//    val allLocal by remember(songs) { // if only local songs in this selection
//        mutableStateOf(songs.isNotEmpty() && songs.all { it.song.isLocal })
//    }

    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        database.albumSongs(album.id).collect {
            songs = it
        }
    }

    var downloadState by remember {
        mutableIntStateOf(STATE_STOPPED)
    }

    LaunchedEffect(songs) {
        if (album.album.isLocal != false) return@LaunchedEffect
        val songs = songs.filterNot { it.song.isLocal }
        if (songs.isEmpty()) return@LaunchedEffect
        downloadUtil.downloads.collect { downloads ->
            downloadState = getDownloadState(songs.map { downloads[it.id] })
        }
    }

    var refetchIconDegree by remember { mutableFloatStateOf(0f) }

    val rotationAnimation by animateFloatAsState(
        targetValue = refetchIconDegree,
        animationSpec = tween(durationMillis = 800),
        label = ""
    )

    var showChoosePlaylistDialog by rememberSaveable {
        mutableStateOf(false)
    }

    var showSelectArtistDialog by rememberSaveable {
        mutableStateOf(false)
    }

    var showChooseQueueDialog by rememberSaveable {
        mutableStateOf(false)
    }

    AlbumListItem(
        album = album,
        showLikedIcon = false,
        badges = {},
        trailingContent = {
            val haptic = LocalHapticFeedback.current
            IconButton(
                onClick = {
                    haptic.tapTick()
                    database.query {
                        update(album.album.toggleLike())
                    }
                }
            ) {
                Icon(
                    painter = painterResource(if (album.album.bookmarkedAt != null) R.drawable.favorite else R.drawable.favorite_border),
                    tint = if (album.album.bookmarkedAt != null) MaterialTheme.colorScheme.error else LocalContentColor.current,
                    contentDescription = likeName(album.album.bookmarkedAt != null)
                )
            }
        }
    )

    HorizontalDivider()

    GridMenu(
        kind = MenuKind.ALBUM,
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
            onDismiss()
            playerConnection.enqueueNext(songs.map { it.toMediaItem() })
        }
        GridMenuItem(
            icon = Icons.AutoMirrored.Rounded.QueueMusic,
            title = R.string.add_to_queue
        ) {
            showChooseQueueDialog = true
        }
        GridMenuItem(
            icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
            title = R.string.add_to_playlist
        ) {
            showChoosePlaylistDialog = true
        }
        if (allInLibrary) {
            GridMenuItem(
                icon = Icons.Rounded.LibraryAddCheck,
                title = R.string.remove_all_from_library
            ) {
                database.transaction {
                    songs.forEach {
                        // Out of the library takes the like with it: an unlike, recorded before the write (0.13.5).
                        ActivityLog.unlikeNow(context, this, it.id)
                        toggleInLibrary(it.id, null)
                    }
                }
            }
        } else {
            GridMenuItem(
                icon = Icons.Rounded.LibraryAdd,
                title = R.string.add_all_to_library
            ) {
                database.transaction {
                    songs.forEach {
                        toggleInLibrary(it.id, LocalDateTime.now())
                    }
                }
            }
        }
        if (album.album.isLocal == false) {
            DownloadGridMenu(
                state = downloadState,
                onDownload = {
                    val _songs = songs
                        .filterNot { it.song.isLocal }
                        .map { it.toMediaMetadata() }
                    downloadUtil.download(_songs)
                },
                onCancelDownload = { downloadUtil.cancelDownloads(songs.map { it.id }) },
                onRemoveDownload = {
                    songs.forEach { song ->
                        downloadUtil.removeDownload(song.id)
                    }
                }
            )
        }
        // An album of local files with no artist tag has no artist: greyed out with its reason (#150).
        if (album.artists.isNotEmpty()) {
            GridMenuItem(
                icon = R.drawable.artist,
                title = R.string.view_artist
            ) {
                if (album.artists.size == 1) {
                    navController.navigate("artist/${album.artists[0].id}")
                    onDismiss()
                } else {
                    showSelectArtistDialog = true
                }
            }
        } else {
            // No artist to go to: the entry stays, greyed out, and says so (#150).
            GridMenuItem(
                icon = R.drawable.artist,
                title = R.string.no_artist_found,
                enabled = false
            ) {}
        }
        GridMenuItem(
            icon = {
                Icon(
                    imageVector = Icons.Rounded.Sync,
                    contentDescription = null,
                    modifier = Modifier.graphicsLayer(rotationZ = rotationAnimation)
                )
            },
            title = R.string.refetch,
            enabled = isNetworkConnected
        ) {
            refetchIconDegree -= 360
            scope.launch(Dispatchers.IO) {
                YouTube.album(album.id).onSuccess {
                    database.transaction {
                        update(album.album, it)
                    }
                }
            }
        }
        GridMenuItem(
            icon = Icons.Rounded.Share,
            title = R.string.share
        ) {
            shareLink(ShareLinks.album("https://music.youtube.com/browse/${album.album.id}", album.album.playlistId, album.album.title, album.artists.map { it.name }), onDismiss)
        }

    }

    /**
     * ---------------------------
     * Dialogs
     * ---------------------------
     */

    if (showChooseQueueDialog) {
        AddToQueueDialog(
            songs = { songs.map { it.toMediaMetadata() } },
            onAdd = { queueName ->
                val q = playerConnection.service.queueBoard.addQueue(
                    queueName, songs.map { it.toMediaMetadata() },
                    forceInsert = true, delta = false, origin = PlayOrigin.QUEUE
                )
                q?.let {
                    playerConnection.service.queueBoard.setCurrQueue(it)
                }
            },
            onDismiss = {
                showChooseQueueDialog = false
            }
        )
    }

    if (showChoosePlaylistDialog) {
        AddToPlaylistDialog(
            navController = navController,
            // No push of the whole list to YouTube here: it ran before the duplicates question and
            // ignored its answer (Cancel still added everything after the next sync), and the dialog
            // pushes each song it adds itself. PlaylistMenu dropped the same push on 28 Sep 2026.
            songIds = songs.map { it.id },
            onDismiss = {
                showChoosePlaylistDialog = false
            }
        )
    }

    if (showSelectArtistDialog) {
        ArtistDialog(
            navController = navController,
            artists = album.artists,
            onDismiss = { showSelectArtistDialog = false },
            onOpened = onDismiss,
        )
    }

}
