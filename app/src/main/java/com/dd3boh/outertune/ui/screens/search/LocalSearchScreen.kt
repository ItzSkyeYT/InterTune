package com.dd3boh.outertune.ui.screens.search

import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.dd3boh.outertune.LocalPlayerAwareWindowInsets
import com.dd3boh.outertune.constants.PlayOrigin
import com.dd3boh.outertune.LocalPlayerConnection
import com.dd3boh.outertune.LocalSnackbarHostState
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.CONTENT_TYPE_LIST
import com.dd3boh.outertune.constants.ListItemHeight
import com.dd3boh.outertune.constants.ListThumbnailSize
import com.dd3boh.outertune.constants.SwipeToQueueKey
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.db.entities.Album
import com.dd3boh.outertune.db.entities.Artist
import com.dd3boh.outertune.db.entities.Playlist
import com.dd3boh.outertune.db.entities.Song
import com.dd3boh.outertune.models.toMediaMetadata
import com.dd3boh.outertune.playback.queues.ListQueue
import com.dd3boh.outertune.playback.queues.YouTubeQueue
import com.dd3boh.outertune.ui.component.ChipsRow
import com.dd3boh.outertune.ui.component.EmptyPlaceholder
import com.dd3boh.outertune.ui.component.LazyColumnScrollbar
import com.dd3boh.outertune.ui.component.items.AlbumListItem
import com.dd3boh.outertune.ui.component.items.ArtistListItem
import com.dd3boh.outertune.ui.component.items.PlaylistListItem
import com.dd3boh.outertune.ui.component.items.SongListItem
import com.dd3boh.outertune.utils.rememberPreference
import com.dd3boh.outertune.viewmodels.LocalFilter
import com.dd3boh.outertune.viewmodels.LocalSearchViewModel
import com.dd3boh.outertune.ui.utils.itemsInColumns
import com.dd3boh.outertune.ui.utils.rememberListColumns
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlin.math.roundToInt

@OptIn(FlowPreview::class)
@Composable
fun LocalSearchScreen(
    query: String,
    navController: NavController,
    onDismiss: () -> Unit,
    /** The same words searched on YouTube Music, offered when the library has nothing for them. */
    onSearchOnline: ((String) -> Unit)? = null,
    viewModel: LocalSearchViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val playerConnection = LocalPlayerConnection.current ?: return

    val swipeEnabled by rememberPreference(SwipeToQueueKey, true)

    val isPlaying by playerConnection.isPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()

    val searchFilter by viewModel.filter.collectAsState()
    val result by viewModel.result.collectAsState()
    // On this phone (Unreleased.LOCAL_FILES_SEARCH): offered once the library holds a music file of the phone.
    val phoneFiles by viewModel.phoneFiles.collectAsState()
    val onPhone by viewModel.onPhone.collectAsState()

    val lazyListState = rememberLazyListState()
    val snackbarHostState = LocalSnackbarHostState.current

    // Only when the listener drags the results, as in OnlineSearchScreen. The scroll offset also
    // moves when the results change under it, so watching it closed the keyboard mid-typing.
    LaunchedEffect(lazyListState.interactionSource) {
        lazyListState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) keyboardController?.hide()
        }
    }

    LaunchedEffect(query) {
        snapshotFlow { query }.debounce { 300L }.collectLatest {
            viewModel.query.value = query
        }
    }

    Column(
        modifier = Modifier
            .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
    ) {
        ChipsRow(
            chips = listOf(
                LocalFilter.ALL to stringResource(R.string.filter_all),
                LocalFilter.SONG to stringResource(R.string.filter_songs),
                LocalFilter.ALBUM to stringResource(R.string.filter_albums),
                LocalFilter.ARTIST to stringResource(R.string.filter_artists),
                LocalFilter.PLAYLIST to stringResource(R.string.filter_playlists)
            ),
            currentValue = searchFilter,
            onValueUpdate = { viewModel.filter.value = it },
            // At the end of the row, so no chip moves: lit beside a kind, it keeps that kind to what is on the phone.
            trailing = if (LocalFilesSearch.chipOffered(Unreleased.LOCAL_FILES_SEARCH, phoneFiles)) (@Composable {
                OnThisPhoneChip(selected = onPhone, onClick = { viewModel.onPhone.value = !onPhone })
            }) else null,
        )

        // Two rows abreast when the phone is on its side, one otherwise (Landscape.kt).
        val columns = rememberListColumns()
        LazyColumn(
            state = lazyListState,
//            contentPadding = LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom + WindowInsetsSides.Start).asPaddingValues(),
            modifier = Modifier.weight(1f)
        ) {
            result.map.forEach { (filter, items) ->
                if (result.filter == LocalFilter.ALL) {
                    item(
                        key = filter
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(ListItemHeight)
                                .clickable { viewModel.filter.value = filter }
                                .padding(start = 12.dp, end = 18.dp)
                        ) {
                            Text(
                                text = stringResource(
                                    when (filter) {
                                        LocalFilter.SONG -> R.string.filter_songs
                                        LocalFilter.ALBUM -> R.string.filter_albums
                                        LocalFilter.ARTIST -> R.string.filter_artists
                                        LocalFilter.PLAYLIST -> R.string.filter_playlists
                                        LocalFilter.ALL -> error("")
                                    }
                                ),
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.weight(1f)
                            )

                            Icon(
                                Icons.AutoMirrored.Rounded.NavigateNext,
                                contentDescription = null
                            )
                        }
                    }
                }

                val thumbnailSize = (ListThumbnailSize.value * density.density).roundToInt()
                itemsInColumns(
                    items = items,
                    columns = columns,
                    key = { _, item -> item.id },
                    contentType = { _, _ -> CONTENT_TYPE_LIST }
                ) { _, item ->
                    when (item) {
                        is Song -> {
                            SongListItem(
                                song = item,
                                navController = navController,
                                snackbarHostState = snackbarHostState,

                                isActive = item.id == mediaMetadata?.id,
                                isPlaying = isPlaying,
                                inSelectMode = false,
                                isSelected = false,
                                onSelectedChange = { },
                                swipeEnabled = swipeEnabled,

                                thumbnailSize = thumbnailSize,
                                onPlay = {
                                    // Play the song that was tapped, not the search.
                                    //
                                    // Queueing every other result behind it is what online search
                                    // did until 4 Sep, and it is the one behaviour nobody asks
                                    // for: search "3am", tap one, get nineteen unrelated songs
                                    // called "3am" queued after it.
                                    //
                                    // Online search continues into a radio. That needs a YouTube
                                    // id, which a local file does not have, so a song that lives
                                    // only on the device plays on its own and stops. Anything with
                                    // a YouTube id gets the same radio as everywhere else.
                                    val metadata = item.toMediaMetadata()
                                    if (metadata.isLocal) {
                                        playerConnection.playQueue(
                                            ListQueue(
                                                title = metadata.title,
                                                items = listOf(metadata),
                                            ),
                                            origin = PlayOrigin.SEARCH,
                                        )
                                    } else {
                                        playerConnection.playQueue(
                                            YouTubeQueue.radio(metadata),
                                            isRadio = true,
                                            origin = PlayOrigin.SEARCH,
                                        )
                                    }
                                },
                                modifier = Modifier.animateItem()
                            )
                        }

                        is Album -> AlbumListItem(
                            album = item,
                            isActive = item.id == mediaMetadata?.album?.id,
                            isPlaying = isPlaying,
                            modifier = Modifier
                                .clickable {
                                    onDismiss()
                                    navController.navigate("album/${item.id}")
                                }
                                .animateItem()
                        )

                        is Artist -> ArtistListItem(
                            artist = item,
                            modifier = Modifier
                                .clickable {
                                    onDismiss()
                                    navController.navigate("artist/${item.id}")
                                }
                                .animateItem()
                        )

                        is Playlist -> PlaylistListItem(
                            playlist = item,
                            modifier = Modifier
                                .clickable {
                                    onDismiss()
                                    navController.navigate(item.navigationRoute)
                                }
                                .animateItem()
                        )
                    }
                }
            }

            if (result.query.isNotEmpty() && result.map.isEmpty()) {
                item(
                    key = "no_result"
                ) {
                    // Says where it looked, and offers the other search for the same words: with the
                    // bar on the library, a song that is not saved was only ever "No results found"
                    // (#200), and nothing on the page said that YouTube Music was not asked. That line
                    // stays, in the 41 languages it has; the place it looked goes under it under All and
                    // Songs (saysNotInLibrary), a new text as nothing translated says it, and the button
                    // wears the bar's own translated words.
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem()
                    ) {
                        EmptyPlaceholder(
                            icon = Icons.Rounded.Search,
                            text = stringResource(R.string.no_results_found),
                        )
                        if (saysNotInLibrary(result.filter, result.onPhone)) {
                            Text(
                                text = stringResource(R.string.library_search_none),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )
                        }
                        if (onSearchOnline != null) {
                            TextButton(onClick = { onSearchOnline(result.query) }) {
                                Icon(
                                    imageVector = Icons.Rounded.Language,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(searchOnlineLabel(stringResource(R.string.search_yt_music)))
                            }
                        }
                    }
                }
            }
        }
    }
    LazyColumnScrollbar(
        state = lazyListState,
    )
}

