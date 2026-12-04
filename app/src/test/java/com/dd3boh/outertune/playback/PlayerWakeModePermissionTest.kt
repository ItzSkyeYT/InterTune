/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import androidx.media3.common.C
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * #356 (0.12.11, Samsung A22, Android 13): the player's wake lock was refused ("has no WAKE_LOCK permission", a
 * permission granted at install and taken away on that phone by something else), and the app closed. Without it the
 * player now asks for no lock at all.
 */
class PlayerWakeModePermissionTest {

    @Test
    fun `no lock at all without the permission`() {
        assertEquals(C.WAKE_MODE_NONE, PlayerWakeMode.forLoading(isLoading = true, mayLock = false))
        assertEquals(C.WAKE_MODE_NONE, PlayerWakeMode.forLoading(isLoading = false, mayLock = false))
        assertEquals(C.WAKE_MODE_NONE, PlayerWakeMode.initial(mayLock = false))
    }

    @Test
    fun `with it, as before`() {
        assertEquals(C.WAKE_MODE_NETWORK, PlayerWakeMode.forLoading(isLoading = true, mayLock = true))
        assertEquals(C.WAKE_MODE_LOCAL, PlayerWakeMode.forLoading(isLoading = false, mayLock = true))
        assertEquals(C.WAKE_MODE_NETWORK, PlayerWakeMode.initial(mayLock = true))
    }

    @Test
    fun `the service asks with the permission it has, at both places`() {
        val service = File("src/main/java/com/dd3boh/outertune/playback/MusicService.kt").readText()
        assertTrue(service.contains(".setWakeMode(PlayerWakeMode.initial(mayHoldWakeLock))"))
        assertTrue(service.contains("exoPlayer.setWakeMode(PlayerWakeMode.forLoading(exoPlayer.isLoading, mayHoldWakeLock))"))
    }
}
