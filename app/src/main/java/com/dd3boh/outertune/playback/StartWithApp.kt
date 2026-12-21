/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * "Start playing when the app opens" (ResumePlaybackOnLaunchKey): whether the app is open, which is what the last queue
 * waits for (MusicService.resumeOnLaunchIfAsked).
 *
 * It used to start as the player's service did, whoever had started that. Android starts it by itself: a few seconds after
 * a phone that restarted is unlocked, System UI binds it to learn what its media controls can offer, and so the music began
 * aloud with nobody having opened anything. In 13 of 16 restarts of a test phone with Android 17 the service was up before
 * the app was opened, 5 to 12 s after the unlock, and went on to read its queues (30 Nov 2026); in the others the app was first.
 */
object StartWithApp {
    /** Whether the app has been opened since its process began: set by MainActivity as it starts, unless it opens for something of its own. */
    val opened = MutableStateFlow(false)

    /**
     * What the last queue does now: true, it starts, the app being [opened] or a [car] connected (Android Auto brings the
     * player up without the app's screen, and the switch has started the music there since it exists); false, it never does
     * by itself any more, something having played meanwhile ([playing]), which was the listener's; null, it waits.
     */
    fun starts(opened: Boolean, car: Boolean, playing: Boolean): Boolean? = if (playing) false else true.takeIf { opened || car }
}
