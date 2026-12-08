/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.ThumbnailCornerRadius
import com.dd3boh.outertune.listenbrainz.RecsPlaylist
import com.dd3boh.outertune.ui.component.items.AlbumPlayButton
import com.dd3boh.outertune.ui.component.items.GridItem
import com.dd3boh.outertune.ui.component.items.ItemThumbnail
import com.dd3boh.outertune.utils.joinByBullet

/**
 * From ListenBrainz on Home (Unreleased.LB_RECS): the playlists ListenBrainz made for the connected account, as cards
 * the size of the other playlists' on Home, the first song's cover on each. A tap plays it from its first song, as the
 * play button over the cover does. Under the name, its songs found on YouTube Music and, where some were not, how many.
 */
@Composable
fun ListenBrainzShelf(
    playlists: List<RecsPlaylist>,
    onPlay: (RecsPlaylist) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        contentPadding = WindowInsets.systemBars
            .only(WindowInsetsSides.Horizontal)
            .asPaddingValues(),
        modifier = modifier,
    ) {
        items(items = playlists, key = { it.mbid }) { playlist ->
            val songs = pluralStringResource(R.plurals.n_song, playlist.songs.size, playlist.songs.size)
            GridItem(
                title = playlist.name,
                subtitle = if (playlist.missing > 0) {
                    joinByBullet(songs, pluralStringResource(R.plurals.listenbrainz_recs_missing, playlist.missing, playlist.missing))
                } else songs,
                thumbnailContent = {
                    ItemThumbnail(
                        thumbnailUrl = playlist.songs.firstOrNull()?.thumbnail,
                        placeholderIcon = Icons.AutoMirrored.Rounded.QueueMusic,
                        isActive = false,
                        isPlaying = false,
                        shape = RoundedCornerShape(ThumbnailCornerRadius),
                    )
                    AlbumPlayButton(visible = true, onClick = { onPlay(playlist) })
                },
                modifier = Modifier.clickable { onPlay(playlist) },
            )
        }
    }
}
