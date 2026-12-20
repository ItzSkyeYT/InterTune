/*
 * Copyright (C) 2024 z-huang/InnerTune
 * Copyright (C) 2025 OuterTune Project
 *
 * SPDX-License-Identifier: GPL-3.0
 *
 * For any other attributions, refer to the git commit history
 */

package com.dd3boh.outertune.ui.component

import androidx.compose.ui.focus.focusProperties
import com.dd3boh.outertune.ui.utils.dpadOverlay

import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.DraggableState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.min
import com.dd3boh.outertune.constants.BottomSheetAnimationSpec
import com.dd3boh.outertune.constants.BottomSheetSoftAnimationSpec
import com.dd3boh.outertune.constants.BackAnimationsKey
import com.dd3boh.outertune.utils.rememberPreference
import com.dd3boh.outertune.constants.MinMiniPlayerHeight
import com.dd3boh.outertune.constants.MiniPlayerHeight
import com.dd3boh.outertune.constants.NavigationBarAnimationSpec
import com.dd3boh.outertune.ui.utils.hiddenWhileScrollCapture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.max
import kotlin.math.pow

/**
 * Bottom Sheet
 * Modified from [ViMusic](https://github.com/vfsfitvnm/ViMusic)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BottomSheet(
    state: BottomSheetState,
    modifier: Modifier = Modifier,
    background: @Composable (BoxScope.() -> Unit) = { },
    onDismiss: (() -> Unit)? = null,
    /**
     * Stops the sheet being dragged below its collapsed height, so it does not slide away under
     * the finger at all.
     *
     * Deliberately a separate flag rather than being inferred from a null [onDismiss]. Plenty of
     * sheets are simply not dismissible, the queue sheet among them, and those should keep their
     * existing rubber band. This is for the narrower case of a sheet that COULD be dismissed but
     * where the user has asked for that to be switched off.
     */
    pinAtCollapsed: Boolean = false,
    /**
     * Where the collapsed sheet is, as its left edge and its width, when that is not the whole
     * width it was given: the mini player of a phone on its side (Landscape.kt).
     *
     * Collapsed, the sheet itself is then only that wide, and not only what it draws. It takes
     * every touch inside its bounds, so a sheet the width of the window with a narrow panel drawn
     * in it would leave the rows showing either side of the panel dead to a tap. Once it starts
     * to open it is the whole width again, and the collapsed content stays where it was while it
     * fades.
     */
    collapsedSpan: Pair<Dp, Dp>? = null,
    /**
     * The collapsed sheet solid down to the foot of the window, the strip under its content as well: a tablet's docked
     * mini player (Landscape.dockedMini), which the page ends above. Elsewhere that strip fades out, the page showing
     * through it.
     */
    collapsedSolid: Boolean = false,
    /**
     * The pane a floating mini player draws in [collapsedSpan] (a tablet's, Landscape.floatingMini), which the sheet grows
     * out of as it opens: from the pane's place and size to the whole window ([growingBounds]), filled with [background]
     * from the first frames, the page around it not dimmed. Null: the sheet opens as it always has.
     */
    floatingPane: FloatingPane? = null,
    /**
     * The sheet a Back moves: this one, unless it is told otherwise. The queue's sheet is given the
     * player's when Back from the queue closes the player (issue #30), and then a Back closes the
     * whole player in one step and leaves the queue open in it.
     *
     * The handler stays this sheet's. The queue's is added as the player opens, so it still goes
     * before any screen's under the player, and a selection or a search in the queue, added later
     * again, goes before it. It stands aside while either sheet is down or on its way down.
     */
    backMoves: BottomSheetState = state,
    collapsedContent: @Composable BoxScope.() -> Unit,
    collapsedBackgroundColor: Color = Color.Transparent,
    content: @Composable BoxScope.() -> Unit,
) {
    val density = LocalDensity.current

    /**
     * The gesture below is keyed on [state] alone, and Compose only restarts a running pointer
     * input coroutine when a key changes or when the handler's *class* changes (see
     * SuspendingPointerInputModifierNodeImpl.update). Swapping [onDismiss] between a lambda and
     * null yields a new instance of the same generated class, so the live gesture would go on
     * invoking whichever callback it captured the first time the sheet was touched. Reading it
     * through a State keeps the captured references stable and always current.
     */
    val currentOnDismiss by rememberUpdatedState(onDismiss)

    // Same trap, same remedy. Captured as a raw Boolean this would be read once when the gesture
    // coroutine starts and then never again, so toggling the setting mid-session would leave the
    // clamp stale even though the dismiss itself had correctly switched off.
    val currentPinAtCollapsed by rememberUpdatedState(pinAtCollapsed)

    // The strips along the top and the bottom of the window that Android keeps for its own gestures: the swipe down
    // from the top edge that pulls the shade, the swipe up from the bottom edge that goes home. A touch that comes
    // down in one of them is Android's, and this sheet takes no part in it: it used to follow the finger as well, so
    // reaching for the shade closed the player and reaching for the home bar pulled the queue up (15 Nov 2026).
    val gestureInsets = WindowInsets.systemGestures
    val statusBarInsets = WindowInsets.statusBarsIgnoringVisibility
    val window = LocalWindowInfo.current
    val sheetPlace = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val startedInGestureStrip = remember { booleanArrayOf(false) }

    Box(
        modifier = modifier
            .graphicsLayer {
                if (floatingPane != null && collapsedSpan != null) {
                    // The player's colours fill the panel as it grows into the player, and only it: the page around it is
                    // not dimmed. Read here, while the layer is drawn, so the drag moves no composition.
                    alpha = floatingFill(state.progress)
                    shape = GrowingShape(growing(this, state, collapsedSpan, floatingPane), dy = 0f)
                    clip = true
                } else {
                    // background fades during about 10%-61% progress
                    alpha = (1.4f * (state.progress.coerceAtLeast(0.1f) - 0.1f).pow(0.5f)).coerceIn(0f, 1f)
                }
            }
            .fillMaxSize(),
        content = background
    )
    Box(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (collapsedSpan != null) {
                    Modifier.layout { measurable, constraints ->
                        val full = constraints.maxWidth
                        val narrow = state.isCollapsed
                        val width = if (narrow) collapsedSpan.second.roundToPx().coerceAtMost(full) else full
                        val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                        layout(full, placeable.height) {
                            placeable.place(if (narrow) collapsedSpan.first.roundToPx() else 0, 0)
                        }
                    }
                } else Modifier
            )
            .offset {
                val y = (state.expandedBound - state.value)
                    .roundToPx()
                    .coerceAtLeast(0)
                IntOffset(x = 0, y = y)
            }
            .onGloballyPositioned { sheetPlace[0] = it }
            // Looks at where each touch comes down, before anything else does, and takes no part in it.
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val at = sheetPlace[0]?.takeIf { it.isAttached }?.localToWindow(down.position)
                    startedInGestureStrip[0] = at != null && inSystemGestureStrip(
                        y = at.y,
                        windowHeight = window.containerSize.height.toFloat(),
                        top = max(gestureInsets.getTop(this), statusBarInsets.getTop(this)).toFloat(),
                        bottom = gestureInsets.getBottom(this).toFloat(),
                    )
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                    } while (event.changes.any { it.pressed })
                }
            }
            .pointerInput(state) {
                val velocityTracker = VelocityTracker()

                detectVerticalDragGestures(
                    onVerticalDrag = { change, dragAmount ->
                        if (startedInGestureStrip[0]) return@detectVerticalDragGestures
                        velocityTracker.addPointerInputChange(change)
                        // Pinned: downward travel is capped at collapsedBound so the sheet does
                        // not slide away under the finger at all. Upward drags are untouched.
                        val delta = if (currentPinAtCollapsed) {
                            val room = (state.value - state.collapsedBound).coerceAtLeast(0.dp).toPx()
                            dragAmount.coerceAtMost(room)
                        } else {
                            dragAmount
                        }
                        state.dispatchRawDelta(delta)
                    },
                    onDragCancel = {
                        velocityTracker.resetTracking()
                        // Android took the gesture: it is the one that decides what happens, not this.
                        if (startedInGestureStrip[0]) return@detectVerticalDragGestures
                        // At once, as a snap, and recorded as collapsed where it lands. A bare
                        // snap left its anchor where the drag began: a queue put down this way
                        // was still kept as open, and came back open after a restart.
                        state.collapse(snap())
                    },
                    onDragEnd = {
                        val velocity = -velocityTracker.calculateVelocity().y
                        velocityTracker.resetTracking()
                        if (startedInGestureStrip[0]) return@detectVerticalDragGestures
                        state.performFling(velocity, currentOnDismiss)
                    }
                )
            }
            .then(
                if (collapsedSolid) Modifier.graphicsLayer {
                    // Docked, the bar meets the edges of the window square, as a bar does, and rounds its top corners
                    // only as it is drawn up into the player, over the first eighth of the way. Read here, while the
                    // layer is drawn, the drag moves no composition.
                    val radius = if (state.isExpanded) 0.dp else 16.dp * (state.progress * 8f).coerceIn(0f, 1f)
                    shape = RoundedCornerShape(topStart = radius, topEnd = radius)
                    clip = true
                } else if (floatingPane != null && collapsedSpan != null) Modifier.graphicsLayer {
                    // Floating: at rest the sheet's own top corners, as always, so nothing of the pane (the plain one's
                    // shadow) is cut; on its way up the player growing out of the pane, in the sheet's own place, which
                    // is the window's moved down to where the sheet's top is.
                    shape = if (state.isCollapsed) TopCorners
                    else GrowingShape(growing(this, state, collapsedSpan, floatingPane), dy = sheetTop(this, state))
                    clip = true
                } else Modifier.clip(
                    RoundedCornerShape(
                        topStart = if (!state.isExpanded) 16.dp else 0.dp,
                        topEnd = if (!state.isExpanded) 16.dp else 0.dp
                    )
                )
            )
    ) {
        // Predictive back, because a plain BackHandler made this gesture invisible. You swiped
        // from the edge, nothing on screen moved, and the sheet blinked shut only once your finger
        // left the glass. That is the back gesture people make most often in a music app, and it
        // was the one place the app gave no sign it had understood you. Now the sheet follows the
        // drag, and springs back to where it was if you change your mind.
        val (backAnimations) = rememberPreference(BackAnimationsKey, defaultValue = true)

        // A sheet already on its way down leaves further back presses to whatever is under it (see
        // isCollapsing): pressing back quickly closes the queue and then the player, instead of
        // restarting the queue's fall from a standstill with every press. A Back that moves
        // another sheet (backMoves) waits on that one as well.
        val moves = backMoves
        val backOn = state.takesBack && (moves === state || moves.takesBack)
        if (!backAnimations) {
            // What it did before: no preview, the sheet shuts when the finger leaves the glass.
            if (backOn) {
                BackHandler(onBack = moves::collapseSoft)
            }
        } else PredictiveBackHandler(enabled = backOn) { progress ->
            val from = moves.value
            val to = backPreviewEnd(moves.collapsedBound, movesAnother = moves !== state)
            try {
                progress.collect { event ->
                    // The system hands over a linear 0..1. Used raw it feels dead to start with,
                    // since the first millimetres of the swipe move a full height sheet by almost
                    // nothing. Decelerating gives the sheet an immediate answer to the finger.
                    val eased = 1f - (1f - event.progress).pow(2)
                    moves.seekTo(lerp(from, to, eased))
                }
                moves.collapseSoft()
            } catch (cancelled: CancellationException) {
                // Not rethrown, following the platform's own sample: this is the gesture being
                // abandoned rather than a failure, and expandSoft launches on the sheet's scope
                // rather than this one, so the sheet still animates home after the cancellation.
                moves.expandSoft()
            }
        }

        // main
        if (!state.isCollapsed) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = ((state.progress - 0.15f) * 4).coerceIn(0f, 1f)
                    },
                content = content
            )
        }

        // collapsed content
        if (!state.isExpanded) {
            // startY must be < state.collapsedBound
            val startY = with(density) { (MiniPlayerHeight + MinMiniPlayerHeight - 1.dp).toPx() }
            val colors = mutableListOf(collapsedBackgroundColor, Color.Transparent)
            // no visible gradient if no bottom content to hide it
            if (MiniPlayerHeight + MinMiniPlayerHeight >= state.collapsedBound || collapsedSolid) {
                colors[1] = collapsedBackgroundColor
            }
            // A floating pane's press is drawn in the pane's own shape: the box takes every touch as before, but its ripple
            // was a rectangle running down into the clear gap under the pane.
            val press = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .then(
                        if (collapsedSpan != null) {
                            // In a sheet already that narrow this is all of it. In one the width
                            // of the window, which it is while it opens, this keeps the place.
                            Modifier.layout { measurable, constraints ->
                                val full = constraints.maxWidth
                                val width = collapsedSpan.second.roundToPx().coerceAtMost(full)
                                val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                                layout(full, placeable.height) {
                                    placeable.place(if (full > width) collapsedSpan.first.roundToPx() else 0, 0)
                                }
                            }
                        } else Modifier
                    )
                    .graphicsLayer {
                        alpha = 1f - (state.progress * 4).coerceAtMost(1f)
                    }
                    // The mini player is gone from a long screenshot of the page under it (LongScreenshots.kt).
                    .hiddenWhileScrollCapture()
                    .dpadOverlay()
                    // Not a stop for the arrow keys itself. It spans the navigation bar as well
                    // as the mini player, so as one focusable box it could only be left upwards,
                    // and the buttons inside it could not be reached at all. The collapsed
                    // content offers its own way to open the sheet from the keys.
                    .focusProperties { canFocus = false }
                    .then(
                        if (floatingPane != null && collapsedSpan != null) Modifier.clickable(press, indication = null, onClick = state::expandSoft)
                        else Modifier.clickable(
                            onClick = state::expandSoft
                        )
                    )
                    .fillMaxWidth()
                    .height(state.collapsedBound)
                    .background(
                        Brush.verticalGradient(
                            colors = colors,
                            startY = startY,
                        )
                    ),
            ) {
                collapsedContent()
                if (floatingPane != null && collapsedSpan != null) Box(
                    Modifier
                        .padding(horizontal = floatingPane.insetX, vertical = floatingPane.insetY)
                        .fillMaxWidth()
                        .height(MiniPlayerHeight - floatingPane.insetY * 2)
                        .clip(RoundedCornerShape(floatingPane.radius))
                        .indication(press, LocalIndication.current)
                )
            }
        }
    }
}

