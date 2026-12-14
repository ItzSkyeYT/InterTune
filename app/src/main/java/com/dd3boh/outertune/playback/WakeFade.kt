/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import android.os.SystemClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The fade-in of a wake-up's music ([WakeUp]): multiplied into the player's volume beside the sleep timer's fade, and 1f
 * at any other time. The clock and the wait are its test's to give.
 */
internal class WakeFade(
    private val clock: () -> Long = SystemClock::elapsedRealtime,
    private val wait: suspend (Long) -> Unit = { delay(it) },
) {
    private val _factor = MutableStateFlow(1f)
    val factor: StateFlow<Float> = _factor.asStateFlow()

    /** From the alarm to the end of the fade: the steps need the app's own sound path (MusicService.applyOffload). */
    var running = false
        private set

    /** Silent before the first sound, so that the music never starts loud. */
    fun hold() {
        running = true
        _factor.value = 0f
    }

    /** Brings the volume up while [playing] says the music plays; somebody's pause ends it. */
    suspend fun rise(playing: () -> Boolean) {
        val start = clock()
        while (playing()) {
            val elapsed = clock() - start
            if (elapsed >= WakeUp.FADE_IN_MS) return
            _factor.value = WakeUp.fadeIn(elapsed)
            wait(STEP_MS)
        }
    }

    /** The volume as it is set, whatever came before. */
    fun end() {
        running = false
        _factor.value = 1f
    }

    private companion object {
        const val STEP_MS = 100L
    }
}
