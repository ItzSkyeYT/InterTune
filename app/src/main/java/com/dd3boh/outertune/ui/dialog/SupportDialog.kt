/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.dialog

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.VolunteerActivism
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dd3boh.outertune.utils.AddressBook
import com.dd3boh.outertune.utils.BuiltInKeys
import com.dd3boh.outertune.R
import com.dd3boh.outertune.utils.Donors

/**
 * About > Support InterTune: how to give, which is InterTune's Ko-fi since 8 Nov 2026 (cards, then
 * PayPal), GitHub Sponsors since 21 Nov 2026 (monthly or once), or a direct message on the Discord server for crypto (as the first donation came, on
 * 17 Oct 2026), and thanks to those who have, each name on a line of its own. The two ways are
 * buttons the width of the note, so a large font never pushes them into each other. The names come from README > Donors ([Donors]): the
 * last list shows at once, and the README is asked again while the note is open, so a donor added
 * there appears without an update. The text scrolls, so a long list never pushes the buttons off
 * a short screen.
 */
@Composable
fun SupportDialog(onDismiss: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val donors by produceState(initialValue = emptyList<String>()) {
        value = Donors.cached(context)
        value = Donors.refresh(context)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.VolunteerActivism, contentDescription = null) },
        title = { Text(stringResource(R.string.support_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.support_text), style = MaterialTheme.typography.bodyMedium)
                // InterTune's own Ko-fi and server, not a fork's (FORKS.md). The ways to give and the community where
                // the address book says (AddressBook): Ko-fi, GitHub Sponsors and the Discord server today, each in
                // the app's own words; another by its name.
                if (BuiltInKeys.official) {
                    val book = AddressBook.current
                    Spacer(Modifier.height(16.dp))
                    book.donate.forEachIndexed { i, way ->
                        val label = when {
                            AddressBook.isNamed(way, AddressBook.KO_FI) -> stringResource(R.string.support_kofi)
                            AddressBook.isNamed(way, AddressBook.GITHUB_SPONSORS) -> stringResource(R.string.support_github)
                            else -> way.name
                        }
                        val open = {
                            uriHandler.openUri(way.url)
                            onDismiss()
                        }
                        // The first the big one, as Ko-fi has been.
                        if (i == 0) FilledTonalButton(onClick = open, modifier = Modifier.fillMaxWidth()) { Text(label) }
                        else OutlinedButton(onClick = open, modifier = Modifier.fillMaxWidth()) { Text(label) }
                    }
                    book.community.forEach { place ->
                        OutlinedButton(
                            onClick = {
                                uriHandler.openUri(place.url)
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(if (AddressBook.isNamed(place, AddressBook.DISCORD)) stringResource(R.string.support_discord) else place.name) }
                    }
                }
                if (donors.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        stringResource(R.string.support_thanks),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    donors.forEach { name ->
                        Row(Modifier.padding(start = 4.dp, top = 6.dp)) {
                            Text("•", style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.ok)) } },
    )
}
