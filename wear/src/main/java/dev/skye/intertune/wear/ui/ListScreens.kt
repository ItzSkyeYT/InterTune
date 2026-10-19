/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.OutlinedButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import dev.skye.intertune.wear.LinkStatus
import dev.skye.intertune.wear.R
import dev.skye.intertune.wear.sample.SampleData
import dev.skye.intertune.wear.sample.SamplePhone
import dev.skye.intertune.wearlink.Item
import dev.skye.intertune.wearlink.ListPage
import dev.skye.intertune.wearlink.Ref
import dev.skye.intertune.wearlink.SearchResults
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlin.math.roundToInt

/**
 * A playlist, an album or Liked songs: its cover and name, "Play on phone" right under them,
 * Shuffle, "Keep on watch" (which shows where songs kept on the watch will begin), the songs, and
 * "Play on phone" again at the bottom edge. Every playlist in the library, for "All playlists",
 * comes in the same rows without those buttons.
 */
@Composable
fun ListScreen(
    page: ListPage,
    playingSongId: String?,
    status: LinkStatus,
    onPlay: () -> Unit = {},
    onShuffle: () -> Unit = {},
    onSong: (index: Int, song: Item) -> Unit = { _, _ -> },
    onList: (Item) -> Unit = {},
    onLoadMore: () -> Unit = {},
    onRetry: () -> Unit = {},
    state: TransformingLazyColumnState = rememberTransformingLazyColumnState(),
) {
    val spec = rememberTransformationSpec()
    val screen = screenWidth()
    val away = status is LinkStatus.PhoneAway
    val allPlaylists = page.ref.kind == Ref.Kind.ALL_PLAYLISTS
    // Items above the rows: the heading, the away note's two, Play on phone, Shuffle and Keep on watch.
    val itemsBefore = 1 + (if (away) 2 else 0) + (if (allPlaylists) 0 else 3)
    LoadMoreNearEnd(state, itemsBefore, loaded = page.items.size, total = page.total, onLoadMore = onLoadMore)
    val rows: @Composable (PaddingValues) -> Unit = { contentPadding ->
        TransformingLazyColumn(state = state, contentPadding = contentPadding) {
            if (allPlaylists) {
                item { Header(stringResource(R.string.playlists), spec) }
            } else {
                item { ListHeading(page, spec) }
            }
            if (away) awayNote(R.string.cant_reach_phone, spec, onRetry)
            if (!allPlaylists) {
                item {
                    // Right under the title, so the list can be played at a glance: the edge button
                    // only grows in after the last song.
                    Button(
                        onClick = onPlay,
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        enabled = !away,
                        transformation = SurfaceTransformation(spec),
                        icon = { Icon(painterResource(R.drawable.play), contentDescription = null, modifier = Modifier.size(24.dp)) },
                        label = { Text(stringResource(R.string.play_on_phone), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    )
                }
                item {
                    FilledTonalButton(
                        onClick = onShuffle,
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        enabled = !away,
                        transformation = SurfaceTransformation(spec),
                        icon = { Icon(painterResource(R.drawable.shuffle_on), contentDescription = null, modifier = Modifier.size(24.dp)) },
                        label = { Text(stringResource(R.string.shuffle), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    )
                }
                item {
                    // Not yet: where the songs kept on the watch will begin, shown so it can be judged now.
                    OutlinedButton(
                        onClick = {},
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        enabled = false,
                        transformation = SurfaceTransformation(spec),
                        icon = { Icon(painterResource(R.drawable.watch), contentDescription = null, modifier = Modifier.size(24.dp)) },
                        secondaryLabel = { Text(stringResource(R.string.comes_later), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        label = { Text(stringResource(R.string.keep_on_watch), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
            page.items.forEachIndexed { index, entry ->
                item(contentType = "row") {
                    if (allPlaylists) {
                        ListRow(entry, spec, onClick = { onList(entry) })
                    } else {
                        SongRow(entry, playing = entry.ref.id == playingSongId, spec = spec, onClick = { onSong(index, entry) }, enabled = !away)
                    }
                }
            }
        }
    }
    val side = sideMargin(screen)
    val top = (22 * screen.value / 192).roundToInt().dp
    if (allPlaylists) {
        ScreenScaffold(scrollState = state, contentPadding = listPadding(screen, side, top)) { rows(it) }
    } else {
        ScreenScaffold(
            scrollState = state,
            contentPadding = PaddingValues(start = side, end = side, top = top),
            edgeButton = {
                EdgeButton(onClick = onPlay, buttonSize = EdgeButtonSize.Medium, enabled = !away) {
                    EdgeLabel(stringResource(R.string.play_on_phone))
                }
            },
        ) { rows(it) }
    }
}

/** The phone's queue: the song playing first and the next ones under it. A tap jumps there. */
@Composable
fun QueueScreen(
    page: ListPage,
    playingIndex: Int,
    status: LinkStatus,
    onJump: (index: Int) -> Unit = {},
    onRetry: () -> Unit = {},
    state: TransformingLazyColumnState = rememberTransformingLazyColumnState(),
) {
    val spec = rememberTransformationSpec()
    val screen = screenWidth()
    val away = status is LinkStatus.PhoneAway
    ScreenScaffold(scrollState = state, contentPadding = listPadding(screen, sideMargin(screen), (18 * screen.value / 192).roundToInt().dp)) { contentPadding ->
        TransformingLazyColumn(state = state, contentPadding = contentPadding) {
            item { Header(stringResource(R.string.queue), spec, second = page.title) }
            if (away) awayNote(R.string.cant_reach_phone, spec, onRetry)
            page.items.forEachIndexed { row, song ->
                val index = page.from + row
                item(contentType = "row") {
                    SongRow(song, playing = index == playingIndex, spec = spec, onClick = { onJump(index) }, enabled = !away)
                }
            }
        }
    }
}

/**
 * What the phone found: songs first (a tap starts a radio from it, as in the phone's own search),
 * then albums and playlists (they open), then artists (a tap starts their radio).
 */
@Composable
fun SearchScreen(
    results: SearchResults,
    playingSongId: String?,
    status: LinkStatus,
    onSong: (Item) -> Unit = {},
    onList: (Item) -> Unit = {},
    onArtist: (Item) -> Unit = {},
    onRetry: () -> Unit = {},
    state: TransformingLazyColumnState = rememberTransformingLazyColumnState(),
) {
    val spec = rememberTransformationSpec()
    val screen = screenWidth()
    val away = status is LinkStatus.PhoneAway
    ScreenScaffold(scrollState = state, contentPadding = listPadding(screen, sideMargin(screen), (18 * screen.value / 192).roundToInt().dp)) { contentPadding ->
        TransformingLazyColumn(state = state, contentPadding = contentPadding) {
            item { Header(stringResource(R.string.search), spec, second = stringResource(R.string.search_for, results.query)) }
            if (away) awayNote(R.string.cant_reach_phone, spec, onRetry)
            results.items.forEach { entry ->
                item(contentType = "row") {
                    when (entry.ref.kind) {
                        Ref.Kind.SONG -> SongRow(entry, playing = entry.ref.id == playingSongId, spec = spec, onClick = { onSong(entry) }, enabled = !away)
                        Ref.Kind.ARTIST -> ItemButton(
                            title = entry.title,
                            second = stringResource(R.string.artist),
                            spec = spec,
                            onClick = { onArtist(entry) },
                            enabled = !away,
                            leading = { Cover(entry.artId, RowCoverSize, shape = CircleShape) },
                        )
                        // An album or a playlist only opens, so it stays live while the phone is
                        // away, as on Start: it shows its last copy, or the note with Try again.
                        else -> ItemButton(
                            title = entry.title,
                            second = if (entry.ref.kind == Ref.Kind.ALBUM) stringResource(R.string.album_by, entry.artist) else stringResource(R.string.playlist),
                            spec = spec,
                            onClick = { onList(entry) },
                            leading = { Cover(entry.artId, RowCoverSize) },
                        )
                    }
                }
            }
        }
    }
}

/** The heading of a playlist: its cover, its name on up to two lines, and how many songs and how long. */
@Composable
private fun TransformingLazyColumnItemScope.ListHeading(page: ListPage, spec: TransformationSpec) {
    val colors = MaterialTheme.colorScheme
    val liked = page.ref.kind == Ref.Kind.LIKED_SONGS
    ListHeader(
        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
        transformation = SurfaceTransformation(spec),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 2.dp, bottom = 6.dp),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (liked) {
                // Liked songs has no cover of its own: the heart, as in the rows.
                Box(Modifier.size(48.dp).background(colors.primaryContainer, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.favorite), contentDescription = null, modifier = Modifier.size(28.dp), tint = colors.onPrimaryContainer)
                }
            } else {
                Cover(page.artId, 48.dp)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                if (liked) stringResource(R.string.liked_songs) else page.title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            Text(
                listSummary(page.total, page.totalDurationMs),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 2,
                textAlign = TextAlign.Center,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** "34 songs · 2 h 6 min", or only the count when the length is not known. */
@Composable
fun listSummary(total: Int, totalDurationMs: Long): String {
    val count = songCount(total)
    if (totalDurationMs <= 0) return count
    val minutes = (totalDurationMs / 60_000).toInt()
    val length = if (minutes >= 60) stringResource(R.string.hours_minutes, minutes / 60, minutes % 60) else stringResource(R.string.minutes, minutes)
    return stringResource(R.string.count_and_length, count, length)
}

/** Asks for the next page once the rows left below what is on screen run short: once a page. */
@Composable
private fun LoadMoreNearEnd(state: TransformingLazyColumnState, itemsBefore: Int, loaded: Int, total: Int, onLoadMore: () -> Unit) {
    val ask by rememberUpdatedState(onLoadMore)
    // Starts again when the page lands, since that changes [loaded].
    LaunchedEffect(state, itemsBefore, loaded, total) {
        askOnceNearEnd(snapshotFlow { state.layoutInfo.visibleItems.lastOrNull()?.index ?: 0 }, itemsBefore, loaded, total) { ask() }
    }
}

/**
 * Waits until the last item on screen, [lastVisible], comes within [LOAD_AHEAD] rows of the end of
 * the [loaded] rows (the list's first [itemsBefore] items are not rows), then asks once, so the next
 * page is usually there before it is reached. Turning the crown on through those rows asks nothing
 * more: over the link the page takes a moment, and asking again would bring it twice.
 */
internal suspend fun askOnceNearEnd(lastVisible: Flow<Int>, itemsBefore: Int, loaded: Int, total: Int, ask: () -> Unit) {
    if (loaded >= total) return
    if (lastVisible.firstOrNull { it - itemsBefore >= loaded - LOAD_AHEAD } != null) ask()
}

/** How many rows before the end of what has loaded the next page is asked for. */
internal const val LOAD_AHEAD = 5

/** Padding for a list with no button at the bottom edge: the round edge's room at the bottom too. */
private fun listPadding(screen: Dp, side: Dp, top: Dp) =
    PaddingValues(start = side, end = side, top = top, bottom = roundEdgeRoom(screen, screen - side * 2, ButtonDefaults.Height))

// Previews, on the made-up songs of the design's pictures.

@Composable
private fun ListPreview(content: @Composable () -> Unit) {
    WearTheme(SampleData.nowPlaying.colors) {
        AppScaffold(timeText = { StatusTimeText(LinkStatus.OnPhone) }) { content() }
    }
}

@Preview(name = "A playlist", device = WATCH_41MM, showSystemUi = true)
@Composable
private fun PlaylistPreview() = ListPreview {
    val phone = SamplePhone()
    ListScreen(phone.list(SampleData.morningRun.ref)!!, SampleData.glassHarbour.ref.id, LinkStatus.OnPhone)
}

@Preview(name = "The queue", device = WATCH_41MM, showSystemUi = true)
@Composable
private fun QueuePreview() = ListPreview {
    val phone = SamplePhone()
    QueueScreen(phone.list(Ref(Ref.Kind.QUEUE))!!, playingIndex = SampleData.nowPlaying.queueIndex, status = LinkStatus.OnPhone)
}

@Preview(name = "Search results", device = WATCH_41MM, showSystemUi = true)
@Composable
private fun SearchPreview() = ListPreview {
    SearchScreen(SampleData.searchGlass, SampleData.glassHarbour.ref.id, LinkStatus.OnPhone)
}

@Preview(name = "A playlist, 45 mm", device = WATCH_45MM, showSystemUi = true)
@Composable
private fun PlaylistLargePreview() = PlaylistPreview()
