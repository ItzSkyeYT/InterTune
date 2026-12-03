/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import android.media.AudioDeviceInfo
import androidx.media3.common.Player
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Wired headphones that blink put the music back (tester Niko, 2 and 3 Dec 2026, a normal jack: paused by "the
 * headphones or the speaker went away" with nothing touched, several times a day). A real unplug stays paused.
 */
class WiredBlinkTest {
    private val noisy = Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY
    private val user = Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST

    /** Playing from 1 s, then the headphones blink at 10 s. */
    private fun blinked(): WiredBlink = WiredBlink().apply {
        playWhenReadyChanged(true, user, 1_000)
        playWhenReadyChanged(false, noisy, 10_000)
    }

    private fun WiredBlink.backAt(now: Long, grace: Long = 0L) =
        shouldResume(now, playWhenReady = false, playbackState = Player.STATE_READY, hasSong = true, grace = grace)

    @Test
    fun `headphones back within three seconds of the blink put the music back`() {
        assertTrue(blinked().backAt(10_400))
        assertTrue(blinked().backAt(13_000))
        // The second look, after the settle, still counts.
        assertTrue(blinked().backAt(13_000 + WiredBlink.SETTLE_MS, grace = WiredBlink.SETTLE_MS))
    }

    @Test
    fun `headphones plugged in later stay paused`() {
        assertFalse(blinked().backAt(13_001))
        assertFalse(blinked().backAt(60_000))
    }

    @Test
    fun `only a stop the headphones made counts, of music that was playing`() {
        // Paused by hand, then the headphones come and go: nothing to put back.
        val byHand = WiredBlink().apply {
            playWhenReadyChanged(true, user, 1_000)
            playWhenReadyChanged(false, user, 10_000)
        }
        assertFalse(byHand.backAt(10_500))
        // Never played: a blink while paused starts nothing.
        val neverPlayed = WiredBlink().apply { playWhenReadyChanged(false, noisy, 10_000) }
        assertFalse(neverPlayed.backAt(10_500))
        // media3 says it again for music already paused: the first stop stands, not a newer time.
        val repeated = blinked().apply { playWhenReadyChanged(false, noisy, 12_500) }
        assertFalse(repeated.backAt(13_500))
        assertTrue(repeated.backAt(12_900))
    }

    @Test
    fun `once put back, or played or paused by anybody since, it is forgotten`() {
        assertFalse(blinked().apply { resumed() }.backAt(10_500))
        assertFalse(blinked().apply { playWhenReadyChanged(true, user, 10_200) }.backAt(10_500))
        assertFalse(blinked().apply { playWhenReadyChanged(false, user, 10_200) }.backAt(10_500))
    }

    @Test
    fun `a player with no song, stopped, or playing already is left as it is`() {
        assertFalse(blinked().shouldResume(10_500, playWhenReady = false, playbackState = Player.STATE_READY, hasSong = false))
        assertFalse(blinked().shouldResume(10_500, playWhenReady = false, playbackState = Player.STATE_IDLE, hasSong = true))
        assertFalse(blinked().shouldResume(10_500, playWhenReady = true, playbackState = Player.STATE_READY, hasSong = true))
        assertTrue(blinked().shouldResume(10_500, playWhenReady = false, playbackState = Player.STATE_BUFFERING, hasSong = true))
    }

    @Test
    fun `wired headphones are a jack's, with or without a microphone, or USB's, never their microphones or Bluetooth`() {
        assertTrue(WiredBlink.isWiredOutput(AudioDeviceInfo.TYPE_WIRED_HEADSET, isSink = true))
        assertTrue(WiredBlink.isWiredOutput(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, isSink = true))
        assertTrue(WiredBlink.isWiredOutput(AudioDeviceInfo.TYPE_USB_HEADSET, isSink = true))
        assertFalse(WiredBlink.isWiredOutput(AudioDeviceInfo.TYPE_WIRED_HEADSET, isSink = false))
        assertFalse(WiredBlink.isWiredOutput(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, isSink = true))
        assertFalse(WiredBlink.isWiredOutput(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, isSink = true))
    }

    @Test
    fun `the service hears the player and the outputs, and plays after the settle`() {
        val service = File("src/main/java/com/dd3boh/outertune/playback/MusicService.kt").readText()
        assertTrue(service.contains("wiredBlink.playWhenReadyChanged(playWhenReady, reason, SystemClock.elapsedRealtime())"))
        // The always-on output watch (offloadOutputs) hands it what arrives.
        val watch = service.substringAfter("private val offloadOutputs = object : android.media.AudioDeviceCallback()").substringBefore("override fun onAudioDevicesRemoved")
        assertTrue(watch.contains("wiredOutputsAdded(addedDevices)"))
        val added = service.substringAfter("private fun wiredOutputsAdded(").substringBefore("private fun wiredBlinkWanted(")
        assertTrue(added.contains("delay(WiredBlink.SETTLE_MS)"))
        assertTrue(added.contains("wiredBlink.resumed()"))
        assertTrue(added.indexOf("wiredBlink.resumed()") < added.indexOf("player.play()"))
    }
}
