package com.dd3boh.outertune.ui.menu

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import kotlinx.coroutines.Dispatchers
import com.dd3boh.outertune.ui.dialog.PlaylistCoverSheet
import com.dd3boh.outertune.ui.dialog.PlaylistCoverEditor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalFocusManager
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Output
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastAny
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import com.dd3boh.outertune.LocalDatabase
import com.dd3boh.outertune.constants.PlayOrigin
import com.dd3boh.outertune.LocalDownloadUtil
import com.dd3boh.outertune.LocalNetworkConnected
import com.dd3boh.outertune.LocalPlayerConnection
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.ui.screens.mix.rememberMixMenuSwitch
import com.dd3boh.outertune.db.entities.Playlist
import com.dd3boh.outertune.db.entities.PlaylistSong
import com.dd3boh.outertune.db.entities.Song
import com.dd3boh.outertune.extensions.toMediaItem
import com.dd3boh.outertune.models.toMediaMetadata
import com.dd3boh.outertune.playback.queues.ListQueue
import com.dd3boh.outertune.playback.SmartShuffle
import com.dd3boh.outertune.playback.queues.YouTubeQueue
import com.dd3boh.outertune.ui.component.button.IconButton
import com.dd3boh.outertune.ui.component.items.PlaylistListItem
import com.dd3boh.outertune.ui.dialog.AddToPlaylistDialog
import com.dd3boh.outertune.ui.dialog.AddToQueueDialog
import com.dd3boh.outertune.ui.dialog.DefaultDialog
import com.dd3boh.outertune.ui.dialog.TextFieldDialog
import com.dd3boh.outertune.utils.M3u
import com.dd3boh.outertune.utils.PlaylistCovers
import com.dd3boh.outertune.utils.getDownloadState
import com.dd3boh.outertune.utils.lmScannerCoroutine
import com.dd3boh.outertune.utils.reportException
import com.dd3boh.outertune.utils.mayPushToYouTube
import com.dd3boh.outertune.utils.shareSheet
import com.dd3boh.outertune.utils.syncCoroutine
import com.zionhuang.innertube.YouTube
import com.zionhuang.innertube.models.WatchEndpoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.IOException
import androidx.compose.ui.platform.LocalHapticFeedback
import com.dd3boh.outertune.ui.component.tapTick
import com.dd3boh.outertune.ui.player.likeName

