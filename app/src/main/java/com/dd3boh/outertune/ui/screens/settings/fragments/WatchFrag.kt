/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.settings.fragments

import android.Manifest
import android.app.Activity
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.dd3boh.outertune.R
import com.dd3boh.outertune.ui.component.PreferenceEntry
import com.dd3boh.outertune.ui.dialog.AskFirstDialog
import com.dd3boh.outertune.ui.dialog.DefaultDialog
import com.dd3boh.outertune.ui.dialog.InfoLabel
import com.dd3boh.outertune.ui.screens.settings.settingRow
import com.dd3boh.outertune.watch.WatchCompanion
import com.dd3boh.outertune.watch.WatchLink

/**
 * The Watch group under Player and audio (Unreleased.WATCH_LINK): the watches paired with this
 * phone, Pair a watch with its dialog of six digits, Forget, and on Android 12 and later the
 * system's question that lets a watch start music while InterTune is closed.
 */
@Composable
fun ColumnScope.WatchFrag() {
    val context = LocalContext.current
    val watches by WatchLink.watches.collectAsState()
    val problem by WatchLink.problem.collectAsState()
    val pairing by WatchLink.pairing.collectAsState()
    var pairingOpen by remember { mutableStateOf(false) }
    var forgetting by remember { mutableStateOf<WatchLink.Watch?>(null) }
    // The watch the system's association question is for, while it is up.
    var associating by remember { mutableStateOf<Pair<List<Byte>, String>?>(null) }

    // Read afresh each time the page comes back: Bluetooth or the permission may have changed meanwhile.
    val lifecycle = LocalLifecycleOwner.current
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) WatchLink.refresh(context) }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }

    val nearby = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        WatchLink.refresh(context)
        if (granted) {
            WatchLink.startPairing(context)
            pairingOpen = true
        }
    }
    val systemQuestion = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val asked = associating
        associating = null
        // From Android 13 the system says so itself, with the association's id (WatchCompanion).
        if (asked != null && result.resultCode == Activity.RESULT_OK && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            WatchLink.associated(asked.first, 0)
        }
    }

    fun associate(keyId: List<Byte>, address: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || address.isEmpty()) return
        associating = keyId to address
        WatchCompanion.associate(
            context,
            address,
            launch = { sender -> systemQuestion.launch(IntentSenderRequest.Builder(sender).build()) },
            done = { id -> if (id != null) WatchLink.associated(keyId, id) },
        )
    }

    when (problem) {
        WatchLink.Problem.NEEDS_NEARBY -> InfoLabel(stringResource(R.string.watch_needs_nearby), Modifier.padding(top = 8.dp))
        WatchLink.Problem.BLUETOOTH_OFF -> InfoLabel(stringResource(R.string.watch_bluetooth_off), Modifier.padding(top = 8.dp))
        else -> Unit
    }

    for (watch in watches) {
        PreferenceEntry(
            title = { Text(watch.model.ifEmpty { stringResource(R.string.watch_unnamed) }) },
            description = stringResource(
                when {
                    watch.behind -> R.string.watch_update_watch
                    watch.connected -> R.string.watch_connected
                    else -> R.string.watch_paired
                },
            ),
            icon = { Icon(Icons.Rounded.Watch, null) },
            trailingContent = {
                TextButton(onClick = { forgetting = watch }) { Text(stringResource(R.string.watch_forget)) }
            },
            onClick = { forgetting = watch },
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !watch.associated && WatchCompanion.available(context)) {
            PreferenceEntry(
                title = { Text(stringResource(R.string.watch_wake)) },
                description = stringResource(R.string.watch_wake_description),
                icon = { Icon(Icons.Rounded.PlayArrow, null) },
                onClick = { associate(watch.keyId, watch.address) },
                isEnabled = problem == null,
            )
        }
    }

    PreferenceEntry(
        modifier = Modifier.settingRow(R.string.watch_pair),
        title = { Text(stringResource(R.string.watch_pair)) },
        description = stringResource(R.string.watch_pair_description),
        icon = { Icon(if (watches.isEmpty()) Icons.Rounded.Watch else Icons.Rounded.Add, null) },
        onClick = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !WatchLink.permitted(context)) {
                nearby.launch(Manifest.permission.BLUETOOTH_CONNECT)
            } else {
                WatchLink.startPairing(context)
                pairingOpen = true
            }
        },
        isEnabled = problem != WatchLink.Problem.NO_BLUETOOTH,
    )

    if (pairingOpen) {
        // However the dialog goes, by its buttons or with the page, the phone stops pairing with it,
        // so no watch is left showing digits that nobody here can answer.
        DisposableEffect(Unit) { onDispose { WatchLink.stopPairing() } }
        PairingDialog(
            step = pairing,
            onMatch = { WatchLink.confirmPairing(true) },
            onRefuse = { WatchLink.confirmPairing(false) },
            onAllow = { step ->
                pairingOpen = false
                WatchLink.stopPairing()
                associate(step.keyId, step.address)
            },
            onClose = {
                pairingOpen = false
                WatchLink.stopPairing()
            },
            canAssociate = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && WatchCompanion.available(context),
        )
    }

    forgetting?.let { watch ->
        val name = watch.model.ifEmpty { stringResource(R.string.watch_unnamed) }
        AskFirstDialog(
            title = stringResource(R.string.watch_forget_title, name),
            text = stringResource(R.string.watch_forget_text),
            confirm = stringResource(R.string.watch_forget),
            onConfirm = {
                forgetting = null
                WatchLink.forget(watch.keyId)
            },
            onDismiss = { forgetting = null },
        )
    }
}