/**
 * The button that searches YouTube Music for the same words, in the words the search bar shows for
 * it, translated in some 40 languages, without the bar's trailing "…": the button searches at once,
 * nothing more is asked.
 */
internal fun searchOnlineLabel(barText: String): String = barText.trimEnd('…', '.', ' ', '\u00A0')

/**
 * The button that turns a failed search on YouTube Music to the library with the same words (FailedNote,
 * Unreleased.LOCAL_FILES_SEARCH): the words the bar shows for the library's search, translated wherever the bar is,
 * without their "…", as [searchOnlineLabel] has YouTube Music's.
 */
internal fun searchLibraryLabel(barText: String): String = searchOnlineLabel(barText)

/**
 * Whether an empty search under [filter] says the song is not in the library: under All and Songs
 * only. Under Albums, Artists or Playlists it finds nothing for a song that is in the library ("c"
 * under Albums), and saying it is not there was untrue. Nor under On this phone ([onPhone],
 * Unreleased.LOCAL_FILES_SEARCH): a song of the library that is no file on the phone is not found there.
 */
internal fun saysNotInLibrary(filter: LocalFilter, onPhone: Boolean = false): Boolean =
    !onPhone && (filter == LocalFilter.ALL || filter == LocalFilter.SONG)

/**
 * On this phone, at the end of the library search's chips (Unreleased.LOCAL_FILES_SEARCH): drawn as the row's chips are
 * (ChipsRow), with the phone before its words, as it is a place and not a kind. A tap lights it or puts it out; the kind
 * lit beside it stays.
 */
@Composable
private fun OnThisPhoneChip(selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        label = { Text(stringResource(R.string.on_this_phone)) },
        selected = selected,
        colors = FilterChipDefaults.filterChipColors(containerColor = MaterialTheme.colorScheme.surface),
        onClick = onClick,
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.Smartphone,
                contentDescription = null,
                modifier = Modifier.size(FilterChipDefaults.IconSize)
            )
        }
    )
}
