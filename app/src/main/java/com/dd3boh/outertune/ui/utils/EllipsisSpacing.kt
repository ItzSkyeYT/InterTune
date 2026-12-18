/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.utils

import android.os.Build
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/**
 * The space between the letters of a line cut at its start or in its middle (TextOverflow.StartEllipsis and
 * MiddleEllipsis): none before Android 15, the style's own from 15 (#456).
 *
 * Before 15, Compose lays such a line out twice when its letters are spaced, as the theme's are: once to learn where the
 * phone puts the "…", then again with the text cut there by hand. It cuts where the phone's layout says, without a
 * check, and a Huawei on Android 10 gave it a place outside the text: the saved queues' names in the queue closed the
 * app. With no space between the letters Compose leaves the "…" to the phone, which draws it where it can. The theme's
 * 0.1 to 0.5 sp between letters is all that changes on screen.
 */
fun ellipsisLetterSpacing(sdk: Int = Build.VERSION.SDK_INT): TextUnit = if (sdk < 35) 0.sp else TextUnit.Unspecified
