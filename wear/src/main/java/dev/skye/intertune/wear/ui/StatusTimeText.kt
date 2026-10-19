/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.curvedComposable
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.TimeText
import androidx.wear.compose.material3.TimeTextDefaults
import androidx.wear.compose.material3.timeTextCurvedText
import androidx.wear.compose.material3.timeTextSeparator
import dev.skye.intertune.wear.LinkStatus
import dev.skye.intertune.wear.R

/**
 * The clock at the top, with where the music is before the time: the phone's icon while it plays
 * there, crossed out when the phone is away. An icon rather than "On phone": the clock may take 70
 * degrees of the edge, and "On phone · 10:09" needs about 90 on the 41 mm watch, so the words would
 * be cut. The words are still there for TalkBack.
 */
@Composable
fun StatusTimeText(status: LinkStatus, dim: Boolean = false, overPicture: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val icon = when (status) {
        LinkStatus.OnPhone -> R.drawable.smartphone
        LinkStatus.Connecting -> R.drawable.sync
        is LinkStatus.PhoneAway -> R.drawable.mobile_off
    }
    val tint = when {
        dim -> DimColors.mark
        status is LinkStatus.PhoneAway -> colors.error
        status == LinkStatus.Connecting -> colors.onSurfaceVariant
        else -> colors.primary
    }
    val words = stringResource(
        when (status) {
            LinkStatus.OnPhone -> R.string.status_on_phone
            LinkStatus.Connecting -> R.string.status_connecting
            is LinkStatus.PhoneAway -> R.string.status_phone_away
        },
    )
    val painter = painterResource(icon)
    val timeStyle = if (dim) TimeTextDefaults.timeTextStyle(color = DimColors.mark) else null
    // Material puts a dark band under the clock, so a list that scrolls beneath it stays readable.
    // Over Now playing nothing moves, and the cover's veil is darkest at the edge already.
    TimeText(backgroundColor = if (overPicture) Color.Transparent else TimeTextDefaults.backgroundColor()) { time ->
        curvedComposable {
            Icon(painter, contentDescription = words, modifier = Modifier.size(15.dp), tint = tint)
        }
        timeTextSeparator(timeStyle)
        timeTextCurvedText(time, timeStyle)
    }
}