/**
 * Whether a touch that comes down at [y] in the window starts in a strip Android keeps for its own gestures: the [top]
 * of the window, where its swipe down pulls the shade, and the [bottom], where its swipe up goes home. A strip of no
 * height (the bars hidden, three buttons for navigation) is no strip.
 */
internal fun inSystemGestureStrip(y: Float, windowHeight: Float, top: Float, bottom: Float): Boolean =
    (top > 0f && y < top) || (bottom > 0f && y > windowHeight - bottom)

/**
 * How far down a Back's preview takes the sheet it moves while the finger is still on the glass:
 * to its collapsed height, or just short of it when the Back is another sheet's ([BottomSheet]'s
 * backMoves). That is the queue's Back moving the player, and the queue and its handler are the
 * player's content, which goes at the collapsed height: the gesture would go with them, be called
 * off, and spring the player open again. Letting go closes it the rest of the way.
 */
internal fun backPreviewEnd(collapsedBound: Dp, movesAnother: Boolean): Dp =
    if (movesAnother) collapsedBound + BackPreviewShortBy else collapsedBound

/** See [backPreviewEnd]. Any height above the collapsed one keeps the content, and one dp does not show. */
internal val BackPreviewShortBy = 1.dp

/**
 * The pane a floating mini player draws in its box ([BottomSheet]'s floatingPane): [insetX] in from the box's sides,
 * [insetY] from its top and its foot, [radius] its corners. What the player grows out of.
 */
