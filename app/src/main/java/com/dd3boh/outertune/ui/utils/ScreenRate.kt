/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.utils

import android.app.Activity
import android.os.Build
import android.util.Log
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.preferredFrameRate
import com.dd3boh.outertune.LocalBatteryMode
import com.dd3boh.outertune.constants.BatteryMode
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.playback.BatteryUse
import com.dd3boh.outertune.ui.player.RedrawPace

/**
 * How often the app's window may be drawn: held down while Battery use is on Saver
 * (BatteryUse.lowFrameRate), the screen's own rate otherwise. His ask of 25 Oct 2026, "cutting
 * down refresh rate of the app to be 30hz instead of 60hz on battery saving".
 *
 * The window is held to the slowest display mode at the size in use that is still at least 30 Hz
 * (BatteryUse.saverScreenMode), and where the display has no faster mode to hold back, 30 is asked
 * as a hint the system may ignore. On Android 15 and later the window also asked for the low frame
 * rate category and no boost to a higher rate on a touch (until option (b) below). The category
 * alone would not hold the rate down while things move:
 * Compose (1.9.4) sets its own view's requested rate at the end of every frame it draws and asks
 * for the high category whenever a layer moves, and the platform takes a view's vote after that
 * (View.updateDisplayListIfDirty), so a low category on the Compose view never counts. The display
 * mode is a request to the system's display policy, which those votes cannot raise. Everything is
 * undone at once when the mode changes. A real panel's answer is unverified: the emulator only says
 * what the window asked for.
 *
 * Option (b) of #156, for his pick (12 Nov 2026): held so, a list scrolled at the slowest mode read
 * as "laggy and choppy" on a Galaxy A35 in Saver. On Android 15 and later the mode is no longer
 * pinned and a touch raises the rate again: the low category holds the window down while nothing
 * moves, and a scroll or anything that animates is drawn at the screen's rate. Below 15, where no
 * category exists, the slowest mode is still pinned.
 *
 * On Full and Balanced nothing is asked for the window. What moves by itself, thirty times a second
 * (Living blur, the playing bars), asks for a screen as slow as itself while nothing else moves
 * ([drawnSlowly], [look]), and what ticks with the player's clock, twice a second, always
 * ([ticksSlowly]).
 */
object ScreenRate {
    private const val TAG = "ScreenRate"

    /** Applies [low] to [activity]'s window. */
    fun apply(activity: Activity, low: Boolean) {
        val window = activity.window ?: return
        runCatching {
            val attributes = window.attributes
            val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) activity.display else {
                @Suppress("DEPRECATION")
                activity.windowManager.defaultDisplay
            }
            if (low && display != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                val current = display.mode
                val modes = display.supportedModes.map { BatteryUse.ScreenMode(it.modeId, it.physicalWidth, it.physicalHeight, it.refreshRate) }
                val pick = BatteryUse.saverScreenMode(modes, BatteryUse.ScreenMode(current.modeId, current.physicalWidth, current.physicalHeight, current.refreshRate))
                attributes.preferredDisplayModeId = pick?.id ?: 0
                // Ignored while a mode is held, so only where there is none.
                attributes.preferredRefreshRate = if (pick == null) BatteryUse.SAVER_FRAME_RATE else 0f
                Log.d(TAG, "Saver: held to mode ${pick?.let { "${it.id} (${it.refreshRate} Hz)" } ?: "none, 30 Hz asked"} of ${modes.joinToString { "${it.id} ${it.width}x${it.height} ${it.refreshRate} Hz" }}")
            } else {
                attributes.preferredDisplayModeId = 0
                attributes.preferredRefreshRate = 0f
            }
            window.attributes = attributes
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                window.decorView.requestedFrameRate = if (low) View.REQUESTED_FRAME_RATE_CATEGORY_LOW else View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT
                window.setFrameRateBoostOnTouchEnabled(true)
            }
        }.onFailure { Log.w(TAG, "Could not set the frame rate", it) }
    }

    /** What Living blur and the playing bars ask for: the redraws they make in a second, which any screen's rate is a multiple of. */
    const val SLOW = RedrawPace.MOST_A_SECOND.toFloat()

    /**
     * Whether what moves by itself says how slow a screen will do (Unreleased.SLOW_SCREEN): from Android 15, where an app can
     * ask for a rate drawing by drawing. Android 14 and older hear nothing of it and go on as they do, working out from the
     * window's frames what it needs. Not on Saver either, where neither moves and the window has a rate of its own ([apply]).
     */
    fun asks(mode: BatteryMode): Boolean =
        Unreleased.SLOW_SCREEN && Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM && mode != BatteryMode.SAVER

    /** Whether what moves by itself is alone in moving, as [look] last found. Read by [drawnSlowly]. */
    var alone by mutableStateOf(false)
        private set

    private val watch = AloneMoving()

    /** The frame [look] last looked after: two pictures on one pace look once. */
    private var lookedAfter = 0L

    /** How many loops that move by themselves are running ([moving]). */
    private var movers = 0

    /**
     * Taken by a loop that moves something by itself as it wakes for its next redraw, after the screen's frame at [nanos]:
     * is anything else in the window waiting for a frame ([clock]), an animation, a title scrolling by, lyrics word by
     * word? They are drawn as often as the screen can while they last, so nothing slower is asked for then.
     */
    fun look(clock: Recomposer?, nanos: Long) {
        if (!Unreleased.SLOW_SCREEN || clock == null || nanos == lookedAfter) return
        lookedAfter = nanos
        val now = watch.look(busy = clock.hasPendingWork, nanos)
        if (now != alone) {
            alone = now
            Log.d(TAG, if (now) "only what moves by itself is moving: ${SLOW.toInt()} asked" else "something else moves: nothing asked")
        }
    }

    /** Runs [loop], a loop that moves something by itself. Once none runs, nothing is known of what moves. */
    suspend fun moving(loop: suspend () -> Unit) {
        movers++
        try {
            loop()
        } finally {
            if (--movers == 0) {
                watch.forget()
                alone = false
            }
        }
    }
}

