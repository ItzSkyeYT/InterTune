/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.dialog

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.emoji2.emojipicker.EmojiPickerView
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.RoomEmojisKey
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.together.RoomEmojis
import com.dd3boh.outertune.together.TogetherSession
import com.dd3boh.outertune.ui.player.emojiStyle
import com.dd3boh.outertune.utils.canDraw
import com.dd3boh.outertune.utils.rememberPreference

/**
 * The room's emojis in its sheet (Unreleased.ROOM_REACTIONS), under the room's song: everyone's six and a button that adds
 * one's own from every emoji (AddEmojiSheet), and one's own on a line under them (RoomEmojis; his "let us add our own emojis", 14 Dec
 * 2026). Each tap flies one up the sheet, everyone's (RisingReactions), from [spots]. Nothing here ever moves: the button
 * keeps its place after the six however many there are.
 */
@Composable
internal fun RoomReactionRow(room: TogetherSession, spots: RisingSpots, modifier: Modifier = Modifier) {
    if (!Unreleased.ROOM_REACTIONS) return
    val haptics = LocalHapticFeedback.current
    var stored by rememberPreference(RoomEmojisKey, "")
    val everyones = remember { RoomEmojis.EVERYONES.filter(::canDraw) }
    val own = remember(stored) { RoomEmojis.own(stored).filter(::canDraw) }
    var adding by rememberSaveable { mutableStateOf(false) }
    if (adding) AddEmojiSheet(
        onDismiss = { adding = false },
        onPick = {
            adding = false
            stored = RoomEmojis.with(stored, it)
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            room.react(it)
        },
    )
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth()) {
            everyones.forEach { emoji -> EmojiButton(emoji, spots, Modifier.weight(1f), onTap = { room.react(emoji) }) }
            Box(contentAlignment = Alignment.Center, modifier = Modifier.weight(1f)) {
                IconButton(onClick = { adding = true }) {
                    Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.together_add_emoji), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (own.isNotEmpty()) Row(Modifier.fillMaxWidth()) {
            own.forEach { emoji ->
                key(emoji) {
                    EmojiButton(
                        emoji, spots, Modifier.weight(1f),
                        onTap = { room.react(emoji) },
                        onRemove = { stored = RoomEmojis.without(stored, emoji) },
                    )
                }
            }
            val empty = everyones.size + 1 - own.size
            if (empty > 0) Spacer(Modifier.weight(empty.toFloat()))
        }
    }
}

/** One emoji to tap, as fast as one likes: it gives a little hop each time. One's own is held to be taken out again. */
@Composable
private fun EmojiButton(emoji: String, spots: RisingSpots, modifier: Modifier, onTap: () -> Unit, onRemove: (() -> Unit)? = null) {
    val haptics = LocalHapticFeedback.current
    var taps by remember { mutableIntStateOf(0) }
    val hop = remember { Animatable(1f) }
    LaunchedEffect(taps) {
        if (taps == 0) return@LaunchedEffect
        hop.snapTo(1.3f)
        hop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
    }
    var menu by remember { mutableStateOf(false) }
    val remove = stringResource(R.string.player_pins_remove)
    Box(contentAlignment = Alignment.Center, modifier = modifier) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(48.dp)
                .onGloballyPositioned { spots.place(emoji, it) }
                .clip(CircleShape)
                .combinedClickable(
                    role = Role.Button,
                    onLongClickLabel = remove.takeIf { onRemove != null },
                    // Compose gives the hold its own touch.
                    onLongClick = if (onRemove != null) ({ menu = true }) else null,
                ) {
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    taps++
                    onTap()
                }
                // TalkBack says an emoji by its own name, in the person's language.
                .semantics { contentDescription = emoji },
        ) {
            Text(
                emoji,
                style = emojiStyle(26.dp),
                modifier = Modifier
                    .graphicsLayer {
                        scaleX = hop.value
                        scaleY = hop.value
                    }
                    .clearAndSetSemantics { },
            )
        }
        if (onRemove != null) DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text(remove) }, onClick = { menu = false; onRemove() })
        }
    }
}

/**
 * Every emoji to pick from (his ask of 16 Dec 2026, in place of the keyboard's box): AndroidX's emoji picker, the emojis
 * this phone can draw by kind, the person's last ones first, a skin tone held for. A tap takes one and closes the sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddEmojiSheet(onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val pick by rememberUpdatedState(onPick)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(
            stringResource(R.string.together_add_emoji),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
        )
        AndroidView(
            factory = { context ->
                EmojiPickerView(context).apply {
                    emojiGridColumns = 8
                    setOnEmojiPickedListener { item -> item.emoji.takeIf(::canDraw)?.let(pick) }
                }
            },
            modifier = Modifier.fillMaxWidth().height(440.dp),
        )
    }
}
