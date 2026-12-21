/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.player

import com.dd3boh.outertune.playback.MusicLevels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/**
 * Liquid glass over Living blur drawn anew less often than Living blur (Unreleased.GLASS_RESTS, his "yes do all 4" of 21 Dec
 * 2026): on which of its redraws, and that nothing but Living blur is held back from it. How it looks is his to say.
 */
class LivingGlassTest {

    private val root = File("src/main/java/com/dd3boh/outertune")

    private fun code(path: String) = File(root, path).readText()
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("""(^|\s)//.*$""", RegexOption.MULTILINE), "$1")

    /** When Living blur is redrawn in [seconds] on a screen of [hz]. */
    private fun redraws(hz: Double, seconds: Double): List<Long> {
        val pace = RedrawPace()
        return List((hz * seconds).toInt()) { 1_000_000_000L + Math.round(it * 1e9 / hz) }.filter { pace.due(it) }
    }

    /** The music taking no range anywhere. */
    private val still = FloatArray(MusicLevels.BANDS)

    /** Music at 103 beats a minute: a kick on each beat, a voice that comes and goes, a hat on each half. */
    private fun music(nanos: Long): FloatArray {
        val t = nanos / 1e9
        val beat = 60 / 103.0
        return floatArrayOf(
            exp(-(t % beat) / 0.09).toFloat(),
            (0.35 + 0.3 * sin(t * 1.9)).toFloat(),
            (0.6 * exp(-(t % (beat / 2)) / 0.05)).toFloat(),
            1f,
        )
    }

    /**
     * What the glass is given of thirty seconds of music at [aSecond]: how many redraws a second, and the furthest any range
     * was from where the glass showed it, on any redraw of the picture.
     */
    private fun played(aSecond: Int): Pair<Double, Float> {
        val motion = LivingMotion(LivingField.FLOW_ACROSS, LivingField.FLOW_MOST_ALONG).apply { separate = true }
        val pace = GlassPace { true }
        val now = FloatArray(MusicLevels.BANDS)
        val seen = FloatArray(MusicLevels.BANDS)
        var has = 0
        var furthest = 0f
        for (at in redraws(120.0, 30.0)) {
            motion.moveTo(at, playing = true) { music(it) }
            motion.stir(now)
            if (pace.has(at, aSecond, now)) {
                has++
                now.copyInto(seen)
            }
            for (band in now.indices) furthest = maxOf(furthest, abs(now[band] - seen[band]))
        }
        return has / 30.0 to furthest
    }

    @Test
    fun `a beat is never late in the glass, and it still rests about as often`() {
        for (aSecond in listOf(15, 10)) {
            val (rate, furthest) = played(aSecond)
            println("glass at $aSecond a second: $rate redraws a second with a beat in it, never more than $furthest from the picture")
            assertTrue("at $aSecond a second it was $furthest from the picture", furthest <= GlassPace.LIKE)
            assertTrue("$aSecond a second came to $rate", rate in aSecond - 1.0..aSecond + 5.0)
        }
    }

    @Test
    fun `the glass has every second redraw at fifteen a second, and every third at ten`() {
        for (hz in listOf(60.0, 90.0, 120.0)) {
            val drawn = redraws(hz, 4.0)
            for ((aSecond, every) in listOf(15 to 2, 10 to 3, 30 to 1)) {
                val pace = GlassPace { true }
                val has = drawn.indices.filter { pace.has(drawn[it], aSecond, still) }
                assertEquals("$hz Hz, $aSecond a second", drawn.indices.filter { it % every == 0 }, has)
            }
        }
        // A 144 Hz screen redraws Living blur 28.8 times a second: the glass has half of those, or a third.
        val drawn = redraws(144.0, 4.0)
        assertEquals(drawn.size / 2.0, GlassPace { true }.let { p -> drawn.count { p.has(it, 15, still) } }.toDouble(), 1.0)
        assertEquals(drawn.size / 3.0, GlassPace { true }.let { p -> drawn.count { p.has(it, 10, still) } }.toDouble(), 1.0)
    }

    @Test
    fun `while a sheet moves the glass has every redraw, from the first one`() {
        val drawn = redraws(120.0, 3.0)
        val moving = drawn[31]..drawn[60]
        var now = 0L
        val pace = GlassPace { now !in moving }
        val has = drawn.map { now = it; pace.has(it, 15, still) }
        assertTrue(has.subList(31, 61).all { it })
        // At rest again it goes back to one in two.
        assertEquals(15, has.subList(61, 90).count { it }, 1)
    }

    private fun assertEquals(expected: Int, actual: Int, within: Int) =
        assertTrue("$actual, not $expected", actual in expected - within..expected + within)

    @Test
    fun `the debug app can be started with another rate, and no other build`() {
        assertEquals(10, LivingGlass.trial("10"))
        assertEquals(15, LivingGlass.trial("15"))
        assertEquals("each of its redraws", RedrawPace.MOST_A_SECOND, LivingGlass.trial("off"))
        for (none in listOf(null, "", "0", "31", "often")) assertNull(LivingGlass.trial(none))
        assertTrue("if (Unreleased.GLASS_RESTS) LivingGlass.trial(intent.getStringExtra(LivingGlass.TRIAL))?.let { LivingGlass.aSecond = it }" in code("MainActivity.kt"))
    }

    @Test
    fun `only Living blur is held back, everything else behind the glass is recorded as it was`() {
        val glass = code("ui/player/LivingGlass.kt")
        // The background is recorded by its own drawing, and Living blur alone takes the glass's picture of itself in it.
        assertTrue(Regex("""recording = true\s+try \{\s+drawContent\(\)\s+} finally \{\s+recording = false""").containsMatchIn(glass))
        assertTrue("drawWithContent { if (glass.recording) drawLayer(glass.picture) else drawContent() }" in glass)
        val living = code("ui/player/LivingBackground.kt")
        assertEquals(1, Regex("""\.seenBy\(glass\)""").findAll(living).count())
        // Outside any layer of its own, or it would be asked once and not for the screen and the glass apart.
        assertTrue("val small = remember(stretch, alpha, glass) { Modifier.fillMaxSize().seenBy(glass).drawnSmall(stretch, alpha) }" in living)
        // The glass's picture is the screen's: the same field, stretched, smoothed and faded the same way.
        assertTrue("glass?.run { keep(stretch.value, alpha, field) }" in living)
        for (same in listOf("scaleX = stretch.x", "scaleY = stretch.y", "CompositingStrategy.Offscreen", "alpha = alpha", "BlurEffect(LIVING_SMOOTHING, LIVING_SMOOTHING, TileMode.Clamp)")) {
            assertTrue(same, same in glass && same in living)
        }
    }

    @Test
    fun `the player's glass rests only with both sheets where they stop, and is as it was without the flag`() {
        val player = code("ui/player/Player.kt")
        assertTrue(
            Regex("""val livingGlass = if \(Unreleased\.GLASS_RESTS\) rememberLivingGlass \{\s+state\.isExpanded && \(queueSheetState\.isCollapsed \|\| queueSheetState\.isExpanded \|\| queueSheetState\.isDismissed\)\s+} else null""")
                .containsMatchIn(player)
        )
        assertTrue("val playerBackdrop = if (livingGlass != null) rememberLayerBackdrop(onDraw = livingGlass.record) else rememberLayerBackdrop()" in player)
        assertTrue("glass = livingGlass?.takeIf { liquidGlass && !glassStill && !glassPlain }," in player)
        val readers = root.walkTopDown().filter { it.extension == "kt" && it.name != "Unreleased.kt" }
            .filter { Regex("""Unreleased\.GLASS_RESTS\b""").containsMatchIn(code(it.relativeTo(root).path)) }.map { it.name }.toSet()
        assertEquals(setOf("Player.kt", "MainActivity.kt"), readers)
        assertFalse("GLASS_RESTS" in code("ui/player/LivingGlass.kt"))
    }
}
