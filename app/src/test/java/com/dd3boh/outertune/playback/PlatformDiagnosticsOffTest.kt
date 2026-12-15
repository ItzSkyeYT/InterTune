/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The player sends Android no playback metrics (#437). Their listener (media3's MediaMetricsListener, Android 12 and
 * up) keeps a session bookkeeping of its own that throws a NullPointerException on events in an unexpected order, on
 * the main thread, so it closed the app mid-song. Nothing in the app reads those metrics.
 */
class PlatformDiagnosticsOffTest {
    private val service = File("src/main/java/com/dd3boh/outertune/playback/MusicService.kt").readText()

    @Test
    fun `the player is built without Android's playback metrics`() {
        val builder = service.substring(service.indexOf("ExoPlayer.Builder(this)"), service.indexOf(".build()", service.indexOf("ExoPlayer.Builder(this)")))
        assertTrue("ExoPlayer.Builder must say setUsePlatformDiagnostics(false) (#437)", ".setUsePlatformDiagnostics(false)" in builder)
    }
}
