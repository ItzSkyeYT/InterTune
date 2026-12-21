/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.component

import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import com.dd3boh.outertune.ui.player.RedrawPace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.random.Random

/**
 * The bars on the playing song drawn thirty times a second and moving as they did when they were drawn on every frame
 * (his "yes do all 4" of 21 Dec 2026): the same springs and the same steps, looked at less often.
 */
class PlayingBarsTest {

    /** The frames of a screen of [hz] over [seconds]. */
    private fun frames(hz: Double, seconds: Double): LongArray =
        LongArray(Math.round(seconds * hz).toInt() + 1) { 1_000_000_000L + Math.round(it * 1e9 / hz) }

    /** Heights to go to, the same row of them for each who asks. */
    private fun heights(seed: Int): () -> Float = Random(seed).let { r -> { r.nextFloat() * 0.9f + 0.1f } }

    /** The spring Animatable moves a number with, from [from] to [to]: what drew them until now. */
    private fun old(from: Float, to: Float) = TargetBasedAnimation(spring(visibilityThreshold = 0.01f), Float.VectorConverter, from, to, 0f)

    /**
     * One bar as it was until 21 Dec 2026, on each of [frames]: Animatable.animateTo a new height, moved on every frame of the
     * screen from the first one after it was asked, then delay(50), over and over. Its height on each frame, and how many
     * heights it got to.
     */
    private fun asBefore(frames: LongArray, next: () -> Float): Pair<FloatArray, Int> {
        val out = FloatArray(frames.size)
        var height = 0.1f
        var move = old(height, next())
        var setOff = -1L
        var asked = 0L
        var reached = 0
        for ((n, now) in frames.withIndex()) {
            if (setOff < 0 && now >= asked) setOff = now
            if (setOff >= 0) {
                height = move.getValueFromNanos(now - setOff)
                if (now - setOff >= move.durationNanos) {
                    height = move.targetValue
                    reached++
                    asked = now + 50_000_000L
                    setOff = -1
                    move = old(height, next())
                }
            }
            out[n] = height
        }
        return out to reached
    }

    /** The frames of [frames] the bars are drawn on. */
    private fun drawn(frames: LongArray): List<Int> = RedrawPace().let { pace -> frames.indices.filter { pace.due(frames[it]) } }

    @Test
    fun `each bar is where its old spring had it, on the frames it is drawn on`() {
        for (hz in listOf(60.0, 90.0, 120.0, 144.0)) for (seed in 1..40) {
            // On its way to its first height, from the first frame on: after that each has rested as long as its frames had it.
            val way = old(0.1f, heights(seed)()).durationNanos / 1e9
            val times = frames(hz, way)
            val (before, _) = asBefore(times, heights(seed))
            val bars = PlayingBars(1, heights(seed))
            for (n in drawn(times)) {
                bars.moveTo(times[n], playing = true, calm = false)
                assertEquals("$hz Hz, frame $n of ${times.size}", before[n], bars.height(0), 1e-4f)
            }
        }
    }

    @Test
    fun `they go to as many heights in a minute, as far apart, as on every frame of the screen`() {
        for (hz in listOf(60.0, 90.0, 120.0)) {
            val times = frames(hz, 60.0)
            val (before, reached) = asBefore(times, heights(7))
            var asked = 0
            val bars = PlayingBars(1) { asked++; Random.nextFloat() * 0.9f + 0.1f }
            val after = drawn(times).map { bars.moveTo(times[it], playing = true, calm = false); bars.height(0) }
            assertTrue("$hz Hz: $reached heights before, $asked now", asked in (reached * 0.94).toInt()..(reached * 1.06).toInt() + 1)
            // Between a third and two thirds of the way up on the whole, either way, and all the way up and down.
            assertEquals("$hz Hz", before.average(), after.average(), 0.05)
            assertTrue(after.max() > 0.95f && after.min() < 0.15f)
        }
    }

    @Test
    fun `calmer, they take the very steps they took on a clock of their own`() {
        // The steps as PlayingIndicator took them from 0.12.5 on, one every 33 ms whatever the screen did.
        val next = heights(3)
        val heights = floatArrayOf(0.1f, 0.1f, 0.1f)
        val targets = heights.copyOf()
        val left = IntArray(3) { it * 2 }
        val times = frames(120.0, 20.0)
        val bars = PlayingBars(3, heights(3))
        for (n in drawn(times)) {
            for (i in heights.indices) {
                if (left[i] <= 0) {
                    targets[i] = next()
                    left[i] = 7
                }
                left[i]--
                val gap = targets[i] - heights[i]
                if (abs(gap) > 0.004f) heights[i] += gap * 0.5f
            }
            bars.moveTo(times[n], playing = true, calm = true)
            for (i in heights.indices) assertEquals("step at frame $n, bar $i", heights[i], bars.height(i), 0f)
        }
    }

