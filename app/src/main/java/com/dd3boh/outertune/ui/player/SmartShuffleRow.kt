/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.player

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dd3boh.outertune.R
import com.dd3boh.outertune.playback.SmartShuffle
import com.dd3boh.outertune.ui.component.button.IconButton

/** How long a song kept with Smart Shuffle's plus shows its tick before its row is a plain one. */
internal const val SMART_TICK_MS = 900L

/** How long Smart Shuffle's buttons take to fade out of a row once its song is kept, the tick still on them. */
internal const val SMART_FADE_MS = 300

/**
 * Smart Shuffle's two buttons on one of its songs' rows in the queue sheet (Unreleased.SMART_SHUFFLE), beside the row's
 * three dots and handle, as Spotify has them. The plus keeps the song in the list the queue came from ([keepName] says
 * where), and once it is kept shows a tick for a moment ([kept], what the tick says: "Added to ..."). A tap on a plus
 * whose keep has not landed yet ([keeping]) does nothing. The minus is Not this one, which takes the song out of the
 * queue; it is only [dropShown] where a swipe could take the song too, not with the queue locked.
 *
 * The plus's name turns into the tick's as the keep lands, and a polite live region reads it out: a screen reader hears
 * "Added to ..." without moving, where before only the icon's description changed, and the button was gone a moment
 * later.
 */
@Composable
internal fun SmartShuffleButtons(
    kept: String?,
    keeping: Boolean,
    keepName: String,
    dropShown: Boolean,
    onKeep: () -> Unit,
    onDrop: () -> Unit,
) {
    // In a row of their own: the fade that takes them out lays its content out as one.
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(
            onClick = { if (kept == null && !keeping) onKeep() },
            modifier = Modifier.semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = kept ?: keepName
            },
        ) {
            Icon(
                imageVector = if (kept != null) Icons.Rounded.CheckCircle else Icons.Rounded.AddCircleOutline,
                contentDescription = null,
                tint = if (kept != null) MaterialTheme.colorScheme.primary else LocalContentColor.current,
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
}

/**
 * The quiet line under the song playing when Smart Shuffle found nothing to mix in ([why]), as Mix's line under it
 * (MixNextLine): the mark its songs wear, then what happened and when it tries again, where the eye is when the queue
 * opens. At the foot of the list it sat hundreds of rows below the song playing in a long playlist, where nobody saw it.
 */
@Composable
internal fun SmartShuffleNothingLine(why: SmartShuffle.NoneWhy, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 74.dp, end = 16.dp, top = 2.dp, bottom = 8.dp),
    ) {
        Icon(
            Icons.Rounded.AutoAwesome,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = stringResource(if (why == SmartShuffle.NoneWhy.OFFLINE) R.string.smart_shuffle_offline else R.string.smart_shuffle_nothing),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
