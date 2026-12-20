/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.PlayedTogetherAskedKey
import com.dd3boh.outertune.engine.PlayedTogether
import com.dd3boh.outertune.ui.component.ExplainButton
import com.dd3boh.outertune.utils.PlayedTogetherWork
import com.dd3boh.outertune.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The played-together lists' row on Settings > Recommendations (Unreleased.PLAYED_TOGETHER with the 0.14 engine), drawn
 * there with these: what is on the phone, and the one thing to do about it. Not there: a tap gets it (on Wi-Fi). Waiting
 * or under way: a tap cancels. On the phone: Remove. A download that did not check out says so, and a tap tries again.
 */
@Composable
fun rememberPlayedTogetherState(): PlayedTogetherWork.State {
    val context = LocalContext.current
    val state by PlayedTogetherWork.state.collectAsState()
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { PlayedTogetherWork.refresh(context) } }
    return state
}

/** The row's line for [state]. */
@Composable
fun playedTogetherLine(state: PlayedTogetherWork.State): String {
    val context = LocalContext.current
    return when (state) {
        PlayedTogetherWork.State.None -> stringResource(R.string.played_together_get)
        PlayedTogetherWork.State.Waiting -> stringResource(R.string.played_together_waiting)
        is PlayedTogetherWork.State.Getting -> stringResource(
            R.string.played_together_getting,
            Formatter.formatShortFileSize(context, state.have),
            Formatter.formatShortFileSize(context, state.of),
        )
        PlayedTogetherWork.State.Ready -> stringResource(R.string.played_together_ready)
        is PlayedTogetherWork.State.Failed -> stringResource(if (state.wrongFile) R.string.played_together_failed else R.string.played_together_refused)
    }
}

/** The row's tap in [state]: get it, or cancel what waits or is under way. */
fun playedTogetherTap(context: Context, scope: CoroutineScope, state: PlayedTogetherWork.State) {
    scope.launch(Dispatchers.IO) {
        when (state) {
            PlayedTogetherWork.State.None, is PlayedTogetherWork.State.Failed -> PlayedTogetherWork.start(context)
            PlayedTogetherWork.State.Waiting, is PlayedTogetherWork.State.Getting -> PlayedTogetherWork.stop(context, remove = false)
            PlayedTogetherWork.State.Ready -> {}
        }
    }
}

/** The row's end: Remove once the file is on the phone, else what it is, explained. */
@Composable
fun PlayedTogetherEnd(state: PlayedTogetherWork.State, title: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    if (state == PlayedTogetherWork.State.Ready) {
        TextButton(onClick = { scope.launch(Dispatchers.IO) { PlayedTogetherWork.stop(context, remove = true) } }) {
            Text(stringResource(R.string.played_together_remove))
        }
    } else {
        ExplainButton(title, stringResource(R.string.played_together_info))
    }
}

/**
 * The played-together lists' question above Quick picks, asked once (his pick of 20 Dec 2026: a download on first use,
 * with a yes): drawn only while the file is not on the phone and the card has not been answered. Download starts it on
 * Wi-Fi; Not now leaves it to Settings > Recommendations. Either answer puts the card away for good.
 */
@Composable
fun PlayedTogetherAskIfAny(modifier: Modifier = Modifier) {
    if (!PlayedTogether.on()) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val (asked, onAsked) = rememberPreference(PlayedTogetherAskedKey, defaultValue = false)
    // The file's presence read once as the card comes, not at every recomposition; a download finishing says so.
    val onThePhone = remember { PlayedTogether.ready(context) }
    val state by PlayedTogetherWork.state.collectAsState()
    if (asked || onThePhone || state == PlayedTogetherWork.State.Ready) return
    ElevatedCard(modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.Hub, null)
                Text(stringResource(R.string.played_together_ask_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            Text(stringResource(R.string.played_together_ask_text), style = MaterialTheme.typography.bodyMedium)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { onAsked(true) }) { Text(stringResource(R.string.played_together_ask_no)) }
                Button(onClick = {
                    onAsked(true)
                    scope.launch(Dispatchers.IO) { PlayedTogetherWork.start(context) }
                }) { Text(stringResource(R.string.played_together_ask_yes)) }
            }
        }
    }
}
