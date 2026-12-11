package com.dd3boh.outertune.ui.menu

import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.Block
import com.dd3boh.outertune.LocalAppScope
import com.dd3boh.outertune.LocalSnackbarHostState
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
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.offline.Download.STATE_COMPLETED
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.dd3boh.outertune.LocalDatabase
import com.dd3boh.outertune.constants.PlayOrigin
import com.dd3boh.outertune.LocalDownloadUtil
import com.dd3boh.outertune.LocalPlayerConnection
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.ListThumbnailSize
import com.dd3boh.outertune.constants.ThumbnailCornerRadius
import com.dd3boh.outertune.db.entities.SongEntity
import com.dd3boh.outertune.extensions.toMediaItem
import com.dd3boh.outertune.models.DislikePlan
import com.dd3boh.outertune.models.DontPlay
import com.dd3boh.outertune.models.MediaMetadata
import com.dd3boh.outertune.models.toMediaMetadata
import com.dd3boh.outertune.playback.queues.ListQueue
import com.dd3boh.outertune.playback.queues.YouTubeQueue
import com.dd3boh.outertune.ui.component.button.IconButton
import com.dd3boh.outertune.ui.component.items.ListItem
import com.dd3boh.outertune.ui.dialog.AddToPlaylistDialog
import com.dd3boh.outertune.ui.dialog.AddToQueueDialog
import com.dd3boh.outertune.ui.dialog.ArtistDialog
import com.dd3boh.outertune.utils.LinkVideo
import com.dd3boh.outertune.utils.ShareLinks
import com.dd3boh.outertune.utils.joinByBullet
import com.dd3boh.outertune.utils.makeTimeString
import com.dd3boh.outertune.utils.syncCoroutine
import com.zionhuang.innertube.YouTube
import com.zionhuang.innertube.models.SongItem
import kotlinx.coroutines.launch
import android.widget.Toast
import androidx.compose.material.icons.rounded.Group
import com.dd3boh.outertune.utils.Toaster
import androidx.compose.ui.platform.LocalHapticFeedback
import com.dd3boh.outertune.ui.component.tapTick
import com.dd3boh.outertune.ui.component.Feel
import com.dd3boh.outertune.ui.player.likeName
import com.dd3boh.outertune.utils.urlEncode
import com.dd3boh.outertune.models.viewRoute
import com.dd3boh.outertune.models.viewable

