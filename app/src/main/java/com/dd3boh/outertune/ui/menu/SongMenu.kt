package com.dd3boh.outertune.ui.menu

import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.Block
import com.dd3boh.outertune.constants.SignalKind
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.utils.ActivityLog
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.LibraryAddCheck
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastSumBy
import androidx.media3.exoplayer.offline.Download.STATE_COMPLETED
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.dd3boh.outertune.LocalDatabase
import com.dd3boh.outertune.constants.PlayOrigin
import com.dd3boh.outertune.LocalDownloadUtil
import com.dd3boh.outertune.LocalPlayerConnection
import com.dd3boh.outertune.LocalAppScope
import com.dd3boh.outertune.LocalSnackbarHostState
import com.dd3boh.outertune.R
import com.dd3boh.outertune.utils.scanners.LocalMediaScanner
import com.dd3boh.outertune.utils.scanners.LocalRemoval
import androidx.compose.material.icons.rounded.Group
import android.widget.Toast
import com.dd3boh.outertune.constants.ListThumbnailSize
import com.dd3boh.outertune.constants.SyncMode
import com.dd3boh.outertune.constants.ThumbnailCornerRadius
import com.dd3boh.outertune.constants.YtmSyncModeKey
import com.dd3boh.outertune.db.entities.Event
import com.dd3boh.outertune.db.entities.Playlist
import com.dd3boh.outertune.db.entities.PlaylistSong
import com.dd3boh.outertune.db.entities.Song
import com.dd3boh.outertune.extensions.toMediaItem
import com.dd3boh.outertune.models.DislikePlan
import com.dd3boh.outertune.models.DontPlay
import com.dd3boh.outertune.models.toMediaMetadata
import com.dd3boh.outertune.playback.downloadManager.ExportItem
import com.dd3boh.outertune.playback.holdsWhole
import com.dd3boh.outertune.playback.queues.ListQueue
import com.dd3boh.outertune.playback.queues.YouTubeQueue
import com.dd3boh.outertune.ui.component.button.IconButton
import com.dd3boh.outertune.ui.component.items.ListItem
import com.dd3boh.outertune.ui.dialog.AddToPlaylistDialog
import com.dd3boh.outertune.ui.dialog.AddToQueueDialog
import com.dd3boh.outertune.ui.dialog.ArtistDialog
import com.dd3boh.outertune.ui.dialog.DetailsDialog
import com.dd3boh.outertune.ui.dialog.ExportSheet
import com.dd3boh.outertune.ui.dialog.TextFieldDialog
import com.dd3boh.outertune.utils.ShareLinks
import com.dd3boh.outertune.utils.removeFromYouTubePlaylist
import com.dd3boh.outertune.utils.joinByBullet
import com.dd3boh.outertune.utils.makeTimeString
import com.dd3boh.outertune.utils.rememberEnumPreference
import com.dd3boh.outertune.utils.syncCoroutine
import com.dd3boh.outertune.utils.Toaster
import com.zionhuang.innertube.YouTube
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalHapticFeedback
import com.dd3boh.outertune.ui.component.tapTick
import com.dd3boh.outertune.ui.component.Feel
import com.dd3boh.outertune.ui.player.likeName

