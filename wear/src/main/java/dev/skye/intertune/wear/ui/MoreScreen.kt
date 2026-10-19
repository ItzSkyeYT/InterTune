/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.LevelIndicatorDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Stepper
import androidx.wear.compose.material3.StepperLevelIndicator
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import dev.skye.intertune.wear.LinkStatus
import dev.skye.intertune.wear.R
import dev.skye.intertune.wear.sample.SampleData
import dev.skye.intertune.wearlink.NowPlaying
import dev.skye.intertune.wearlink.Repeat

/** The short list behind Now playing's More button: what the phone's player menu has, for the song playing. */
@Composable
fun MoreScreen(
    nowPlaying: NowPlaying,
    onShuffle: (Boolean) -> Unit = {},
    onRepeat: (Repeat) -> Unit = {},
    onStartRadio: () -> Unit = {},
    onLibrary: (Boolean) -> Unit = {},
    onVolume: () -> Unit = {},
    state: TransformingLazyColumnState = rememberTransformingLazyColumnState(),
) {
    val spec = rememberTransformationSpec()
    val screen = screenWidth()
    val side = sideMargin(screen)
    val room = roundEdgeRoom(screen, screen - side * 2, ButtonDefaults.Height)
    ScreenScaffold(scrollState = state, contentPadding = PaddingValues(start = side, end = side, top = room, bottom = room)) { contentPadding ->
        TransformingLazyColumn(state = state, contentPadding = contentPadding) {
            item {
                SwitchButton(
                    checked = nowPlaying.shuffle,
                    onCheckedChange = onShuffle,
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    icon = { Icon(painterResource(R.drawable.shuffle_on), contentDescription = null, modifier = Modifier.size(24.dp)) },
                    label = { Text(stringResource(R.string.shuffle), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                )
            }
            item {
                // The phone's own three icons, and the mode in words under them: its "off" icon is a
                // bare 1, which is easy to take for "repeat one".
                val (icon, words) = when (nowPlaying.repeat) {
                    Repeat.OFF -> R.drawable.repeat_off to R.string.repeat_off
                    Repeat.ALL -> R.drawable.repeat_on to R.string.repeat_all
                    Repeat.ONE -> R.drawable.repeat_one to R.string.repeat_one
                }
                ItemButton(
                    title = stringResource(R.string.repeat),
                    second = stringResource(words),
                    spec = spec,
                    onClick = { onRepeat(nextRepeat(nowPlaying.repeat)) },
                    titleLines = 2,
                    leading = { IconSlot(icon) },
                )
            }
            item {
                ItemButton(title = stringResource(R.string.start_radio), second = null, spec = spec, onClick = onStartRadio, titleLines = 2, leading = { IconSlot(R.drawable.radio) })
            }
            item {
                val inLibrary = nowPlaying.inLibrary
                ItemButton(
                    title = stringResource(if (inLibrary) R.string.remove_from_library else R.string.add_to_library),
                    second = null,
                    spec = spec,
                    onClick = { onLibrary(!inLibrary) },
                    titleLines = 2,
                    leading = { IconSlot(if (inLibrary) R.drawable.library_add_check else R.drawable.library_add) },
                )
            }
            if (volumeRange(nowPlaying.volumeMax) != null) {
                item {
                    // For a watch whose crown does not turn. Left out when the phone gives no
                    // volume range, as while it casts to a device that keeps its own.
                    ItemButton(
                        title = stringResource(R.string.volume),
                        second = stringResource(R.string.volume_level, nowPlaying.volume, nowPlaying.volumeMax),
                        spec = spec,
                        onClick = onVolume,
                        titleLines = 2,
                        leading = { IconSlot(R.drawable.volume_up) },
                    )
                }
            }
        }
    }
}

/** Off, then all songs, then this song, as the phone's button goes round. */
fun nextRepeat(repeat: Repeat): Repeat = when (repeat) {
    Repeat.OFF -> Repeat.ALL
    Repeat.ALL -> Repeat.ONE
    Repeat.ONE -> Repeat.OFF
}

/** The phone's volume, a step at a time, with its level on the edge. */
@Composable
fun VolumeScreen(volume: Int, volumeMax: Int, onVolume: (steps: Int) -> Unit = {}) {
    val range = volumeRange(volumeMax)
    // No clock here: the louder button takes the top of the screen, where the clock would sit on it.
    ScreenScaffold(timeText = {}) {
        Box(Modifier.fillMaxSize()) {
            // With no range from the phone, as while it casts to a device that keeps its own volume,
            // the buttons stay in place, greyed out: Material's Stepper refuses a range of no steps.
            Stepper(
                value = if (range != null) volume.coerceIn(range) else 0,
                onValueChange = { onVolume(it - volume) },
                valueProgression = range ?: 0..1,
                decreaseIcon = { Icon(painterResource(R.drawable.volume_down), stringResource(R.string.volume_down), Modifier.size(24.dp)) },
                increaseIcon = { Icon(painterResource(R.drawable.volume_up), stringResource(R.string.volume_up), Modifier.size(24.dp)) },
                enabled = range != null,
            ) {
                Text(stringResource(R.string.volume))
            }
            if (range != null) {
                StepperLevelIndicator(
                    value = { volume.coerceIn(range) },
                    valueProgression = range,
                    modifier = Modifier.align(Alignment.CenterStart),
                    colors = LevelIndicatorDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primary),
                )
            }
        }
    }
}

/**
 * The steps the watch can set the phone's volume through, or null when the phone gave no range:
 * a missing volumeMax reads as 0, and the phone has none to give while it casts to a device that
 * keeps its own volume.
 */
fun volumeRange(volumeMax: Int): IntRange? = if (volumeMax > 0) 0..volumeMax else null

@Preview(name = "More", device = WATCH_41MM, showSystemUi = true)
@Composable
private fun MorePreview() {
    WearTheme(SampleData.nowPlaying.colors) {
        AppScaffold(timeText = { StatusTimeText(LinkStatus.OnPhone) }) { MoreScreen(SampleData.nowPlaying) }
    }
}

@Preview(name = "Volume", device = WATCH_41MM, showSystemUi = true)
@Composable
private fun VolumePreview() {
    WearTheme(SampleData.nowPlaying.colors) {
        AppScaffold(timeText = { StatusTimeText(LinkStatus.OnPhone) }) { VolumeScreen(9, 15) }
    }
}
