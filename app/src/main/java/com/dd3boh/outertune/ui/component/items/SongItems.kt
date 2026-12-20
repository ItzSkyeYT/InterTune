/*
 * Copyright (C) 2025 OuterTune Project
 *
 * SPDX-License-Identifier: GPL-3.0
 *
 * For any other attributions, refer to the git commit history
 */
package com.dd3boh.outertune.ui.component.items

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.dd3boh.outertune.BuildConfig
import com.dd3boh.outertune.LocalDatabase
import com.dd3boh.outertune.LocalDownloadUtil
import com.dd3boh.outertune.LocalMenuState
import com.dd3boh.outertune.LocalPlayerConnection
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.GridThumbnailHeight
import com.dd3boh.outertune.constants.ListThumbnailSize
import com.dd3boh.outertune.constants.ThinListItemHeight
import com.dd3boh.outertune.constants.ThumbnailCornerRadius
import com.dd3boh.outertune.db.entities.Playlist
import com.dd3boh.outertune.db.entities.PlaylistSong
import com.dd3boh.outertune.db.entities.Song
import com.dd3boh.outertune.extensions.toMediaItem
import com.dd3boh.outertune.models.DirectoryTree
import com.dd3boh.outertune.ui.component.PlayingIndicatorBox
import com.dd3boh.outertune.ui.component.SwipeToQueueBox
import com.dd3boh.outertune.ui.component.button.IconButton
import com.dd3boh.outertune.ui.menu.FolderMenu
import com.dd3boh.outertune.ui.menu.MenuState
import com.dd3boh.outertune.ui.menu.SongMenu
import com.dd3boh.outertune.utils.joinByBullet
import com.dd3boh.outertune.utils.makeTimeString
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import com.dd3boh.outertune.ui.utils.collectWhileShown

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongListItem(
    song: Song,
    albumIndex: Int? = null,
    playlistSong: PlaylistSong? = null,
    playlist: Playlist? = null,
    navController: NavController,
    snackbarHostState: SnackbarHostState? = null,

    isActive: Boolean,
    isPlaying: Boolean,
    inSelectMode: Boolean?,
    isSelected: Boolean,
    onSelectedChange: (Boolean) -> Unit,
    swipeEnabled: Boolean,

    showMenu: Boolean = true,
    showLikedIcon: Boolean = true,
    showInLibraryIcon: Boolean = true,
    showDownloadIcon: Boolean = true,

    thumbnailSize: Int,
    onPlay: () -> Unit,
    dragHandleModifier: Modifier? = null,
    modifier: Modifier = Modifier,
    /**
     * Shown in place of the length: why a recommendation row holds this card, where the length
     * matters least. Empty leaves the length out, as History does, whose rows carry a time instead.
     */
    caption: String? = null,
    /** On a recommendation card: the menu offers Not this song, Less of this artist, Never this artist. */
    onExclude: ((kind: Int, reason: Int) -> Unit)? = null,
    /** A short note at the end of the row, before the menu: the time a History row was played. */
    trailingText: String? = null,
    /**
     * In the cover's place: a song's number and its mark on an album's page under its big cover (CoverPage). Null keeps
     * the cover.
     */
    leading: (@Composable () -> Unit)? = null,
    /** The song's artists in the line under its title. Off for a song by its album's own artists on that page. */
    showArtists: Boolean = true,
    /** What the row is drawn on as it swipes (SwipeToQueueBox): nothing over a page with a picture behind it. */
    swipeFill: Color = MaterialTheme.colorScheme.surface,
    /**
     * One thin line, as an album's page under its big cover lists its songs (Unreleased.COVER_PAGES, his pick of 20 Dec
     * 2026, Apple Music's way): the length at the end of the row before the menu, the download mark beside it, and a
     * line under the title only for the artists, when they're shown.
     */
    lengthAtEnd: Boolean = false,
) {
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val dontPlay = rememberIsDontPlay(song.id, song.song.title, song.artists.firstOrNull()?.name)

    val listItem: @Composable () -> Unit = {
        ListItem(
            title = song.song.title,
            subtitle = if (lengthAtEnd) {
                song.artists.joinToString { it.name }.takeIf { showArtists }
            } else joinByBullet(
                song.artists.joinToString { it.name }.takeIf { showArtists },
                caption ?: makeTimeString(song.song.duration * 1000L)
            ),
            badges = {
                if (showLikedIcon && song.song.liked) {
                    Icon.Favorite()
                }
                if (showInLibraryIcon && song.song.isLocal) {
                    Icon.FolderCopy()
                } else if (showInLibraryIcon && song.song.inLibrary != null) {
                    Icon.Library()
                }
                if (showDownloadIcon && !song.song.isLocal && !lengthAtEnd) {
                    SongDownloadMark(song)
                }
            },
            thumbnailContent = {
                if (leading != null) leading() else ItemThumbnail(
                    thumbnailUrl = song.song.thumbnailUrl,
                    preferredSize = thumbnailSize,
                    albumIndex = albumIndex,
                    isActive = isActive,
                    isPlaying = isPlaying,
                    shape = RoundedCornerShape(ThumbnailCornerRadius),
                    modifier = Modifier.size(ListThumbnailSize)
                )
            },
            trailingContent = {
                if (lengthAtEnd) {
                    // The download mark, then the length, in the line under a title's colour and size.
                    if (showDownloadIcon && !song.song.isLocal) {
                        SongDownloadMark(song)
                    }
                    Text(
                        text = makeTimeString(song.song.duration * 1000L),
                        color = MaterialTheme.colorScheme.secondary,
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
                if (trailingText != null) {
                    // Styled as the subtitle, so it reads as part of the row rather than a control.
                    Text(
                        text = trailingText,
                        color = MaterialTheme.colorScheme.secondary,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                    )
                }
                if (inSelectMode == true) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = onSelectedChange
                    )
                } else {
                    IconButton(
                        onClick = {
                            if (showMenu) {
                                menuState.show {
                                    SongMenu(
                                        originalSong = song,
                                        playlistSong = playlistSong,
                                        playlist = playlist,
                                        navController = navController,
                                        onDismiss = menuState::dismiss,
                                        onExclude = onExclude,
                                    )
                                }
                            }

                            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                        }
                    ) {
                        Icon(
                            Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.options)
                        )
                    }
                }

                if (dragHandleModifier != null) {
                    IconButton(
                        onClick = { },
                        modifier = dragHandleModifier
                    ) {
                        Icon(
                            Icons.Rounded.DragHandle,
                            contentDescription = null
                        )
                    }
                }
            },
            isSelected = inSelectMode == true && isSelected,
            isActive = isActive,
            isDontPlay = dontPlay,
            minHeight = if (lengthAtEnd) ThinListItemHeight else null,
            modifier = modifier.combinedClickable(
                onClick = {
                    if (inSelectMode == true) {
                        onSelectedChange(!isSelected)
                    } else if (isActive) {
                        playerConnection.togglePlayPause()
                    } else {
                        onPlay()
                    }
                },
                onLongClick = {
                    if (inSelectMode == null) {
                        menuState.show {
                            SongMenu(
                                originalSong = song,
                                navController = navController,
                                onExclude = onExclude,
                                onDismiss = menuState::dismiss
                            )
                        }
                    } else if (!inSelectMode) {
                        haptic.performHapticFeedback(HapticFeedbackType.Companion.LongPress)
                        onSelectedChange(true)
                    }
                }
            )
        )
    }

    SwipeToQueueBox(
        item = song.toMediaItem(),
        content = { listItem() },
        snackbarHostState = snackbarHostState,
        swipeEnabled = swipeEnabled,
        fill = swipeFill,
    )
}