@Immutable
data class FloatingPane(val insetX: Dp, val insetY: Dp, val radius: Dp)

/** Where the player stands in the window as it grows out of a [FloatingPane], in pixels ([growingBounds]). */
@Immutable
internal data class GrowingBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val topRadius: Float,
    val bottomRadius: Float,
)

/**
 * Where the player stands in the window as it opens out of a floating mini player, in the window's pixels: the pane's
 * place and size at [progress] 0, and while the sheet is pulled down to go, the whole window from [FloatingGrownBy] of
 * the way on, eased between ([floatingGrowth]). [sheetTop] is where the sheet's top is, which the finger or the spring
 * moves; the pane's box is [spanLeft] and [spanWidth] across and stands [below] above the window's foot, the pane
 * [insetX] and [insetY] in from the box's edges with corners of [radius]. Its top corners go from the pane's to the
 * sheet's own [sheetRadius], square once [expanded]; its lower ones go to square, as its foot reaches the window's.
 */
internal fun growingBounds(
    progress: Float,
    expanded: Boolean,
    windowWidth: Float,
    windowHeight: Float,
    sheetTop: Float,
    spanLeft: Float,
    spanWidth: Float,
    below: Float,
    insetX: Float,
    insetY: Float,
    radius: Float,
    sheetRadius: Float,
): GrowingBounds {
    val grown = floatingGrowth(progress)
    val rest = 1f - grown
    return GrowingBounds(
        left = (spanLeft + insetX) * rest,
        top = sheetTop + insetY * rest,
        right = windowWidth - (windowWidth - spanLeft - spanWidth + insetX) * rest,
        bottom = windowHeight - (below + insetY) * rest,
        topRadius = if (expanded) 0f else radius + (sheetRadius - radius) * grown,
        bottomRadius = radius * rest,
    )
}

