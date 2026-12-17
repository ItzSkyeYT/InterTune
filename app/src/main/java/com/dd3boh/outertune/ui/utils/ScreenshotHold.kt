/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.utils

import android.app.Activity
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.annotation.RequiresApi
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.utils.AutoBlocker

/**
 * What moves by itself holds still while One UI takes a long screenshot of the app (Unreleased.SCREENSHOT_HOLD).
 *
 * Samsung's Scroll capture does not ask the app for its pages, as Android's Capture more does (LongScreenshots): it
 * drags the list itself, takes a shot after each drag, and joins two shots where they look the same. Anything that
 * changes by itself between two shots spoils the match. On a page one of whose songs plays, the player's own background
 * lies behind the whole page (CoverPage), and Living blur changes at every frame: One UI saw the whole window change
 * between its shots ("Animation detected", "diffRect: Rect(0, 0 - 360, 780)"), waited for it to stop, and gave up with
 * NO_OVERLAPPED_AREA (his S25U, 16 Dec 2026, experiments/bugs/playlist-header-1216).
 *
 * So from a screenshot of the app, Living blur, the playing bars and the mini player's line stop where they are, and go
 * on from there when the hold ends: nothing jumps, and nothing else changes. Living blur goes on listening meanwhile,
 * as under the open queue. The hold lasts [HOLD_MS], and past that for as long as the window is without its focus, up
 * to [LongScreenshots.LONGEST_MS]: on One UI the toolbar under a screenshot takes the focus and keeps it while Scroll
 * capture goes on ("Changing focus from ... MainActivity to Window{... SmartCapture}" in his S25U's log of 16 Oct
 * 2026), and gives it back as it goes.
 *
 * The app hears of a screenshot through Android 14's screenshot callback (Activity.ScreenCaptureCallback, the permission
 * DETECT_SCREEN_CAPTURE), and listens on a Samsung phone only ([wanted]). Elsewhere Android's long screenshot asks the
 * app for its pages and needs none of this, and Android names an app that listens in the screenshot's preview ("...
 * detected this screenshot"). Whether One UI calls it is to be seen on his phone: the log says "Screenshot seen".
 */
object ScreenshotHold {
    private const val TAG = "ScreenshotHold"

    /** How long everything holds still after a screenshot of the app, at least. */
    const val HOLD_MS = 30_000L

    /** The hold: since when, in uptime milliseconds, or null for none. */
    internal data class State(val since: Long? = null) {
        val held: Boolean get() = since != null
    }

    /** What the hold does, the clock and the window's focus handed in. */
    internal object Rules {
        /** A screenshot of the app at [now]: held from then, also when a hold was on already. */
        fun screenshot(now: Long): State = State(since = now)

        /**
         * Whether the hold is over at [now], the window [focused] or not: after [HOLD_MS] once the window has its focus,
         * and after [LongScreenshots.LONGEST_MS] whatever it has.
         */
        fun over(state: State, now: Long, focused: Boolean): Boolean {
            val since = state.since ?: return false
            val held = now - since
            return held >= LongScreenshots.LONGEST_MS || (held >= HOLD_MS && focused)
        }

        /** When to ask [over] again, in uptime milliseconds, or null with nothing held. */
        fun nextLook(state: State, now: Long): Long? {
            val since = state.since ?: return null
            return if (now < since + HOLD_MS) since + HOLD_MS else since + LongScreenshots.LONGEST_MS
        }
    }

    private var state = State()
    private var focused = true
    private val holding = mutableStateOf(false)
    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private val look = Runnable { decide() }

    /** Whether what moves by itself holds still now. Snapshot state: read where it moves, so that it follows. */
    val held: Boolean get() = holding.value

    /**
     * Listens for screenshots of [activity] while it is started, where [wanted]. Once, in onCreate, after
     * AutoBlocker.pretendFrom.
     */
    fun watch(activity: ComponentActivity) {
        if (wanted() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ScreenshotCallback.watch(activity)
    }

    /**
     * With the flag, on a Samsung phone with Android 14 or later, where One UI joins its long screenshots from shots of
     * the screen (AutoBlocker.likely, which an emulator also answers yes to with AutoBlocker's file, in a debug build).
     */
    fun wanted(): Boolean = Unreleased.SCREENSHOT_HOLD && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && AutoBlocker.likely()

    /** Android says the app was in a screenshot. On the main thread. */
    fun screenshot() {
        val now = SystemClock.uptimeMillis()
        if (!state.held) Log.w(TAG, "Screenshot seen: what moves by itself holds still")
        state = Rules.screenshot(now)
        show(true)
        lookAgain(now)
    }

    /** The window has its focus again, or has lost it (MainActivity.onWindowFocusChanged). On the main thread. */
    fun focus(hasFocus: Boolean) {
        focused = hasFocus
        if (state.held) decide()
    }

    private fun decide() {
        val now = SystemClock.uptimeMillis()
        if (Rules.over(state, now, focused)) {
            Log.w(TAG, "Hold over after ${now - (state.since ?: now)} ms")
            state = State()
            show(false)
            handler.removeCallbacks(look)
        } else {
            lookAgain(now)
        }
    }

    private fun lookAgain(now: Long) {
        handler.removeCallbacks(look)
        Rules.nextLook(state, now)?.let { handler.postAtTime(look, it) }
    }

    /** In a snapshot of its own, as LongScreenshots does, so that what draws from it hears at once. */
    private fun show(on: Boolean) {
        if (holding.value != on) Snapshot.withMutableSnapshot { holding.value = on }
    }
}

/** Android 14's screenshot callback, for [ScreenshotHold]: registered while the activity is started, as Android asks. */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
private object ScreenshotCallback {
    fun watch(activity: ComponentActivity) {
        val callback = Activity.ScreenCaptureCallback { ScreenshotHold.screenshot() }
        activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                runCatching { activity.registerScreenCaptureCallback(activity.mainExecutor, callback) }
                    .onFailure { Log.w("ScreenshotHold", "Screenshots cannot be followed", it) }
            }

            override fun onStop(owner: LifecycleOwner) {
                runCatching { activity.unregisterScreenCaptureCallback(callback) }
            }
        })
    }
}
