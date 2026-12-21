/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.dd3boh.outertune.LocalNetworkConnected
import com.dd3boh.outertune.R
import com.dd3boh.outertune.ui.screens.search.searchLibraryLabel

/**
 * In place of a page's loading shimmer once its request has failed, which otherwise stays up for
 * as long as the page is open.
 *
 * [onSearchLibrary], for a search on YouTube Music that failed for want of a connection (FailedNote,
 * Unreleased.LOCAL_FILES_SEARCH), puts the library's search for the same words beside Retry, in the
 * bar's own words for it and with its picture, as the library's search offers YouTube Music's.
 *
 * [text], for a page that knows why, in place of the two it says by itself: no connection, or an unknown error.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LoadFailed(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    onSearchLibrary: (() -> Unit)? = null,
    text: String? = null,
) {
    val connected = LocalNetworkConnected.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 24.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.CloudOff,
            contentDescription = null,
            modifier = Modifier.size(64.dp)
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = text ?: stringResource(if (connected) R.string.error_unknown else R.string.error_no_internet),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        if (onSearchLibrary == null) {
            TextButton(onClick = onRetry) {
                Text(stringResource(R.string.retry))
            }
        } else {
            // Beside Retry, and under it in a large font or a long language.
            FlowRow(horizontalArrangement = Arrangement.Center) {
                TextButton(onClick = onRetry) {
                    Text(stringResource(R.string.retry))
                }
                TextButton(onClick = onSearchLibrary) {
                    Icon(
                        imageVector = Icons.Rounded.LibraryMusic,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(searchLibraryLabel(stringResource(R.string.search_library)))
                }
            }
        }
    }
}
