/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.dialog

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.dd3boh.outertune.R
import com.zionhuang.innertube.models.AccountChannel

/**
 * The YouTube channels of the signed-in account, its own and its Brand Accounts', each with its picture, its name and
 * its handle, and [selected] marked: one tap picks one (AccountChannels). Laid out as a choice of Settings is
 * (ListPreference). [explain] heads the list with what the choice is for, where nothing on screen says it: the
 * question at sign-in. From the row in Account settings the row's own title says it.
 */
@Composable
fun ChannelDialog(
    channels: List<AccountChannel>,
    selected: AccountChannel?,
    onPick: (AccountChannel) -> Unit,
    onDismiss: () -> Unit,
    explain: Boolean = false,
) {
    ListDialog(onDismiss = onDismiss) {
        if (explain) {
            item(key = "explain") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        // Lined up with the circles of the radio buttons below (16 dp, and their own 2).
                        .padding(start = 18.dp, end = 18.dp, bottom = 12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.youtube_channel),
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.youtube_channel_explain),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        items(channels, key = { "channel:" + it.id }) { channel ->
            val isSelected = channel.id == selected?.id
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onPick(channel) })
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                RadioButton(selected = isSelected, onClick = null)
                Spacer(Modifier.width(16.dp))
                ChannelPicture(url = channel.thumbnailUrl, size = 40.dp)
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = channel.name,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    (channel.handle ?: channel.byline)?.takeIf { it != channel.name }?.let { line ->
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** A channel's picture in a round, or the account's icon where it has none. */
@Composable
fun ChannelPicture(url: String?, size: Dp, modifier: Modifier = Modifier) {
    if (url.isNullOrBlank()) {
        Icon(Icons.Rounded.AccountCircle, contentDescription = null, modifier = modifier.size(size))
    } else {
        AsyncImage(
            model = url,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
    }
}
