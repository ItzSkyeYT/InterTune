/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.settings.fragments

import android.content.ClipData
import android.content.ClipDescription
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.draganddrop.dragAndDropSource
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.ScreenLockPortrait
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropTransferData
import androidx.compose.ui.draganddrop.mimeTypes
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.BatteryModeKey
import com.dd3boh.outertune.constants.CustomButtomLayout
import com.dd3boh.outertune.constants.DarkMode
import com.dd3boh.outertune.constants.DarkModeKey
import com.dd3boh.outertune.constants.FollowPhoneSaverKey
import com.dd3boh.outertune.constants.MediaControlButtonsKey
import com.dd3boh.outertune.playback.BatteryUse
import com.dd3boh.outertune.playback.CustomCB
import com.dd3boh.outertune.playback.CustomMediaControlButtons
import com.dd3boh.outertune.playback.MediaControlButton
import com.dd3boh.outertune.playback.MediaControlButtons
import com.dd3boh.outertune.playback.PhoneBatterySaver
import com.dd3boh.outertune.ui.component.PreferenceEntry
import com.dd3boh.outertune.ui.dialog.ActionPromptDialog
import com.dd3boh.outertune.utils.rememberPreference
import com.dd3boh.outertune.ui.screens.walkthrough.Tour
import com.dd3boh.outertune.ui.screens.settings.settingRow
import com.dd3boh.outertune.ui.screens.walkthrough.tourTarget
import com.dd3boh.outertune.utils.dataStore
import com.dd3boh.outertune.utils.editOrSay
import com.dd3boh.outertune.utils.rememberEnumPreference
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** For Drag and drop. */
@Serializable
private data class Data(val str: String, val idx: Int)


/* strings.xml to be.
 <string name="button_selection">Button Selection</string>
    <string name="overflow_one">Overflow one</string>
    <string name="backward">Previous button</string>
    <string name="forward">Forward button</string>
    <string name="overflow_two">Overflow two</string>
    <string name="custom_selection">Custom selection</string>

 */
/**
 * Which two buttons the phone's media controls show beside previous, play and next: the
 * notification, the lock screen and One UI's media panel.
 *
 * Picked in order by tapping, so the dialog is one list rather than a list per slot, and the
 * number on each row is where it will sit. The service follows the setting and redraws the
 * controls as soon as it changes.
 */