/**
 * Whether the drawings that move by themselves are alone in moving, from a look between each two of their redraws. Taken
 * for alone only after [QUIET_NANOS] of finding nothing else, and no more at the second look in a row that finds something:
 * the player's clock ticks twice a second, and a look can fall just before that is drawn.
 */
internal class AloneMoving {
    private var alone = false
    private var busyInARow = 0
    private var quietSince = 0L

    fun look(busy: Boolean, nanos: Long): Boolean {
        if (busy) {
            quietSince = 0L
            if (++busyInARow >= BUSY_LOOKS) alone = false
        } else {
            busyInARow = 0
            if (quietSince == 0L) quietSince = nanos
            if (nanos - quietSince >= QUIET_NANOS) alone = true
        }
        return alone
    }

    fun forget() {
        alone = false
        busyInARow = 0
        quietSince = 0L
    }

    companion object {
        const val BUSY_LOOKS = 2
        const val QUIET_NANOS = 300_000_000L
    }
}

/**
 * For a drawing that moves by itself thirty times a second: Android is told, each time it is drawn, that [ScreenRate.SLOW] is
 * enough for it, and lets the screen slow down when nothing asks for more. Never the window's own rate: a touch, a scroll or a
 * sheet on its way asks for the fastest there is by itself, at once, and the highest one asked is what the screen does (Compose's
 * Owner.voteFrameRate, Android's ViewRootImpl).
 *
 * Only while nothing else moves ([ScreenRate.alone]). What is drawn without asking for anything, a title scrolling by or lyrics
 * word by word, would otherwise be held to thirty as well: once the screen is that slow, each of its frames has this one in it.
 */
@Composable
fun Modifier.drawnSlowly(): Modifier =
    if (!ScreenRate.asks(LocalBatteryMode.current)) this
    // 0 asks for nothing, and the screen is as it always was.
    else preferredFrameRate(if (ScreenRate.alone) ScreenRate.SLOW else 0f)

/**
 * For what ticks with the player's clock, twice a second for as long as music plays: the seek bar and the mini player's line.
 * Android took each tick for a window that is drawn often and kept the screen at 60 or more on every page, all the while, or at
 * its fastest where the tick was a move (SeekTicks). [ScreenRate.SLOW] is plenty for it. It holds nothing else back: whatever
 * moves draws frames of its own between two ticks, and those ask for their own rate.
 *
 * In a layer of its own, and so the last of an element's modifiers: Compose asks for a rate as a layer is drawn again, and hands
 * one on only to the layer it is given in and to the outermost one of each element inside (FrameRateModifierNode, 1.10.3).
 */
@Composable
fun Modifier.ticksSlowly(): Modifier =
    if (ScreenRate.asks(LocalBatteryMode.current)) graphicsLayer().preferredFrameRate(ScreenRate.SLOW) else this

/** What the animations of this window wait for their frames on, for [ScreenRate.look]. Null in a dialog, where nothing is asked. */
@Composable
internal fun rememberFrameClock(): Recomposer? {
    val view = LocalView.current
    return remember(view) { Animations.recomposerOf(view) }
}
