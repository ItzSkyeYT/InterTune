/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dd3boh.outertune.R
import com.dd3boh.outertune.playback.SmartShuffle
import com.dd3boh.outertune.ui.component.button.IconButton

/** How long a song kept with Smart Shuffle's plus shows its tick before its row is a plain one. */
internal const val SMART_TICK_MS = 900L

/**
 * Smart Shuffle's two buttons on one of its songs' rows in the queue sheet (Unreleased.SMART_SHUFFLE), beside the row's
 * three dots and handle, as Spotify has them: the plus keeps the song in the list the queue came from ([keepName] says
 * where), a tick for a moment once it is kept ([ticked], [keptName]); the minus is Not this one, which takes it out of
 * the queue. The minus is only [dropShown] where a swipe could take the song too: not with the queue locked.
 */
@Composable
internal fun SmartShuffleButtons(
    ticked: Boolean,
    keepName: String,
    keptName: String,
    dropShown: Boolean,
    onKeep: () -> Unit,
    onDrop: () -> Unit,
) {
    IconButton(onClick = { if (!ticked) onKeep() }) {
        Icon(
            imageVector = if (ticked) Icons.Rounded.CheckCircle else Icons.Rounded.AddCircleOutline,
            contentDescription = if (ticked) keptName else keepName,
            tint = if (ticked) MaterialTheme.colorScheme.primary else LocalContentColor.current,
        )
    }
    if (dropShown) {
        IconButton(onClick = onDrop) {
            Icon(
                imageVector = Icons.Rounded.RemoveCircleOutline,
                contentDescription = stringResource(R.string.smart_shuffle_drop),
            )
        }
    }
}

/**
 * The quiet line under the songs when Smart Shuffle found nothing to mix in ([why]), in the adaptive queue's line's look:
 * its spark, what happened, and why or what comes next.
 */
@Composable
internal fun SmartShuffleNothingLine(why: SmartShuffle.NoneWhy) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 20.dp)
    ) {
        Icon(
            Icons.Rounded.AutoAwesome,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
        )
        Spacer(Modifier.width(16.dp))
        Column {
            Text(
                text = stringResource(R.string.smart_shuffle_nothing),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(if (why == SmartShuffle.NoneWhy.OFFLINE) R.string.smart_shuffle_offline else R.string.smart_shuffle_nothing_why),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
