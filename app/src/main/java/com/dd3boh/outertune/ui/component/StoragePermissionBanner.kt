/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.component

import android.content.pm.PackageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.dd3boh.outertune.MainActivity
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.LocalLibraryEnableKey
import com.dd3boh.outertune.ui.utils.MEDIA_PERMISSION_LEVEL
import com.dd3boh.outertune.utils.rememberPreference

/**
 * The banner over Folders and the Library lists while local media is on and the app may not read
 * the music on the device. What a tap does is the screen's own: each asks for the permission.
 *
 * Square, the way it is drawn. A text button is a pill and cuts its label to that shape: once
 * the sentence ran to four lines, in French at a large font size, the pill's round ends took
 * the first letters of its first and last lines.
 */
@Composable
fun StoragePermissionBanner(onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        shape = RectangleShape,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.error)
    ) {
        Text(
            text = stringResource(R.string.missing_media_permission_warning),
            color = Color.White,
            style = MaterialTheme.typography.bodyLarge
        )
    }
}

/**
 * The library's banner on its own, for a tablet's line of chips and sort (SideBySide), which draws it across the whole
 * width above them: while local media is on and the music may not be read, until a tap asks for the permission, as each
 * screen's own banner does.
 */
@Composable
fun LibraryStorageBanner() {
    val context = LocalContext.current
    val localLibEnable by rememberPreference(LocalLibraryEnableKey, defaultValue = true)
    var shown by remember {
        mutableStateOf(context.checkSelfPermission(MEDIA_PERMISSION_LEVEL) != PackageManager.PERMISSION_GRANTED)
    }
    if (localLibEnable && shown) {
        StoragePermissionBanner(
            onClick = {
                shown = false
                (context as MainActivity).permissionLauncher.launch(MEDIA_PERMISSION_LEVEL)
            }
        )
    }
}
