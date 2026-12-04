/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.utils

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import com.dd3boh.outertune.utils.LoadTiming

/**
 * For the load timing on a test phone (LoadTiming, off unless the phone asks for it): the frame a page is first drawn
 * in, and the frame its content first shows in, in place of its placeholder.
 */
@Composable
fun LoadTimingShown(page: String, ready: Boolean) {
    LaunchedEffect(Unit) { if (LoadTiming.on) { withFrameNanos { }; LoadTiming.mark("$page first frame") } }
    LaunchedEffect(ready) { if (ready && LoadTiming.on) { withFrameNanos { }; LoadTiming.mark("$page shown") } }
}
