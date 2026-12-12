/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.component

import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Update
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.dd3boh.outertune.BuildConfig
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.utils.Toaster
import com.dd3boh.outertune.utils.WaitingReport
import com.dd3boh.outertune.utils.WaitingReports
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The first open after an update, for a report kept on Update (Unreleased.UPDATE_FIRST): "Your report from 0.13.5 is
 * waiting. Does it still happen in 0.14?" Yes opens Report a problem with it under this version's report, which files
 * only on a tap on Send. No deletes it and sends nothing, not even a count. Nothing shows without such a report.
 */
@Composable
fun WaitingReportCardIfAny(modifier: Modifier = Modifier) {
    if (!Unreleased.UPDATE_FIRST) return
    val context = LocalContext.current
    var waiting by remember { mutableStateOf<WaitingReport?>(null) }
    var reporting by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        waiting = withContext(Dispatchers.IO) { WaitingReports.read(context) }
            ?.takeIf { WaitingReports.askNow(it, BuildConfig.VERSION_CODE) }
    }
    val report = waiting ?: return
    NoteCard(
        icon = Icons.Rounded.Update,
        title = stringResource(R.string.update_first_waiting, report.versionName, BuildConfig.VERSION_NAME),
        body = stringResource(R.string.update_first_waiting_body),
        modifier = modifier,
    ) {
        NoteButton(stringResource(R.string.update_first_yes)) { reporting = true }
        NoteButton(stringResource(R.string.update_first_no)) {
            WaitingReports.forget(context)
            waiting = null
            Toaster.show(context, R.string.update_first_fixed, Toast.LENGTH_SHORT)
        }
    }
    if (reporting) ProblemReportDialog(
        onDismiss = {
            reporting = false
            // Sent: the report went with it, and the card with it. Closed without sending: the question stays.
            if (WaitingReports.read(context) == null) waiting = null
        },
        waiting = report,
    )
}