    @Test
    fun `asleep between two redraws they are drawn on the same frames, at the same heights`() {
        for (hz in listOf(60.0, 90.0, 120.0, 165.0)) for (calm in listOf(true, false)) {
            val times = frames(hz, 5.0)
            val awake = PlayingBars(3, heights(5))
            val every = drawn(times).map { n -> awake.moveTo(times[n], playing = true, calm = calm); n to List(3) { awake.height(it) } }
            // The loop as PlayingIndicator has it: a frame, the bars moved on it if it is due, and a sleep until the next is near.
            val pace = RedrawPace()
            val asleep = PlayingBars(3, heights(5))
            val some = ArrayList<Pair<Int, List<Float>>>()
            var asked = 0
            var n = 0
            while (n < times.size) {
                asked++
                if (pace.due(times[n])) {
                    asleep.moveTo(times[n], playing = true, calm = calm)
                    some += n to List(3) { asleep.height(it) }
                }
                val woken = times[n] + 1_000_000L + pace.restMillis(times[n]) * 1_000_000L
                n = times.indexOfFirst { it >= woken }.takeIf { it > n } ?: break
            }
            assertEquals("$hz Hz", every, some)
            assertTrue("$hz Hz: woken $asked times for ${some.size} redraws, of ${times.size} frames", asked <= 2 * some.size)
        }
    }

    @Test
    fun `paused, they come down to rest and then nothing is drawn`() {
        for (calm in listOf(true, false)) {
            val times = frames(60.0, 6.0)
            val bars = PlayingBars(4, heights(9))
            val on = drawn(times)
            for (n in on.take(60)) bars.moveTo(times[n], playing = true, calm = calm)
            assertFalse("music plays", bars.atRest)
            val downAfter = on.drop(60).indexOfFirst { bars.moveTo(times[it], playing = false, calm = calm); bars.atRest }
            assertTrue("down after $downAfter redraws", downAfter in 1..30)
            for (i in 0 until 4) assertEquals(PlayingBars.REST, bars.height(i), PlayingBars.ARRIVED)
            // Played again they are off at once.
            val later = times.last() + 3_000_000_000L
            assertFalse("the first frame only sets them off", bars.atRest && bars.moveTo(later, playing = true, calm = calm) && bars.atRest)
            assertFalse(bars.atRest)
        }
    }

    @Test
    fun `a bar told of another height on its way goes on from where it is, and no clock runs on while they are hidden`() {
        val bars = PlayingBars(1) { 1f }
        var now = 1_000_000_000L
        bars.moveTo(now, playing = true, calm = false)
        repeat(2) { now += 33_333_333L; bars.moveTo(now, playing = true, calm = false) }
        val high = bars.height(0)
        assertTrue("on its way up: $high", high in 0.4f..0.95f)
        // Paused on its way: no leap, it turns round from there.
        bars.moveTo(now + 1_000_000L, playing = false, calm = false)
        assertEquals(high, bars.height(0), 0.05f)
        // Ten seconds under the open player are a tenth of a second at most to the bars.
        val hidden = PlayingBars(1) { 1f }
        hidden.moveTo(1_000_000_000L, playing = true, calm = false)
        hidden.moveTo(11_000_000_000L, playing = true, calm = false)
        assertEquals(old(0.1f, 1f).getValueFromNanos(PlayingBars.MOST_GAP_NANOS), hidden.height(0), 1e-4f)
    }

    @Test
    fun `on Saver they stand as a still picture of music playing`() {
        val bars = PlayingBars(4)
        bars.stand(playing = true)
        assertEquals(listOf(0.55f, 0.95f, 0.7f, 0.55f), List(4) { bars.height(it) })
        bars.stand(playing = false)
        assertEquals(List(4) { PlayingBars.REST }, List(4) { bars.height(it) })
    }

    @Test
    fun `the indicator redraws them on the pace Living blur has, and sleeps on the screen's own clock`() {
        val code = File("src/main/java/com/dd3boh/outertune/ui/component/PlayingIndicator.kt").readText()
            .replace(Regex("""(?m)^\s*//.*$"""), "")
        val loop = code.substringAfter("ScreenRate.moving {").substringBefore("while (!motion.atRest)")
        // Awake on a frame of the screen's, so that it stops with the frames when the app is out of view: the calmer bars'
        // clock went on thirty times a second with the screen off.
        assertTrue(loop, "withFrameNanos { now ->" in loop)
        assertTrue(loop, "if (redraws.due(now) && motion.moveTo(now, isPlaying, calm = way == BatteryUse.Bars.CALM)) frame = now" in loop)
        assertTrue(loop, "delay(redraws.restMillis(at))" in loop.substringAfter("withFrameNanos"))
        assertEquals("no other sleep, and no spring of Compose's own", 1, Regex("""\bdelay\(""").findAll(code).count())
        assertFalse("animateTo(" in code || "Animatable(" in code)
        // One pace for everything that moves by itself.
        assertTrue("import com.dd3boh.outertune.ui.player.redraws" in code)
        val recap = File("src/main/java/com/dd3boh/outertune/ui/screens/recap/RecapYearBlur.kt").readText()
        assertTrue("the Recap's bars and its blur too", "val pace = redraws" in recap)
        // A layer of their own, so that a redraw records the bars and not the card they are on.
        assertTrue("modifier = modifier.graphicsLayer().drawnSlowly()" in code)
    }
}
