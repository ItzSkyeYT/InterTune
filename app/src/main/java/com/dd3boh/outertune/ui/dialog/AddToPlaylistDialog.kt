package com.dd3boh.outertune.ui.dialog

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.IndeterminateCheckBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.dd3boh.outertune.LocalDatabase
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.ListThumbnailSize
import com.dd3boh.outertune.constants.PlaylistFilter
import com.dd3boh.outertune.constants.LibraryCustomOrderKey
import com.dd3boh.outertune.constants.PlaylistCustomOrderKey
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.models.LibraryOrder
import com.dd3boh.outertune.models.PlaylistOrder
import com.dd3boh.outertune.constants.PlaylistSortDescendingKey
import com.dd3boh.outertune.constants.PlaylistSortType
import com.dd3boh.outertune.constants.PlaylistSortTypeKey
import com.dd3boh.outertune.constants.SyncMode
import com.dd3boh.outertune.constants.YtmSyncModeKey
import com.dd3boh.outertune.db.MusicDatabase
import com.dd3boh.outertune.db.daos.anyLocalSong
import com.dd3boh.outertune.db.daos.playlistDuplicatesChunked
import com.dd3boh.outertune.db.daos.playlistIdBySongsChunked
import com.dd3boh.outertune.db.entities.Playlist
import com.dd3boh.outertune.ui.component.SortHeader
import com.dd3boh.outertune.ui.component.items.ListItem
import com.dd3boh.outertune.ui.component.items.PlaylistListItem
import com.dd3boh.outertune.utils.rememberEnumPreference
import com.dd3boh.outertune.utils.rememberPreference
import com.zionhuang.innertube.YouTube
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.dd3boh.outertune.utils.NotSaved
import com.dd3boh.outertune.utils.Toaster

