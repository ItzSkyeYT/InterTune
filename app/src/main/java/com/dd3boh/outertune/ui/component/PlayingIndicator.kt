package com.dd3boh.outertune.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dd3boh.outertune.LocalBatteryMode
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.ThumbnailCornerRadius
import com.dd3boh.outertune.playback.BatteryUse
import com.dd3boh.outertune.ui.player.redraws
import com.dd3boh.outertune.ui.utils.ScreenRate
import com.dd3boh.outertune.ui.utils.ScreenshotHold
import com.dd3boh.outertune.ui.utils.drawnSlowly
import com.dd3boh.outertune.ui.utils.rememberFrameClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * Whether the pages are out of sight under the open player. MainActivity says so for the pages;
 * the player's own sheet, which is over them, keeps the default and is never hidden.
 */
val LocalHiddenByPlayer = staticCompositionLocalOf<() -> Boolean> { { false } }

@Composable
fun PlayingIndicator(
    color: Color,
    modifier: Modifier = Modifier,
    bars: Int = 3,
    barWidth: Dp = 4.dp,
    cornerRadius: Dp = ThumbnailCornerRadius,
    isPlaying: Boolean = true
) {
    val motion = remember(bars) { PlayingBars(bars) }
    // Read by the drawing alone, so a new frame draws the bars again and composes nothing.
    var frame by remember { mutableLongStateOf(0L) }

    // The bars hold still while the open player covers the page they are on. Every step of
    // theirs is a frame drawn for the whole window, and a page under the player kept taking them:
    // 88 frames a second and half a processor core on a Pixel 5, for bars nobody could see.
    // Where they are seen, they are drawn thirty times a second at most, on the very frames Living
    // blur and any other bars are (redraws), and the loop sleeps in between: it waits for the
    // screen's frames, so that it stops with them when the app is out of view. Battery use says how
    // they move (BatteryUse.bars): on their springs on Full, calmer on Balanced, not at all on Saver.
    // They stand where they are too while One UI takes a long screenshot (ScreenshotHold), which joins shots of the
    // screen: nothing is to move between two of them.
    val hidden = LocalHiddenByPlayer.current
    val frameClock = rememberFrameClock()
    val way = BatteryUse.bars(LocalBatteryMode.current)
    LaunchedEffect(isPlaying, way, motion) {
        snapshotFlow { hidden() || ScreenshotHold.held }.collectLatest { covered ->
            if (covered) return@collectLatest
            if (way == BatteryUse.Bars.STILL) {
                motion.stand(isPlaying)
                frame++
                return@collectLatest
            }
            // Until the music is paused and every bar is down where it rests: nothing is left to draw
            // then, so the loop stops too. Playing again starts this effect over.
            ScreenRate.moving {
                do {
                    var at = 0L
                    withFrameNanos { now ->
                        at = now
                        if (redraws.due(now) && motion.moveTo(now, isPlaying, calm = way == BatteryUse.Bars.CALM)) frame = now
                    }
                    // Asleep until the next redraw is nearly due: the screen's other frames wake nothing.
                    delay(redraws.restMillis(at))
                    // Does anything else move? The screen can be as slow as the bars only if not.
                    ScreenRate.look(frameClock, at)
                } while (!motion.atRest)
            }
        }
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(barWidth * 1.5f),
        verticalAlignment = Alignment.Bottom,
        // A layer of their own: a redraw records the bars again, and not the row or the card they are on.
        modifier = modifier.graphicsLayer().drawnSlowly()
    ) {
        repeat(motion.count) { bar ->
            Canvas(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(barWidth)
            ) {
                @Suppress("UNUSED_VARIABLE")
                val redrawnAt = frame
                val height = motion.height(bar)
                drawRoundRect(
                    color = color,
                    topLeft = Offset(x = 0f, y = size.height * (1 - height)),
                    size = size.copy(height = height * size.height),
                    cornerRadius = CornerRadius(cornerRadius.toPx())
                )
            }
        }
    }
}

@Composable
fun PlayingIndicatorBox(
    modifier: Modifier = Modifier,
    isActive: Boolean,
    playWhenReady: Boolean,
    color: Color = Color.White,
) {
    // While it fades out from a row the song has left, it shows what it showed while that row's.
    // Rows may hand it play and pause only while they are the playing row (isActive && isPlaying),
    // so that a tap on play composes that row alone, and the bars would otherwise turn into the
    // play mark as they fade.
    val shownWhileActive = remember { BooleanArray(1) { playWhenReady } }
    if (isActive) shownWhileActive[0] = playWhenReady
    val playing = if (isActive) playWhenReady else shownWhileActive[0]
    AnimatedVisibility(
        visible = isActive,
        enter = fadeIn(tween(500)),
        exit = fadeOut(tween(500))
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
        ) {
            if (playing) {
                PlayingIndicator(
                    color = color,
                    modifier = Modifier.height(24.dp)
                )
            } else {
                Icon(
                    painter = painterResource(R.drawable.play),
                    contentDescription = null,
                    tint = color
                )
            }
        }
    }
}
