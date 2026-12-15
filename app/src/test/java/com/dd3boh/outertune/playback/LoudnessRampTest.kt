/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * The ramp to a loudness that comes once a song is heard: its values over time, when there is one
 * at all, and the service's use of it, read from the source as the other wiring tests do.
 */
class LoudnessRampTest {

    private val ramp = LoudnessRamp.RAMP_MS
    private fun db(factor: Float) = 20 * log10(factor.toDouble())

    /** The level of a song whose loudness is not known yet, and a quiet song's own: the widest move a late loudness makes. */
    private val assumed = Normalization.factor(null, isLocal = false, normalizeAudio = true)
    private val quiet = Normalization.factor(-5.0, isLocal = false, normalizeAudio = true)

    @Test
    fun `it starts where the level was and ends exactly on the new one`() {
        assertEquals(assumed, LoudnessRamp.factorAt(assumed, quiet, 0L), 0f)
        assertEquals(quiet, LoudnessRamp.factorAt(assumed, quiet, ramp), 0f)
        assertEquals(quiet, LoudnessRamp.factorAt(assumed, quiet, ramp + 5_000L), 0f)
        assertEquals(quiet, LoudnessRamp.factorAt(quiet, assumed, 0L), 0f)
        assertEquals(assumed, LoudnessRamp.factorAt(quiet, assumed, ramp), 0f)
    }

    @Test
    fun `it moves one way only, and is halfway in decibels at half time`() {
        val up = (0L..ramp step 10).map { LoudnessRamp.factorAt(assumed, quiet, it) }
        assertEquals(up.sorted(), up)
        val down = (0L..ramp step 10).map { LoudnessRamp.factorAt(quiet, assumed, it) }
        assertEquals(down.sortedDescending(), down)
        // Halfway between the two in decibels, the geometric mean of the factors, not in amplitude.
        val half = LoudnessRamp.factorAt(assumed, quiet, ramp / 2)
        assertEquals((db(assumed) + db(quiet)) / 2, db(half), 0.01)
        assertEquals(sqrt(assumed * quiet), half, 1e-4f)
    }

    @Test
    fun `the widest move it makes is never a step, under half a decibel a tick`() {
        // From the assumed level to a quiet song's own is 13 dB: UNKNOWN_LOUDNESS_DB above the reference.
        assertEquals(13.0, db(quiet) - db(assumed), 0.01)
        var elapsed = 0L
        var last = LoudnessRamp.factorAt(assumed, quiet, 0L)
        var steps = 0
        while (true) {
            elapsed += LoudnessRamp.nextStepMs(elapsed) ?: break
            val now = LoudnessRamp.factorAt(assumed, quiet, elapsed)
            assertTrue("a step of ${db(now) - db(last)} dB at $elapsed ms", db(now) - db(last) < 0.5)
            last = now
            steps++
        }
        assertEquals(quiet, last, 0f)
        assertEquals(ramp / LoudnessRamp.TICK_MS, steps.toLong())
    }

    @Test
    fun `it starts and settles gently, the middle of it moving most`() {
        fun stepDb(at: Long) = db(LoudnessRamp.factorAt(assumed, quiet, at + LoudnessRamp.TICK_MS)) - db(LoudnessRamp.factorAt(assumed, quiet, at))
        val middle = stepDb(ramp / 2 - LoudnessRamp.TICK_MS / 2)
        assertTrue(stepDb(0L) < middle / 10)
        assertTrue(stepDb(ramp - LoudnessRamp.TICK_MS) < middle / 10)
    }

    @Test
    fun `nowhere to go is no ramp, and a factor of 0 cannot break it`() {
        assertEquals(0.5f, LoudnessRamp.factorAt(0.5f, 0.5f, ramp / 2), 0f)
        assertEquals(0.25f, LoudnessRamp.factorAt(0f, 0.5f, ramp / 2), 1e-6f)
        assertEquals(0.25f, LoudnessRamp.factorAt(0.5f, 0f, ramp / 2), 1e-6f)
        assertEquals(LoudnessRamp.TICK_MS, LoudnessRamp.nextStepMs(0L))
        assertEquals(15L, LoudnessRamp.nextStepMs(ramp - 15L))
        assertNull(LoudnessRamp.nextStepMs(ramp))
    }