/**
 * A streamed song's download mark in its row (Icon.Download). Kept for the row, as in MediaMetadataListItem: with a new
 * flow each time the row was composed, its watch on the download started over every time.
 */
@Composable
private fun SongDownloadMark(song: Song) {
    val downloadUtil = LocalDownloadUtil.current
    val download by remember(song.id) { downloadUtil.getDownload(song.id) }.collectWhileShown(null)
    Icon.Download(download)
}

/**
 * A folder's picture in its row: the folder in the accent colour on a square tinted with the same
 * accent. The square is as big and as round as the cover in a song's row ([ListThumbnailSize],
 * [ThumbnailCornerRadius]), so a folder and the songs under it line up, as they did not with a
 * folder drawn bare.
 */
@Composable
fun FolderThumbnail(modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(ListThumbnailSize)
            .clip(RoundedCornerShape(ThumbnailCornerRadius))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f))
    ) {
        Icon(
            Icons.Rounded.Folder,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(ListThumbnailSize / 2 + 4.dp)
        )
    }
}

@Composable
fun SongFolderItem(
    folderTitle: String,
    modifier: Modifier = Modifier,
) = ListItem(
    title = folderTitle, thumbnailContent = { FolderThumbnail() },
    modifier = modifier
)

@Composable
fun SongFolderItem(
    folderTitle: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
) = ListItem(
    title = folderTitle,
    subtitle = subtitle,
    thumbnailContent = { FolderThumbnail() },
    modifier = modifier
)