/**
 * How far the player has grown out of a floating mini player at [progress] of the way up: all the way by
 * [FloatingGrownBy], eased, so the player's own content, which comes in from 15% to 40% of the way, is not cut at the
 * window's sides once it is all there.
 */
internal fun floatingGrowth(progress: Float): Float =
    FastOutSlowInEasing.transform((progress / FloatingGrownBy).coerceIn(0f, 1f))

/** See [floatingGrowth]. */
internal const val FloatingGrownBy = 0.4f

/**
 * How much of the player's colours fill it as it grows out of a floating mini player: all of them by [FloatingFilledBy]
 * of the way, so it reads as one card growing, and none at rest.
 */
internal fun floatingFill(progress: Float): Float = (progress / FloatingFilledBy).coerceIn(0f, 1f)

/** See [floatingFill]. */
internal const val FloatingFilledBy = 0.06f

/** The sheet's corners while it is not open, at the top. */
private val SheetCorner = 16.dp
private val TopCorners = RoundedCornerShape(topStart = SheetCorner, topEnd = SheetCorner)

/** Where the sheet's top is in the window, in pixels, as its offset puts it. */
private fun sheetTop(layer: GraphicsLayerScope, state: BottomSheetState): Float =
    with(layer) { (state.expandedBound - state.value).roundToPx().coerceAtLeast(0).toFloat() }

