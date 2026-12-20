/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 *
 * For any other attributions, refer to the git commit history
 */
package com.dd3boh.outertune.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.ElevatedCard
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.CountRoomPlaysKey
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.constants.TogetherCatchUpKey
import com.dd3boh.outertune.constants.TogetherEveryoneArrangesKey
import com.dd3boh.outertune.constants.TogetherEveryoneControlsKey
import com.dd3boh.outertune.together.RoomProfileStore
import com.dd3boh.outertune.together.RoomSettings
import com.dd3boh.outertune.utils.dataStore
import com.dd3boh.outertune.utils.get
import com.dd3boh.outertune.constants.TogetherEveryoneSeeksKey
import com.dd3boh.outertune.constants.TogetherDelayKey
import com.dd3boh.outertune.constants.TogetherNameKey
import com.dd3boh.outertune.constants.TogetherToleranceKey
import com.dd3boh.outertune.together.SyncLock
import com.dd3boh.outertune.together.TogetherTuning
import com.dd3boh.outertune.ui.component.ColumnWithContentPadding
import com.dd3boh.outertune.ui.component.EditTextPreference
import com.dd3boh.outertune.ui.component.SwitchPreference
import com.dd3boh.outertune.ui.component.FloatingTopBar
import com.dd3boh.outertune.ui.component.PreferenceEntry
import com.dd3boh.outertune.ui.component.PreferenceGroupTitle
import com.dd3boh.outertune.ui.dialog.RoomCircle
import com.dd3boh.outertune.ui.dialog.RoomProfileDialog
import com.dd3boh.outertune.ui.dialog.RoomTourDialog
import com.dd3boh.outertune.ui.dialog.rememberKeptPhoto
import com.dd3boh.outertune.ui.dialog.phoneModel
import com.dd3boh.outertune.utils.rememberPreference
import kotlin.math.roundToInt

