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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.dd3boh.outertune.R

/**
 * Where the room's code is, the lock (Unreleased.ROOM_PRIVACY, RoomRules). The owner's switch, in the same place locked
 * or not: off, under the code; on, in the code's place, which no one sees while the room is locked. A guest sees it only
 * while the room is locked, without the switch.
 */
@Composable
internal fun RoomLockRow(locked: Boolean, canChange: Boolean, onLock: () -> Unit, onUnlock: () -> Unit) {
    RuleRow(
        icon = if (locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
        title = stringResource(if (locked || !canChange) R.string.together_locked else R.string.together_lock),
        line = stringResource(R.string.together_lock_line),
        checked = if (canChange) locked else null,
        onChange = { if (it) onLock() else onUnlock() },
    )
}

/** The owner's switch under the people in the room: only the person in control adds songs (RoomRules). */
@Composable
internal fun OnlyControlAddsRow(on: Boolean, onChange: (Boolean) -> Unit) {
    RuleRow(
        icon = Icons.AutoMirrored.Rounded.QueueMusic,
        title = stringResource(R.string.together_only_control),
        line = null,
        checked = on,
        onChange = onChange,
    )
}

/**
 * One of the owner's rules for the room, as the sheet's row for who has control is drawn: an icon, its words, and the
 * switch at the end, the whole row one stop for TalkBack and one tap. [checked] null: no switch, the rule only shown.
 */
@Composable
private fun RuleRow(icon: ImageVector, title: String, line: String?, checked: Boolean?, onChange: (Boolean) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val shape = RoundedCornerShape(12.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, shape)
            .then(
                if (checked != null) {
                    Modifier.toggleable(value = checked, role = Role.Switch) {
                        haptics.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                        onChange(it)
                    }
                } else Modifier.semantics(mergeDescendants = true) { }
            )
            .padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)
            .heightIn(min = 40.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            if (line != null) {
                Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (checked != null) {
            Spacer(Modifier.width(12.dp))
            // The row takes the tap, so the switch is drawn only: one stop for TalkBack, not two.
            Switch(checked = checked, onCheckedChange = null)
        }
    }
}