/** [growingBounds] for [state] as it is now, from a layer the window's size, which the sheet and its background are. */
private fun growing(layer: GraphicsLayerScope, state: BottomSheetState, span: Pair<Dp, Dp>, pane: FloatingPane): GrowingBounds =
    with(layer) {
        growingBounds(
            progress = state.progress,
            expanded = state.isExpanded,
            windowWidth = size.width,
            windowHeight = size.height,
            sheetTop = sheetTop(layer, state),
            spanLeft = span.first.toPx(),
            spanWidth = span.second.toPx(),
            // The box is the mini player's height at the top of the collapsed sheet: the rest is the gap under it.
            below = (state.collapsedBound - MiniPlayerHeight).toPx(),
            insetX = pane.insetX.toPx(),
            insetY = pane.insetY.toPx(),
            radius = pane.radius.toPx(),
            sheetRadius = SheetCorner.toPx(),
        )
    }

/** [bounds] as a shape for a layer whose top is [dy] down the window. A new one for each place, so the layer clips anew. */
private data class GrowingShape(val bounds: GrowingBounds, val dy: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val top = CornerRadius(bounds.topRadius)
        val bottom = CornerRadius(bounds.bottomRadius)
        return Outline.Rounded(
            RoundRect(
                left = bounds.left,
                top = bounds.top - dy,
                right = bounds.right,
                bottom = bounds.bottom - dy,
                topLeftCornerRadius = top,
                topRightCornerRadius = top,
                bottomRightCornerRadius = bottom,
                bottomLeftCornerRadius = bottom,
            )
        )
    }
}

