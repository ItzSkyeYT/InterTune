/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.settings.fragments

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.SettingsCountEnabledKey
import com.dd3boh.outertune.ui.component.ExplainedSwitchPreference
import com.dd3boh.outertune.ui.component.PreferenceEntry
import com.dd3boh.outertune.ui.screens.settings.WHATS_SENT_ROUTE
import com.dd3boh.outertune.ui.screens.settings.settingRow
import com.dd3boh.outertune.ui.screens.settings.toSettings
import com.dd3boh.outertune.ui.screens.walkthrough.Tour
import com.dd3boh.outertune.ui.screens.walkthrough.tourTarget
import com.dd3boh.outertune.utils.SettingsCountSender
import com.dd3boh.outertune.utils.rememberPreference

/**
 * The weekly settings count's switch, with See what's sent under it (Unreleased.SETTINGS_COUNT).
 *
 * In the card of the daily count, under it: both are anonymous counts, and both are off until turned
 * on. They stay two switches, as they are two messages that are never joined (SettingsCountTiming).
 * See what's sent is there whether the switch is on or not: the poll of 21 Nov 2026 asked for the
 * exact message before saying yes.
 */
@Composable
fun ColumnScope.SettingsCountFrag(navController: NavController) {
    // A build with no counter to send to (a fork) has nothing to switch on: see UsageCountFrag.
    if (!SettingsCountSender.inThisBuild) return

    val context = LocalContext.current
    val (enabled, onEnabledChange) = rememberPreference(SettingsCountEnabledKey, defaultValue = false)

    // Where 0.13.5's card on the welcome back page leads, for whoever updates and never sees setup's question.
    ExplainedSwitchPreference(
        modifier = Modifier.tourTarget(Tour.SETTING_SETTINGS_COUNT).settingRow(R.string.settings_count_enabled),
        title = stringResource(R.string.settings_count_enabled),
        explanation = stringResource(R.string.settings_count_enabled_info),
        description = stringResource(R.string.settings_count_enabled_description),
        icon = { Icon(Icons.Rounded.Tune, null) },
        checked = enabled,
        onCheckedChange = { on ->
            onEnabledChange(on)
            // The value just chosen: the file may not have it yet.
            SettingsCountSender.apply(context, on)
        },
    )

    PreferenceEntry(
        modifier = Modifier.settingRow(R.string.settings_count_see),
        title = { Text(stringResource(R.string.settings_count_see)) },
        description = stringResource(R.string.settings_count_see_description),
        icon = { Icon(Icons.Rounded.Visibility, null) },
        onClick = { navController.toSettings(WHATS_SENT_ROUTE) },
    )
}
