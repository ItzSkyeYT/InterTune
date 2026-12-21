package com.dd3boh.outertune.ui.menu

import com.dd3boh.outertune.constants.PlayerButtonsStyleKey
import com.dd3boh.outertune.constants.PlayerButtonsStyle
import com.dd3boh.outertune.constants.PlayerPinsKey
import com.dd3boh.outertune.ui.player.PinPlace
import com.dd3boh.outertune.ui.player.PlayerPin
import com.dd3boh.outertune.ui.player.PlayerPins
import com.dd3boh.outertune.ui.player.rememberCastLook
import com.dd3boh.outertune.ui.component.rememberSleepTimerState
import com.dd3boh.outertune.ui.component.SleepTimerDialog
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.constants.PlayOrigin
import com.dd3boh.outertune.constants.SignalKind
import com.dd3boh.outertune.utils.ActivityLog
import android.util.Log
import android.content.Intent
import android.media.audiofx.AudioEffect
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.LibraryAddCheck
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.FilterCenterFocus
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastSumBy
import androidx.compose.ui.window.DialogProperties
import androidx.navigation.NavController
import com.dd3boh.outertune.LocalAppScope
import com.dd3boh.outertune.LocalBatteryMode
import com.dd3boh.outertune.LocalDatabase
import com.dd3boh.outertune.LocalDownloadUtil
import com.dd3boh.outertune.playback.BatteryUse
import com.dd3boh.outertune.playback.Varispeed
import com.dd3boh.outertune.LocalPlayerConnection
import com.dd3boh.outertune.LocalSnackbarHostState
import com.dd3boh.outertune.extensions.toMediaItem
import androidx.compose.foundation.lazy.items
import com.dd3boh.outertune.ui.dialog.ListDialog
import com.dd3boh.outertune.ui.component.items.ListItem
import com.dd3boh.outertune.constants.ListThumbnailSize
import com.dd3boh.outertune.db.MusicDatabase
import com.dd3boh.outertune.db.entities.Playlist
import com.dd3boh.outertune.utils.ShareLinks
import com.dd3boh.outertune.utils.Toaster
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ColorFilter
import com.dd3boh.outertune.R
import com.dd3boh.outertune.ui.screens.mix.openMixEditor
import com.dd3boh.outertune.ui.screens.mix.rememberMixMenuEntry
import com.dd3boh.outertune.constants.MAX_PLAYER_VOLUME
import com.dd3boh.outertune.constants.ShowLyricsKey
import com.dd3boh.outertune.constants.SyncMode
import com.dd3boh.outertune.constants.VarispeedKey
import com.dd3boh.outertune.constants.YtmSyncModeKey
import com.dd3boh.outertune.models.DislikePlan
import com.dd3boh.outertune.models.DontPlay
import com.dd3boh.outertune.models.MediaMetadata
import com.dd3boh.outertune.models.viewRoute
import com.dd3boh.outertune.models.viewable
import com.dd3boh.outertune.playback.queues.YouTubeQueue
import com.dd3boh.outertune.ui.component.BigSeekBar
import com.dd3boh.outertune.ui.component.BottomSheetState
import com.dd3boh.outertune.ui.component.button.IconButton
import com.dd3boh.outertune.ui.dialog.AddToPlaylistDialog
import com.dd3boh.outertune.ui.dialog.AddToQueueDialog
import com.dd3boh.outertune.ui.dialog.ArtistDialog
import com.dd3boh.outertune.ui.dialog.DetailsDialog
import com.dd3boh.outertune.ui.dialog.SignalPathDialog
import com.dd3boh.outertune.ui.dialog.TogetherSheet
import com.dd3boh.outertune.ui.dialog.togetherAvailable
import com.dd3boh.outertune.utils.rememberEnumPreference
import com.dd3boh.outertune.utils.rememberPreference
import com.dd3boh.outertune.utils.syncCoroutine
import com.zionhuang.innertube.YouTube
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import kotlin.math.log2
import kotlin.math.round
import kotlin.math.roundToInt
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import com.dd3boh.outertune.constants.ThumbnailCornerRadius
import com.dd3boh.outertune.playback.PlayerConnection
import com.dd3boh.outertune.podcasts.Episodes
import com.dd3boh.outertune.ui.component.items.ItemThumbnail
import com.dd3boh.outertune.ui.player.likeName
import com.dd3boh.outertune.utils.makeTimeString
import androidx.compose.ui.platform.LocalHapticFeedback
import com.dd3boh.outertune.ui.component.tapTick
import com.dd3boh.outertune.utils.urlEncode