/**
 * The player's sheet, for a screen under it that has a back of its own to give way with: while
 * the sheet is open, back is the sheet's (SettingsTwoPane's pages further in). Null where there
 * is no player sheet.
 */
val LocalPlayerSheet = staticCompositionLocalOf<BottomSheetState?> { null }

/**
 * The queue's sheet, for what lies under it in the player and has a Back of its own (the lyrics'
 * timing bar and picking): while the queue takes Back, Back is the queue's. Null where there is
 * no queue sheet.
 */
val LocalQueueSheet = staticCompositionLocalOf<BottomSheetState?> { null }

@Stable
class BottomSheetState(
    draggableState: DraggableState,
    private val coroutineScope: CoroutineScope,
    private val animatable: Animatable<Dp, AnimationVector1D>,
    private val onAnchorChanged: (Int) -> Unit,
    val collapsedBound: Dp,
    private val currentAnchor: () -> Int,
) : DraggableState by draggableState {
    val dismissedBound: Dp
        get() = animatable.lowerBound!!

    val expandedBound: Dp
        get() = animatable.upperBound!!

    val value by animatable.asState()

    val isDismissed by derivedStateOf {
        value == animatable.lowerBound!!
    }

    val isCollapsed by derivedStateOf {
        value == collapsedBound
    }

    val isExpanded by derivedStateOf {
        progress >= 1.0f
    }

    /**
     * On its way down, after a back press or a fling. It used to keep taking back presses then,
     * and each one snapped it to a standstill and started its soft fall again, so pressing back
     * quickly made the sheet slower, not faster (issue #31).
     */
    val isCollapsing by derivedStateOf {
        animatable.isRunning && animatable.targetValue == collapsedBound
    }

    /** Open, and not on its way down: a sheet that takes a Back (see isCollapsing). */
    val takesBack: Boolean
        get() = !isCollapsed && !isDismissed && !isCollapsing

    /**
     * Where the sheet was last sent: [expandedAnchor], [collapsedAnchor] or [dismissedAnchor]. Set
     * as it sets off, so a sheet on its way counts where it is going, and one held under the finger
     * or in a Back's preview still counts where it was.
     */
    val anchor: Int
        get() = currentAnchor()

    val progress by derivedStateOf {
        1f - (animatable.upperBound!! - animatable.value) / (animatable.upperBound!! - collapsedBound)
    }

    fun collapse(animationSpec: AnimationSpec<Dp>) {
        onAnchorChanged(collapsedAnchor)
        coroutineScope.launch {
            animatable.animateTo(collapsedBound, animationSpec)
        }
    }

    fun expand(animationSpec: AnimationSpec<Dp>) {
        onAnchorChanged(expandedAnchor)
        coroutineScope.launch {
            animatable.animateTo(animatable.upperBound!!, animationSpec)
        }
    }

    private fun collapse() {
        collapse(BottomSheetAnimationSpec)
    }

    private fun expand() {
        expand(BottomSheetAnimationSpec)
    }

    fun collapseSoft() {
        collapse(BottomSheetSoftAnimationSpec)
    }

    fun expandSoft() {
        expand(BottomSheetSoftAnimationSpec)
    }

    fun dismiss() {
        onAnchorChanged(dismissedAnchor)
        coroutineScope.launch {
            animatable.animateTo(animatable.lowerBound!!)
        }
    }

    fun snapTo(value: Dp) {
        coroutineScope.launch {
            animatable.snapTo(value)
        }
    }

    /**
     * Drives the sheet straight to a position, for a gesture that owns the frame.
     *
     * [snapTo] launches into the sheet's own scope, which is right for a fire and forget jump and
     * wrong here. Predictive back emits a position every frame and needs each one applied in
     * order, on the caller's coroutine, so that abandoning the gesture stops the updates with it
     * rather than leaving a queue of launched snaps to land afterwards.
     */
    suspend fun seekTo(target: Dp) {
        animatable.snapTo(target.coerceIn(dismissedBound, expandedBound))
    }

    fun performFling(velocity: Float, onDismiss: (() -> Unit)?) {
        if (velocity > 250) {
            expand()
        } else if (velocity < -250) {
            if (value < collapsedBound && onDismiss != null) {
                dismiss()
                onDismiss.invoke()
            } else {
                collapse()
            }
        } else {
            // A slow release goes to whichever anchor the sheet is nearer, so the thresholds are
            // the midpoints between neighbouring anchors. They used to be half the gaps instead,
            // which is only the same thing for an anchor sitting at zero. The one between collapsed
            // and expanded fell short of halfway by the whole collapsed height, so a player let go
            // two thirds of the way down still sprang back open.
            val l0 = dismissedBound
            val l1 = (dismissedBound + collapsedBound) / 2
            val l2 = (collapsedBound + expandedBound) / 2
            val l3 = expandedBound

            when (value) {
                in l0..l1 -> {
                    if (onDismiss != null) {
                        dismiss()
                        onDismiss.invoke()
                    } else {
                        collapse()
                    }
                }

                in l1..l2 -> collapse()
                in l2..l3 -> expand()
                else -> Unit
            }
        }
    }

    val preUpPostDownNestedScrollConnection
        get() = object : NestedScrollConnection {
            var isTopReached = false

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (isExpanded && available.y < 0) {
                    isTopReached = false
                }

                return if (isTopReached && available.y < 0 && source == NestedScrollSource.UserInput) {
                    dispatchRawDelta(available.y)
                    available
                } else {
                    Offset.Zero
                }
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (!isTopReached) {
                    isTopReached = consumed.y == 0f && available.y > 0
                }

                return if (isTopReached && source == NestedScrollSource.UserInput) {
                    dispatchRawDelta(available.y)
                    available
                } else {
                    Offset.Zero
                }
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                return if (isTopReached) {
                    val velocity = -available.y
                    performFling(velocity, null)

                    available
                } else {
                    Velocity.Zero
                }
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                isTopReached = false
                return Velocity.Zero
            }
        }
}

