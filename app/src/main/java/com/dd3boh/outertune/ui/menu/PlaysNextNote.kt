/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.menu

import android.content.Context
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import com.dd3boh.outertune.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The word a song's Play next gives from its menu, the one the swipe to play next gives ("Song" plays next): the menu
 * said nothing at all (the 0.13.6 testers; his "yes, small", 11 Dec 2026). Shown on the app's scope ([scope]: LocalAppScope),
 * as the menu closes at once and its own scope with it. Not the activity found from the menu's context: inside the
 * menu's sheet that came back with nothing on the emulator, and the word never showed.
 */
internal fun sayPlaysNext(scope: CoroutineScope, context: Context, host: SnackbarHostState, title: String) {
    scope.launch {
        host.showSnackbar(
            message = context.getString(R.string.song_added_to_queue, title),
            withDismissAction = true,
            duration = SnackbarDuration.Short,
        )
    }
}