/**
 * Listening rooms, set in one place (his word of 17 Oct 2026: "a category for it to essentially
 * adjust a bunch of settings regarding the listen together feature, including the sensitivity for
 * the adjusting"). A room under way reads each of them as it changes (TogetherSession), so a
 * slider moved in the middle of one takes effect at once.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListenTogetherSettings(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    val (name, onNameChange) = rememberPreference(TogetherNameKey, defaultValue = "")
    val (tolerance, onToleranceChange) = rememberPreference(TogetherToleranceKey, defaultValue = SyncLock.DEFAULT_TOLERANCE_MS.toInt())
    val (catchUp, onCatchUpChange) = rememberPreference(TogetherCatchUpKey, defaultValue = TogetherTuning.DEFAULT_CATCH_UP_PERCENT)
    // The rooms this phone makes: set once, as the name is, and changeable in the room's sheet too (RoomSettingsSwitches).
    // One switch since 26 Nov 2026 (Spotify's Jam), either of the two before it on reading as it on until changed.
    val context = LocalContext.current
    val controlsBefore = remember {
        RoomSettings.kept(null, context.dataStore[TogetherEveryoneSeeksKey], context.dataStore[TogetherEveryoneArrangesKey])
    }
    val (everyoneControls, onEveryoneControlsChange) = rememberPreference(TogetherEveryoneControlsKey, defaultValue = controlsBefore)
    val (delay, onDelayChange) = rememberPreference(TogetherDelayKey, defaultValue = 0)

    ColumnWithContentPadding(
        modifier = Modifier.fillMaxHeight(),
        columnModifier = Modifier.padding(horizontal = 16.dp)
    ) {
        // How rooms work, the tour the room's sheet offers too (RoomTour): first, for someone who came here to find out.
        var touring by rememberSaveable { mutableStateOf(false) }
        if (touring) RoomTourDialog(onDismiss = { touring = false })
        Spacer(Modifier.height(8.dp))
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            PreferenceEntry(
                modifier = Modifier.settingRow(R.string.together_tour_entry),
                title = { Text(stringResource(R.string.together_tour_entry)) },
                icon = { Icon(Icons.AutoMirrored.Rounded.HelpOutline, null) },
                onClick = { touring = true },
            )
        }

        PreferenceGroupTitle(title = stringResource(R.string.together_settings_you))
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            if (Unreleased.ROOM_PROFILE) {
                // The room profile (his pick of 20 Dec 2026): the circle in the icon's place, so that every title of the card
                // stays where it was, the name under it, and the box it is set in, as at a first room and in a room.
                val profile by remember(context) { RoomProfileStore.flow(context) }.collectAsState(null)
                var editing by rememberSaveable { mutableStateOf(false) }
                if (editing) RoomProfileDialog(firstRoom = false, onDismiss = { editing = false }, onDone = { editing = false })
                PreferenceEntry(
                    modifier = Modifier.settingRow(R.string.together_profile_setting),
                    title = { Text(stringResource(R.string.together_profile_setting)) },
                    description = profile?.name,
                    icon = {
                        val shown = profile
                        if (shown != null) RoomCircle(shown.name, shown.colour, size = 24.dp, photo = rememberKeptPhoto(shown.photo))
                        else Icon(Icons.Rounded.Badge, null)
                    },
                    onClick = { editing = true },
                )
            } else {
                // Left empty, the phone's model is used: never its own name from Android's settings, often its owner's.
                EditTextPreference(
                    modifier = Modifier.settingRow(R.string.together_name_setting),
                    title = { Text(stringResource(R.string.together_name_setting)) },
                    icon = { Icon(Icons.Rounded.Badge, null) },
                    value = name.ifBlank { phoneModel() },
                    onValueChange = { onNameChange(it.trim().take(NAME_MAX)) },
                    isInputValid = { it.trim().length <= NAME_MAX },
                )
            }
            // His ask of 16 Dec 2026: whether a room's songs count here (CountRoomPlaysKey, MusicService.StartInfo.roomOff).
            val (keepRooms, onKeepRoomsChange) = rememberPreference(CountRoomPlaysKey, true)
            SwitchPreference(
                modifier = Modifier.settingRow(R.string.together_keep_in_history),
                title = { Text(stringResource(R.string.together_keep_in_history)) },
                description = stringResource(R.string.together_keep_in_history_explain),
                icon = { Icon(Icons.Rounded.History, null) },
                checked = keepRooms,
                onCheckedChange = onKeepRoomsChange,
            )
        }

        // Who may do what in the rooms this phone makes (RoomSettings), his word of 22 Nov 2026: "like the name, its set
        // once and remembered in the room. changeable in settings". A room under way takes a change at once.
        PreferenceGroupTitle(title = stringResource(R.string.together_room_settings))
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            SwitchPreference(
                modifier = Modifier.settingRow(R.string.together_everyone_controls),
                title = { Text(stringResource(R.string.together_everyone_controls)) },
                description = stringResource(R.string.together_everyone_controls_explain),
                icon = { Icon(Icons.Rounded.FastForward, null) },
                checked = everyoneControls,
                onCheckedChange = onEveryoneControlsChange,
            )
        }

        PreferenceGroupTitle(title = stringResource(R.string.together_settings_step))
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            SliderSetting(
                title = stringResource(R.string.together_tolerance),
                shown = { stringResource(R.string.together_tolerance_value, it) },
                explanation = stringResource(R.string.together_tolerance_explain),
                value = tolerance,
                range = SyncLock.MIN_TOLERANCE_MS.toInt()..SyncLock.MAX_TOLERANCE_MS.toInt(),
                step = 10,
                onDone = onToleranceChange,
            )
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            SliderSetting(
                title = stringResource(R.string.together_catch_up_speed),
                shown = { stringResource(R.string.together_catch_up_value, it) },
                explanation = stringResource(R.string.together_catch_up_explain),
                value = catchUp,
                range = TogetherTuning.MIN_CATCH_UP_PERCENT..TogetherTuning.MAX_CATCH_UP_PERCENT,
                step = 1,
                onDone = onCatchUpChange,
            )
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            SliderSetting(
                title = stringResource(R.string.together_delay),
                shown = { stringResource(R.string.together_delay_value, it) },
                explanation = stringResource(R.string.together_delay_explain),
                value = delay,
                range = 0..TogetherTuning.MAX_DELAY_MS.toInt(),
                step = 10,
                onDone = onDelayChange,
            )
        }
        Spacer(Modifier.height(16.dp))
    }

    FloatingTopBar(title = stringResource(R.string.together_title), navController = navController)
}

/**
 * A setting that is a number on a slider: its name, the value as it moves, and two short
 * sentences on what it does. Saved when it is let go rather than on every step of a drag, since a
 * room under way takes every saved value.
 */
@Composable
private fun SliderSetting(
    title: String,
    shown: @Composable (Int) -> String,
    explanation: String,
    value: Int,
    range: IntRange,
    step: Int,
    onDone: (Int) -> Unit,
) {
    var moving by remember(value) { mutableFloatStateOf(value.coerceIn(range).toFloat()) }
    val now = shown(moving.roundToInt())
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(
            now,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Slider(
            value = moving,
            onValueChange = { moving = it },
            onValueChangeFinished = { onDone(moving.roundToInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = (range.last - range.first) / step - 1,
            // For TalkBack, the setting's name and the value as shown ("80 ms"), not a percent of the range.
            modifier = Modifier.semantics {
                contentDescription = title
                stateDescription = now
            },
        )
        Text(
            explanation,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** As long as a room shows a name: the phone's own name is cut there too. */
private const val NAME_MAX = 40