/**
 * [BottomSheetState.preUpPostDownNestedScrollConnection] with a buffer at the top of the list, for
 * the queue (in ui/player/Queue.kt, QueueOvershootBuffer says how big and rememberQueueSheetScroll
 * why only the queue).
 *
 * The plain connection gives a list's overscroll to its sheet at once. The moment the list reaches
 * its top during a gesture, the rest of that finger movement drags the sheet down, and the fling
 * that ends the gesture throws the sheet with the list's speed. A quick scroll up through the queue
 * that ran on past the top started to close it, and a flick closed it outright.
 *
 * Here a gesture in which the list itself scrolled first leaves the sheet where it is until the
 * finger has gone [bufferPx] further past the top, and the sheet follows only what goes beyond. A
 * fling at the end of such a gesture leaves the sheet open unless it had already moved: the fling
 * stays the list's, which at its top only bounces. A gesture that starts with the list already at
 * its top has [topBufferPx] of buffer, none unless asked for, so by default a pull down from the
 * top of the list moves the sheet at once, as it always has. And a fling throws the sheet only
 * once the sheet itself has come [flingAfterPx] (by default as soon as it moves): short of that,
 * letting go puts it at the nearer anchor, as after a slow drag.
 *
 * A gesture ends with its fling, which a finger leaving the glass always comes to (at no speed
 * after a slow drag), and the next scroll starts a new one. It holds the state of the gesture it
 * is in, so each list needs its own.
 */
