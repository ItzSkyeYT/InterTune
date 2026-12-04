/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.utils

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dd3boh.outertune.constants.Unreleased
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/*
 * A screen's data, collected only while the screen can be seen. With [Unreleased.HOME_KEPT], Home stays built while
 * another tab shows (KeptHome), and what it collects, its own rows and every card's song, album and download, waits
 * until it shows again: it follows the lifecycle of the screen it is on, which is Home's own back stack entry there,
 * started only while Home is on screen. Inside the nav host a screen's lifecycle is started while it can be seen too,
 * so for the other screens nothing changes but that their data waits while the app is in the background. Without the
 * flag, collected as it always was.
 */

/** [StateFlow.collectAsState], collected only while the screen it is on is started ([Unreleased.HOME_KEPT]). */
@Composable
fun <T> StateFlow<T>.collectWhileShown(): State<T> =
    if (Unreleased.HOME_KEPT) collectAsStateWithLifecycle() else collectAsState()

/** [Flow.collectAsState], collected only while the screen it is on is started ([Unreleased.HOME_KEPT]). */
@Composable
fun <T> Flow<T>.collectWhileShown(initial: T): State<T> =
    if (Unreleased.HOME_KEPT) collectAsStateWithLifecycle(initialValue = initial) else collectAsState(initial = initial)
