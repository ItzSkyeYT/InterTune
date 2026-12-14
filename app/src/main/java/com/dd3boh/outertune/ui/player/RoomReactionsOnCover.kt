/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.player

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddReaction
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dd3boh.outertune.LocalPlayerConnection
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.constants.RoomEmojisKey
import com.dd3boh.outertune.together.RoomEmojis
import com.dd3boh.outertune.together.RoomReactions
import com.dd3boh.outertune.utils.canDraw
import com.dd3boh.outertune.utils.rememberPreference
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * A room's emojis over the player's cover while this phone is in a room with others (Unreleased.ROOM_REACTIONS): light, easy
 * to ignore, never in the way. Whoever tapped lately has a pill at the cover's bottom end corner, with their newest, and it
 * goes after a moment (RoomReactions); the small button in that corner opens the emojis, in one pane with it. Up the whole
 * screen they fly in the room's sheet alone (RisingReactions). Drawn over the cover, inside its square, as RoomVersionTag is,
 * so that nothing of the player moves or changes size. [shownId] is the song whose cover it is on: only the player's own
 * song's, as the swipe strip draws its neighbours' covers too. A cover too small for everyone's emojis shows the pills alone
 * (the room's sheet has them all), and one too small for those shows nothing.
 */
@Composable
fun RoomReactionsOnCover(shownId: String?, modifier: Modifier = Modifier) {
    if (!Unreleased.ROOM_REACTIONS) return
    val playerConnection = LocalPlayerConnection.current ?: return
    val room = playerConnection.service.together.collectAsState().value ?: return
    val playing by playerConnection.mediaMetadata.collectAsState()
    // Through derivedStateOf: a guest's status changes four times a second, and this only asks whether anyone else is in.
    val status = room.status.collectAsState()
    val withOthers by remember(status) { derivedStateOf { status.value.others > 0 } }
    if (!withOthers || shownId == null || shownId != playing?.id) return
    val shown by room.shownReactions.collectAsState()
    val everyones = remember { RoomEmojis.EVERYONES.filter(::canDraw) }
    val stored by rememberPreference(RoomEmojisKey, "")
    var open by remember(room) { mutableStateOf(false) }
    val pillHeight = lineHeightOf(MaterialTheme.typography.labelMedium) + 12.dp
    BoxWithConstraints(modifier.padding(CoverInset), contentAlignment = Alignment.BottomEnd) {
        // Everyone's and the button in one row, and as many of one's own as still fit: smaller slots on a smaller cover, none
        // on one too small for them.
        val slot = listOf(BigSlot, SmallSlot).firstOrNull { it * (everyones.size + 1) <= maxWidth }
        val emojis = if (slot == null) emptyList() else remember(stored, slot, maxWidth) {
            everyones + RoomEmojis.own(stored).filter(::canDraw).takeLast(((maxWidth / slot).toInt() - 1 - everyones.size).coerceAtLeast(0))
        }
        val bar = if (slot != null) slot + BarGap else 0.dp
        // As many reactions as fit above it, up to the most that show at once.
        val rows = ((maxHeight - bar) / (pillHeight + PillGap)).toInt().coerceAtMost(RoomReactions.SHOWN_AT_ONCE)
        val width = maxWidth
        Column(horizontalAlignment = Alignment.End) {
            if (rows > 0) {
                val you = stringResource(R.string.together_you)
                Column(horizontalAlignment = Alignment.End, modifier = Modifier.widthIn(max = width)) {
                    shown.takeLast(rows).forEach { key(it.key.orEmpty()) { Pill(it, it.name ?: you, pillHeight) } }
                }
            }
            if (slot != null) {
                Spacer(Modifier.height(BarGap))
                Bar(open, slot, emojis, onToggle = { open = !open }, onReact = room::react)
            }
        }
    }
}

/**
 * Someone and their newest emoji. It grows in from nothing, so that those above make way smoothly, stays while they go on,
 * the emoji giving a little hop as it changes, and shrinks away the same way just before its time is up.
 */
@Composable
private fun Pill(shown: RoomReactions.Shown, name: String, height: Dp) {
    val presence = remember { Animatable(0f) }
    val hop = remember { Animatable(1f) }
    // Said once, with what they began with: TalkBack would talk on and on over someone who goes on.
    val said = remember { "$name, ${shown.emoji}" }
    LaunchedEffect(shown.at) {
        if (presence.value > 0f) launch {
            hop.snapTo(1.25f)
            hop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
        }
        presence.animateTo(1f, tween(ENTER_MS))
        delay((shown.at + RoomReactions.SHOW_MS - EXIT_MS - System.currentTimeMillis()).coerceAtLeast(0L))
        presence.animateTo(0f, tween(EXIT_MS))
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            // Its height, the gap above it included, goes with it: read here, in the layout, never as a composition.
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val h = (placeable.height * presence.value).roundToInt()
                layout(placeable.width, h) { placeable.placeRelative(0, h - placeable.height) }
            }
            .padding(top = PillGap)
            .graphicsLayer {
                alpha = presence.value
                val scale = 0.85f + 0.15f * presence.value
                scaleX = scale
                scaleY = scale
            }
            .height(height)
            .clip(CircleShape)
            .background(Pane)
            .padding(start = 8.dp, end = 12.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = said
                liveRegion = LiveRegionMode.Polite
            },
    ) {
        Text(
            shown.emoji,
            style = emojiStyle(EmojiInPill),
            modifier = Modifier
                .graphicsLayer {
                    scaleX = hop.value
                    scaleY = hop.value
                }
                .clearAndSetSemantics { },
        )
        Spacer(Modifier.width(6.dp))
        Text(
            name,
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).clearAndSetSemantics { },
        )
    }
}