class BufferedSheetScrollConnection(
    private val sheet: BottomSheetState,
    private val bufferPx: Float,
    private val topBufferPx: Float = 0f,
    private val flingAfterPx: Float = 0f,
) : NestedScrollConnection {
    private var inGesture = false

    /** The list moved under the finger earlier in this gesture: running into its top then has the buffer. */
    private var listScrolled = false

    /** The sheet moved in this gesture: whatever happens to the fling, it goes back to an anchor. */
    private var sheetMoved = false

    /** The finger is past the list's top: by [pull] pixels, of which the sheet ignores the first [buffer]. */
    private var pastTop = false
    private var pull = 0f
    private var buffer = 0f

    /** How far the sheet has been taken down: what the pull has gone beyond the buffer. */
    private val sheetPull: Float
        get() = (pull - buffer).coerceAtLeast(0f)

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        // Only the finger moves the sheet. A list's own fling running into its top never has.
        if (source != NestedScrollSource.UserInput) return Offset.Zero
        if (!inGesture) {
            inGesture = true
            listScrolled = false
            sheetMoved = false
            pastTop = false
            pull = 0f
        }
        if (!pastTop || available.y >= 0f) return Offset.Zero

        // The finger going back up from past the top: it brings the sheet back up first, then
        // winds the buffer back, and only what is left scrolls the list. The list moves again
        // once the finger is back where the list met its top.
        if (sheet.isExpanded) pull = pull.coerceAtMost(buffer) // home, and it can go no higher
        var up = -available.y
        val toSheet = up.coerceAtMost(sheetPull)
        if (toSheet > 0f) {
            sheet.dispatchRawDelta(-toSheet)
            pull -= toSheet
            up -= toSheet
        }
        val toBuffer = up.coerceAtMost(pull)
        pull -= toBuffer
        up -= toBuffer
        if (pull <= 0f) {
            pastTop = false
            pull = 0f
        }
        return Offset(0f, available.y + up)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput) return Offset.Zero
        if (consumed.y != 0f) listScrolled = true
        if (available.y <= 0f) return Offset.Zero
        if (!pastTop) {
            // The list is at its top and the finger goes on down.
            pastTop = true
            pull = 0f
            buffer = if (listScrolled) bufferPx else topBufferPx
        }
        val before = sheetPull
        pull += available.y
        val down = sheetPull - before
        if (down > 0f) {
            sheet.dispatchRawDelta(down)
            sheetMoved = true
        }
        // All of it, the part the buffer swallows as well. Left over, it would stretch the list's
        // edge, and a stretched edge takes the first of the finger's way back up for itself before
        // this sees any of it: the count of the buffer would come out wrong, and a sheet that had
        // come down would wait for the edge before going back up.
        return available
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        inGesture = false
        if (pastTop && sheetPull > 0f) {
            // Down past the buffer, or pulled from the top: the fling is the sheet's, as before,
            // once the sheet has come far enough. A shorter pull goes where it is nearer to.
            sheet.performFling(if (sheetPull >= flingAfterPx) -available.y else 0f, null)
            return available
        }
        // Taken down and brought back up within this gesture: put home without the fling.
        if (sheetMoved) sheet.performFling(0f, null)
        return Velocity.Zero
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        // The gesture already ended with onPreFling. Unless a new one began while the list was
        // still flinging, whose state this is not to touch.
        if (!inGesture) {
            pastTop = false
            pull = 0f
        }
        return Velocity.Zero
    }
}

const val expandedAnchor = 2
const val collapsedAnchor = 1
const val dismissedAnchor = 0

@Composable
fun rememberBottomSheetState(
    dismissedBound: Dp,
    expandedBound: Dp,
    collapsedBound: Dp = dismissedBound,
    initialAnchor: Int = dismissedAnchor,
): BottomSheetState {
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()

    var previousAnchor by rememberSaveable {
        mutableIntStateOf(initialAnchor)
    }
    val animatable = remember {
        Animatable(0.dp, Dp.VectorConverter)
    }

    return remember(dismissedBound, expandedBound, collapsedBound, coroutineScope) {
        val initialValue = when (previousAnchor) {
            expandedAnchor -> expandedBound
            collapsedAnchor -> collapsedBound
            dismissedAnchor -> dismissedBound
            else -> error("Unknown BottomSheet anchor")
        }

        animatable.updateBounds(dismissedBound.coerceAtMost(expandedBound), expandedBound)
        coroutineScope.launch {
            animatable.animateTo(initialValue, NavigationBarAnimationSpec)
        }

        BottomSheetState(
            draggableState = DraggableState { delta ->
                coroutineScope.launch {
                    animatable.snapTo(animatable.value - with(density) { delta.toDp() })
                }
            },
            onAnchorChanged = { previousAnchor = it },
            currentAnchor = { previousAnchor },
            coroutineScope = coroutineScope,
            animatable = animatable,
            collapsedBound = collapsedBound
        )
    }
}