@Composable
fun YouTubeSongMenu(
    song: SongItem,
    navController: NavController,
    onDismiss: () -> Unit,
    /** Present on a recommendation card: (kind 1 song 2 artist, reason 1 ban 2 snooze). */
    onExclude: ((kind: Int, reason: Int) -> Unit)? = null,
    /**
     * Where a link with a time starts the song, in seconds (Unreleased.YOUTUBE_LINKS): Play says "Play from 1:30" in its
     * own place and starts there. Play next, the queues and Download take the whole song.
     */
    startSeconds: Int? = null,
    /**
     * A video YouTube Music doesn't carry, made a song from YouTube's player answer (LinkVideo): no Start radio, which
     * YouTube has none of for these, and Share sends its youtube.com link.
     */
    plainVideo: Boolean = false,
) {
    // A podcast episode has its own menu (Unreleased.PODCASTS): played and marked, never liked or kept among the songs.
    if (Unreleased.PODCASTS && song.isEpisode) {
        EpisodeMenu(song.toMediaMetadata(), navController, onDismiss)
        return
    }
    val context = LocalContext.current
    val shareLink = rememberShareLink()
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = LocalSnackbarHostState.current
    val appScope = LocalAppScope.current
    val downloadUtil = LocalDownloadUtil.current
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current ?: return

    val librarySong by remember(song.id) { database.song(song.id) }.collectAsState(initial = null)
    val download by remember(song.id) { downloadUtil.getDownload(song.id) }.collectAsState(initial = null)
    // Every credited artist, one YouTube gave no page as a search for its name (ArtistLinks): So What, of
    // "Thread The Needle", was left out, and the choice offered Hoax and Dynamite MC alone.
    val artists = remember { song.artists.viewable() }

    var showChooseQueueDialog by rememberSaveable {
        mutableStateOf(false)
    }
    var showChoosePlaylistDialog by rememberSaveable {
        mutableStateOf(false)
    }
    var showSelectArtistDialog by rememberSaveable {
        mutableStateOf(false)
    }
    var showBlockArtist by rememberSaveable { mutableStateOf(false) }
    val blockable = remember(song.id) { blockChoices(song.artists) }
    val dontPlay = if (Unreleased.ARTIST_BLOCK) rememberDontPlay() else DontPlay.NONE
    // A link's time, kept only when it falls inside the song: Play's own words say it.
    val startMs = LinkVideo.playFromMs(startSeconds, song.duration)
    val playFrom = if (startMs > 0) stringResource(R.string.play_from_time, makeTimeString(startMs)) else null


    ListItem(
        title = song.title,
        subtitle = joinByBullet(
            song.artists.joinToString { it.name },
            song.duration?.let { makeTimeString(it * 1000L) }
        ),
        thumbnailContent = {
            AsyncImage(
                model = song.thumbnail,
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
                    haptic.tapTick(if (librarySong?.song?.liked == true) Feel.POP else Feel.DOUBLE)
                    database.transaction {
                        librarySong.let { librarySong ->
                            // One push: toggleLike sends the like to YouTube itself. This sent it
                            // three times, the second toggle and a likeSong on top of the first.
                            val s: SongEntity
                            if (librarySong == null) {
                                insert(song.toMediaMetadata(), SongEntity::toggleLike)
                                s = song.toMediaMetadata().toSongEntity().let(SongEntity::localToggleLike)
                            } else {
                                s = librarySong.song.toggleLike()
                                // A like taken back, recorded for the 0.14 engine before the write (0.13.5).
                                if (!s.liked) ActivityLog.unlikeNow(context, this, s.id)
                                update(s)
                            }

                            // Inside the transaction and after the insert, so the row exists
                            // before a finishing download tries to stamp dateDownload onto it.
                            downloadUtil.autoDownloadOnLike(s)
                        }
                    }
                }
            ) {
                Icon(
                    painter = painterResource(if (librarySong?.song?.liked == true) R.drawable.favorite else R.drawable.favorite_border),
                    tint = if (librarySong?.song?.liked == true) MaterialTheme.colorScheme.error else LocalContentColor.current,
                    contentDescription = likeName(librarySong?.song?.liked == true)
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
        // YouTube has no radio for a video YouTube Music doesn't carry.
        if (!plainVideo) {
            GridMenuItem(
                icon = Icons.Rounded.Radio,
                title = R.string.start_radio
            ) {
                playerConnection.playQueue(YouTubeQueue.radio(song.toMediaMetadata()), isRadio = true, radioAsked = true)
                onDismiss()
            }
        }
        GridMenuItem(
            icon = Icons.Rounded.PlayArrow,
            title = R.string.play,
            label = playFrom,
        ) {
            if (startMs > 0 && !playerConnection.roomListens.value && playerConnection.player.currentMediaItem?.mediaId == song.id) {
                // Playing already, where loading it again would change nothing: there at once, its queue as it is. Not on a
                // phone that only listens in a room, where the seek bar is off and Play asks to leave the room first: that
                // goes the play's way below (PlayerConnection.playQueue).
                playerConnection.player.seekTo(startMs)
                playerConnection.player.playWhenReady = true
            } else {
                playerConnection.playQueue(
                    queue = ListQueue(
                        title = song.title,
                        items = listOf(song.toMediaMetadata()),
                        position = startMs,
                    ),
                    // From the list's own position, a link's time (QueueStart); from the top without one.
                    shouldResume = startMs > 0,
                    origin = PlayOrigin.MENU,
                )
            }
            onDismiss()
        }
        GridMenuItem(
            icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
            title = R.string.play_next
        ) {
            playerConnection.enqueueNext(song.toMediaItem())
            sayPlaysNext(appScope, context, snackbarHostState, song.title)
            onDismiss()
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
        DownloadGridMenu(
            localDateTime = download,
            onDownload = {
                database.transaction {
                    insert(song.toMediaMetadata())
                }
                ActivityLog.note(context, database, song.id, SignalKind.DOWNLOAD)
                downloadUtil.download(song.toMediaMetadata())
            },
            onRemoveDownload = {
                downloadUtil.removeDownload(song.id)
            }
        )
        if (artists.isNotEmpty()) {
            GridMenuItem(
                icon = Icons.Rounded.Person,
                title = R.string.view_artist
            ) {
                if (artists.size == 1) {
                    ActivityLog.note(context, database, song.id, SignalKind.ARTIST_PAGE)
                    artists[0].viewRoute { it.urlEncode() }?.let { navController.navigate(it) }
                    onDismiss()
                } else {
                    showSelectArtistDialog = true
                }
            }
        } else {
            // No artist to go to: the entry stays, greyed out, and says so (#150).
            GridMenuItem(
                icon = Icons.Rounded.Person,
                title = R.string.no_artist_found,
                enabled = false
            ) {}
        }
        song.album?.let { album ->
            GridMenuItem(
                icon = Icons.Rounded.Album,
                title = R.string.view_album
            ) {
                navController.navigate("album/${album.id}")
                onDismiss()
            }
        }
        GridMenuItem(
            icon = Icons.Rounded.Share,
            title = R.string.share
        ) {
            ActivityLog.note(context, database, song.id, SignalKind.SHARE)
            shareLink(
                if (plainVideo) ShareLinks.video(song.id, song.title, song.artists.map { it.name })
                else ShareLinks.song(song.id, song.title, song.artists.map { it.name }, song.duration ?: 0, song.album != null),
                onDismiss,
            )
        }
        // Beside Block artist, before it as the song comes before its artist, and after every item
        // anyone knows the place of (DontPlay).
        if (Unreleased.ARTIST_BLOCK) {
            val held = dontPlay.has(song.id)
            dontPlayMenuItem(held, dislike = DislikePlan.shown(Unreleased.DISLIKE, local = false)) {
                toggleDontPlay(context, database, song.toMediaMetadata(), held, downloadUtil, liked = librarySong?.song?.liked == true)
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
            songIds = null,
            onPreAdd = { playlist ->
                // Written before this returns: the add that follows needs the row, and transaction
                // only queues the write, which behind a sync's backlog the add overtook (#62).
                database.transactionNow {
                    insert(song.toMediaMetadata())
                }
                ActivityLog.note(context, database, song.id, SignalKind.ADD_TO_PLAYLIST)

                coroutineScope.launch(syncCoroutine) {
                    playlist.playlist.browseId?.let { browseId ->
                        YouTube.addToPlaylist(browseId, song.id)
                    }
                }

                listOf(song.id)
            },
            onDismiss = { showChoosePlaylistDialog = false }
        )
    }

    if (showSelectArtistDialog) {
        ArtistDialog(
            navController = navController,
            artists = artists,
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
}
