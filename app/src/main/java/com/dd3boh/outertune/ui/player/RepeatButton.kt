/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.player

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player.REPEAT_MODE_ALL
import androidx.media3.common.Player.REPEAT_MODE_OFF
import androidx.media3.common.Player.REPEAT_MODE_ONE
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.playback.SmartShuffle
import androidx.compose.ui.graphics.painter.Painter

/**
 * How the repeat button shows its three states, his pick 3B of 15 Nov 2026 (#182: the grey of off
 * read as a button that does not work). Off is the plain repeat icon, as strong as the buttons
 * beside it. All is the same icon on a lit rounded box, one is the repeat-one icon on that box.
 * The box wears the play button's colours. Behind [Unreleased.REPEAT_LIT_BOX]: with it off, off is
 * the repeat icon greyed out, as the media notification draws it (his word of 5 Nov 2026), and
 * there is no box.
 *
 * The box is drawn around the button and takes no room, so the button keeps its place and size.
 */
internal object RepeatLook {
    /** How far the box reaches past the button on each side: a 32dp button gets the mockup's 38dp box. */
    val BoxOutset = 3.dp

    /** The box's corner as a share of its side, 12dp on the mockup's 38dp box: the same shape at every size. */
    const val BOX_CORNER = 12f / 38f

    /** How strong the box is while the button does not work (no song yet), as the icon is dimmed then. */
    const val DISABLED_ALPHA = 0.5f

    /** Off without the box: the repeat icon at this strength (5 Nov 2026). */
    const val OFF_ALPHA = 0.4f

    @DrawableRes
    fun icon(mode: Int): Int = if (mode == REPEAT_MODE_ONE) R.drawable.repeat_one else R.drawable.repeat_on

    /** Whether the box is lit behind the icon: all and one, with [litBox] on. */
    fun lit(mode: Int, litBox: Boolean = Unreleased.REPEAT_LIT_BOX): Boolean = litBox && (mode == REPEAT_MODE_ALL || mode == REPEAT_MODE_ONE)

    /** The icon's colour off the box: [row], the colour of the buttons beside it, greyed while off without the box. */
    fun iconColor(mode: Int, row: Color, litBox: Boolean = Unreleased.REPEAT_LIT_BOX): Color =
        if (!litBox && mode == REPEAT_MODE_OFF) row.copy(alpha = OFF_ALPHA) else row
}

/**
 * The repeat button of the player and of the queue's bar, in the three looks of [RepeatLook]. The
 * rest is [com.dd3boh.outertune.ui.component.button.ResizableIconButton]'s: [modifier] sizes and
 * places it, [color] is its row's colour for the icon while off.
 */
@Composable
internal fun RepeatButton(
    mode: Int,
    color: Color,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) = LitIconButton(painterResource(RepeatLook.icon(mode)), RepeatLook.lit(mode), RepeatLook.iconColor(mode, color), enabled, modifier, onClick)

/**
 * Shuffle in repeat's look (Ti-Die's ask of 19 Nov 2026, "it'd be good for consistency", and his "tru"): with
 * [Unreleased.REPEAT_LIT_BOX], off is the plain shuffle icon at full strength and on stands on the same lit box; without
 * it, shuffle's own two icons as before (straight arrows while off). One flag, so the two buttons always look alike.
 */
internal object ShuffleLook {
    @DrawableRes
    fun icon(on: Boolean, litBox: Boolean = Unreleased.REPEAT_LIT_BOX): Int =
        if (on || litBox) R.drawable.shuffle_on else R.drawable.shuffle_off

    fun lit(on: Boolean, litBox: Boolean = Unreleased.REPEAT_LIT_BOX): Boolean = litBox && on

    /**
     * Smart Shuffle's step (Unreleased.SMART_SHUFFLE): its third look is the shuffle arrows with a spark, on the same lit
     * box, in the same place and size. Off and Shuffle look as they do above.
     */
    @DrawableRes
    fun icon(step: SmartShuffle.Step): Int =
        if (step == SmartShuffle.Step.SMART) R.drawable.shuffle_smart else icon(on = step != SmartShuffle.Step.OFF)

    fun lit(step: SmartShuffle.Step): Boolean = lit(on = step != SmartShuffle.Step.OFF)
}

/** The shuffle button of the player and of the queue's bar, in [ShuffleLook]'s look; the rest as [RepeatButton]. */
@Composable
internal fun ShuffleButton(
    on: Boolean,
    color: Color,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) = LitIconButton(painterResource(ShuffleLook.icon(on)), ShuffleLook.lit(on), color, enabled, modifier, onClick)

/** The same button for Smart Shuffle's three steps (Unreleased.SMART_SHUFFLE), in [ShuffleLook]'s looks. */
@Composable
internal fun ShuffleButton(
    step: SmartShuffle.Step,
    color: Color,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) = LitIconButton(painterResource(ShuffleLook.icon(step)), ShuffleLook.lit(step), color, enabled, modifier, onClick)

/** An icon that stands on the lit box while [lit], tinted [offColor] off it, dimmed while not [enabled]. */
@Composable
private fun LitIconButton(
    painter: Painter,
    lit: Boolean,
    offColor: Color,
    enabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val box = MaterialTheme.colorScheme.primary
    Image(
        painter = painter,
        contentDescription = null,
        colorFilter = ColorFilter.tint(if (lit) MaterialTheme.colorScheme.onPrimary else offColor),
        modifier = Modifier
            // First in the chain: the dimming below clips to the button's bounds, and the box reaches past them.
            .repeatBox(lit, if (enabled) box else box.copy(alpha = box.alpha * RepeatLook.DISABLED_ALPHA))
            .clickable(
                indication = ripple(bounded = false),
                interactionSource = remember { MutableInteractionSource() },
                enabled = enabled,
                onClick = onClick,
            )
            .alpha(if (enabled) 1f else RepeatLook.DISABLED_ALPHA)
            .then(modifier)
    )
}

/** The lit box behind the icon while repeat is on, [RepeatLook.BoxOutset] past the button's bounds; nothing while off. */
private fun Modifier.repeatBox(lit: Boolean, color: Color): Modifier =
    if (!lit) this
    else drawBehind {
        val out = RepeatLook.BoxOutset.toPx()
        val side = Size(size.width + out * 2, size.height + out * 2)
        drawRoundRect(color, topLeft = Offset(-out, -out), size = side, cornerRadius = CornerRadius(side.minDimension * RepeatLook.BOX_CORNER))
    }
