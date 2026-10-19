/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wear.pairing

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.ConfirmationDialogDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.FailureConfirmationDialog
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.OpenOnPhoneDialog
import androidx.wear.compose.material3.OpenOnPhoneDialogDefaults
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SuccessConfirmationDialog
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.confirmationDialogCurvedText
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.material3.openOnPhoneDialogCurvedText
import dev.skye.intertune.wear.LinkStatus
import dev.skye.intertune.wear.PairingState
import dev.skye.intertune.wear.R
import dev.skye.intertune.wear.ui.EdgeLabel
import dev.skye.intertune.wear.ui.StatusTimeText
import dev.skye.intertune.wear.ui.WATCH_41MM
import dev.skye.intertune.wear.ui.WearTheme
import dev.skye.intertune.wear.ui.screenWidth
import dev.skye.intertune.wear.ui.sideMargin
import dev.skye.intertune.wearlink.Pairing
import kotlin.math.roundToInt

/**
 * Pairing with the phone, once: what to open on the phone, then Pair, which asks for Nearby
 * devices first; then the six digits, which the person compares with the phone's and answers on
 * both. The phone's page and this one can be opened in either order: the watch keeps looking for
 * two minutes, or until the page is left (WearApp's back), and the dim screen does not stop it.
 */
@Composable
fun PairingScreen(
    state: PairingState,
    onPair: () -> Unit,
    onAnswer: (Boolean) -> Unit,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    var refused by remember { mutableStateOf(false) }
    val nearby = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        refused = !granted
        if (granted) onPair()
    }
    val pair = {
        val needsAsking = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        if (needsAsking) nearby.launch(Manifest.permission.BLUETOOTH_CONNECT) else onPair()
    }
    val words = when {
        refused || state == PairingState.NeedsPermission -> stringResource(R.string.allow_nearby)
        state == PairingState.BluetoothOff -> stringResource(R.string.turn_on_bluetooth)
        state == PairingState.Looking || state is PairingState.Compare || state == PairingState.AwaitPhone -> stringResource(R.string.pair_looking)
        state == PairingState.NoPhone -> stringResource(R.string.pair_no_phone)
        else -> stringResource(R.string.pair_how)
    }
    val looking = state == PairingState.Looking || state is PairingState.Compare || state == PairingState.AwaitPhone
    WordsPage(
        title = stringResource(R.string.pair_with_phone),
        words = words,
        button = stringResource(if (state == PairingState.NoPhone || refused) R.string.try_again else R.string.pair),
        buttonEnabled = !looking,
        onButton = { pair() },
    )

    // The six digits: the person compares them with the phone's, and answers here too.
    val compare = state as? PairingState.Compare
    AlertDialog(
        visible = compare != null,
        onDismissRequest = { onAnswer(false) },
        confirmButton = { AlertDialogDefaults.ConfirmButton(onClick = { onAnswer(true) }) },
        dismissButton = { AlertDialogDefaults.DismissButton(onClick = { onAnswer(false) }) },
        title = { Text(compare?.let { Pairing.grouped(it.digits) }.orEmpty(), style = MaterialTheme.typography.displaySmall) },
        text = { Text(stringResource(R.string.pair_same_number), textAlign = TextAlign.Center) },
    )

    val onPhoneStyle = OpenOnPhoneDialogDefaults.curvedTextStyle
    val confirmOnPhone = stringResource(R.string.pair_confirm_on_phone)
    OpenOnPhoneDialog(
        visible = state == PairingState.AwaitPhone,
        onDismissRequest = {},
        curvedText = { openOnPhoneDialogCurvedText(confirmOnPhone, onPhoneStyle) },
        // As long as the phone's own dialog waits.
        durationMillis = 120_000,
    )

    val confirmationStyle = ConfirmationDialogDefaults.curvedTextStyle
    val done = stringResource(R.string.pair_done)
    SuccessConfirmationDialog(
        visible = state == PairingState.Done,
        onDismissRequest = onDone,
        curvedText = { confirmationDialogCurvedText(done, confirmationStyle) },
    )

    var mismatchSeen by remember { mutableStateOf(false) }
    LaunchedEffect(state) { if (state != PairingState.Mismatch) mismatchSeen = false }
    FailureConfirmationDialog(
        visible = state == PairingState.Mismatch && !mismatchSeen,
        onDismissRequest = { mismatchSeen = true },
        curvedText = null,
    ) {
        Text(stringResource(R.string.pair_mismatch), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 12.dp))
    }
}

/** "Your phone": the phone this watch is paired with, and the way to forget it. */
@Composable
fun YourPhoneScreen(model: String?, onForget: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    WordsPage(
        title = stringResource(R.string.your_phone),
        words = model.orEmpty(),
        button = stringResource(R.string.forget_phone),
        onButton = { asking = true },
    )
    AlertDialog(
        visible = asking,
        onDismissRequest = { asking = false },
        confirmButton = {
            AlertDialogDefaults.ConfirmButton(onClick = {
                asking = false
                onForget()
            })
        },
        dismissButton = { AlertDialogDefaults.DismissButton(onClick = { asking = false }) },
        title = { Text(stringResource(R.string.forget_phone)) },
        text = { Text(stringResource(R.string.forget_phone_text), textAlign = TextAlign.Center) },
    )
}

/** A title, a few words under it, and one action at the bottom edge: the pairing pages' shape. */
@Composable
private fun WordsPage(title: String, words: String, button: String, onButton: () -> Unit, buttonEnabled: Boolean = true) {
    val list = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val screen = screenWidth()
    ScreenScaffold(
        scrollState = list,
        contentPadding = PaddingValues(start = sideMargin(screen), end = sideMargin(screen), top = (30 * screen.value / 192).roundToInt().dp),
        edgeButton = {
            EdgeButton(onClick = onButton, buttonSize = EdgeButtonSize.Medium, enabled = buttonEnabled) {
                EdgeLabel(button)
            }
        },
    ) { contentPadding ->
        TransformingLazyColumn(state = list, contentPadding = contentPadding) {
            item {
                ListHeader(modifier = Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
                    Text(title, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            if (words.isNotEmpty()) {
                item {
                    Text(
                        words,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp).transformedHeight(this, spec),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Preview(name = "Pairing", device = WATCH_41MM, showSystemUi = true)
@Composable
private fun PairingPreview() {
    WearTheme(null) {
        AppScaffold(timeText = { StatusTimeText(LinkStatus.PhoneAway()) }) {
            PairingScreen(PairingState.Idle, onPair = {}, onAnswer = {}, onDone = {})
        }
    }
}