/**
 * A song of the queue liked, or its like taken back, from its menu (#219), the way the player's
 * heart does it: MusicService.toggleLike, which sends the like to YouTube Music, downloads a liked
 * song when that is set, and tells the adaptive queue when it is the song playing. A song first met
 * in a radio may have no row yet, so it is stored first, in the same job: the like then never lands
 * on a row that is not there.
 */
internal fun likeFromQueue(database: MusicDatabase, playerConnection: PlayerConnection, song: MediaMetadata) {
    val service = playerConnection.service
    database.query {
        insert(song)
        service.toggleLike(song.id)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerMenu(
    mediaMetadata: MediaMetadata?,
    navController: NavController,
    playerBottomSheetState: BottomSheetState,
    onDismiss: () -> Unit,
    /**
     * The song's own row on top, with its heart, as every other song menu has: for the menu of a
     * song in the queue, which may not be the one playing (#219: no way to like the song before
     * from the queue, and nothing in the menu said which song it was for). The player's own menu
     * leaves it out: the heart is on the player beside it.
     */
    songHeader: Boolean = false,
    /** The player's cast button, pinned or not, is not on screen: the small Classic player's one row has none. */
    castOffScreen: Boolean = false,
) {
    mediaMetadata ?: return
    val context = LocalContext.current
    val shareLink = rememberShareLink()
    val database = LocalDatabase.current
    val downloadUtil = LocalDownloadUtil.current
    val clipboardManager = LocalClipboard.current
    val snackbarHostState = LocalSnackbarHostState.current
    val appScope = LocalAppScope.current

    var showLyrics by rememberPreference(ShowLyricsKey, defaultValue = false)
    // Cast, while the cast button is pinned nowhere in the style shown (PlayerPin.CAST): a way to the cast sheet is
    // never taken away. Not in a queued song's menu, which is about that song.
    val buttonsStyle by rememberEnumPreference(PlayerButtonsStyleKey, defaultValue = PlayerButtonsStyle.CLASSIC)
    val pinsRaw by rememberPreference(PlayerPinsKey, "")
    val castPlaces = if (buttonsStyle == PlayerButtonsStyle.CLASSIC) listOf(PinPlace.CLASSIC) else listOf(PinPlace.CONNECTED_TITLE, PinPlace.CONNECTED_ROW)
    val castInMenu = !songHeader && (castOffScreen || !PlayerPins.castPinned(PlayerPins.read(pinsRaw), castPlaces))
    val castLook = if (castInMenu) rememberCastLook() else null
    // The heart, while it is pinned nowhere in the style shown (#470: unpinned, it was nowhere at all): the song's own row
    // on top with its heart, as a queued song's menu has it. The small Classic player's one row always has its heart.
    val likeInMenu = !songHeader && !castOffScreen && !PlayerPins.pinned(PlayerPins.read(pinsRaw), castPlaces, PlayerPin.LIKE)

    val playerConnection = LocalPlayerConnection.current ?: return
    // A podcast episode (Unreleased.PODCASTS): the player's tools stay, and an episode's own entries take the song's,
    // played and marked, never liked, kept among the songs or made a radio; a like or a library place it had before
    // podcasts came can still be taken back. Its played mark is read for an episode only, never for a song.
    val episode = Unreleased.PODCASTS && playerConnection.service.episodes.isEpisode(mediaMetadata.id, mediaMetadata)
    val episodePlayed by rememberEpisodePlayed(mediaMetadata.id, episode)
    // Known as one from here on, a queued episode not played yet included: nothing done here is noted for the engine.
    LaunchedEffect(mediaMetadata.id, episode) { if (episode) playerConnection.service.episodes.know(mediaMetadata.id) }
    val playerVolume = playerConnection.service.playerVolume.collectAsState()
    val currentFormatState = remember(mediaMetadata.id) { database.format(mediaMetadata.id) }.collectAsState(initial = null)
    val currentFormat = currentFormatState.value
    val librarySong by remember(mediaMetadata.id) { database.song(mediaMetadata.id) }.collectAsState(initial = null)

    val download by remember(mediaMetadata.id) { downloadUtil.getDownload(mediaMetadata.id) }.collectAsState(initial = null)

    // Which editable playlists this song sits in, so it can be taken out from here. Removing was
    // only ever offered from the song list, so getting a track out of the playlist you were
    // listening to meant leaving the player, finding it again and opening a second menu.
    val syncMode by rememberEnumPreference(key = YtmSyncModeKey, defaultValue = SyncMode.RW)
    val playlistsContaining by remember(mediaMetadata.id) { database.playlistsContaining(mediaMetadata.id) }.collectAsState(initial = emptyList())
    // The dao already keeps out playlists the app can never edit. While sync is read only, an
    // editable synced playlist cannot be written to either, so only local ones stay offered here,
    // matching LocalPlaylistScreen's own editable rule.
    val inPlaylists = if (syncMode == SyncMode.RO) playlistsContaining.filter { it.playlist.isLocal } else playlistsContaining
    var showRemoveFromPlaylist by rememberSaveable { mutableStateOf(false) }

    val activityResultLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }

    var showChooseQueueDialog by rememberSaveable {
        mutableStateOf(false)
    }
    var showChoosePlaylistDialog by rememberSaveable {
        mutableStateOf(false)
    }
    var showSelectArtistDialog by rememberSaveable {
        mutableStateOf(false)
    }
    // Every credited artist, one with no page as a search for its name (ArtistLinks).
    val artists = remember(mediaMetadata) { mediaMetadata.artists.viewable() }
    // To the song's artist: one at once, several by the choice of them. View artist goes this way, and so does
    // the artist's name on the song's row on top of a queued song's menu (his ask of 27 Nov 2026).
    val openArtist: () -> Unit = {
        if (artists.size == 1) {
            ActivityLog.note(context, database, mediaMetadata.id, SignalKind.ARTIST_PAGE)
            artists[0].viewRoute { it.urlEncode() }?.let { navController.navigate(it) }
            playerBottomSheetState.collapseSoft()
            onDismiss()
        } else {
            showSelectArtistDialog = true
        }
    }


    var showPitchTempoDialog by rememberSaveable {
        mutableStateOf(false)
    }

    if (showPitchTempoDialog) {
        PitchTempoDialog(
            onDismiss = { showPitchTempoDialog = false }
        )
    }

    val (sleepTimerEnabled, sleepTimerTimeLeft) = rememberSleepTimerState(playerConnection)
    val mixEntry = if (Unreleased.AUTOMIX_EDITOR) rememberMixMenuEntry(mediaMetadata.id) else null
    val dontPlay = if (Unreleased.ARTIST_BLOCK) rememberDontPlay() else DontPlay.NONE

    var showSleepTimerDialog by remember {
        mutableStateOf(false)
    }

    if (showSleepTimerDialog) {
        SleepTimerDialog(playerConnection) { showSleepTimerDialog = false }
    }

    var showDetailsDialog by rememberSaveable {
        mutableStateOf(false)
    }

    var showSignalPath by rememberSaveable {
        mutableStateOf(false)
    }

    if (showSignalPath) {
        SignalPathDialog(
            currentFormat = currentFormat,
            local = mediaMetadata.isLocal,
            onDismiss = { showSignalPath = false },
        )
    }

    var showTogether by rememberSaveable {
        mutableStateOf(false)
    }

    if (showTogether) {
        TogetherSheet(onDismiss = { showTogether = false })
    }

    if (showDetailsDialog) {
        DetailsDialog(
            mediaMetadata = mediaMetadata,
            currentFormat = currentFormat,
            currentPlayCount = librarySong?.playCount?.fastSumBy { it.count } ?: 0,
            clipboardManager = clipboardManager,
            setVisibility = { showDetailsDialog = it }
        )
    }

    if (songHeader || likeInMenu) {
        // The like as stored, so the heart turns as soon as the row is written, and the snapshot
        // the queue holds until the song has a row of its own.
        val liked = librarySong?.song?.liked ?: mediaMetadata.liked
        val haptic = LocalHapticFeedback.current
        ListItem(
            title = mediaMetadata.title,
            // The artist and the length, as every song menu has them, the artist's name a way to the artist.
            subtitle = {
                val artistNames = mediaMetadata.artists.joinToString { it.name }
                val length = makeTimeString(mediaMetadata.duration * 1000L)
                if (artistNames.isNotEmpty()) {
                    Text(
                        text = artistNames,
                        color = MaterialTheme.colorScheme.secondary,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        // Shrinks before the length does, so a long line of artists never hides it.
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .clickable(enabled = artists.isNotEmpty(), onClickLabel = stringResource(R.string.view_artist), role = Role.Button) {
                                haptic.tapTick()
                                openArtist()
                            }
                    )
                }
                if (length.isNotEmpty()) {
                    Text(
                        // joinByBullet's bullet, the two lines being two texts.
                        text = if (artistNames.isNotEmpty()) " • $length" else length,
                        color = MaterialTheme.colorScheme.secondary,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                    )
                }
            },
            thumbnailContent = {
                ItemThumbnail(
                    thumbnailUrl = mediaMetadata.thumbnailUrl,
                    preferredSize = (ListThumbnailSize.value * LocalDensity.current.density).roundToInt(),
                    isActive = false,
                    isPlaying = false,
                    shape = RoundedCornerShape(ThumbnailCornerRadius),
                    modifier = Modifier.size(ListThumbnailSize)
                )
            },
            trailingContent = {
                // Greyed in its place on an episode, as the player's own hearts are, and a tap says why; a like it had
                // before podcasts came can still be taken back, with the song's heart below.
                if (episode && !liked) {
                    IconButton(onClick = { Toaster.show(context, R.string.pin_not_for_episode) }) {
                        Icon(
                            painter = painterResource(R.drawable.favorite_border),
                            tint = LocalContentColor.current.copy(alpha = 0.38f),
                            contentDescription = likeName(false)
                        )
                    }
                } else IconButton(
                    onClick = { likeFromQueue(database, playerConnection, mediaMetadata) }
                ) {
                    Icon(
                        painter = painterResource(if (liked) R.drawable.favorite else R.drawable.favorite_border),
                        tint = if (liked) MaterialTheme.colorScheme.error else LocalContentColor.current,
                        contentDescription = likeName(liked)
                    )
                }
            }
        )

        HorizontalDivider()
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(top = 24.dp, bottom = 6.dp)
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
            contentDescription = null,
            modifier = Modifier.size(28.dp)
        )

        // Past 100% the gain is applied to the samples rather than through player.volume, which
        // cannot exceed unity. Soft clipped, so pushing it hard compresses peaks instead of tearing
        // them. Battery use on Saver stops the bar at 100%, as it stops the sound there: the
        // samples go to the phone's low-power path untouched (BatteryUse.volume).
        val batteryMode = LocalBatteryMode.current
        val volumeCeiling = BatteryUse.volume(MAX_PLAYER_VOLUME, batteryMode)
        val volumeShown = remember(batteryMode, playerVolume) { { BatteryUse.volume(playerVolume.value, batteryMode) } }
        BigSeekBar(
            progressProvider = volumeShown,
            onProgressChange = { playerConnection.service.playerVolume.value = it },
            maxProgress = volumeCeiling,
            modifier = Modifier.weight(1f)
        )
    }

    GridMenu(
        kind = MenuKind.PLAYER,
        contentPadding = PaddingValues(
            start = 8.dp,
            top = 8.dp,
            end = 8.dp,
            bottom = 8.dp + WindowInsets.systemBars.asPaddingValues().calculateBottomPadding()
        )
    ) {
        if (!mediaMetadata.isLocal && !episode)
            GridMenuItem(
                icon = Icons.Rounded.Radio,
                title = R.string.start_radio
            ) {
                playerConnection.playQueue(YouTubeQueue.radio(mediaMetadata), isRadio = true, radioAsked = true)
                onDismiss()
            }
        // Play next, for a song in the queue (his report of 21 Dec 2026): not in the player's own menu, whose song is the
        // one playing. Where the song menus have it, after Start radio and before Add to queue: last in the menu, it had
        // to be looked for. Their own way too, so a guest in a room sends it to the room, and a song already further down
        // goes in as a copy while its row there stays.
        if (songHeader) {
            GridMenuItem(
                icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                title = R.string.play_next
            ) {
                onDismiss()
                playerConnection.enqueueNext(mediaMetadata.toMediaItem())
                sayPlaysNext(appScope, context, snackbarHostState, mediaMetadata.title)
            }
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
        // Only when there is somewhere to remove it from. With one playlist it acts straight away;
        // with several it has to ask, because guessing which one somebody meant would be a silent
        // edit to a playlist they were not looking at.
        if (inPlaylists.isNotEmpty()) {
            GridMenuItem(
                icon = Icons.Rounded.PlaylistRemove,
                title = R.string.remove_from_playlist
            ) {
                if (inPlaylists.size == 1) {
                    removeFromPlaylist(database, inPlaylists.first(), mediaMetadata.id)
                    onDismiss()
                } else {
                    showRemoveFromPlaylist = true
                }
            }
        }
        if (!mediaMetadata.isLocal)
            DownloadGridMenu(
                localDateTime = download,
                onDownload = {
                    database.transaction {
                        insert(mediaMetadata)
                    }
                    // An episode is downloaded by hand only, and teaches the engine nothing (Unreleased.PODCASTS).
                    if (!episode) ActivityLog.note(context, database, mediaMetadata.id, SignalKind.DOWNLOAD)
                    downloadUtil.download(mediaMetadata)
                },
                onRemoveDownload = {
                    downloadUtil.removeDownload(mediaMetadata.id)
                }
            )
        if (episode) {
            // Its own two in place of the library's: Mark as played or unplayed, and its podcast in place of its artist.
            episodeMarkItem(episodePlayed) { mark ->
                playerConnection.markEpisode(mediaMetadata.id, Episodes.showOf(mediaMetadata), mark)
                onDismiss()
            }
            // Put among the songs before podcasts came: it can still come out, never go back in.
            if (librarySong?.song?.inLibrary != null) {
                GridMenuItem(
                    icon = Icons.Rounded.LibraryAddCheck,
                    title = R.string.remove_from_library,
                ) {
                    playerConnection.service.toggleLibrary(mediaMetadata.id)
                    onDismiss()
                }
            }
        } else if (librarySong?.song?.inLibrary != null && !librarySong!!.song.isLocal) {
            GridMenuItem(
                icon = Icons.Rounded.LibraryAddCheck,
                title = R.string.remove_from_library,
            ) {
                database.query {
                    // Out of the library takes the like with it: an unlike, recorded before the write (0.13.5).
                    ActivityLog.unlikeNow(context, this, mediaMetadata.id)
                    toggleInLibrary(mediaMetadata.id, null)
                }
            }
        } else if (!mediaMetadata.isLocal) {
            GridMenuItem(
                icon = Icons.Rounded.LibraryAdd,
                title = R.string.add_to_library,
            ) {
                database.transaction {
                    insert(mediaMetadata)
                    toggleInLibrary(mediaMetadata.id, LocalDateTime.now())
                }
            }
        }
        if (episode) {
            goToPodcastItem(mediaMetadata) { route ->
                navController.navigate(route)
                playerBottomSheetState.collapseSoft()
                onDismiss()
            }
        } else if (artists.isNotEmpty()) {
            GridMenuItem(
                icon = R.drawable.artist,
                title = R.string.view_artist,
                onClick = openArtist
            )
        } else {
            // No artist to go to: the entry stays, greyed out, and says so (#150).
            GridMenuItem(
                icon = R.drawable.artist,
                title = R.string.no_artist_found,
                enabled = false
            ) {}
        }
        if (mediaMetadata.album != null && !mediaMetadata.isLocal) {
            GridMenuItem(
                icon = R.drawable.album,
                title = R.string.view_album
            ) {
                navController.navigate("album/${mediaMetadata.album.id}")
                playerBottomSheetState.collapseSoft()
                onDismiss()
            }
        }

        if (!mediaMetadata.isLocal)
            GridMenuItem(
                icon = Icons.Rounded.Share,
                title = R.string.share
            ) {
                // An episode's own link, noted nowhere (Unreleased.PODCASTS).
                if (episode) shareLink(episodeLink(mediaMetadata), onDismiss) else {
                    ActivityLog.note(context, database, mediaMetadata.id, SignalKind.SHARE)
                    shareLink(ShareLinks.song(mediaMetadata.id, mediaMetadata.title, mediaMetadata.artists.map { it.name }, mediaMetadata.duration, mediaMetadata.album != null), onDismiss)
                }
            }
        // A local file's folder, in the file manager (#150).
        if (mediaMetadata.isLocal && !mediaMetadata.localPath.isNullOrBlank())
            GridMenuItem(
                icon = Icons.Rounded.FolderOpen,
                title = R.string.open_file_location
            ) {
                OpenFileLocation.open(context, mediaMetadata.localPath)
                onDismiss()
            }
        GridMenuItem(
            icon = Icons.Rounded.Lyrics,
            title = R.string.toggle_lyrics
        ) {
            onDismiss()
            if (!showLyrics) ActivityLog.note(context, database, mediaMetadata.id, SignalKind.LYRICS)
            showLyrics = !showLyrics
        }
        GridMenuItem(
            icon = Icons.Rounded.Info,
            title = R.string.details
        ) {
            showDetailsDialog = true
        }
        SleepTimerGridMenu(
            sleepTimerTimeLeft = sleepTimerTimeLeft,
            enabled = sleepTimerEnabled
        ) {
            // The sheet either way: while a timer runs it shows the timer, with Stop timer in it.
            showSleepTimerDialog = true
        }
        GridMenuItem(
            icon = Icons.Rounded.Equalizer,
            title = R.string.equalizer
        ) {
            // The app's own equalizer, in every build since 0.12. The phone's panel, which this opened
            // before, is not there on most phones (a Pixel has none), so the button did nothing at all
            // ("equalizer doesn't work", an answer in the 0.13 poll, 31 Oct 2026).
            if (Unreleased.EQUALIZER) {
                navController.navigate("settings/player/equalizer")
                playerBottomSheetState.collapseSoft()
            } else {
                val intent = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
                    putExtra(AudioEffect.EXTRA_AUDIO_SESSION, playerConnection.service.exoPlayer.audioSessionId)
                    putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
                    putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
                }
                if (intent.resolveActivity(context.packageManager) != null) {
                    activityResultLauncher.launch(intent)
                }
            }
            onDismiss()
        }
        GridMenuItem(
            icon = Icons.Rounded.Tune,
            // Named for what it opens (it was "Advanced"): Varispeed's texts and TalkBack call it Tempo and Pitch.
            title = R.string.tempo_and_pitch
        ) {
            showPitchTempoDialog = true
        }
        // After the ones people know the place of: see the head tracking note below.
        GridMenuItem(
            icon = Icons.Rounded.Route,
            title = R.string.signal_path
        ) {
            showSignalPath = true
        }
        // Don't play this song, as in the song menus, where Block artist stands beside it: after
        // every item that is always there, before the ones only some moments have (DontPlay). The
        // song playing is passed over at once.
        if (Unreleased.ARTIST_BLOCK) {
            val held = dontPlay.has(mediaMetadata.id)
            dontPlayMenuItem(held, dislike = DislikePlan.shown(Unreleased.DISLIKE, mediaMetadata.isLocal)) {
                toggleDontPlay(context, database, mediaMetadata, held, downloadUtil, liked = librarySong?.song?.liked == true)
                onDismiss()
            }
        }
        if (togetherAvailable) {
            GridMenuItem(
                icon = Icons.Rounded.Group,
                title = R.string.together_title
            ) {
                showTogether = true
            }
        }
        if (castLook != null) {
            GridMenuItem(
                icon = castLook.icon,
                title = R.string.cast
            ) {
                castLook.open()
                onDismiss()
            }
        }
        // Mix: the change from this song into the next, shaped by hand, only while a Mix queue
        // plays, so after every item that is always there. Just after a change it opens that one.
        // It opens on Simple, a sheet over the player, so the player stays open under it.
        if (Unreleased.AUTOMIX_EDITOR) {
            if (mixEntry != null) {
                GridMenuItem(
                    icon = R.drawable.ic_mix,
                    title = if (mixEntry.last) R.string.mix_edit_last_transition else R.string.mix_edit_transition,
                ) {
                    navController.openMixEditor(mixEntry.pair)
                    onDismiss()
                }
            }
        }
        // Last, and only while something is actually tracking. It belongs in this menu because the
        // moment you want it is the moment you are listening, but it does not belong above items
        // people already know the position of: a menu that moves under someone is worse than one
        // that is missing something.
        if (playerConnection.service.headTracking.isRunning) {
            GridMenuItem(
                icon = Icons.Rounded.FilterCenterFocus,
                title = R.string.head_tracking_recentre
            ) {
                playerConnection.service.headTracking.recentre()
                onDismiss()
            }
        }
    }

    /**
     * ---------------------------
     * Dialogs
     * ---------------------------
     */

    if (showChooseQueueDialog) {
        AddToQueueDialog(
            songs = { listOf(mediaMetadata) },
            onAdd = { queueName ->
                val q = playerConnection.service.queueBoard.addQueue(
                    queueName,
                    listOf(mediaMetadata),
                    forceInsert = true,
                    delta = false,
                    origin = PlayOrigin.QUEUE
                )
                q?.let {
                    playerConnection.service.queueBoard.setCurrQueue(it)
                }
            },
            onDismiss = {
                showChooseQueueDialog = false
                onDismiss() // here we dismiss since we switch to the queue anyways
            }
        )
    }

    if (showRemoveFromPlaylist) {
        ListDialog(onDismiss = { showRemoveFromPlaylist = false }) {
            items(inPlaylists) { playlist ->
                ListItem(
                    title = playlist.playlist.name,
                    thumbnailContent = {
                        Image(
                            imageVector = Icons.Rounded.PlaylistRemove,
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onBackground),
                            modifier = Modifier.size(ListThumbnailSize)
                        )
                    },
                    modifier = Modifier.clickable {
                        showRemoveFromPlaylist = false
                        removeFromPlaylist(database, playlist, mediaMetadata.id)
                        onDismiss()
                    }
                )
            }
        }
    }

    if (showChoosePlaylistDialog) {
        AddToPlaylistDialog(
            navController = navController,
            songIds = listOf(mediaMetadata.id),
            onPreAdd = { playlist ->
                // Written before this returns, as YouTubeSongMenu does: the add needs the row (#62).
                database.transactionNow {
                    insert(mediaMetadata)
                }
                if (!episode) ActivityLog.note(context, database, mediaMetadata.id, SignalKind.ADD_TO_PLAYLIST)

                playlist.playlist.browseId?.let { YouTube.addToPlaylist(it, mediaMetadata.id) }

                listOf(mediaMetadata.id)
            },
            onDismiss = {
                showChoosePlaylistDialog = false
            }
        )
    }

    if (showSelectArtistDialog) {
        ArtistDialog(
            navController = navController,
            artists = artists,
            onDismiss = {
                playerBottomSheetState.collapseSoft()
                showSelectArtistDialog = false
            },
            onOpened = onDismiss,
        )
    }

}