    @Test
    fun `only a loudness for the song heard playing ramps, never one for a new song`() {
        val heard = LoudnessRamp.HEARD_FROM_MS
        assertFalse(LoudnessRamp.ramps(sameSong = false, playing = true, positionMs = 60_000L))
        assertTrue(LoudnessRamp.ramps(sameSong = true, playing = true, positionMs = heard))
        assertTrue(LoudnessRamp.ramps(sameSong = true, playing = true, positionMs = 60_000L))
        // In its first half second, or with nothing coming out (paused, buffering, a song resumed
        // further in that has not begun to play): at once.
        assertFalse(LoudnessRamp.ramps(sameSong = true, playing = true, positionMs = heard - 1))
        assertFalse(LoudnessRamp.ramps(sameSong = true, playing = false, positionMs = 60_000L))
    }

    /** The service's source without its comments, so a sentence that names a call is not taken for the call. */
    private val service by lazy {
        File("src/main/java/com/dd3boh/outertune/playback/MusicService.kt").readText()
            .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
            .lines().joinToString("\n") { it.substringBefore("//") }
    }

    private fun body(header: String) = service.substringAfter(header).substringBefore("\n    }\n")

    @Test
    fun `a late loudness ramps the song playing, where a lock used to leave it unlevelled`() {
        val observer = service.substringAfter("val level = Normalization.factor(loudness, isLocal, normalizeAudio)").substringBefore("\n            }\n")
        assertTrue(observer, "val sameSong = id != null && id == leveledId && normalizeAudio == leveledWith" in observer)
        assertTrue(observer, "levelTo(level, ramp = LoudnessRamp.ramps(sameSong, exoPlayer.isPlaying, exoPlayer.currentPosition))" in observer)
        // Every value is taken: nothing returns before the level is set, however far into the song.
        assertFalse(observer, "return@collectLatest" in observer)
        val levelTo = body("private fun levelTo(level: Float, ramp: Boolean) {")
        assertTrue(levelTo, "normalizeFactor.value = LoudnessRamp.factorAt(from, level, elapsed)" in levelTo)
        assertTrue(levelTo, "if (Unreleased.AUTOMIX) automix?.levelsChanged(normalizationSettingChanged = false)" in levelTo)
    }

    @Test
    fun `a song starts at its own level, from the loudness kept for it`() {
        // First, before the rest of the handler, which the song is playing through.
        val transition = body("override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {").trimStart()
        assertTrue(transition, transition.startsWith("super.onMediaItemTransition(mediaItem, reason)"))
        assertTrue(transition, transition.substringAfter("super.onMediaItemTransition(mediaItem, reason)").trimStart().startsWith("if (mediaItem != null) levelAtSongStart(mediaItem)"))
        val start = body("private fun levelAtSongStart(mediaItem: MediaItem) {")
        assertTrue(start, "levelTo(Normalization.factor(loudness, isLocal, normalizeAudioOn), ramp = false)" in start)
        assertTrue(start, "applyVolume()" in start)
        // Kept from the stream's answer as the song is resolved ahead, and from the next song's row.
        assertTrue("knownLoudness.remember(mediaId, playbackData.audioConfig?.effectiveLoudnessDb)" in service)
        assertTrue("rememberNextLoudness(player)" in body("override fun onEvents(player: Player, events: Player.Events) {"))
        // And the row's observer goes by it while the row has none yet, then keeps the row's.
        assertTrue("if (id != null) knownLoudness.remember(id, format?.loudnessDb)" in service)
        assertTrue("val loudness = format?.loudnessDb ?: id?.let { knownLoudness[it] }" in service)
    }
}