/**
 * The button in the cover's corner, and the [emojis] beside it while it is open: one pane as wide as what it holds (TASTE.md:
 * one pane per bar), open until the button closes it again.
 */
@Composable
private fun Bar(open: Boolean, slot: Dp, emojis: List<String>, onToggle: () -> Unit, onReact: (String) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val react = stringResource(R.string.together_react)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow))
            .clip(CircleShape)
            .background(Pane),
    ) {
        if (open) emojis.forEach { emoji ->
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(slot)
                    .clip(CircleShape)
                    .clickable(role = Role.Button) {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onReact(emoji)
                    }
                    .semantics { contentDescription = emoji },
            ) {
                Text(emoji, style = emojiStyle(slot * 0.55f), modifier = Modifier.clearAndSetSemantics { })
            }
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(slot)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onToggle)
                .semantics { contentDescription = react },
        ) {
            Icon(
                if (open) Icons.Rounded.Close else Icons.Rounded.AddReaction,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(slot / 2),
            )
        }
    }
}

/** An emoji [size] big whatever the font size: a picture in a place of a set size, never text that grows out of it. */
@Composable
internal fun emojiStyle(size: Dp): TextStyle = TextStyle(fontSize = with(LocalDensity.current) { size.toSp() })

/**
 * One line of [style], as tall as the font size makes it. A style with no line height in sp, which converting would throw
 * on in the middle of the player, takes its font size and a third, or 16 dp with neither.
 */
@Composable
internal fun lineHeightOf(style: TextStyle): Dp = with(LocalDensity.current) {
    when {
        style.lineHeight.isSp -> style.lineHeight.toDp()
        style.fontSize.isSp -> style.fontSize.toDp() * 1.33f
        else -> 16.dp
    }
}

/** As RoomVersionTag's: in from the cover's edge, black at half over the picture with white on it. */
private val CoverInset = 12.dp
private val Pane = Color.Black.copy(alpha = 0.5f)

private val BigSlot = 40.dp
private val SmallSlot = 34.dp
private val BarGap = 8.dp
private val PillGap = 6.dp
private val EmojiInPill = 18.dp
private const val ENTER_MS = 220
private const val EXIT_MS = 300