@Composable
fun PlaylistMenu(
    navController: NavController,
    playlist: Playlist,
    coroutineScope: CoroutineScope,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val downloadUtil = LocalDownloadUtil.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val isNetworkConnected = LocalNetworkConnected.current
    val dbPlaylist by remember(playlist.id) { database.playlist(playlist.id) }.collectAsState(initial = playlist)
    var songs by remember {
        mutableStateOf(emptyList<Song>())
    }

    val m3uLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("audio/x-mpegurl")
    ) { uri: Uri? ->
        uri?.let {
            CoroutineScope(lmScannerCoroutine).launch {
                try {
                    val result = M3u.playlist(songs)
                    context.contentResolver.openOutputStream(uri)?.use { outputStream ->
                        outputStream.write(result.toByteArray(Charsets.UTF_8))
                    }
                } catch (e: IOException) {
                    reportException(e)
                }
            }
        }
    }

    // The cover's choice, as the playlist's page offers it (PlaylistCovers): from Edit playlist.
    var coverSongs by remember { mutableStateOf<List<PlaylistSong>>(emptyList()) }
    var showCoverSheet by remember { mutableStateOf(false) }
    val coverChoosable = PlaylistCovers.canChoose()
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val appContext = context.applicationContext
            CoroutineScope(Dispatchers.IO).launch { PlaylistCovers.choosePhoto(appContext, database, playlist.id, uri) }
        }
    }

    LaunchedEffect(Unit) {
        database.playlistSongs(playlist.id).collect {
            coverSongs = it
            songs = it.map(PlaylistSong::song)
        }
    }

    // The songs, read at the tap when the menu has not had them yet: Play or Shuffle tapped while
    // the database was slow to answer (a sync writing) played an empty list (UI scan, 5 Nov 2026).
    // On the screen's scope, which outlives the menu.
    fun withSongs(block: (List<Song>) -> Unit) {
        if (songs.isNotEmpty()) block(songs)
        else coroutineScope.launch {
            block(runCatching { database.playlistSongs(playlist.id).first().map(PlaylistSong::song) }.getOrDefault(emptyList()))
        }
    }

    var downloadState by remember {
        mutableIntStateOf(Download.STATE_STOPPED)
    }

    val editable: Boolean = playlist.playlist.isEditable

    val mixMenu = if (Unreleased.AUTOMIX_EDITOR && songs.size >= 2) rememberMixMenuSwitch(playlist.id) else null
    // Share for every playlist, its songs in the link (Unreleased.SHARE_PLAYLIST). Null where there is no such Share.
    val sharePlaylist = rememberSharePlaylist()
    // The Share a playlist on YouTube Music has always had, in its place: by "Links you share" with the flag.
    val shareInPlace = playlist.playlist.shareLink != null

    var showEditDialog by remember {
        mutableStateOf(false)
    }
    var showRemoveDownloadDialog by remember {
        mutableStateOf(false)
    }
    var showDeletePlaylistDialog by remember {
        mutableStateOf(false)
    }
    var showChooseQueueDialog by rememberSaveable {
        mutableStateOf(false)
    }
    var showChoosePlaylistDialog by rememberSaveable {
        mutableStateOf(false)
    }

    LaunchedEffect(songs) {
        val songs = songs.filterNot { it.song.isLocal }
        if (songs.isEmpty()) return@LaunchedEffect
        downloadUtil.downloads.collect { downloads ->
            downloadState = getDownloadState(songs.map { downloads[it.id] })
        }
    }


    PlaylistListItem(
        playlist = playlist,
        trailingContent = {
            if (!playlist.playlist.isEditable) {
                val haptic = LocalHapticFeedback.current
                IconButton(
                    onClick = {
                        haptic.tapTick()
                        database.query {
                            dbPlaylist?.playlist?.toggleLike()?.let { update(it) }
                        }
                    }
                ) {
                    Icon(
                        painter = painterResource(if (dbPlaylist?.playlist?.bookmarkedAt != null) R.drawable.favorite else R.drawable.favorite_border),
                        tint = if (dbPlaylist?.playlist?.bookmarkedAt != null) MaterialTheme.colorScheme.error else LocalContentColor.current,
                        contentDescription = likeName(dbPlaylist?.playlist?.bookmarkedAt != null)
                    )
                }
            }
        },
        showBadges = true
    )

    HorizontalDivider()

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
            icon = Icons.Rounded.PlayArrow,
            title = R.string.play
        ) {
            onDismiss()
            withSongs { list ->
                playerConnection.playQueue(
                    ListQueue(
                        title = playlist.playlist.name,
                        items = list.map { it.toMediaMetadata() },
                        playlistId = playlist.playlist.browseId,
                        mixPlaylistId = playlist.id.takeIf { Unreleased.AUTOMIX_EDITOR },
                        smartList = SmartShuffle.playlistList(playlist.id).takeIf { Unreleased.SMART_SHUFFLE },
                    ),
                    origin = PlayOrigin.PLAYLIST,
                )
            }
        }

        GridMenuItem(
            icon = Icons.Rounded.Shuffle,
            title = R.string.shuffle
        ) {
            onDismiss()
            withSongs { list ->
                playerConnection.playQueue(
                    ListQueue(
                        title = playlist.playlist.name,
                        items = list.map { it.toMediaMetadata() },
                        startShuffled = true,
                        playlistId = playlist.playlist.browseId,
                        mixPlaylistId = playlist.id.takeIf { Unreleased.AUTOMIX_EDITOR },
                        smartList = SmartShuffle.playlistList(playlist.id).takeIf { Unreleased.SMART_SHUFFLE },
                    ),
                    origin = PlayOrigin.PLAYLIST,
                )
            }
        }

        if (isNetworkConnected) {
            playlist.playlist.browseId?.let { browseId ->
                playlist.playlist.radioEndpointParams?.let { radioEndpointParams ->
                    GridMenuItem(
                        icon = Icons.Rounded.Radio,
                        title = R.string.start_radio
                    ) {
                        playerConnection.playQueue(
                            YouTubeQueue(
                                WatchEndpoint(
                                    playlistId = "RDAMPL$browseId",
                                    params = radioEndpointParams,
                                )
                            ), isRadio = true
                        )
                        onDismiss()
                    }
                }
            }
        }

        GridMenuItem(
            icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
            title = R.string.play_next
        ) {
            withSongs { list ->
                coroutineScope.launch {
                    playerConnection.enqueueNext(list.map { it.toMediaItem() })
                }
            }
            onDismiss()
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

        if (songs.fastAny { !it.song.isLocal }) {
            DownloadGridMenu(
                state = downloadState,
                onDownload = {
                    val _songs = songs.filterNot { it.song.isLocal }.map { it.toMediaMetadata() }
                    downloadUtil.download(_songs)
                },
                onRemoveDownload = {
                    showRemoveDownloadDialog = true
                }
            )
        }

        if (editable) {
            GridMenuItem(
                icon = Icons.Rounded.Edit,
                title = R.string.edit
            ) {
                showEditDialog = true
            }
        }
        GridMenuItem(
            icon = Icons.Rounded.PlaylistRemove,
            title = R.string.delete
        ) {
            showDeletePlaylistDialog = true
        }

        playlist.playlist.shareLink?.let { shareLink ->
            GridMenuItem(
                icon = Icons.Rounded.Share,
                title = R.string.share
            ) {
                if (sharePlaylist != null) {
                    withSongs { list -> sharePlaylist(playlist.playlist.name, list, shareLink, onDismiss) }
                } else {
                    val intent = Intent().apply {
                        action = Intent.ACTION_SEND
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, shareLink)
                    }
                    context.startActivity(context.shareSheet(intent))
                    onDismiss()
                }
            }
        }
        GridMenuItem(
            icon = Icons.Rounded.Output,
            title = R.string.m3u_export
        ) {
            m3uLauncher.launch("playlist.m3u")
        }
        // Last, so no item people know moves: the playlist's Mix switch, as on its page.
        if (mixMenu != null) {
            val (on, flip) = mixMenu
            GridMenuItem(
                icon = R.drawable.ic_mix,
                title = if (on) R.string.mix_menu_on else R.string.mix_menu_off,
            ) {
                flip()
                onDismiss()
            }
        }
        // A playlist made here had no Share: it gets one at the end, so no item people know moves.
        if (sharePlaylist != null && !shareInPlace && playlist.songCount > 0) {
            GridMenuItem(
                icon = Icons.Rounded.Share,
                title = R.string.share
            ) {
                withSongs { list -> sharePlaylist(playlist.playlist.name, list, null, onDismiss) }
            }
        }
    }

    if (showEditDialog) {
        TextFieldDialog(
            icon = {
                if (coverChoosable) {
                    // The keyboard goes down first, so that the sheet does not come up behind it.
                    val focus = LocalFocusManager.current
                    val keyboard = LocalSoftwareKeyboardController.current
                    PlaylistCoverEditor(
                        playlist = playlist,
                        onChange = {
                            keyboard?.hide()
                            focus.clearFocus()
                            showCoverSheet = true
                        }
                    )
                } else {
                    Icon(imageVector = Icons.Rounded.Edit, contentDescription = null)
                }
            },
            title = { Text(text = stringResource(R.string.edit_playlist)) },
            onDismiss = { showEditDialog = false },
            initialTextFieldValue = TextFieldValue(
                playlist.playlist.name,
                TextRange(playlist.playlist.name.length)
            ),
            onDone = { name ->
                onDismiss()
                // The name alone. [playlist] is the row as it was when the menu opened: written whole,
                // it put back the cover picked in this dialog a moment before.
                database.query {
                    setPlaylistName(playlist.id, name)
                }

                val browseId = dbPlaylist?.playlist?.browseId
                coroutineScope.launch(syncCoroutine) {
                    if (context.mayPushToYouTube()) {
                        browseId?.let { YouTube.renamePlaylist(it, name) }
                    }
                }
            }
        )
    }

    // After the edit dialog, so that it comes up over it.
    if (showCoverSheet && coverChoosable) {
        val appContext = context.applicationContext
        PlaylistCoverSheet(
            playlist = playlist,
            songs = coverSongs,
            onAutomatic = { CoroutineScope(Dispatchers.IO).launch { PlaylistCovers.choose(appContext, database, playlist.id, null) } },
            onPhoto = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            onSong = { cover -> CoroutineScope(Dispatchers.IO).launch { PlaylistCovers.choose(appContext, database, playlist.id, cover) } },
            syncedWithYouTube = playlist.playlist.browseId != null,
            onDismiss = { showCoverSheet = false },
        )
    }

    /**
     * ---------------------------
     * Dialogs
     * ---------------------------
     */

    if (showRemoveDownloadDialog) {
        DefaultDialog(
            onDismiss = { showRemoveDownloadDialog = false },
            content = {
                Text(
                    text = stringResource(R.string.remove_download_playlist_confirm, playlist.playlist.name),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 18.dp)
                )
            },
            buttons = {
                TextButton(
                    onClick = {
                        showRemoveDownloadDialog = false
                    }
                ) {
                    Text(text = stringResource(android.R.string.cancel))
                }

                TextButton(
                    onClick = {
                        showRemoveDownloadDialog = false
                        songs.forEach { song ->
                            downloadUtil.removeDownload(song.song.id)
                        }
                    }
                ) {
                    Text(text = stringResource(android.R.string.ok))
                }
            }
        )
    }

    if (showDeletePlaylistDialog) {
        DefaultDialog(
            onDismiss = { showDeletePlaylistDialog = false },
            content = {
                Text(
                    text = stringResource(R.string.delete_playlist_confirm, playlist.playlist.name),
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
                        onDismiss()
                        val files = context.filesDir
                        database.query {
                            delete(playlist.playlist)
                            // The photo kept for its cover goes with it (PlaylistCovers).
                            PlaylistCovers.forget(files, playlist.playlist.id)
                        }

                        // Signed out or in "Read only" this removes the copy here and nothing
                        // else. It used to delete the playlist from the YouTube Music account
                        // whatever the setting said, which cannot be undone.
                        if (!playlist.playlist.isLocal) {
                            coroutineScope.launch(syncCoroutine) {
                                if (context.mayPushToYouTube()) {
                                    playlist.playlist.browseId?.let { browseId ->
                                        // Someone else's playlist cannot be deleted, only taken out
                                        // of the library, as the heart does. Deleting it always
                                        // failed, and the next sync brought it back.
                                        if (playlist.playlist.isEditable) YouTube.deletePlaylist(browseId)
                                        else YouTube.likePlaylist(browseId, false)
                                    }
                                }
                            }
                        }
                    }
                ) {
                    Text(text = stringResource(android.R.string.ok))
                }
            }
        )
    }

    if (showChooseQueueDialog) {
        AddToQueueDialog(
            // Read at the tap when the menu has not had them yet, as withSongs does: a guest's go to the room at once.
            songs = { songs.ifEmpty { database.playlistSongs(playlist.id).first().map(PlaylistSong::song) }.map { it.toMediaMetadata() } },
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
            // No onPreAdd: the dialog pushes each song to a synced target itself, after the
            // duplicates prompt. A whole-playlist addPlaylistToPlaylist would run before that
            // prompt, ignore its answer and send every song a second time.
            songIds = songs.map { it.id },
            onDismiss = { showChoosePlaylistDialog = false }
        )
    }
}
