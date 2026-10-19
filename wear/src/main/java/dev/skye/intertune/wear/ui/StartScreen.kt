/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.Icon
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
 * Where everything starts: what plays, the phone's Quick picks, playlists and radios, and Search at
 * the bottom edge. It shows what the phone's own Home shows, in the same order, and fetches nothing
 * itself.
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
    state: TransformingLazyColumnState = rememberTransformingLazyColumnState(),
) {
    val spec = rememberTransformationSpec()
    val screen = screenWidth()
    val side = sideMargin(screen)
    val away = status is LinkStatus.PhoneAway
    val playing = nowPlaying?.song
    ScreenScaffold(
        scrollState = state,
        // Room for the clock above the first row, and for the round edge not to cut that row.
        contentPadding = PaddingValues(
            start = side,
            end = side,
            top = maxOf((26 * screen.value / 192).roundToInt().dp, roundEdgeRoom(screen, screen - side * 2, ButtonDefaults.Height)),
        ),
        edgeButton = {
            EdgeButton(onClick = onSearch, buttonSize = EdgeButtonSize.Medium, enabled = !away) {
                Icon(painterResource(R.drawable.search), contentDescription = null, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(if (away) R.string.needs_phone else R.string.search), textAlign = TextAlign.Center)
            }
        },
    ) { contentPadding ->
        TransformingLazyColumn(state = state, contentPadding = contentPadding) {
            if (away) awayNote(R.string.phone_away_last_list, spec, onRetry)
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
                        when (section.kind) {
                            Section.Kind.QUICK_PICKS -> SongRow(entry, playing = entry.ref == playing?.ref, spec = spec, onClick = { onQuickPick(entry, slot) })
                            Section.Kind.PLAYLISTS -> ListRow(entry, spec, onClick = { onList(entry) })
                            Section.Kind.RADIOS -> RadioRow(entry, playing?.ref?.id, spec, onClick = { onRadio(entry) })
                            Section.Kind.UNKNOWN -> SongRow(entry, playing = false, spec = spec, onClick = { onRadio(entry) })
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
        }
    }
}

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
