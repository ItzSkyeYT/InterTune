/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import android.media.AudioDeviceInfo
import androidx.media3.common.Player

/**
 * Wired headphones that blink: the music their going stopped plays again when they are back within [WITHIN_MS].
 *
 * A worn plug, lint in the jack or the jack's own switch can let go for a split second. Android then says the
 * headphones went away (ACTION_AUDIO_BECOMING_NOISY), the player pauses so that nothing comes out of the speaker,
 * and the headphones are back before anybody moved (tester Niko, 2 and 3 Dec 2026, a normal jack: "i didnt even
 * move"). Only a pause the headphones' going made, of music that was playing, is undone, and only when wired
 * headphones arrive that soon after it: a real unplug stays paused. Anything else that plays or pauses in between
 * forgets it. Always on: unlike Resume when Bluetooth connects (BluetoothResume, a setting, off by default), this
 * only ever puts back music that was playing two or three seconds before.
 */
class WiredBlink {
    /** playWhenReady as the player last reported it. */
    private var playing = false

    /** When the music stopped because its output went away, or null when it did not. */
    var lostAt: Long? = null
        private set

    /**
     * What the player reported, at [now] (SystemClock.elapsedRealtime). media3 reports the becoming noisy reason
     * again for music that was already paused (see BluetoothResume), so only a stop of music that was playing
     * counts, and a repeat of it keeps the first.
     */
    fun playWhenReadyChanged(playWhenReady: Boolean, reason: Int, now: Long) {
        val wasPlaying = playing
        playing = playWhenReady
        when {
            playWhenReady -> lostAt = null
            reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY -> if (wasPlaying) lostAt = now
            else -> lostAt = null
        }
    }

    /**
     * Whether wired headphones arriving at [now] undo the pause: they are back no later than [WITHIN_MS] after it
     * (plus [grace], for the second look after [SETTLE_MS]), and the player still holds a song it is ready to play,
     * not playing already.
     */
    fun shouldResume(now: Long, playWhenReady: Boolean, playbackState: Int, hasSong: Boolean, grace: Long = 0L): Boolean {
        val lost = lostAt ?: return false
        return !playWhenReady && hasSong &&
            (playbackState == Player.STATE_READY || playbackState == Player.STATE_BUFFERING) &&
            now - lost in 0..(WITHIN_MS + grace)
    }

    /** Undone once: the next blink needs the music playing again first. */
    fun resumed() {
        lostAt = null
    }

    companion object {
        /**
         * How soon the headphones must be back. A blink is well under a second; Android reports a plug-in only after
         * the jack has settled for a moment, so the arrival comes later than the contact. Three seconds leaves room
         * for that and stays short enough that headphones pulled out on purpose and plugged in a while later stay
         * paused.
         */
        const val WITHIN_MS = 3_000L

        /** How long after they are back the music starts, for the sound to go to them rather than the speaker. */
        const val SETTLE_MS = 300L

        /** Whether an audio device is wired headphones music plays through: a jack's, with or without a microphone, or USB's. Not their microphones. */
        fun isWiredOutput(type: Int, isSink: Boolean): Boolean = isSink && when (type) {
            AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET -> true
            else -> false
        }
    }
}
