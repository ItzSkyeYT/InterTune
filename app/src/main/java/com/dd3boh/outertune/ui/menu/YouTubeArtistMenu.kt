package com.dd3boh.outertune.ui.menu

import android.content.Intent
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.systemBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.dd3boh.outertune.LocalDatabase
import com.dd3boh.outertune.LocalPlayerConnection
import com.dd3boh.outertune.R
import com.dd3boh.outertune.db.entities.ArtistEntity
import com.dd3boh.outertune.models.AiFilter
import com.dd3boh.outertune.playback.queues.YouTubeQueue
import com.dd3boh.outertune.ui.component.button.IconButton
import com.dd3boh.outertune.ui.component.items.YouTubeListItem
import com.dd3boh.outertune.utils.shareSheet
import com.zionhuang.innertube.models.ArtistItem
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalHapticFeedback
import com.dd3boh.outertune.ui.component.tapTick
import com.dd3boh.outertune.ui.player.likeName
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dd3boh.outertune.utils.reportException
import com.zionhuang.innertube.YouTube

@Composable
fun YouTubeArtistMenu(
    artist: ArtistItem,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val libraryArtist by remember(artist.id) { database.artist(artist.id) }.collectAsState(initial = null)
    val aiFilter by AiFilter.changes.collectAsState()
    val scope = rememberCoroutineScope()

    // An artist from the library or a search result can come without its Shuffle and Radio (9 Dec 2026), and the
    // menu showed neither. Its page gives them, so it is asked once the menu opens, as YouTubeAlbumMenu asks for an
    // album's songs.
    var fromPage by remember(artist.id) { mutableStateOf<ArtistItem?>(null) }
    LaunchedEffect(artist.id) {
        if (artist.radioEndpoint == null || artist.shuffleEndpoint == null) {
            YouTube.artist(artist.id).onSuccess { fromPage = it.artist }.onFailure { reportException(it) }
        }
    }
    val radioEndpoint = artist.radioEndpoint ?: fromPage?.radioEndpoint
    val shuffleEndpoint = artist.shuffleEndpoint ?: fromPage?.shuffleEndpoint

    YouTubeListItem(
        item = artist,
        trailingContent = {
            val haptic = LocalHapticFeedback.current
            IconButton(
                onClick = {
                    haptic.tapTick()
                    database.query {
                        val libraryArtistLocal = libraryArtist
                        if (libraryArtistLocal != null) {
                            // The item's picture for a row that has none, as one made from a song's credits (ArtistPicture).
                            update(libraryArtistLocal.artist.toggleLike().withPictureIfNone(artist.thumbnail))
                        } else {
                            insert(
                                ArtistEntity(
                                    id = artist.id,
                                    name = artist.title,
                                    channelId = artist.channelId,
                                    thumbnailUrl = artist.thumbnail,
                                ).toggleLike()
                            )
                        }
                    }
                }
            ) {
                Icon(
                    painter = painterResource(if (libraryArtist?.artist?.bookmarkedAt != null) R.drawable.favorite else R.drawable.favorite_border),
                    tint = if (libraryArtist?.artist?.bookmarkedAt != null) MaterialTheme.colorScheme.error else LocalContentColor.current,
                    contentDescription = likeName(libraryArtist?.artist?.bookmarkedAt != null)
                )
            }

        }
    )

    HorizontalDivider()

    GridMenu(
        kind = MenuKind.ARTIST,
        contentPadding = PaddingValues(
            start = 8.dp,
            top = 8.dp,
            end = 8.dp,
            bottom = 8.dp + WindowInsets.systemBars.asPaddingValues().calculateBottomPadding()
        )
    ) {
        radioEndpoint?.let { watchEndpoint ->
            GridMenuItem(
                icon = Icons.Rounded.Radio,
                title = R.string.start_radio
            ) {
                playerConnection.playQueue(YouTubeQueue(watchEndpoint), isRadio = true)
                onDismiss()
            }
        }
        shuffleEndpoint?.let { watchEndpoint ->
            GridMenuItem(
                icon = Icons.Rounded.Shuffle,
                title = R.string.shuffle
            ) {
                playerConnection.playQueue(YouTubeQueue(watchEndpoint), isRadio = true)
                onDismiss()
            }
        }
        GridMenuItem(
            icon = Icons.Rounded.Share,
            title = R.string.share
        ) {
            val intent = Intent().apply {
                action = Intent.ACTION_SEND
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, artist.shareLink)
            }
            context.startActivity(context.shareSheet(intent))
            onDismiss()
        }
        aiArtistMenuItem(artist.id, aiFilter) {
            // Not cancelled with the menu, which closes at once.
            scope.launch(NonCancellable) { toggleAiArtist(context, artist.id) }
            onDismiss()
        }
    }
}
