/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.player

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import com.dd3boh.outertune.playback.MusicLevels
import kotlin.math.abs

/**
 * Living blur as the glass over it sees it: drawn less often than the one on the screen (Unreleased.GLASS_RESTS).
 *
 * A pane of glass holds a picture of what is behind it, and Android makes the pane again, its blur, its lens and its colours,
 * whenever something in that picture changed. Living blur changes thirty times a second under every pane the player has, and
 * what a pane shows of it is blurred and bent on top of being soft and slow. So the glass is given a Living blur of its own,
 * [picture], drawn from the same field as the screen's but only on some of its redraws. On the others nothing a pane holds has
 * changed, and it is put on the screen as it was last made.
 *
 * Only Living blur is held back, and a beat is not: on the redraw it lights the picture up the glass has it too, or it would
 * light up a moment after what is round it. Whatever else is behind the glass is recorded as ever, so what moves there is seen
 * through it on the very same frame, and while a sheet is on its way or under a finger ([resting] says no) the glass has every
 * redraw.
 */
@Stable
class LivingGlass internal constructor(internal val picture: GraphicsLayer, resting: () -> Boolean) {
    private val pace = GlassPace(resting)

    /** True while the background is drawn into the glass's recording of it, and not on the screen. */
    internal var recording = false
        private set

    /** The redraw to come is the screen's alone. */
    private var screenOnly = false

    /** How the player's background is recorded for the glass (rememberLayerBackdrop's onDraw): as it is, but for Living blur ([seenBy]). */
    val record: ContentDrawScope.() -> Unit = {
        recording = true
        try {
            drawContent()
        } finally {
            recording = false
        }
    }

    /** Told of a redraw of Living blur's at [nanos] before it is drawn, [motion] on to it already. */
    internal fun redraw(nanos: Long, motion: LivingMotion) {
        motion.stir(stir)
        screenOnly = !pace.has(nanos, aSecond, stir)
    }

    private val stir = FloatArray(MusicLevels.BANDS)

    /** What the screen's Living blur has just drawn, drawn for the glass too, unless this redraw is the screen's alone. */
    internal fun DrawScope.keep(stretch: Offset, alpha: Float, field: DrawScope.() -> Unit) {
        if (screenOnly) {
            screenOnly = false
            return
        }
        picture.record(block = field)
        // Stretched, smoothed and faded as the screen's is (drawnSmall).
        picture.scaleX = stretch.x
        picture.scaleY = stretch.y
        picture.pivotOffset = Offset.Zero
        picture.compositingStrategy = CompositingStrategy.Offscreen
        picture.alpha = alpha
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) picture.renderEffect = SMOOTHED
    }

    companion object {
        private val SMOOTHED = BlurEffect(LIVING_SMOOTHING, LIVING_SMOOTHING, TileMode.Clamp)

        /** How often the glass is given Living blur anew, in a second, while nothing else moves. */
        const val A_SECOND = 15

        /** [A_SECOND], or what the debug app was started with ([TRIAL]). */
        internal var aSecond = A_SECOND

        /** The debug app's start extra that says how often: `--es glassrate 10`, or `off` for each of Living blur's redraws. */
        const val TRIAL = "glassrate"

        /** The rate in [words], null where none was asked for or it is not one the glass can have. */
        internal fun trial(words: String?): Int? =
            if (words == "off") RedrawPace.MOST_A_SECOND else words?.toIntOrNull()?.takeIf { it in 1..RedrawPace.MOST_A_SECOND }
    }
}

/**
 * Which of Living blur's redraws the glass over it has too: so many a second while it is [resting] and the picture is still like
 * the one it has, and every one while either is not so.
 */
internal class GlassPace(private val resting: () -> Boolean) {
    private var rate = 0
    private var pace = RedrawPace()

    /** How far the music had taken each range on the glass's last redraw. */
    private val seen = FloatArray(MusicLevels.BANDS)

    /** Whether the glass has the redraw at [nanos], at [aSecond] of them in a second, with each range taken as far as [stir] says. */
    fun has(nanos: Long, aSecond: Int, stir: FloatArray): Boolean {
        if (rate != aSecond) {
            rate = aSecond
            pace = RedrawPace(aSecond)
        }
        if (!pace.due(nanos)) {
            if (like(stir) && resting()) return false
            pace.drawn(nanos)
        }
        stir.copyInto(seen)
        return true
    }

    private fun like(stir: FloatArray): Boolean {
        for (band in seen.indices) if (abs(stir[band] - seen[band]) > LIKE) return false
        return true
    }

    companion object {
        /** A range taken this much further, or less far, than the glass shows it is a picture the glass should have. */
        const val LIKE = 0.15f
    }
}

/** A [LivingGlass] for the glass over the player's background, which rests while [resting] says so. */
@Composable
fun rememberLivingGlass(resting: () -> Boolean): LivingGlass {
    val picture = rememberGraphicsLayer()
    val now = rememberUpdatedState(resting)
    return remember(picture) { LivingGlass(picture) { now.value() } }
}

/** Living blur's place in the background: itself on the screen, and [glass]'s own picture of it in the glass's recording. */
internal fun Modifier.seenBy(glass: LivingGlass?): Modifier =
    if (glass == null) this else drawWithContent { if (glass.recording) drawLayer(glass.picture) else drawContent() }
