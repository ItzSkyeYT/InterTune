/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.player

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.dd3boh.outertune.constants.PlayerBackgroundStyle

/**
 * The colour of the words on the player's own [background]: its title, its controls and, in the cover's place, what went
 * wrong with a song. In the light theme that background is whitened, so they're dark. A playback error chose white
 * there by itself and couldn't be read (30 Nov 2026), so there is one choice for them all.
 */
@Composable
internal fun onPlayerBackground(background: PlayerBackgroundStyle, dark: Boolean): Color = when (background) {
    PlayerBackgroundStyle.FOLLOW_THEME -> MaterialTheme.colorScheme.secondary
    else ->
        if (dark)
            MaterialTheme.colorScheme.onSurface
        else {
            val c = MaterialTheme.colorScheme.secondary
            c.copy(alpha = 1f, red = c.red - 0.2f, green = c.green - 0.2f, blue = c.blue - 0.2f)
        }
}
