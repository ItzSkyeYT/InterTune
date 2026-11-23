/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.dialog

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.together.Reaction
import com.dd3boh.outertune.together.TogetherSession
import com.dd3boh.outertune.ui.player.RESTING_ALPHA
import com.dd3boh.outertune.ui.player.emojiStyle
import com.dd3boh.outertune.ui.player.lineHeightOf
import com.dd3boh.outertune.ui.player.reactionLabel

/**
 * The room's reactions in its sheet (Unreleased.ROOM_REACTIONS): the five in a row under the room's song. A tap sends one
 * to everyone in the room, and under each, for as long as it shows, is who sent it last, the emoji giving a little hop as
 * it comes (RoomReactions). The line under them keeps its height with or without a name, so nothing in the sheet moves.
 * The five rest, dimmed, once this phone has sent its most for now, until it may again.
 */
@Composable
internal fun RoomReactionRow(room: TogetherSession, modifier: Modifier = Modifier) {
    if (!Unreleased.ROOM_REACTIONS) return
    val shown by room.shownReactions.collectAsState()
    val resting by room.reactionsResting.collectAsState()
    val haptics = LocalHapticFeedback.current
    val you = stringResource(R.string.together_you)
    val nameLine = lineHeightOf(MaterialTheme.typography.labelSmall)
    Row(modifier.fillMaxWidth()) {
        Reaction.entries.forEach { reaction ->
            val last = shown.lastOrNull { it.reaction == reaction }
            val label = reactionLabel(reaction)
            // The name it showed last, kept so that it fades out as itself.
            var name by remember { mutableStateOf("") }
            if (last != null) name = last.name ?: you
            val hop = remember { Animatable(1f) }
            LaunchedEffect(last?.id) {
                if (last == null) return@LaunchedEffect
                hop.animateTo(1.3f, tween(90))
                hop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(enabled = !resting, role = Role.Button) {
                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                            room.react(reaction)
                        }
                        .semantics { contentDescription = label },
                ) {
                    Text(
                        reaction.emoji,
                        style = emojiStyle(26.dp),
                        modifier = Modifier
                            .graphicsLayer {
                                scaleX = hop.value
                                scaleY = hop.value
                                alpha = if (resting) RESTING_ALPHA else 1f
                            }
                            .clearAndSetSemantics { },
                    )
                }
                Box(contentAlignment = Alignment.Center, modifier = Modifier.height(nameLine)) {
                    androidx.compose.animation.AnimatedVisibility(last != null, enter = fadeIn(tween(150)), exit = fadeOut(tween(300))) {
                        Text(
                            name,
                            style = MaterialTheme.typography.labelSmall,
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