@Composable
fun PitchTempoDialog(
    onDismiss: () -> Unit,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    // Varispeed (Settings > Player and audio): the pitch follows the speed, so the speed is the one row, as in
    // Metrolist, where the ask comes from.
    val (varispeed) = rememberPreference(VarispeedKey, defaultValue = false)
    val linked = Unreleased.VARISPEED && varispeed
    var tempo by remember {
        mutableFloatStateOf(playerConnection.player.playbackParameters.speed)
    }
    var transposeValue by remember {
        mutableIntStateOf(round(12 * log2(playerConnection.player.playbackParameters.pitch)).toInt())
    }
    val updatePlaybackParameters = {
        playerConnection.player.playbackParameters = Varispeed.parameters(tempo, transposeValue, linked)
    }
    // A speed set from somewhere else (a media controller) kept its pitch: linked again when the dialog opens.
    LaunchedEffect(linked) {
        if (linked && playerConnection.player.playbackParameters.pitch != tempo) updatePlaybackParameters()
    }

    AlertDialog(
        properties = DialogProperties(usePlatformDefaultWidth = false),
        onDismissRequest = onDismiss,
        dismissButton = {
            TextButton(
                onClick = {
                    tempo = 1f
                    transposeValue = 0
                    updatePlaybackParameters()
                }
            ) {
                Text(stringResource(R.string.reset))
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss
            ) {
                Text(stringResource(android.R.string.ok))
            }
        },
        text = {
            Column {
                ValueAdjuster(
                    icon = Icons.Rounded.SlowMotionVideo,
                    currentValue = tempo,
                    values = TEMPO_STEPS,
                    onValueUpdate = {
                        tempo = it
                        updatePlaybackParameters()
                    },
                    valueText = { "x$it" },
                    downName = stringResource(R.string.tempo_slower),
                    upName = stringResource(R.string.tempo_faster),
                    modifier = if (linked) Modifier else Modifier.padding(bottom = 12.dp)
                )
                if (!linked) ValueAdjuster(
                    icon = Icons.Rounded.Tune,
                    currentValue = transposeValue,
                    values = (-12..12).toList(),
                    onValueUpdate = {
                        transposeValue = it
                        updatePlaybackParameters()
                    },
                    valueText = { "${if (it > 0) "+" else ""}$it" },
                    downName = stringResource(R.string.pitch_lower),
                    upName = stringResource(R.string.pitch_higher),
                )
            }
        }
    )
}

