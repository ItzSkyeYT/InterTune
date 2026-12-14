/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.settings.fragments

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import com.dd3boh.outertune.R
import com.dd3boh.outertune.playback.MediaControlButton
import com.dd3boh.outertune.playback.NotificationLayout
import com.dd3boh.outertune.playback.NotificationLayouts
import com.dd3boh.outertune.playback.RowButton
import com.dd3boh.outertune.playback.RowPlace
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** One way a tap or TalkBack moves a button of the notification's row ([RowMoves]). */
internal enum class RowMove { INSTEAD_OF_PREVIOUS, INSTEAD_OF_NEXT, AT_THE_END, PUT_BACK, REMOVE }

/**
 * Where a tap or TalkBack can send a button of the notification's row, the drag's moves without the drag: previous's
 * place and next's for a button not standing there, the end for one not already there (greyed while both places there are
 * taken), and Remove for one in the row. Previous and next only go back to their own places.
 */
internal object RowMoves {
    fun of(layout: NotificationLayout, button: RowButton): List<RowMove> = when (button) {
        RowButton.Previous -> if (layout.back != null) listOf(RowMove.PUT_BACK) else emptyList()
        RowButton.Next -> if (layout.forward != null) listOf(RowMove.PUT_BACK) else emptyList()
        is RowButton.Of -> {
            val from = NotificationLayouts.placeOf(layout, button)
            listOfNotNull(
                RowMove.INSTEAD_OF_PREVIOUS.takeIf { from != RowPlace.BACK },
                RowMove.INSTEAD_OF_NEXT.takeIf { from != RowPlace.FORWARD },
                RowMove.AT_THE_END.takeIf { from != RowPlace.END_1 && from != RowPlace.END_2 },
                RowMove.REMOVE.takeIf { from != null },
            )
        }
    }

    /** Whether [move] can be taken now: the end has no room while both its places are taken. */
    fun open(layout: NotificationLayout, move: RowMove): Boolean =
        move != RowMove.AT_THE_END || layout.end.size < NotificationLayouts.END_PLACES

    /** The row after [move], or the same row when it cannot be taken. */
    fun apply(layout: NotificationLayout, button: RowButton, move: RowMove): NotificationLayout = when (move) {
        RowMove.INSTEAD_OF_PREVIOUS -> NotificationLayouts.put(layout, button, RowPlace.BACK)
        RowMove.INSTEAD_OF_NEXT -> NotificationLayouts.put(layout, button, RowPlace.FORWARD)
        RowMove.AT_THE_END -> if (!open(layout, move)) null
            else NotificationLayouts.put(layout, button, if (layout.end.isEmpty()) RowPlace.END_1 else RowPlace.END_2)
        RowMove.PUT_BACK -> NotificationLayouts.put(layout, button, if (button == RowButton.Previous) RowPlace.BACK else RowPlace.FORWARD)
        RowMove.REMOVE -> NotificationLayouts.remove(layout, button)
    } ?: layout
}

/** The row's box as a whole: a drop over it, above or below a button, goes to the place in that column. */
private object RowBox

/** The row's spots in the notification's own order, play and pause in the middle as null: it never moves. */
private val spots: List<RowPlace?> = listOf(RowPlace.BACK, null, RowPlace.FORWARD, RowPlace.END_1, RowPlace.END_2)

/**
 * How many buttons Not shown puts in a row: four, as the player buttons editor does, unless a word of their names would
 * not fit a tile's width, which breaks it inside the word ("Titre précéden/t" in French at font 1.3 in the dialog, 5 Dec
 * 2026): then three, two, or one. A name still breaks between its words.
 */
internal object TileRows {
    const val MOST = 4

    /** As many as [MOST] in a row [width] wide, [gap] apart, while the widest word of the names fits one. */
    fun perRow(width: Dp, gap: Dp, widestWord: Dp): Int = (MOST downTo 2).firstOrNull { widestWord <= cell(width, it, gap) } ?: 1

    /** The width of each of [perRow] tiles side by side in [width], [gap] apart. */
    fun cell(width: Dp, perRow: Int, gap: Dp): Dp = (width - gap * (perRow - 1)) / perRow.coerceAtLeast(1)
}

/**
 * The notification's row in Media control buttons (pull request #366), worked as the player buttons editor is
 * ([PlayerButtonsEditor]): a box drawn like the row, in its own order (previous, play, next, then the two after next),
 * then the buttons it does not show, as tiles. A long press lifts a button to drag it to a place of the row, onto
 * another to change places, or back to Not shown; a tap offers the same moves in a menu ([RowMoves]), and each button has
 * them as TalkBack actions. Play never moves, and previous and next go only to their own places: anywhere else refuses
 * them, red, and says why. Nothing is saved here: each move goes to [onLayoutChange], and the dialog saves on OK.
 */