@Composable
fun ColumnScope.MediaControlButtonsFrag() {
    val (saved, onSavedChange) = rememberPreference(MediaControlButtonsKey, defaultValue = "")
    val chosen = remember(saved) { MediaControlButtons.parse(saved) }
    var showDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val customMediaControlButtons by context.dataStore.data.map { preferences ->
        (preferences[CustomButtomLayout] ?: "").takeIf { str -> str.isNotBlank() }?.let {
            Json.decodeFromString(CustomMediaControlButtons.serializer(), it)
        }
    }.collectAsState(null)
    PreferenceEntry(
        modifier = Modifier
            .tourTarget(Tour.SETTING_MEDIA_BUTTONS)
            .settingRow(R.string.media_control_buttons),
        title = { Text(stringResource(R.string.media_control_buttons)) },
        description = customMediaControlButtons?.let { /*stringResource(R.string.custom_selection)*/ "Custom selection" }
            ?: chosen.map { mediaControlLabel(it) }.joinToString(", "),
        icon = { Icon(Icons.Rounded.ScreenLockPortrait, null) },
        onClick = { showDialog = true }
    )

    val coroutineScope = rememberCoroutineScope()


    val onPlayerButtonsChanged: (CustomMediaControlButtons?) -> Unit = { new ->
        coroutineScope.launch(NonCancellable) {
            context.editOrSay {
                it[CustomButtomLayout] = new?.toJsonString() ?: ""
            }
        }
    }
    var trashDragging by remember { mutableStateOf(false) }
    var pcButtonDragging by remember { mutableStateOf(false) }
    var pickedIdx by remember { mutableIntStateOf(Int.MIN_VALUE) }
    val onDragging: (Boolean, Int) -> Unit = { bool, int ->
        pcButtonDragging = bool; pickedIdx = int
    }

    val data: (Data) -> DragAndDropTransferData = { d ->
        DragAndDropTransferData(
            ClipData.newPlainText("CustomCB", Json.encodeToString<Data>(d))
        )
    }

    val darkTheme by rememberEnumPreference(DarkModeKey, defaultValue = DarkMode.AUTO)
    val isSystemInDarkTheme = isSystemInDarkTheme()
    val chosenBatteryMode by rememberEnumPreference(
        BatteryModeKey,
        defaultValue = BatteryUse.DEFAULT
    )
    val followPhoneSaver by rememberPreference(
        FollowPhoneSaverKey,
        defaultValue = BatteryUse.FOLLOW_PHONE_DEFAULT
    )
    val phoneSaverOn by PhoneBatterySaver.on.collectAsState()
    val batteryMode = BatteryUse.inForce(chosenBatteryMode, followPhoneSaver, phoneSaverOn)
    val useDarkTheme = remember(darkTheme, isSystemInDarkTheme, batteryMode) {
        BatteryUse.darkTheme(
            if (darkTheme == DarkMode.AUTO) isSystemInDarkTheme else darkTheme == DarkMode.ON,
            batteryMode
        )
    }
    if (showDialog) {
        var customChosen by rememberSaveable { mutableStateOf(customMediaControlButtons != null) }
        // Starts from what is saved every time it opens, and saves nothing until OK.
        var picked by remember { mutableStateOf(chosen) }
        ActionPromptDialog(
            title = stringResource(R.string.media_control_buttons),
            onDismiss = { showDialog = false },
            onConfirm = {
                showDialog = false
                onSavedChange(MediaControlButtons.serialize(picked))
            },
            onReset = {
                picked = MediaControlButtons.DEFAULT
                onPlayerButtonsChanged(null); customChosen = false
            },
            onCancel = { showDialog = false },
            isInputValid = picked.size == MediaControlButtons.SLOTS,
        ) {

            if (!customChosen) {
                Text(
                    text = stringResource(R.string.media_control_buttons_explain),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 8.dp, bottom = 12.dp)
                )
                MediaControlButton.entries.forEach { button ->
                    val slot = picked.indexOf(button)
                    val canTap = slot >= 0 || picked.size < MediaControlButtons.SLOTS
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .toggleable(
                                value = slot >= 0,
                                enabled = canTap,
                                role = Role.Checkbox,
                                onValueChange = {
                                    picked = MediaControlButtons.toggle(picked, button)
                                }
                            )
                            .alpha(if (canTap) 1f else 0.5f)
                            .padding(horizontal = 8.dp, vertical = 12.dp)
                    ) {
                        Icon(mediaControlIcon(button), null)
                        Spacer(Modifier.width(16.dp))
                        Text(
                            text = mediaControlLabel(button),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f)
                        )
                        SlotBadge(slot)
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        if (customChosen) onPlayerButtonsChanged(null)
                        else onPlayerButtonsChanged(CustomMediaControlButtons())
                        customChosen = !customChosen
                    }
                    .padding(horizontal = 8.dp, vertical = 12.dp)
            ) {
                Text(
                   // text = stringResource(R.string.custom_selection),
                    text = "Custom selection",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f)
                )
            }
            if (customChosen) {
                customMediaControlButtons?.let { pc ->
                    val list = pc.toList()
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            HorizontalDivider(
                                modifier = Modifier.fillMaxWidth(.90f),
                                thickness = 1.5.dp
                            )
                            Text(
                                //text = stringResource(R.string.button_selection),
                                text = "Button Selection",
                                style = MaterialTheme.typography.titleLarge,
                                textAlign = TextAlign.Center,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                lineHeight = 16.sp
                            )
                            HorizontalDivider(
                                thickness = 1.0.dp, modifier = Modifier
                                    .fillMaxWidth(.75f)
                                    .padding(top = 2.dp, bottom = 8.dp)
                            )
                        }
                        if (trashDragging) TrashBin(
                            color = if (useDarkTheme) Color(183, 116, 201) else Color(73, 4, 119),
                            onFinish = {
                                trashDragging = false; onDragging(false, Int.MIN_VALUE)
                            }) { str ->
                            val idx = str.idx
                            val new = pc.toNull(idx)
                            onPlayerButtonsChanged(new)
                            true
                        }
                    }

                    val uiList: List<@Composable (Modifier) -> Unit> =
                        remember(list, pcButtonDragging, pickedIdx) {
                            list.mapIndexed { idx, button ->
                                @Composable { modifier ->
                                    key(idx to button, pcButtonDragging, pickedIdx) {
                                        val text = when (idx) {
                                            CustomMediaControlButtons.OVERFLOW_ONE ->"Overflow one" /*stringResource(
                                                R.string.overflow_one
                                            )
                                            */

                                            CustomMediaControlButtons.PREV -> //stringResource(R.string.backward)
                                                "Previous button"
                                            CustomMediaControlButtons.NEXT -> //stringResource(R.string.forward)
                                                "Forward button"
                                            CustomMediaControlButtons.OVERFLOW_TWO -> "Overflow two"/*stringResource(
                                                R.string.overflow_two
                                            )
                                            */


                                            else -> null
                                        }
                                        val disabledColor =
                                            if (useDarkTheme) Color(38, 38, 38, 204) else Color(
                                                98,
                                                98,
                                                98,
                                                204
                                            )
                                        val borderColor =
                                            if (!pcButtonDragging)
                                                if (useDarkTheme) Color(143, 159, 253) else Color(
                                                    1,
                                                    13,
                                                    101
                                                )
                                            else if (pc.canChange(pickedIdx, idx))
                                                if (useDarkTheme) Color(0, 70, 0) else Color(
                                                    0,
                                                    200,
                                                    0
                                                )
                                            else disabledColor
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center,
                                            modifier = modifier
                                        ) {
                                            text?.let {
                                                Text(
                                                    text = it, textAlign = TextAlign.Center,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontSize = 11.sp, lineHeight = 11.sp
                                                )
                                            }
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .background(
                                                        color = if (useDarkTheme) Color.DarkGray
                                                        else Color.LightGray,
                                                        shape = RoundedCornerShape(6.dp)
                                                    )
                                                    .border(
                                                        BorderStroke(1.5.dp, borderColor),
                                                        RoundedCornerShape(6.dp)
                                                    )
                                                    .padding(horizontal = 4.dp)
                                                    .width(52.5.dp)
                                                    .dragAndDropSource(transferData = { _: Offset ->
                                                        if (pc.isInOverflow(idx))
                                                            button?.name?.let { name ->
                                                                onDragging(true, idx)
                                                                trashDragging = true; data(
                                                                Data(
                                                                    name,
                                                                    idx
                                                                )
                                                            )
                                                            }
                                                        else {
                                                            onDragging(true, idx)
                                                            data(Data(button!!.name, idx))
                                                        }

                                                    }
                                                    )
                                                    .dragAndDropTarget(
                                                        shouldStartDragAndDrop = { event ->
                                                            event.mimeTypes()
                                                                .contains(ClipDescription.MIMETYPE_TEXT_PLAIN)
                                                        },
                                                        target = object : DragAndDropTarget {
                                                            override fun onDrop(event: DragAndDropEvent): Boolean {
                                                                val decodedData =
                                                                    Json.decodeFromString<Data>(
                                                                        event.toAndroidDragEvent().clipData
                                                                            .getItemAt(0).text.toString()
                                                                    )
                                                                onDragging(false, Int.MIN_VALUE)
                                                                val cb =
                                                                    runCatching {
                                                                        CustomCB.valueOf(decodedData.str)
                                                                    }.getOrNull() ?: return false
                                                                val canChange =
                                                                    pc.canChange(cb, idx)
                                                                if (!canChange) return false
                                                                val (new, result) =
                                                                    pc.onChange(cb, idx)
                                                                if (!result) return false
                                                                onPlayerButtonsChanged(new)
                                                                return true
                                                            }

                                                            override fun onEnded(event: DragAndDropEvent) {
                                                                onDragging(false, Int.MIN_VALUE)
                                                                super.onEnded(event)
                                                            }
                                                        }
                                                    ),
                                            ) {
                                                button?.icon?.let {
                                                    Icon(
                                                        painter = painterResource(it), tint = null,
                                                        contentDescription = null
                                                    )
                                                } ?: Icon(
                                                    Icons.Default.Clear,
                                                    tint = LocalContentColor.current,
                                                    contentDescription = null
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            uiList[0](Modifier.weight(1f))  // buttonOne / OVERFLOW_ONE
                            uiList[1](Modifier.weight(1f))  // prevButton / PREV
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            uiList[2](Modifier.weight(1f))  // nextButton / NEXT
                            uiList[3](Modifier.weight(1f))  // buttonTwo / OVERFLOW_TWO
                        }
                    }

                    Row(
                        modifier = Modifier
                            .padding(vertical = 10.dp)
                            .horizontalScroll(rememberScrollState())
                            .fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        CustomCB.entries
                            .filter { it !in list }
                            .forEachIndexed { idx, cb ->
                                key(list.size, (idx to cb)) {
                                    Box(
                                        modifier = Modifier
                                            .padding(horizontal = 2.dp)
                                            .background(
                                                color = if (useDarkTheme) Color.DarkGray
                                                else Color.LightGray,
                                                shape = RoundedCornerShape(6.dp)
                                            )
                                            .padding(horizontal = 3.dp)
                                            .width(40.dp)
                                            .dragAndDropSource(transferData = { _: Offset ->
                                                onDragging(true, -1); data(Data(cb.name, idx))
                                            }
                                            )
                                    ) {
                                        Icon(
                                            painter = painterResource(cb.icon),
                                            contentDescription = null,
                                            modifier = Modifier.align(Alignment.Center)
                                        )
                                    }
                                }
                            }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

/** The position a picked button will take, or an empty ring for one that is not picked. */
@Composable
private fun SlotBadge(slot: Int) {
    val shape = CircleShape
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(28.dp)
            .clip(shape)
            .then(
                if (slot >= 0) Modifier.background(MaterialTheme.colorScheme.primary)
                else Modifier.border(2.dp, MaterialTheme.colorScheme.outline, shape)
            )
    ) {
        if (slot >= 0) {
            Text(
                text = (slot + 1).toString(),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimary
            )
        }
    }
}

@Composable
private fun TrashBin(
    color: Color, onFinish: () -> Unit,
    onDropRemove: (payloadText: Data) -> Boolean
) {
    var hover by remember { mutableStateOf(false) }
    val dropTarget = remember {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) {
                hover = true
                super.onEntered(event)
            }

            override fun onExited(event: DragAndDropEvent) {
                hover = false
                super.onExited(event)
            }

            override fun onDrop(event: DragAndDropEvent): Boolean {
                hover = false
                onFinish()
                val payload =
                    Json.decodeFromString<Data>(
                        event.toAndroidDragEvent().clipData.getItemAt(0).text.toString()
                    )
                return onDropRemove(payload)
            }

            override fun onEnded(event: DragAndDropEvent) {
                super.onEnded(event)
                onFinish()
            }

            override fun onChanged(event: DragAndDropEvent) {
                super.onChanged(event)
                onFinish()
            }
        }
    }

    Card(
        shape = RectangleShape,
        colors = CardDefaults.cardColors().copy(
            containerColor = if (hover) Color.Red.copy(alpha = 0.12f)
            else CardDefaults.cardColors().containerColor
        ),
        modifier = Modifier
            .width(55.dp)
            .dragAndDropTarget(
                shouldStartDragAndDrop = { event ->
                    event.mimeTypes().contains(ClipDescription.MIMETYPE_TEXT_PLAIN)
                },
                target = dropTarget
            ),
    ) {
        Icon(
            Icons.Default.Delete,
            contentDescription = "Trash",
            tint = if (hover) color else LocalContentColor.current,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
    }
}

@Composable
private fun mediaControlLabel(button: MediaControlButton): String = stringResource(
    when (button) {
        MediaControlButton.LIKE -> R.string.action_like
        MediaControlButton.RADIO -> R.string.start_radio
        MediaControlButton.SHUFFLE -> R.string.shuffle
        MediaControlButton.REPEAT -> R.string.media_control_repeat
        MediaControlButton.LIBRARY -> R.string.add_to_library
    }
)

private fun mediaControlIcon(button: MediaControlButton): ImageVector = when (button) {
    MediaControlButton.LIKE -> Icons.Rounded.FavoriteBorder
    MediaControlButton.RADIO -> Icons.Rounded.Radio
    MediaControlButton.SHUFFLE -> Icons.Rounded.Shuffle
    MediaControlButton.REPEAT -> Icons.Rounded.Repeat
    MediaControlButton.LIBRARY -> Icons.Rounded.LibraryAdd
}