/**
 * Tempo and Pitch's speeds: 1% at a time from 0.90 to 1.10, where a song is nudged a little faster
 * or slower, and 5% beyond, so a big change is not fifty taps (his ask of 6 Nov 2026, "change a
 * song's bpm by little bits"). Whole percents, so each is exact and shown as it is.
 */
internal val TEMPO_STEPS: List<Float> = ((25..85 step 5) + (90..110) + (115..200 step 5)).map { it / 100f }

/**
 * The value one step below or above [current] on [values], which run upwards, also when [current]
 * is not on them: the steps went by its place in the list, -1 for a speed off the 0.05 grid (one a
 * media controller can set), and "-" then asked for the place before the first and closed the app.
 */
internal fun <T : Comparable<T>> stepValue(values: List<T>, current: T, up: Boolean): T? =
    if (up) values.firstOrNull { it > current } else values.lastOrNull { it < current }

@Composable
fun <T : Comparable<T>> ValueAdjuster(
    icon: ImageVector,
    currentValue: T,
    values: List<T>,
    onValueUpdate: (T) -> Unit,
    valueText: (T) -> String,
    // What TalkBack says for the two buttons, which were only "Button" (the walks of 19 Nov 2026).
    downName: String,
    upName: String,
    modifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(28.dp)
        )

        val haptic = LocalHapticFeedback.current
        IconButton(
            enabled = stepValue(values, currentValue, up = false) != null,
            onClick = {
                haptic.tapTick()
                stepValue(values, currentValue, up = false)?.let(onValueUpdate)
            }
        ) {
            Icon(
                imageVector = Icons.Rounded.RemoveCircleOutline,
                contentDescription = downName
            )
        }

        Text(
            text = valueText(currentValue),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(80.dp)
        )

        IconButton(
            enabled = stepValue(values, currentValue, up = true) != null,
            onClick = {
                haptic.tapTick()
                stepValue(values, currentValue, up = true)?.let(onValueUpdate)
            }
        ) {
            Icon(
                imageVector = Icons.Rounded.AddCircleOutline,
                contentDescription = upName
            )
        }
    }
}

/**
 * Takes one song out of one playlist, locally and remotely.
 *
 * The move to the end before deleting is what SongMenu does and is not decoration: positions are
 * dense and the reorder query shifts everything after the removed row, so deleting in place leaves
 * a gap that later sorts trip over.
 */
internal fun removeFromPlaylist(
    database: MusicDatabase,
    playlist: Playlist,
    songId: String,
) {
    // On a scope of its own, as SongMenu's remove is: the menu closes on the same tap, and its own
    // scope ended a frame later, taking the YouTube request with it, so the next sync put the song
    // back in the playlist. Caught, since nothing above this scope would catch it.
    CoroutineScope(syncCoroutine).launch {
        runCatching {
            val map = database.playlistSongMap(playlist.id, songId).first() ?: return@launch
            database.transaction {
                move(map.playlistId, map.position, Int.MAX_VALUE)
                delete(map.copy(position = Int.MAX_VALUE))
            }
            playlist.playlist.browseId?.let { browseId ->
                map.setVideoId?.let { setVideoId ->
                    YouTube.removeFromPlaylist(browseId, songId, setVideoId)
                }
            }
        }.onFailure { Log.w("PlayerMenu", "Could not remove the song from the playlist", it) }
    }
}
