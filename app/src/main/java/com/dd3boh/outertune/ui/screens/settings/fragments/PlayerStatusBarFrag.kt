/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.settings.fragments

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.PlayerHideStatusBarKey
import com.dd3boh.outertune.ui.component.SwitchPreference
import com.dd3boh.outertune.ui.screens.settings.settingRow
import com.dd3boh.outertune.utils.rememberPreference

/**
 * Hide Android's status bar while the player is open (Unreleased.PLAYER_HIDE_STATUS_BAR): the player reads the same
 * key. Here and not in ThemePlayerFrag, which the setup wizard shows too.
 */
@Composable
fun ColumnScope.PlayerStatusBarFrag() {
    val (hide, onHideChange) = rememberPreference(PlayerHideStatusBarKey, defaultValue = false)
    SwitchPreference(
        modifier = Modifier.settingRow(R.string.player_hide_status_bar),
        title = { Text(stringResource(R.string.player_hide_status_bar)) },
        description = stringResource(R.string.player_hide_status_bar_description),
        icon = { Icon(Icons.Rounded.Fullscreen, null) },
        checked = hide,
        onCheckedChange = onHideChange,
    )
}