@Composable
fun AddToPlaylistDialog(
    navController: NavController,
    allowSyncing: Boolean = true,
    initialTextFieldValue: String? = null,
    songIds: List<String>?, // song ids to insert.
    /**
     * Runs on the IO dispatcher once a playlist is picked, before the songs are written. Whatever
     * it has to do for the songs to exist, their rows in the song table, must be committed when it
     * returns: write with transactionNow, not with transaction or query, which only queue the
     * write and let the add overtake it (#62). When [songIds] is null the ids it returns are the
     * songs.
     */
    onPreAdd: (suspend (Playlist) -> List<String>)? = null,
    /** Called once songs have actually gone into the playlist, and not when the person cancels or none could be added. */
    onAdded: ((Playlist) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val coroutineScope = rememberCoroutineScope()

    val (storedSortType, onSortTypeChange) = rememberEnumPreference(PlaylistSortTypeKey, PlaylistSortType.CREATE_DATE)
    val sortType = if (storedSortType == PlaylistSortType.CUSTOM && !Unreleased.PLAYLIST_ORDER) PlaylistSortType.CREATE_DATE else storedSortType
    // In Custom order, the library's own: the playlists in the order dragged there or on the Library page.
    val customOrder by rememberPreference(PlaylistCustomOrderKey, "")
    val libraryOrder by rememberPreference(LibraryCustomOrderKey, "")
    val (sortDescending, onSortDescendingChange) = rememberPreference(PlaylistSortDescendingKey, true)
    val syncMode by rememberEnumPreference(key = YtmSyncModeKey, defaultValue = SyncMode.RW)

    var playlists by remember {
        mutableStateOf(emptyList<Playlist>())
    }
    var showCreatePlaylistDialog by rememberSaveable {
        mutableStateOf(false)
    }

    var showDuplicateDialog by remember {
        mutableStateOf(false)
    }
    var selectedPlaylist by remember {
        mutableStateOf<Playlist?>(null)
    }
    // A caller that passes no ids gets them from onPreAdd on every pick, not only the first: the
    // recognition screen's list grows while the picker is open, and a second pick after a cancelled
    // duplicates prompt used the list as it was the first time.
    val idsFromPreAdd = songIds == null
    // Keyed on the ids passed in. A caller still loading its songs, a folder or an album not yet
    // stored, opens the picker with none and passes them once they are in, and the picker kept
    // the list it was opened with, so a pick added nothing.
    var songIds by remember(songIds) {
        mutableStateOf<List<String>?>(songIds) // list is not saveable
    }
    var playlistIdsSongParticipation by remember {
        mutableStateOf<Set<String>?>(null)
    }
    var duplicates by remember {
        mutableStateOf(emptyList<String>())
    }
    // Whether a file from this phone is among the songs. The note under Create playlist is only
    // about those, and everyone was shown it every time.
    var localAmongSongs by remember {
        mutableStateOf(false)
    }

    // Read again when the sort is changed here: it was read once, so a new sort showed nothing new.
    LaunchedEffect(sortType, sortDescending, customOrder, libraryOrder) {
        val custom = sortType == PlaylistSortType.CUSTOM
        val variant = if (syncMode == SyncMode.RO) 1 else 2
        database.playlists(PlaylistFilter.LIBRARY, sortType, sortDescending && !custom, variant).collect {
            playlists = if (custom) PlaylistOrder.apply(it, LibraryOrder.playlistIds(LibraryOrder.saved(libraryOrder, customOrder))) { p -> p.id } else it
        }
    }

    LaunchedEffect(playlists, songIds) {
        coroutineScope.launch(Dispatchers.IO) {
            songIds?.let { s ->
                playlistIdsSongParticipation = database.playlistIdBySongsChunked(s)
            }
        }
    }

    // Asked on IO, set here on the main thread: the note is a row of the list below. Set from IO, it
    // could land in the middle of the list's measure, which then asked for a row that was not there yet
    // and closed the app (#473, opened from Folders, where every song is a file).
    LaunchedEffect(songIds) {
        localAmongSongs = songIds?.let { s -> withContext(Dispatchers.IO) { database.anyLocalSong(s) } } ?: false
    }

    ListDialog(
        onDismiss = onDismiss
    ) {
        item {
            ListItem(
                title = stringResource(R.string.create_playlist),
                thumbnailContent = {
                    Image(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onBackground),
                        modifier = Modifier.size(ListThumbnailSize)
                    )
                },
                modifier = Modifier.clickable {
                    showCreatePlaylistDialog = true
                }
            )
        }

        if (localAmongSongs) {
            item {
                InfoLabel(
                    text = stringResource(R.string.playlist_add_local_to_synced_note),
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
            }
        }

        item {
            SortHeader(
                sortType = sortType,
                sortDescending = sortDescending,
                onSortTypeChange = onSortTypeChange,
                onSortDescendingChange = onSortDescendingChange,
                sortTypeText = { sortType ->
                    when (sortType) {
                        PlaylistSortType.CREATE_DATE -> R.string.sort_by_create_date
                        PlaylistSortType.NAME -> R.string.sort_by_name
                        PlaylistSortType.SONG_COUNT -> R.string.sort_by_song_count
                        PlaylistSortType.CUSTOM -> R.string.sort_by_custom
                    }
                },
                modifier = Modifier
                    .padding(horizontal = 16.dp),
                offered = { it != PlaylistSortType.CUSTOM || Unreleased.PLAYLIST_ORDER },
            )
        }

        items(playlists) { playlist ->
            PlaylistListItem(
                playlist = playlist,
                trailingContent = {
                    val inPlaylist =
                        playlistIdsSongParticipation != null && playlist.id in playlistIdsSongParticipation!!
                    // TODO: checkmark box for all songs in playlist for multiselect
                    val icon =
                        if (inPlaylist && songIds?.size == 1) {
                            Icons.Rounded.CheckBox
                        } else if (inPlaylist) {
                            Icons.Rounded.IndeterminateCheckBox
                        } else {
                            Icons.Rounded.CheckBoxOutlineBlank
                        }

                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(end = 8.dp)
                    )
                },
                modifier = Modifier.clickable {
                    selectedPlaylist = playlist
                    coroutineScope.launch(Dispatchers.IO) {
                        // Said rather than thrown: a full phone fails the writes, and this scope
                        // has no handler, so the app closed (see NotSaved).
                        try {
                            if (onPreAdd != null) {
                                val result = onPreAdd(playlist)
                                if (idsFromPreAdd || songIds == null) {
                                    songIds = result
                                }
                            }
                            val ids = songIds!!
                            duplicates = database.playlistDuplicatesChunked(playlist.id, ids)
                            if (duplicates.isNotEmpty()) {
                                showDuplicateDialog = true
                            } else {
                                onDismiss()
                                addAndSay(context, database, playlist, ids, onAdded)
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            NotSaved.say(context, e)
                        }
                    }
                }
            )
        }

        if (syncMode == SyncMode.RO) {
            item {
                TextButton(
                    onClick = {
                        navController.navigate("settings/account_sync")
                        onDismiss()
                    }
                ) {
                    Text(
                        text = stringResource(R.string.playlist_missing_note),
                        color = MaterialTheme.colorScheme.error,
                        fontSize = TextUnit(12F, TextUnitType.Sp),
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                }
            }
        }
    }

    if (showCreatePlaylistDialog) {
        CreatePlaylistDialog(
            onDismiss = { showCreatePlaylistDialog = false },
            initialTextFieldValue = initialTextFieldValue,
            allowSyncing = allowSyncing
        )
    }

    // duplicate songs warning
    if (showDuplicateDialog) {
        DefaultDialog(
            title = { Text(stringResource(R.string.duplicates)) },
            buttons = {
                TextButton(
                    onClick = {
                        showDuplicateDialog = false
                        onDismiss()
                        val playlist = selectedPlaylist!!
                        val ids = songIds!!.filter { !duplicates.contains(it) }
                        CoroutineScope(Dispatchers.IO).launch { addAndSay(context, database, playlist, ids, onAdded) }
                    }
                ) {
                    Text(stringResource(R.string.skip_duplicates))
                }

                TextButton(
                    onClick = {
                        showDuplicateDialog = false
                        onDismiss()
                        val playlist = selectedPlaylist!!
                        val ids = songIds!!
                        CoroutineScope(Dispatchers.IO).launch { addAndSay(context, database, playlist, ids, onAdded) }
                    }
                ) {
                    Text(stringResource(R.string.add_anyway))
                }

                TextButton(
                    onClick = {
                        showDuplicateDialog = false
                    }
                ) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
            onDismiss = {
                showDuplicateDialog = false
            }
        ) {
            Text(
                text = if (duplicates.size == 1) {
                    stringResource(R.string.duplicates_description_single)
                } else {
                    stringResource(R.string.duplicates_description_multiple, duplicates.size)
                },
                textAlign = TextAlign.Start,
                modifier = Modifier.align(Alignment.Start)
            )
        }
    }
}

/**
 * Writes [ids] into [playlist], and then tells the person if some could not go in, calls [onAdded]
 * and mirrors what did go in to YouTube. The one place the picker adds, for its three ways in: a
 * pick, and Skip duplicates and Add anyway on the duplicates prompt. The prompt's two used to queue
 * the write with a plain database.transaction and call onAdded and the push before it had run.
 *
 * Has to be called from a background thread, and the dialog is gone by the time it runs, and its
 * scope with it, so the toast goes through the main looper and not through a coroutine that
 * would already be cancelled. The database leaves out a song that is not a row in the song table
 * and everything if the playlist is gone, rather than failing on a foreign key and closing the
 * app (#62); the sizes say how many, and nobody is told something went in that did not.
 *
 * Smart Shuffle's plus in the queue sheet (Unreleased.SMART_SHUFFLE) adds through here too, in one tap, to the playlist
 * its queue was started from when the picker would offer it: the listener's tap is the only way a song goes in.
 */
internal fun addAndSay(
    context: Context,
    database: MusicDatabase,
    playlist: Playlist,
    ids: List<String>,
    onAdded: ((Playlist) -> Unit)?,
) {
    // The duplicates prompt's buttons call this on a scope with no handler: a failed write is
    // said, not thrown (see NotSaved).
    val written = try {
        database.addSongToPlaylist(playlist, ids)
    } catch (e: Exception) {
        NotSaved.say(context, e)
        return
    }
    val left = ids.size - written.size
    if (left > 0) {
        val app = context.applicationContext
        Handler(Looper.getMainLooper()).post {
            Toaster.show(app, app.resources.getQuantityString(R.plurals.playlist_add_skipped, left, left), Toast.LENGTH_LONG)
        }
    }
    // An add of nothing at all still counts (every song of a skip-duplicates pick may be a
    // duplicate), but one that was asked for songs and got none in does not.
    if (ids.isEmpty() || written.isNotEmpty()) onAdded?.invoke(playlist)
    pushToYouTube(playlist, written)
}

/**
 * Mirrors an add to a YouTube playlist. On a scope of its own, because the dialog's goes when the
 * dialog closes, which is straight after the add, and a push cut short leaves the songs local only,
 * where the next sync takes them out again. The duplicates prompt's two add buttons used to push
 * nothing at all. Saved twice's Undo puts songs back into a playlist through here too.
 */
fun pushToYouTube(playlist: Playlist, songIds: List<String>) {
    if (playlist.playlist.isLocal) return
    val browseId = playlist.playlist.browseId ?: return
    CoroutineScope(Dispatchers.IO).launch {
        songIds.forEach { YouTube.addToPlaylist(browseId, it) }
    }
}