@Composable
fun NotificationButtonsEditor(
    layout: NotificationLayout,
    offered: List<MediaControlButton>,
    onLayoutChange: (NotificationLayout) -> Unit,
    name: @Composable (RowButton) -> String,
    icon: @Composable (RowButton) -> Painter,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    // What is held, and the finger, in the editor's own coordinates.
    var lifted by remember { mutableStateOf<RowButton?>(null) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    // The place that refused the last drop, red for a moment.
    var refused by remember { mutableStateOf<Any?>(null) }
    var menuOf by remember { mutableStateOf<RowButton?>(null) }
    // Where things are, in the window: the editor, each button that can move, each place of the row and Not shown, the
    // places taken as they are at the lift, as the player buttons editor takes its boxes.
    val editor = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val buttonBounds = remember { HashMap<RowButton, Rect>() }
    val boxBounds = remember { HashMap<Any, Rect>() }
    val boxesAtLift = remember { HashMap<Any, Rect>() }

    val current by rememberUpdatedState(layout)
    val change by rememberUpdatedState(onLayoutChange)

    fun inWindow(local: Offset): Offset? = editor[0]?.takeIf { it.isAttached }?.localToRoot(local)
    fun boxAt(local: Offset): Any? = inWindow(local)?.let { at ->
        boxesAtLift.entries.firstOrNull { it.key != RowBox && it.value.contains(at) }?.key
            ?: boxesAtLift[RowBox]?.takeIf { it.contains(at) }?.let {
                boxesAtLift.entries.firstOrNull { (place, box) -> place is RowPlace && at.x >= box.left && at.x < box.right }?.key
            }
    }
    fun moved(button: RowButton, box: Any?): NotificationLayout? = when (box) {
        is RowPlace -> NotificationLayouts.drop(current, button, box)
        NotShown -> NotificationLayouts.remove(current, button)
        else -> current
    }

    LaunchedEffect(refused) {
        if (refused != null) {
            delay(1600)
            refused = null
        }
    }

    // While a button is held over a place, the row shows the drop: where it would land, or the row red.
    val held = lifted
    val hover = held?.let { boxAt(finger) }
    val preview = held?.let { button -> hover?.let { moved(button, it) } }
    val refusing = if (held != null && hover != null && preview == null) hover else refused
    val shown = preview ?: layout

    val labels = mapOf(
        RowMove.INSTEAD_OF_PREVIOUS to stringResource(R.string.media_control_instead_of_previous),
        RowMove.INSTEAD_OF_NEXT to stringResource(R.string.media_control_instead_of_next),
        RowMove.AT_THE_END to stringResource(R.string.media_control_at_the_end),
        RowMove.PUT_BACK to stringResource(R.string.media_control_put_back),
        RowMove.REMOVE to stringResource(R.string.player_pins_remove),
    )
    val full = stringResource(R.string.player_pins_full)

    fun movesOf(button: RowButton): List<Move> = RowMoves.of(layout, button).map { move ->
        val open = RowMoves.open(layout, move)
        Move(labels.getValue(move), full.takeUnless { open }, open) {
            menuOf = null
            val after = RowMoves.apply(layout, button, move)
            if (after != layout) onLayoutChange(after)
        }
    }

    @Composable
    fun Movable(button: RowButton, content: @Composable () -> Unit) {
        val moves = movesOf(button)
        // Gone to another place or out of the row, it is under no finger where it was.
        DisposableEffect(button) { onDispose { buttonBounds.remove(button) } }
        Box(
            Modifier
                .onGloballyPositioned { buttonBounds[button] = it.boundsInRoot() }
                .semantics {
                    customActions = moves.filter { it.enabled }.map { move -> CustomAccessibilityAction(move.label) { move.go(); true } }
                }
                // A tap that ends a long press without a move is the press, not a tap.
                .clickable { if (lifted == null) menuOf = button }
        ) {
            content()
            DropdownMenu(expanded = menuOf == button && lifted == null, onDismissRequest = { menuOf = null }) {
                moves.forEach { move ->
                    DropdownMenuItem(
                        text = { Text(move.label) },
                        trailingIcon = if (move.room != null) {
                            { Text(move.room, style = MaterialTheme.typography.labelMedium) }
                        } else null,
                        enabled = move.enabled,
                        onClick = move.go,
                    )
                }
            }
        }
    }

    Box(
        modifier
            .onGloballyPositioned { editor[0] = it }
            .pointerInput(Unit) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { at ->
                        val button = inWindow(at)?.let { w -> buttonBounds.entries.firstOrNull { it.value.contains(w) }?.key }
                        if (button != null) {
                            boxesAtLift.clear()
                            boxesAtLift.putAll(boxBounds)
                            menuOf = null
                            refused = null
                            finger = at
                            lifted = button
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    },
                    onDrag = { pointer, amount ->
                        if (lifted != null) {
                            pointer.consume()
                            finger += amount
                        }
                    },
                    onDragEnd = {
                        val button = lifted
                        if (button != null) {
                            val box = boxAt(finger)
                            val after = moved(button, box)
                            if (after == null) {
                                refused = box
                                haptics.performHapticFeedback(HapticFeedbackType.Reject)
                            } else if (after != current) {
                                change(after)
                            }
                        }
                        lifted = null
                    },
                    onDragCancel = { lifted = null },
                )
            }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PlaceBox(
                title = stringResource(R.string.media_control_notification),
                // Why it refuses previous or next anywhere but their own places, in red while it does.
                room = if (refusing is RowPlace) stringResource(R.string.media_control_own_place) else null,
                taking = hover is RowPlace && preview != null,
                refusing = refusing is RowPlace,
                modifier = Modifier.onGloballyPositioned { boxBounds[RowBox] = it.boundsInRoot() },
            ) {
                // The row as the notification draws it, round buttons in one line, each place as wide as a fifth of it,
                // so a drop anywhere on the line finds one.
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val cell = maxWidth / spots.size
                    // At least the room Classic's circles have between them in the player buttons editor.
                    val face = min(cell - spotGap(circles = true), 44.dp)
                    Row(Modifier.fillMaxWidth()) {
                        spots.forEach { place ->
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .width(cell)
                                    .then(if (place != null) Modifier.onGloballyPositioned { boxBounds[place] = it.boundsInRoot() } else Modifier)
                            ) {
                                val there = place?.let { NotificationLayouts.at(shown, it) }
                                when {
                                    place == null -> PlaySpot(face)
                                    there == null -> Face(face, face, CircleShape, null, FaceLook.Free)
                                    // Previous and next in their own places stay put: a button dropped on them takes the place.
                                    there !is RowButton.Of -> {
                                        val label = name(there)
                                        Box(Modifier.semantics { contentDescription = label }) {
                                            Face(face, face, CircleShape, icon(there), if (there == lifted) FaceLook.Ghost else FaceLook.Filled)
                                        }
                                    }
                                    else -> key(there) {
                                        Movable(there) {
                                            val label = name(there)
                                            Box(Modifier.semantics { contentDescription = label }) {
                                                Face(face, face, CircleShape, icon(there), if (there == lifted) FaceLook.Ghost else FaceLook.Filled)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            PlaceBox(
                title = stringResource(R.string.player_pins_not_shown),
                room = null,
                taking = hover == NotShown && held is RowButton.Of && NotificationLayouts.placeOf(layout, held) != null,
                refusing = false,
                modifier = Modifier.onGloballyPositioned { boxBounds[NotShown] = it.boundsInRoot() },
            ) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val gap = spotGap(circles = true)
                    // Drawn as the row stands, not as a drop would leave it: the box keeps its height while a button is
                    // held, so the dialog, centred on the screen, never moves under the finger and the places taken at
                    // the lift stay where they are. The held one shows where it was, faded.
                    val rest = NotificationLayouts.notShown(layout, offered)
                    val names = rest.map { name(it) }
                    val style = MaterialTheme.typography.labelMedium
                    val measurer = rememberTextMeasurer()
                    val density = LocalDensity.current
                    val widest = remember(names, style, density) {
                        with(density) { names.flatMap { it.split(' ') }.maxOfOrNull { measurer.measure(it, style).size.width.toDp() } ?: 0.dp }
                    }
                    val perRow = TileRows.perRow(maxWidth, gap, widest)
                    val cell = TileRows.cell(maxWidth, perRow, gap)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 72.dp)
                    ) {
                        rest.chunked(perRow).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally), modifier = Modifier.fillMaxWidth()) {
                                row.forEach { button -> key(button) { Movable(button) { Tile(cell, name(button), icon(button), ghost = button == lifted) } } }
                                repeat(perRow - row.size) { Spacer(Modifier.width(cell)) }
                            }
                        }
                    }
                }
            }
        }

        held?.let { button ->
            val density = LocalDensity.current
            val w = 60.dp
            val h = 48.dp
            val red = refusing != null && refusing == hover
            val shape = RoundedCornerShape(16.dp)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    // Above the finger, so the finger never hides it.
                    .offset { with(density) { IntOffset((finger.x - w.toPx() / 2).roundToInt(), (finger.y - h.toPx() - 24.dp.toPx()).roundToInt()) } }
                    .size(w, h)
                    .shadow(8.dp, shape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest, shape)
                    .border(2.dp, if (red) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary, shape)
            ) {
                Icon(
                    icon(button),
                    null,
                    tint = if (red) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

/** Play and pause, in the middle as in the notification, in the accent its own button has there. It never moves. */
@Composable
private fun PlaySpot(size: Dp) {
    val label = stringResource(R.string.widget_play)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .background(MaterialTheme.colorScheme.primary, CircleShape)
            .semantics { contentDescription = label }
    ) {
        Icon(Icons.Rounded.PlayArrow, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(24.dp))
    }
}
