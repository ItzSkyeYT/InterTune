/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.utils

import com.dd3boh.outertune.ui.player.SeekTicks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * The screen allowed to slow down while only Living blur or the playing bars move (Unreleased.SLOW_SCREEN, his "yes do all
 * 4" of 21 Dec 2026): when it is asked for, by what, and that nothing asks for it for the whole window. What a phone's
 * screen then does no test can say.
 */
class SlowScreenTest {

    private val root = File("src/main/java/com/dd3boh/outertune")

    private fun code(file: File) = file.readText()
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("""(^|\s)//.*$""", RegexOption.MULTILINE), "$1")

    private fun code(path: String) = code(File(root, path))

    /** The files that call [what], ScreenRate.kt itself aside. */
    private fun callers(what: String) = root.walkTopDown().filter { it.extension == "kt" && it.name != "ScreenRate.kt" }
        .filter { what in code(it) }.map { it.relativeTo(root).path }.toSet()

    /** A look after each of thirty redraws a second for [seconds], [busy] saying what each finds. */
    private fun AloneMoving.looks(seconds: Double, from: Long = 1_000_000_000L, busy: (Int) -> Boolean): List<Boolean> =
        List((seconds * 30).roundToInt()) { n -> look(busy(n), from + n * 33_333_333L) }

    @Test
    fun `slow is asked for once nothing else has moved for a third of a second`() {
        val found = AloneMoving().looks(1.0) { false }
        assertFalse(found.take(9).any { it })
        assertTrue(found.drop(10).all { it })
    }

    @Test
    fun `an animation takes it back within two redraws, and it comes back when it is over`() {
        // Quiet for a second, a title scrolling by for two, quiet again.
        val found = AloneMoving().looks(4.0) { it in 30 until 90 }
        assertTrue(found[29])
        assertFalse("still slow at the third redraw of an animation", found[31])
        assertFalse(found.subList(31, 98).any { it })
        assertTrue(found.drop(101).all { it })
    }

    @Test
    fun `the player's clock, which ticks twice a second, changes nothing`() {
        // A look can fall between a tick and the frame it is drawn on: one at a time, then.
        assertTrue(AloneMoving().looks(5.0) { it % 15 == 7 }.drop(20).all { it })
    }

    @Test
    fun `nothing is known of what moves once the loops have stopped`() {
        val watch = AloneMoving()
        assertTrue(watch.looks(1.0) { false }.last())
        watch.forget()
        assertFalse(watch.look(false, 10_000_000_000L))
    }

    @Test
    fun `it is asked for drawing by drawing, from Android 15 on, and never on Saver`() {
        val rate = code("ui/utils/ScreenRate.kt")
        assertTrue("Unreleased.SLOW_SCREEN && Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM && mode != BatteryMode.SAVER" in rate)
        val asked = rate.substringAfter("fun Modifier.drawnSlowly(): Modifier =").substringBefore("\n\n")
        assertTrue(asked, "if (!ScreenRate.asks(LocalBatteryMode.current)) this" in asked)
        assertTrue(asked, "preferredFrameRate(if (ScreenRate.alone) ScreenRate.SLOW else 0f)" in asked)
        val ticks = rate.substringAfter("fun Modifier.ticksSlowly(): Modifier =").substringBefore("\n\n")
        assertTrue(ticks, "if (ScreenRate.asks(LocalBatteryMode.current)) graphicsLayer().preferredFrameRate(ScreenRate.SLOW) else this" in ticks)
        assertEquals(30f, ScreenRate.SLOW, 0f)
        // Never the window's: that is Saver's alone (apply), and Full and Balanced give the window back to the system.
        assertEquals("only Saver asks for the window", 1, Regex("""requestedFrameRate =""").findAll(rate).count())
        assertFalse("window" in rate.substringAfter("fun asks(").substringBefore("@Composable"))
        for (file in root.walkTopDown().filter { it.extension == "kt" && it.name != "ScreenRate.kt" }) {
            val text = code(file)
            assertFalse(file.name, "requestedFrameRate" in text || "preferredRefreshRate" in text || "preferredFrameRate(" in text)
        }
    }

    @Test
    fun `what moves by itself asks while it is alone, and what ticks with the player's clock always`() {
        assertEquals(setOf("ui/player/LivingBackground.kt", "ui/component/PlayingIndicator.kt"), callers(".drawnSlowly()"))
        // The mini player's line is on every page: with nothing asked, its two ticks a second kept the screen at 60 or more
        // for as long as music played, with or without the bars.
        assertEquals(setOf("ui/player/MiniPlayer.kt", "ui/player/Player.kt"), callers(".ticksSlowly()"))
        // Inside the line's round ends, which are a layer too: the rate goes to the layer that is drawn again, the inmost.
        assertTrue(
            Regex("""Modifier\.clip\(CircleShape\) else Modifier\)\s*\.ticksSlowly\(\)\s*\.align\(Alignment\.BottomCenter\)""")
                .containsMatchIn(code("ui/player/MiniPlayer.kt").substringAfter("LinearProgressIndicator("))
        )
        // The two loops say they run, and look at what else moves as they wake, before they ask for a frame themselves.
        assertEquals(setOf("ui/player/LivingBackground.kt", "ui/component/PlayingIndicator.kt"), callers("ScreenRate.moving {"))
        for (path in listOf("ui/player/LivingBackground.kt", "ui/component/PlayingIndicator.kt")) {
            val loop = code(path).substringAfter("ScreenRate.moving {")
            val sleeps = loop.indexOf("delay(redraws.restMillis(")
            assertTrue(path, sleeps > loop.indexOf("withFrameNanos {"))
            assertTrue(path, loop.indexOf("ScreenRate.look(frameClock, ") > sleeps)
        }
        // Living blur asks from inside the small picture's own layer, the one drawn again at each redraw: asked from outside it, with
        // its layout in between, Compose never heard it (seen in a trace on the emulator, 21 Dec 2026).
        val canvas = code("ui/player/LivingBackground.kt").substringAfter("private fun LivingCanvas(").substringBefore("\n}\n")
        assertTrue(canvas, Regex("""val small = remember\([^)]*\) \{ .*\.drawnSmall\(stretch, alpha\) }""").containsMatchIn(canvas) && "Canvas(small.drawnSlowly()) {" in canvas)
        // And in a composable of its own: what it reads turns as a finger starts to drag, and the picture's whole set-up was
        // composed and laid out again in the middle of it.
        assertEquals(1, Regex("""\.drawnSlowly\(\)""").findAll(code("ui/player/LivingBackground.kt")).count())
        val flag = root.walkTopDown().filter { it.extension == "kt" && it.name != "Unreleased.kt" }
            .filter { Regex("""Unreleased\.SLOW_SCREEN\b""").containsMatchIn(code(it)) }.map { it.name }.toSet()
        assertEquals(setOf("ScreenRate.kt"), flag)
    }

    @Test
    fun `what else moves is asked of the recomposer the window was given, not of one Compose would have made`() {
        // The app gives each window its own (Animations.recomposer), and Compose's way to ask for a window's finds none then:
        // the first build of this never asked for a slower screen at all (21 Dec 2026).
        assertTrue("return remember(view) { Animations.recomposerOf(view) }" in code("ui/utils/ScreenRate.kt"))
        val animations = code("ui/utils/Animations.kt")
        assertTrue("return window.createLifecycleAwareWindowRecomposer(current, activity.lifecycle).also { recomposers[window] = WeakReference(it) }" in animations)
        assertTrue("fun recomposerOf(view: View): Recomposer? = recomposers[view.rootView]?.get()" in animations)
        assertTrue(root.walkTopDown().filter { it.extension == "kt" }.none { "findViewTreeCompositionContext" in code(it) })
    }

    // ---- the seek bar, which ticks beside Living blur ----

    @Test
    fun `the thumb drawn on is on the very pixel it would have been laid out at`() {
        fun laidOut(at: Long, length: Long, track: Int) = (track * (at.toFloat() / length.toFloat()).coerceIn(0f, 1f)).roundToInt()
        val random = Random(4)
        repeat(20_000) {
            val length = random.nextLong(1_000L, 4 * 3_600_000L)
            val track = random.nextInt(200, 3_000)
            val laid = random.nextLong(0, length + 1)
            val live = random.nextLong(0, length + 1_000)
            assertEquals(laidOut(live, length, track).toFloat(), laidOut(laid, length, track) + SeekTicks.shift(laid, live, length, track), 0f)
        }
        // No length yet, or no width: it stays where it is.
        assertEquals(0f, SeekTicks.shift(0L, 5_000L, 0L, 900), 0f)
        assertEquals(0f, SeekTicks.shift(0L, 5_000L, 200_000L, 0), 0f)
    }

    @Test
    fun `it is laid out while it is moved, and from there on by the clock it is not`() {
        val ticks = SeekTicks()
        assertEquals("where it first is", 61_000L, ticks.laid(61_000L, moved = false))
        for (at in 61_500L..90_000L step 500L) assertEquals(61_000L, ticks.laid(at, moved = false))
        assertEquals("under a finger", 120_000L, ticks.laid(120_000L, moved = true))
        assertEquals(120_400L, ticks.laid(120_400L, moved = true))
        assertEquals("let go", 120_400L, ticks.laid(120_900L, moved = false))
    }

    @Test
    fun `the player's bar is laid out where it last was, says where the song is, and is as it was without the flag`() {
        val bar = code("ui/player/Player.kt").substringAfter("private fun SeekBar(").substringBefore("\n}\n")
        assertTrue("val drawnOn = ScreenRate.asks(LocalBatteryMode.current)" in bar)
        assertTrue("val laid = if (drawnOn) ticks.laid(shown, moved = sliderPosition() != null || pressed || dragged) else shown" in bar)
        val slider = bar.substringAfter("    Slider(\n")
        assertTrue(slider, slider.startsWith("        value = laid.toFloat(),\n        valueRange = whole,"))
        assertTrue("TalkBack is told where the song is", "if (drawnOn) Modifier.semantics { progressBarRangeInfo = ProgressBarRangeInfo(shown.toFloat().coerceIn(whole), whole) } else Modifier" in slider)
        // Half the 4 dp thumb goes into the gap where the line is drawn without knowing a thumb.
        assertTrue("thumbTrackGapSize = if (drawnHere) 7.dp else 5.dp," in slider)
        assertTrue("sliderState = if (drawnHere) drawn else sliderState," in slider)
        // Nothing beside the times that would be placed anew as they change.
        assertFalse("Spacer(Modifier.weight(1f))" in bar)
        assertTrue("horizontalArrangement = Arrangement.SpaceBetween," in bar)
    }
}