/** The pairing, step by step: waiting for the watch, the digits, the other side's tick, and how it ended. */
@Composable
private fun PairingDialog(
    step: WatchLink.PairingStep,
    onMatch: () -> Unit,
    onRefuse: () -> Unit,
    onAllow: (WatchLink.PairingStep.Paired) -> Unit,
    onClose: () -> Unit,
    canAssociate: Boolean,
) {
    val title: String
    var digits: String? = null
    val text: String
    var extra: String? = null
    val buttons: @Composable () -> Unit
    when (step) {
        is WatchLink.PairingStep.Compare -> {
            title = step.watch.ifEmpty { stringResource(R.string.watch_unnamed) }
            digits = step.digits
            text = stringResource(R.string.watch_pair_check)
            buttons = {
                TextButton(onClick = onRefuse) { Text(stringResource(android.R.string.cancel)) }
                TextButton(onClick = onMatch) { Text(stringResource(R.string.watch_pair_match)) }
            }
        }
        is WatchLink.PairingStep.AwaitWatch -> {
            title = step.watch.ifEmpty { stringResource(R.string.watch_unnamed) }
            digits = step.digits
            text = stringResource(R.string.watch_pair_tap_watch)
            buttons = { TextButton(onClick = onClose) { Text(stringResource(android.R.string.cancel)) } }
        }
        is WatchLink.PairingStep.Paired -> {
            title = stringResource(R.string.watch_paired_with, step.watch.ifEmpty { stringResource(R.string.watch_unnamed) })
            if (canAssociate) {
                text = stringResource(R.string.watch_wake)
                extra = stringResource(R.string.watch_wake_description)
                buttons = {
                    TextButton(onClick = onClose) { Text(stringResource(R.string.watch_not_now)) }
                    TextButton(onClick = { onAllow(step) }) { Text(stringResource(R.string.watch_allow)) }
                }
            } else {
                text = ""
                buttons = { TextButton(onClick = onClose) { Text(stringResource(R.string.watch_done)) } }
            }
        }
        WatchLink.PairingStep.Refused -> {
            title = stringResource(R.string.watch_pair)
            text = stringResource(R.string.watch_pair_mismatch)
            buttons = { TextButton(onClick = onClose) { Text(stringResource(R.string.watch_done)) } }
        }
        WatchLink.PairingStep.NoAnswer -> {
            title = stringResource(R.string.watch_pair)
            text = stringResource(R.string.watch_pair_none)
            buttons = { TextButton(onClick = onClose) { Text(stringResource(R.string.watch_done)) } }
        }
        WatchLink.PairingStep.Waiting, WatchLink.PairingStep.Off -> {
            title = stringResource(R.string.watch_pair)
            text = stringResource(R.string.watch_pair_open)
            buttons = { TextButton(onClick = onClose) { Text(stringResource(android.R.string.cancel)) } }
        }
    }
    DefaultDialog(
        onDismiss = onClose,
        title = { Text(title) },
        buttons = buttons,
    ) {
        if (digits != null) {
            Text(
                WatchLink.grouped(digits),
                style = MaterialTheme.typography.displayMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).align(Alignment.CenterHorizontally),
            )
        }
        if (text.isNotEmpty()) {
            Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 16.dp))
        }
        if (extra != null) {
            Text(
                extra,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
    }
}
