/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import dev.skye.intertune.wearlink.SongColors
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** InterTune's own colours, from its coral #ED5564, for when nothing plays. */
val CoralColors = SongColors(0xFFFFB3B0.toInt(), 0xFF610F1A.toInt(), 0xFF84222B.toInt(), 0xFFFEDAD8.toInt())

/**
 * Wear Material 3, dark, in the playing song's colours: the four the phone sends with the song,
 * from the scheme its own player makes of the cover, so the watch matches the phone without
 * decoding a cover or picking colours itself. The greys stay the same whatever plays.
 */
@Composable
fun WearTheme(colors: SongColors?, content: @Composable () -> Unit) {
    val song = colors ?: CoralColors
    val scheme = remember(song) {
        ColorScheme().copy(
            primary = Color(song.primary),
            primaryDim = Color(song.primary),
            primaryContainer = Color(song.container),
            onPrimary = Color(song.onPrimary),
            onPrimaryContainer = Color(song.onContainer),
            // Material's secondary and tertiary colours would bring its own blue into a few
            // components (the level on the volume screen, for one); here they are the song's too.
            secondary = Color(song.primary),
            secondaryDim = Color(song.primary),
            secondaryContainer = Color(song.container),
            onSecondary = Color(song.onPrimary),
            onSecondaryContainer = Color(song.onContainer),
            tertiary = Color(song.primary),
            tertiaryDim = Color(song.primary),
            tertiaryContainer = Color(song.container),
            onTertiary = Color(song.onPrimary),
            onTertiaryContainer = Color(song.onContainer),
            surfaceContainerLow = Color(0xFF222727),
            surfaceContainer = Color(0xFF2D3131),
            surfaceContainerHigh = Color(0xFF434848),
            onSurface = Color(0xFFECF2F2),
            onSurfaceVariant = Color(0xFFBEC9C9),
            outline = Color(0xFF889393),
            outlineVariant = Color(0xFF566060),
            background = Color.Black,
            error = Color(0xFFF2B8B5),
        )
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

/** What the dim screen draws in: greys on black, nothing lit that need not be. */
object DimColors {
    val title = Color(0xFFA3A3A3)
    val artist = Color(0xFF7D7D7D)
    val mark = Color(0xFF9A9A9A)
    val ring = Color(0xFF8A8A8A)
}

/** The screen's width: 192 dp on the 41 mm Pixel Watch 4, about 228 on the 45 mm. */
@Composable
fun screenWidth(): Dp = LocalConfiguration.current.screenWidthDp.dp

/** The list's side margin: 5.2% of the screen, as Material 3 for Wear OS sets it. */
fun sideMargin(screen: Dp): Dp = (screen.value * 0.052f).roundToInt().dp

/**
 * How far from the top (or the bottom) a row [width] wide and [height] tall must start for the
 * round edge not to cut it, with 2 dp to spare: what a list's first row needs above it.
 */
fun roundEdgeRoom(screen: Dp, width: Dp, height: Dp): Dp {
    val radius = screen.value / 2
    val half = height.value / 2
    val dx = width.value / 2 - half
    val room = radius - 2 - half
    return ceil(radius - half - sqrt(max(0f, room * room - dx * dx))).dp
}