@Composable
fun SongMenu(
    originalSong: Song,
    playlistSong: PlaylistSong? = null,
    playlist: Playlist? = null,
    event: Event? = null,
    navController: NavController,
    onDismiss: () -> Unit,
    /** Present on a recommendation card: (kind 1 song 2 artist, reason 1 ban 2 snooze). */
    onExclude: ((kind: Int, reason: Int) -> Unit)? = null,
) {
    val context = LocalContext.current
    val shareLink = rememberShareLink()
    val database = LocalDatabase.current
    val density = LocalDensity.current
    val downloadUtil = LocalDownloadUtil.current
    val clipboardManager = LocalClipboard.current
    val playerConnection = LocalPlayerConnection.current ?: return

    // A podcast episode has its own menu (Unreleased.PODCASTS): played and marked, never liked or kept among the songs,
    // with every way back from a playlist, the library, a like and History that this one has.
    if (Unreleased.PODCASTS && playerConnection.service.episodes.isEpisode(originalSong.id, originalSong.toMediaMetadata())) {
        EpisodeMenu(originalSong.toMediaMetadata(), navController, onDismiss, playlistSong = playlistSong, playlist = playlist, event = event)
        return
    }

    val syncMode by rememberEnumPreference(key = YtmSyncModeKey, defaultValue = SyncMode.RW)

    /**
     * Observe the row rather than trusting the snapshot the sheet was opened with. MenuState.show
     * stores the content lambda once, so this parameter can never change while the sheet is up and
     * nothing here recomposed when the heart button wrote to Room.
     *
     * That is upstream #1171, and it is worse than "the icon does not update": SongEntity.toggleLike
     * derives the new value from its receiver, so with a frozen receiver every tap writes
     * liked = true again and un-liking from this sheet is impossible. The Add/Remove-from-library
     * item and the edit dialog's prefilled title read the same value and were stale for the same
     * reason.
     *
     * This read was removed in 63de271d while deleting auto-download-on-like; only the effect was
     * meant to go. YouTubeSongMenu still observes correctly, which is why its heart works.
     */
    val songState = remember(originalSong.id) { database.song(originalSong.id) }.collectAsState(initial = originalSong)
    val song = songState.value ?: originalSong
    val download by remember(originalSong.id) { downloadUtil.getDownload(originalSong.id) }.collectAsState(initial = null)
    val coroutineScope =
        CoroutineScope(syncCoroutine) // rememberCoroutineScope has exception "rememberCoroutineScope left the composition"

    val currentFormatState = remember(originalSong.id) { database.format(originalSong.id) }.collectAsState(initial = null)
    val currentFormat = currentFormatState.value

    var showEditDialog by rememberSaveable {
        mutableStateOf(false)
    }
    var showChooseQueueDialog by rememberSaveable {
        mutableStateOf(false)
    }
    var showChoosePlaylistDialog by rememberSaveable {
        mutableStateOf(false)
    }
    var showSelectArtistDialog by rememberSaveable {
        mutableStateOf(false)
    }
    var showDetailsDialog by rememberSaveable {
        mutableStateOf(false)
    }
    var showExportSheet by remember { mutableStateOf(false) }
    // On the phone, so that an export has something to export: downloaded, or in the song cache whole (Unreleased.DOWNLOAD_FORMATS).
    val onPhone = remember(song.id, download) {
        downloadUtil.isDownloaded(song.id) || runCatching { playerConnection.service.playerCache.holdsWhole(song.id) }.getOrDefault(false)
    }
    var showBlockArtist by rememberSaveable { mutableStateOf(false) }
    val blockable = remember(song.artists) { blockChoices(song.artists) }
    val dontPlay = if (Unreleased.ARTIST_BLOCK) rememberDontPlay() else DontPlay.NONE
    // A file of the phone's: the line Excluded scan paths gets for it, so that Remove from library holds through
    // every scan (LocalRemoval). Null on a volume the folder picker does not know: then nothing is offered.
    val snackbarHostState = LocalSnackbarHostState.current
    val appScope = LocalAppScope.current
    val localAddress = remember(song.song.localPath) {
        if (Unreleased.LOCAL_REMOVE && song.song.isLocal) song.song.localPath?.let { LocalRemoval.addressOf(context, it) } else null
    }
    // Not while a scan runs: it read Excluded scan paths at its start and would bring the song back (LocalRemoval.afterScan).
    val scanBusy = LocalRemoval.scanning(LocalMediaScanner.scannerState.collectAsState().value)

    ListItem(
        title = song.song.title,
        subtitle = joinByBullet(
            song.artists.joinToString { it.name },
            makeTimeString(song.song.duration * 1000L)
        ),
        thumbnailContent = {
            val px = (ListThumbnailSize.value * density.density).roundToInt()
            AsyncImage(
                model = song.song.getThumbnailModel(px, px),
                contentDescription = null,
                modifier = Modifier
                    .size(ListThumbnailSize)
                    .clip(RoundedCornerShape(ThumbnailCornerRadius))
            )
        },
        trailingContent = {
            val haptic = LocalHapticFeedback.current
            IconButton(
                onClick = {
                    // Under the Vibration setting's Strong a like is two clicks, taking it back the pop.
                    haptic.tapTick(if (song.song.liked) Feel.POP else Feel.DOUBLE)
                    // toggleLike sends the like to YouTube itself. A likeSong here sent it again.
                    val s = song.song.toggleLike()
                    database.query {
                        // A like taken back, recorded for the 0.14 engine before the write (0.13.5).
                        if (!s.liked) ActivityLog.unlikeNow(context, this, s.id)
                        update(s)
                    }
                    downloadUtil.autoDownloadOnLike(s)
                }
            ) {
                Icon(
                    painter = painterResource(if (song.song.liked) R.drawable.favorite else R.drawable.favorite_border),
                    tint = if (song.song.liked) MaterialTheme.colorScheme.error else LocalContentColor.current,
                    contentDescription = likeName(song.song.liked)
                )
            }
        }
    )

    HorizontalDivider()

    GridMenu(
        kind = MenuKind.SONG,
        contentPadding = PaddingValues(
            start = 8.dp,
            top = 8.dp,
            end = 8.dp,
            bottom = 8.dp + WindowInsets.systemBars.asPaddingValues().calculateBottomPadding()
        )
    ) {
        if (!song.song.isLocal)
            GridMenuItem(
                icon = Icons.Rounded.Radio,
                title = R.string.start_radio
            ) {
                onDismiss()
                playerConnection.playQueue(YouTubeQueue.radio(song.toMediaMetadata()), isRadio = true, radioAsked = true)
            }

        GridMenuItem(
            icon = Icons.Rounded.PlayArrow,
            title = R.string.play
        ) {
            playerConnection.playQueue(
                queue = ListQueue(
                    title = song.title,
                    items = listOf(song.toMediaMetadata())
                ),
                origin = PlayOrigin.MENU,
            )
            onDismiss()
        }
        GridMenuItem(
            icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
            title = R.string.play_next
        ) {
            onDismiss()
            playerConnection.enqueueNext(song.toMediaItem())
            sayPlaysNext(appScope, context, snackbarHostState, song.song.title)
        }
        GridMenuItem(
            icon = Icons.Rounded.Edit,
            title = R.string.edit
        ) {
            showEditDialog = true
        }
        GridMenuItem(
            icon = Icons.AutoMirrored.Rounded.QueueMusic,
            title = R.string.add_to_queue
        ) {
            showChooseQueueDialog = true
        }
        if (onExclude != null) {
            GridMenuItem(icon = Icons.Rounded.Block, title = R.string.menu_not_this_song) { onExclude(1, 1); onDismiss() }
            GridMenuItem(icon = Icons.Rounded.Snooze, title = R.string.menu_less_of_artist) { onExclude(2, 2); onDismiss() }
            GridMenuItem(icon = Icons.Rounded.PersonOff, title = R.string.menu_never_artist) { onExclude(2, 1); onDismiss() }
        }
        GridMenuItem(
            icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
            title = R.string.add_to_playlist
        ) {
            showChoosePlaylistDialog = true
        }

        if (playlistSong != null && (playlist?.playlist?.isLocal == true
                    || (playlistSong.song.song.isLocal || syncMode == SyncMode.RW))
        ) {
            GridMenuItem(
                icon = Icons.Rounded.PlaylistRemove,
                title = R.string.remove_from_playlist
            ) {
                database.transaction {
                    // Where the row is now, found by its id, rather than the position it was drawn
                    // with, which can be out of date. A playlist search went on showing rows drawn
                    // before an earlier removal closed up the positions behind it, and moving by
                    // one of those sent a song the search was not even showing to the bottom and
                    // left a gap. A row that has already gone is left alone rather than moving
                    // whatever took its place. Saved twice takes its copies out the same way.
                    removeFromPlaylist(playlistSong.map.id)
                }

                coroutineScope.launch {
                    removeFromYouTubePlaylist(playlist?.playlist?.browseId, playlistSong.map)
                }

                onDismiss()
            }
        }

        if (!song.song.isLocal)
            DownloadGridMenu(
                localDateTime = download,
                onDownload = {
                    ActivityLog.note(context, database, song.id, SignalKind.DOWNLOAD)
                    downloadUtil.download(song.toMediaMetadata())
                },
                onRemoveDownload = { downloadUtil.removeDownload(song.id) }
            )

        if (Unreleased.DOWNLOAD_FORMATS && !song.song.isLocal && onPhone) {
            GridMenuItem(
                icon = Icons.Rounded.FileUpload,
                title = R.string.export_to_folder
            ) {
                showExportSheet = true
            }
        }

        // A local file with no artist tag has no artist: the choice of artists would open empty
        // (#150). The entry is greyed out then, and says so.
        if (song.artists.isNotEmpty()) {
            GridMenuItem(
                icon = R.drawable.artist,
                title = R.string.view_artist
            ) {
                if (song.artists.size == 1) {
                    ActivityLog.note(context, database, song.id, SignalKind.ARTIST_PAGE)
                    navController.navigate("artist/${song.artists[0].id}")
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
        if (song.song.albumId != null && !song.song.isLocal) {
            GridMenuItem(
                icon = Icons.Rounded.Album,
                title = R.string.view_album
            ) {
                onDismiss()
                navController.navigate("album/${song.song.albumId}")
            }
        }
        if (!song.song.isLocal)
            GridMenuItem(
                icon = Icons.Rounded.Share,
                title = R.string.share
            ) {
                ActivityLog.note(context, database, song.id, SignalKind.SHARE)
                shareLink(ShareLinks.song(song.id, song.song.title, song.artists.map { it.name }, song.song.duration, song.song.albumId != null), onDismiss)
            }
        // A local file's folder, in the file manager (#150).
        if (song.song.isLocal && !song.song.localPath.isNullOrBlank())
            GridMenuItem(
                icon = Icons.Rounded.FolderOpen,
                title = R.string.open_file_location
            ) {
                OpenFileLocation.open(context, song.song.localPath)
                onDismiss()
            }
        GridMenuItem(
            icon = Icons.Rounded.Info,
            title = R.string.details
        ) {
            showDetailsDialog = true
        }
        if (!song.song.isLocal) {
            if (song.song.inLibrary == null) {
                GridMenuItem(
                    icon = Icons.Rounded.LibraryAdd,
                    title = R.string.add_to_library
                ) {
                    database.query {
                        update(song.song.toggleLibrary())
                    }
                }
            } else {
                GridMenuItem(
                    icon = Icons.Rounded.LibraryAddCheck,
                    title = R.string.remove_from_library
                ) {
                    database.query {
                        // Out of the library takes the like with it: an unlike, recorded before the write (0.13.5).
                        ActivityLog.unlikeNow(context, this, song.id)
                        update(song.song.toggleLibrary())
                    }
                }
            }
        }
        // A file of the phone's, in the same place and with the same words as a YouTube song's: out of the library,
        // and kept out of every scan; the file stays. Said in a snackbar with Undo (LocalRemoveMenu).
        if (Unreleased.LOCAL_REMOVE && song.song.isLocal && song.song.inLibrary != null && localAddress != null && !scanBusy) {
            GridMenuItem(
                icon = Icons.Rounded.LibraryAddCheck,
                title = R.string.remove_from_library
            ) {
                onDismiss()
                LocalRemoveMenu.removeSong(context, database, snackbarHostState, song.song, localAddress)
            }
        }
        if (event != null) {
            GridMenuItem(
                icon = Icons.Rounded.Delete,
                title = R.string.remove_from_history
            ) {
                onDismiss()
                database.query {
                    delete(event)
                }
            }
        }
        // Beside Block artist, before it as the song comes before its artist, and after every item
        // anyone knows the place of (DontPlay).
        if (Unreleased.ARTIST_BLOCK) {
            val held = dontPlay.has(song.id)
            dontPlayMenuItem(held, dislike = DislikePlan.shown(Unreleased.DISLIKE, song.song.isLocal)) {
                toggleDontPlay(context, database, song.toMediaMetadata(), held, downloadUtil, liked = song.song.liked)
                onDismiss()
            }
        }
        // Last of the items every song has, so that nothing anyone knows the place of moves.
        if (Unreleased.ARTIST_BLOCK && blockable.isNotEmpty()) {
            GridMenuItem(icon = BlockArtistIcon, title = R.string.menu_block_artist) { showBlockArtist = true }
        }
    }

    /**
     * ---------------------------
     * Dialogs
     * ---------------------------
     */

    if (showEditDialog) {
        TextFieldDialog(
            icon = { Icon(imageVector = Icons.Rounded.Edit, contentDescription = null) },
            title = { Text(text = stringResource(R.string.edit_song)) },
            onDismiss = { showEditDialog = false },
            initialTextFieldValue = TextFieldValue(song.song.title, TextRange(song.song.title.length)),
            onDone = { title ->
                onDismiss()
                database.query {
                    update(song.song.copy(title = title))
                }
            }
        )
    }

    if (showChooseQueueDialog) {
        AddToQueueDialog(
            songs = { listOf(song.toMediaMetadata()) },
            onAdd = { queueName ->
                val q = playerConnection.service.queueBoard.addQueue(
                    queueName, listOf(song.toMediaMetadata()),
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
            songIds = listOf(song.id),
            onPreAdd = { playlist ->
                ActivityLog.note(context, database, song.id, SignalKind.ADD_TO_PLAYLIST)
                playlist.playlist.browseId?.let { browseId ->
                    YouTube.addToPlaylist(browseId, song.id)
                }
                listOf(song.id)
            },
            onDismiss = { showChoosePlaylistDialog = false }
        )
    }

    if (showSelectArtistDialog) {
        ArtistDialog(
            navController = navController,
            artists = song.artists,
            onDismiss = { showSelectArtistDialog = false },
            onOpened = onDismiss,
        )
    }

    if (showBlockArtist) {
        BlockArtistFlow(
            artists = blockable,
            onClose = { showBlockArtist = false },
            onBlocked = {
                showBlockArtist = false
                onDismiss()
            },
        )
    }

    if (showExportSheet) {
        ExportSheet(
            items = listOf(ExportItem(song.id, song.song.title, song.song.isLocal)),
            onDismiss = {
                showExportSheet = false
                onDismiss()
            }
        )
    }

    if (showDetailsDialog) {
        DetailsDialog(
            mediaMetadata = song.toMediaMetadata(),
            currentFormat = currentFormat,
            currentPlayCount = song.playCount?.fastSumBy { it.count } ?: 0,
            clipboardManager = clipboardManager,
            setVisibility = { showDetailsDialog = it }
        )
    }
}