@Composable
fun SongFolderItem(
    folder: DirectoryTree,
    modifier: Modifier = Modifier,
    folderTitle: String? = null,
    menuState: MenuState,
    navController: NavController,
    subtitle: String?,
) {
    val coroutineScope = rememberCoroutineScope()
    val database = LocalDatabase.current
    var subDirSongCount by remember {
        mutableIntStateOf(0)
    }
    LaunchedEffect(Unit) {
        if (subtitle == null) {
            CoroutineScope(Dispatchers.IO).launch {
                database.localSongCountInPath(folder.getFullSquashedDir()).first()
                subDirSongCount = database.localSongCountInPath(folder.getFullSquashedDir()).first()
            }
        }
    }

    ListItem(
        title = folderTitle ?: folder.currentDir,
        subtitle = subtitle ?: pluralStringResource(R.plurals.n_song, subDirSongCount, subDirSongCount),
        thumbnailContent = { FolderThumbnail() },
        trailingContent = {
            val haptic = LocalHapticFeedback.current
            IconButton(
                onClick = {
                    menuState.show {
                        FolderMenu(
                            folder = folder,
                            coroutineScope = coroutineScope,
                            navController = navController,
                            onDismiss = menuState::dismiss,
                            // A folder's own row: its menu can exclude it (LocalRemoval).
                            excludable = true,
                        )
                    }
                    haptic.performHapticFeedback(HapticFeedbackType.Companion.ContextClick)
                }
            ) {
                Icon(
                    Icons.Rounded.MoreVert,
                    contentDescription = stringResource(R.string.options)
                )
            }
        },
        modifier = modifier
    )
}

@Composable
fun SongGridItem(
    song: Song,
    modifier: Modifier = Modifier,
    showLikedIcon: Boolean = true,
    showInLibraryIcon: Boolean = false,
    showDownloadIcon: Boolean = true,
    badges: @Composable RowScope.() -> Unit = {
        if (showLikedIcon && song.song.liked) {
            Icon(
                painter = painterResource(R.drawable.favorite),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .size(18.dp)
                    .padding(end = 2.dp)
            )
        }
        if (showInLibraryIcon && song.song.inLibrary != null) {
            Icon(
                painter = painterResource(R.drawable.library_add_check),
                contentDescription = null,
                modifier = Modifier
                    .size(18.dp)
                    .padding(end = 2.dp)
            )
        }
        if (showDownloadIcon) {
            val downloadUtil = LocalDownloadUtil.current
            val download by remember(song.id) { downloadUtil.getDownload(song.id) }.collectWhileShown(null)
            Icon.Download(download)
        }
    },
    isActive: Boolean = false,
    isPlaying: Boolean = false,
    fillMaxWidth: Boolean = false,
) = GridItem(
    title = song.song.title,
    subtitle = joinByBullet(
        song.artists.joinToString { it.name },
        makeTimeString(song.song.duration * 1000L)
    ),
    badges = badges,
    thumbnailContent = {
        val density = LocalDensity.current
        val px = (GridThumbnailHeight.value * density.density).roundToInt()
        Box(
            contentAlignment = Alignment.Companion.Center,
            modifier = Modifier.size(GridThumbnailHeight)
        ) {
            AsyncImage(
                model = song.song.getThumbnailModel(px, px),
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(ThumbnailCornerRadius))
            )
            PlayingIndicatorBox(
                isActive = isActive,
                playWhenReady = isPlaying,
                color = Color.Companion.White,
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        color = Color.Companion.Black.copy(alpha = ActiveBoxAlpha),
                        shape = RoundedCornerShape(ThumbnailCornerRadius)
                    )
            )
        }
    },
    fillMaxWidth = fillMaxWidth,
    isDontPlay = !isActive && rememberIsDontPlay(song.id, song.song.title, song.artists.firstOrNull()?.name),
    modifier = modifier
)