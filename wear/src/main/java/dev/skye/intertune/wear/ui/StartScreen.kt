/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.OutlinedButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import dev.skye.intertune.wear.LinkStatus
import dev.skye.intertune.wear.R
import dev.skye.intertune.wear.sample.SampleData
import dev.skye.intertune.wearlink.Home
import dev.skye.intertune.wearlink.Item
import dev.skye.intertune.wearlink.NowPlaying
import dev.skye.intertune.wearlink.Section
import kotlin.math.roundToInt

/**
 * Where everything starts: a small Search first, what plays, the phone's Quick picks, playlists and
 * radios, and Search again at the bottom edge. It shows what the phone's own Home shows, in the same
 * order, and fetches nothing itself.
 */
@Composable
fun StartScreen(
    home: Home?,
    nowPlaying: NowPlaying?,
    status: LinkStatus,
    onNowPlaying: () -> Unit = {},
    onQuickPick: (song: Item, slot: Int) -> Unit = { _, _ -> },
    onList: (Item) -> Unit = {},
    onAllPlaylists: () -> Unit = {},
    onRadio: (Item) -> Unit = {},
    onSearch: () -> Unit = {},
    onRetry: () -> Unit = {},
    paired: Boolean = true,
    phoneModel: String? = null,
    onPair: () -> Unit = {},
    onYourPhone: () -> Unit = {},
    state: TransformingLazyColumnState = rememberTransformingLazyColumnState(),
) {
    if (!paired) {
        PairFirst(onPair, state)
        return
    }
    val spec = rememberTransformationSpec()
    val screen = screenWidth()
    val side = sideMargin(screen)
    val away = status is LinkStatus.PhoneAway
    val playing = nowPlaying?.song
    ScreenScaffold(
        scrollState = state,
        // The small Search button sits just under the clock, as in the pictures; its transparent tap
        // margin may reach up behind the clock. The full-width rows under it start low enough for
        // the round edge not to cut them.
        contentPadding = PaddingValues(
            start = side,
            end = side,
            top = maxOf(
                (26 * screen.value / 192).roundToInt().dp - SearchTapMargin,
                roundEdgeRoom(screen, screen - side * 2, ButtonDefaults.Height) - SearchRowHeight - ListSpacing,
            ),
        ),
        edgeButton = {
            EdgeButton(onClick = onSearch, buttonSize = EdgeButtonSize.Medium, enabled = !away) {
                EdgeLabel(stringResource(if (away) R.string.needs_phone else R.string.search), icon = R.drawable.search)
            }
        },
    ) { contentPadding ->
        TransformingLazyColumn(state = state, contentPadding = contentPadding) {
            // Search first, small, so it is there at a glance: the edge button only grows in once
            // the list is scrolled to its end.
            item(contentType = "search") {
                CompactButton(
                    onClick = onSearch,
                    modifier = Modifier.transformedHeight(this, spec),
                    enabled = !away,
                    transformation = SurfaceTransformation(spec),
                    colors = ButtonDefaults.filledTonalButtonColors(),
                    icon = { Icon(painterResource(R.drawable.search), contentDescription = null, modifier = Modifier.size(ButtonDefaults.SmallIconSize)) },
                    label = { Text(stringResource(R.string.search), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
            if (away) awayNote(if (home != null) R.string.phone_away_last_list else R.string.cant_reach_phone, spec, onRetry)
            if (playing != null) {
                item {
                    ItemButton(
                        title = playing.title,
                        second = playing.artist,
                        spec = spec,
                        onClick = onNowPlaying,
                        colors = ButtonDefaults.filledVariantButtonColors(),
                        leading = { Cover(playing.artId, RowCoverSize) },
                    )
                }
            }
            if (home == null && !away) {
                // Home comes from the phone a moment after Start opens.
                item(contentType = "waiting") {
                    ListHeader(modifier = Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                        Text(
                            stringResource(R.string.asking_phone),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            for (section in home?.sections.orEmpty()) {
                val title = when (section.kind) {
                    Section.Kind.QUICK_PICKS -> R.string.quick_picks
                    Section.Kind.PLAYLISTS -> R.string.playlists
                    Section.Kind.RADIOS -> R.string.start_radio
                    Section.Kind.UNKNOWN -> null
                }
                item(contentType = "header") { Header(title?.let { stringResource(it) } ?: section.title, spec) }
                section.items.forEachIndexed { slot, entry ->
                    item(contentType = "row") {
                        // While the phone is away, what would start music on it waits, as in the
                        // other lists. A playlist still opens: it shows its last copy, or the note
                        // with Try again.
                        when (section.kind) {
                            Section.Kind.QUICK_PICKS -> SongRow(entry, playing = entry.ref == playing?.ref, spec = spec, onClick = { onQuickPick(entry, slot) }, enabled = !away)
                            Section.Kind.PLAYLISTS -> ListRow(entry, spec, onClick = { onList(entry) })
                            Section.Kind.RADIOS -> RadioRow(entry, playing?.ref?.id, spec, onClick = { onRadio(entry) }, enabled = !away)
                            Section.Kind.UNKNOWN -> SongRow(entry, playing = false, spec = spec, onClick = { onRadio(entry) }, enabled = !away)
                        }
                    }
                }
                if (section.kind == Section.Kind.PLAYLISTS) {
                    item(contentType = "row") {
                        OutlinedButton(
                            onClick = onAllPlaylists,
                            modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                        ) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(R.string.all_playlists))
                            }
                        }
                    }
                }
            }
            // Last: the phone this watch is paired with, where it can be forgotten.
            item(contentType = "row") {
                ItemButton(
                    title = stringResource(R.string.your_phone),
                    second = phoneModel,
                    spec = spec,
                    onClick = onYourPhone,
                    leading = { IconSlot(R.drawable.smartphone, MaterialTheme.colorScheme.onSurfaceVariant) },
                )
            }
        }
    }
}

/** Start before the watch is paired: one row, which opens the pairing page. */
@Composable
private fun PairFirst(onPair: () -> Unit, state: TransformingLazyColumnState) {
    val spec = rememberTransformationSpec()
    val screen = screenWidth()
    val side = sideMargin(screen)
    ScreenScaffold(
        scrollState = state,
        contentPadding = PaddingValues(start = side, end = side, top = roundEdgeRoom(screen, screen - side * 2, ButtonDefaults.Height)),
        edgeButton = {
            EdgeButton(onClick = onPair, buttonSize = EdgeButtonSize.Medium) {
                EdgeLabel(stringResource(R.string.pair))
            }
        },
    ) { contentPadding ->
        TransformingLazyColumn(state = state, contentPadding = contentPadding) {
            item(contentType = "row") {
                ItemButton(
                    title = stringResource(R.string.pair_with_phone),
                    second = null,
                    spec = spec,
                    onClick = onPair,
                    titleLines = 2,
                    leading = { IconSlot(R.drawable.smartphone) },
                )
            }
        }
    }
}

/** The small Search button's transparent margin above its pill, which makes its tap target 48 dp tall. */
private val SearchTapMargin = ButtonDefaults.CompactButtonTapTargetPadding.calculateTopPadding()

/** The small Search button's whole height, its tap margins included. */
private val SearchRowHeight = ButtonDefaults.CompactButtonHeight

/** The space TransformingLazyColumn leaves between rows. */
private val ListSpacing = 4.dp

@Composable
private fun StartPreview(status: LinkStatus = LinkStatus.OnPhone) {
    WearTheme(SampleData.nowPlaying.colors) {
        AppScaffold(timeText = { StatusTimeText(status) }) {
            StartScreen(SampleData.home, SampleData.nowPlaying, status)
        }
    }
}

@Preview(name = "Start", device = WATCH_41MM, showSystemUi = true)
@Composable
private fun StartScreenPreview() = StartPreview()

@Preview(name = "Start, phone away", device = WATCH_41MM, showSystemUi = true)
@Composable
private fun StartAwayPreview() = StartPreview(LinkStatus.PhoneAway())

@Preview(name = "Start, 45 mm", device = WATCH_45MM, showSystemUi = true)
@Composable
private fun StartLargePreview() = StartPreview()
