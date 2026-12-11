/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.settings.fragments

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.ScreenLockPortrait
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.ThumbDownOffAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.MediaControlButtonsKey
import com.dd3boh.outertune.constants.MediaControlLayoutKey
import com.dd3boh.outertune.playback.MediaControlButton
import com.dd3boh.outertune.playback.MediaControlButtons
import com.dd3boh.outertune.playback.NotificationLayouts
import com.dd3boh.outertune.playback.RowButton
import com.dd3boh.outertune.playback.RowPlace
import com.dd3boh.outertune.ui.component.PreferenceEntry
import com.dd3boh.outertune.ui.dialog.ActionPromptDialog
import com.dd3boh.outertune.utils.rememberPreference
import com.dd3boh.outertune.ui.screens.walkthrough.Tour
import com.dd3boh.outertune.ui.screens.settings.settingRow
import com.dd3boh.outertune.ui.screens.walkthrough.tourTarget
import com.dd3boh.outertune.utils.editOrSay
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch

/**
 * What the phone's media controls show around play and pause: the notification, the lock screen and One UI's media
 * panel.
 *
 * The dialog draws the notification's row and the buttons it does not show ([NotificationButtonsEditor], pull request
 * #366): two buttons after next, as the setting always picked, and previous's place or next's for another button. It
 * starts from what is saved every time it opens, and saves nothing until OK. A row that is previous, next and two more
 * is saved as the two picked, the way it always was, so the service sends it the same way; any other is saved as a row
 * of one's own. The service follows the setting and redraws the controls as soon as it changes.
 */
@Composable
fun ColumnScope.MediaControlButtonsFrag() {
    val saved by rememberPreference(MediaControlButtonsKey, defaultValue = "")
    val chosen = remember(saved) { MediaControlButtons.parse(saved) }
    val savedRow by rememberPreference(MediaControlLayoutKey, defaultValue = "")
    val ownRow = remember(savedRow) { NotificationLayouts.read(savedRow) }
    var showDialog by remember { mutableStateOf(false) }

    PreferenceEntry(
        modifier = Modifier.tourTarget(Tour.SETTING_MEDIA_BUTTONS).settingRow(R.string.media_control_buttons),
        title = { Text(stringResource(R.string.media_control_buttons)) },
        // The two picked, as always; a row of one's own in the notification's order.
        description = if (ownRow == null) chosen.map { mediaControlLabel(it) }.joinToString(", ")
            else RowPlace.entries.mapNotNull { NotificationLayouts.at(ownRow, it) }.map { rowButtonLabel(it) }.joinToString(", "),
        icon = { Icon(Icons.Rounded.ScreenLockPortrait, null) },
        onClick = { showDialog = true }
    )

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    if (showDialog) {
        // Starts from what is saved every time it opens, and saves nothing until OK.
        var row by remember { mutableStateOf(ownRow ?: NotificationLayouts.of(chosen)) }
        ActionPromptDialog(
            title = stringResource(R.string.media_control_buttons),
            onDismiss = { showDialog = false },
            onConfirm = {
                showDialog = false
                val picked = row.pick
                val written = NotificationLayouts.write(row)
                // One edit for both, so the service never sees the row and the two picked disagree. NonCancellable, as
                // rememberPreference writes: the page may close at once.
                coroutineScope.launch(NonCancellable) {
                    context.editOrSay {
                        if (picked != null) {
                            it[MediaControlButtonsKey] = MediaControlButtons.serialize(picked)
                            it.remove(MediaControlLayoutKey)
                        } else {
                            it[MediaControlLayoutKey] = written
                        }
                    }
                }
            },
            onReset = { row = NotificationLayouts.DEFAULT },
            onCancel = { showDialog = false },
        ) {
            NotificationButtonsEditor(
                layout = row,
                // Dislike only where its flag is on.
                offered = MediaControlButtons.offered,
                onLayoutChange = { row = it },
                name = { rowButtonLabel(it) },
                icon = { rememberVectorPainter(rowButtonIcon(it)) },
                // The body scrolls in what the dialog leaves it: a phone on its side cut Not shown's names in half and
                // put a fifth button out of reach (the 0.13.6 testers). The editor reads every place in the window and
                // takes them at the lift, and a held button's drag is its own, so a scroll moves nothing under it.
                modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(top = 12.dp, bottom = 8.dp),
            )
        }
    }
}

@Composable
private fun rowButtonLabel(button: RowButton): String = when (button) {
    RowButton.Previous -> stringResource(R.string.widget_previous)
    RowButton.Next -> stringResource(R.string.widget_next)
    is RowButton.Of -> mediaControlLabel(button.button)
}

private fun rowButtonIcon(button: RowButton): ImageVector = when (button) {
    RowButton.Previous -> Icons.Rounded.SkipPrevious
    RowButton.Next -> Icons.Rounded.SkipNext
    is RowButton.Of -> mediaControlIcon(button.button)
}

@Composable
private fun mediaControlLabel(button: MediaControlButton): String = stringResource(
    when (button) {
        MediaControlButton.LIKE -> R.string.action_like
        MediaControlButton.RADIO -> R.string.start_radio
        MediaControlButton.SHUFFLE -> R.string.shuffle
        MediaControlButton.REPEAT -> R.string.media_control_repeat
        MediaControlButton.LIBRARY -> R.string.add_to_library
        MediaControlButton.DISLIKE -> R.string.menu_dislike
    }
)

private fun mediaControlIcon(button: MediaControlButton): ImageVector = when (button) {
    MediaControlButton.LIKE -> Icons.Rounded.FavoriteBorder
    MediaControlButton.RADIO -> Icons.Rounded.Radio
    MediaControlButton.SHUFFLE -> Icons.Rounded.Shuffle
    MediaControlButton.REPEAT -> Icons.Rounded.Repeat
    MediaControlButton.LIBRARY -> Icons.Rounded.LibraryAdd
    MediaControlButton.DISLIKE -> Icons.Rounded.ThumbDownOffAlt
}
