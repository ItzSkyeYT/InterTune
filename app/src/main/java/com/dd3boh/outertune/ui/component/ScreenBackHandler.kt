/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.component

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable

/**
 * A screen's own Back (leave a selection, clear a filter, close a search) that steps aside while
 * the player is open over the screen: Back is then the player's. The player's handler is put in
 * place first, and a screen's, put in place later, wins: one Back cleared a Library filter under
 * the open player and left the player open (seen on a Pixel 5, 21 Oct 2026).
 */
@Composable
fun ScreenBackHandler(enabled: Boolean = true, onBack: () -> Unit) {
    // Only while the player takes Back: on its way down it leaves Back to the screen (BottomSheet's isCollapsing, #31);
    // a screen that stepped aside then too left a quick second Back to nobody, and Android sent the app away.
    val player = LocalPlayerSheet.current
    val playerOpen = player?.takesBack == true
    BackHandler(enabled = enabled && !playerOpen, onBack = onBack)
}
