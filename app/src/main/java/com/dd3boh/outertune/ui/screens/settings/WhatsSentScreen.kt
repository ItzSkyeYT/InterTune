/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.settings

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.dd3boh.outertune.R
import com.dd3boh.outertune.ui.component.ColumnWithContentPadding
import com.dd3boh.outertune.ui.component.FloatingTopBar
import com.dd3boh.outertune.utils.SettingsCountSender
import com.dd3boh.outertune.utils.dataStore
import kotlinx.coroutines.flow.map

/** See what's sent: under Privacy and history, and from setup's question. */
const val WHATS_SENT_ROUTE = "settings/privacy/whats_sent"

/**
 * See what's sent (Unreleased.SETTINGS_COUNT): the weekly settings count's last report, word for word
 * as it went, or before the first one the report as it would go now (SettingsCount.shown).
 *
 * Ti-Die, 19 Nov 2026: "people don't believe you when you say it's anonymous". So this shows the very
 * text that is sent, kept by the look that sent it, and nothing in its place: no table made from it,
 * no names put into words. It is JSON a setting a line, so that it can be read as it is. Selectable,
 * to be copied and checked. Under it, what the counter adds: the country, read from the connection.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhatsSentScreen(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    val context = LocalContext.current
    // Live: a report that goes while the page is open is the one it shows.
    val shown by remember(context) { context.dataStore.data.map { SettingsCountSender.shown(it) } }
        .collectAsState(initial = remember(context) { SettingsCountSender.shown(context.dataStore.current) })

    ColumnWithContentPadding(
        modifier = Modifier.fillMaxHeight(),
        columnModifier = Modifier.padding(horizontal = 16.dp),
    ) {
        val sentAt = shown.sentAt
        Text(
            text = if (sentAt != null) {
                stringResource(
                    R.string.settings_count_sent_on,
                    DateUtils.formatDateTime(context, sentAt, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY),
                )
            } else stringResource(R.string.settings_count_not_sent),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
        )
        Spacer(Modifier.height(8.dp))
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            SelectionContainer {
                // The text as it went, character for character.
                Text(
                    text = shown.text,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, lineHeight = 19.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.settings_count_page_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }

    FloatingTopBar(title = stringResource(R.string.settings_count_page_title), navController = navController)
}
