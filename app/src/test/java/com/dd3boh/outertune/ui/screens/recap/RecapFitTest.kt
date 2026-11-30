/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.recap

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import com.dd3boh.outertune.recap.DayAmount
import com.dd3boh.outertune.recap.FirstSong
import com.dd3boh.outertune.recap.Recap
import com.dd3boh.outertune.recap.RecapShown
import com.dd3boh.outertune.recap.RecapSongShown
import com.dd3boh.outertune.recap.SongAmount
import com.dd3boh.outertune.recap.TopSong
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Any phone: a slide or the start screen on a phone shorter than the one they are laid out for is
 * drawn smaller to fit, as the design is zoomed on a small phone, but only upright, never below a
 * floor, and never with large text made smaller than usual; and the hour's sun follows its dial
 * whatever size the dial is drawn. Made-up songs only.
 */
class RecapFitTest {
    @Test
    fun `a phone with room enough draws everything at its own size`() {
        assertEquals(1f, RecapFit.zoom(412.dp, 760.dp, RecapFit.ROOM, 1f))
        assertEquals(1f, RecapFit.zoom(448.dp, RecapFit.ROOM, RecapFit.ROOM, 1f))
        assertEquals(1f, RecapFit.zoom(393.dp, 851.dp, RecapFit.START, 1.3f))
    }

    @Test
    fun `a small phone held upright draws a slide and the start screen smaller to fit`() {
        // 360 x 640 dp: about 440 dp between the bars and the song, the whole 640 for the start screen.
        assertEquals(440f / 600f, RecapFit.zoom(360.dp, 440.dp, RecapFit.ROOM, 1f), 1e-4f)
        assertEquals(640f / 736f, RecapFit.zoom(360.dp, 640.dp, RecapFit.START, 1f), 1e-4f)
    }

    @Test
    fun `on its side nothing is made smaller, it scrolls`() {
        assertEquals(1f, RecapFit.zoom(997.dp, 300.dp, RecapFit.ROOM, 1f))
        assertEquals(1f, RecapFit.zoom(997.dp, 448.dp, RecapFit.START, 1.3f))
    }

    @Test
    fun `never below the floor, and large text never below its usual size`() {
        assertEquals(RecapFit.LEAST, RecapFit.zoom(320.dp, 330.dp, RecapFit.ROOM, 1f), 1e-4f)
        assertEquals(1f / 1.3f, RecapFit.zoom(360.dp, 440.dp, RecapFit.ROOM, 1.3f), 1e-4f)
        for (scale in listOf(1f, 1.15f, 1.3f, 1.5f, 2f)) {
            val z = RecapFit.zoom(360.dp, 400.dp, RecapFit.ROOM, scale)
            assertTrue("text at $scale drawn at ${scale * z}", scale * z >= 1f - 1e-4f || z == RecapFit.LEAST)
        }
    }

    @Test
    fun `the year's card is drawn as large as its buttons leave room for, and all of it fits`() {
        // Rooms between the bars and the song: a 360 x 640 phone zoomed to 600, a 393 x 851 one, a tall one.
        val rooms = listOf(312.dp to 600.dp, 345.dp to 640.dp, 364.dp to 697.dp, 400.dp to 850.dp)
        for ((width, height) in rooms) for (copy in listOf(false, true)) {
            val card = RecapFit.cardWidth(width, height, copy)
            val used = RecapFit.CARD_TOP + card * (16f / 9f) + RecapFit.SHARE_GAP + RecapFit.PILL + RecapFit.SAVE_GAP + RecapFit.PILL +
                if (copy) RecapFit.COPY_GAP + RecapFit.COPY else 0.dp
            assertTrue("$width x $height, second choice $copy: $used of $height", used <= height)
            assertTrue("the card is drawn at $card", card >= 200.dp)
        }
        // With room to spare it is 300 dp across, as it always was; short of it, smaller by what the buttons take.
        assertEquals(300.dp, RecapFit.cardWidth(364.dp, 700.dp, false))
        assertEquals(300.dp, RecapFit.cardWidth(400.dp, 850.dp, true))
        assertEquals((640f - 138f) * 9f / 16f, RecapFit.cardWidth(345.dp, 640.dp, false).value, 1e-3f)
        assertEquals((640f - 178f) * 9f / 16f, RecapFit.cardWidth(345.dp, 640.dp, true).value, 1e-3f)
        // And never wider than the room.
        assertEquals(250.dp, RecapFit.cardWidth(250.dp, 850.dp, false))
    }

    @Test
    fun `on its side the year's card is no thumbnail, the slide scrolls instead`() {
        // About 230 dp between the bars and the song: what its buttons left it was 52 dp across.
        assertEquals(200.dp, RecapFit.cardWidth(432.dp, 230.dp, false))
        assertEquals("even with no room at all", 200.dp, RecapFit.cardWidth(432.dp, 120.dp, true))
        assertEquals("never wider than the room", 180.dp, RecapFit.cardWidth(180.dp, 230.dp, true))
    }

    @Test
    fun `words in a place that can't grow with the text size stay inside it`() {
        // The round badge is a picture: its words never grow, and smaller text stays smaller.
        assertEquals(11f, RecapFit.textSize(11f, asked = 11f, most = 1f))
        assertEquals(11f, RecapFit.textSize(11f, asked = 14.3f, most = 1f))
        assertEquals(9.35f, RecapFit.textSize(11f, asked = 9.35f, most = 1f))
        // The song's bar: as large as asked, up to half as large again, in its two lines.
        assertEquals(13.5f, RecapFit.textSize(13.5f, asked = 13.5f, most = RecapFit.BAR_MOST))
        assertEquals(17.55f, RecapFit.textSize(13.5f, asked = 17.55f, most = RecapFit.BAR_MOST))
        assertEquals(20.25f, RecapFit.textSize(13.5f, asked = 27f, most = RecapFit.BAR_MOST))
        assertTrue("two lines in the bar", RecapFit.BAR_LINE * 2 <= RecapFit.BAR)
        // A letter of Roboto is 1.172 times its size high, accents and tails included.
        assertTrue("the largest title in its line", 13.5f * RecapFit.BAR_MOST * 1.172f <= RecapFit.BAR_LINE.value)
        // A line is as high whatever its text's size.
        for (size in listOf(12f, 13.5f, 15.6f, 17.55f, 18f, 20.25f)) {
            assertEquals("text of $size", RecapFit.BAR_LINE.value, RecapFit.lineEm(RecapFit.BAR_LINE.value, size) * size, 1e-4f)
        }
    }

    /** A line of words whose letters reach [half] to each side, [up] above its baseline and [down] below it, with square corners. */
    private fun box(half: Float, up: Float, down: Float, baseline: Float) =
        BadgeFit.Line(floatArrayOf(-half, -up, half, -up, -half, down, half, down), baseline)

    @Test
    fun `a badge's words keep their size while every letter is inside, whatever their box's corners do`() {
        // Two lines of 28 px, letters 21 high, and one line of small words under them, in a circle of 133 px.
        val small = listOf(box(half = 70f, up = 24f, down = 7f, baseline = 45f))
        val fits = listOf(box(50f, 63f, 0f, 66f), box(50f, 63f, 0f, 150f))
        assertEquals(1f, BadgeFit.size(133f, fits, 170f, small, 81f))
        // Round letters: no point of theirs is in the corners of a box that would reach past the ring.
        val round = BadgeFit.Line(floatArrayOf(-75f, -30f, -45f, -63f, 45f, -63f, 75f, -30f, 75f, 0f, -75f, 0f), 66f)
        val square = box(75f, 63f, 0f, 66f)
        assertEquals("round", 1f, BadgeFit.size(133f, listOf(round, fits[1]), 170f, small, 81f))
        assertTrue("square", BadgeFit.size(133f, listOf(square, fits[1]), 170f, small, 81f) < 1f)
        assertEquals("no words at all", 1f, BadgeFit.size(133f, emptyList(), 0f, emptyList(), 0f))
    }

    @Test
    fun `wider words are only as much smaller as they need to be, and stand in the middle with the small ones`() {
        val small = listOf(box(70f, 24f, 7f, 45f))
        val wide = listOf(box(110f, 63f, 0f, 66f), box(50f, 63f, 0f, 150f))
        val k = BadgeFit.size(133f, wide, 170f, small, 81f)
        assertTrue("$k", k < 1f && k > BadgeFit.LEAST)
        // The first line's top corner is the farthest: inside at this size, and not a step larger.
        fun corner(size: Float) = kotlin.math.hypot(110f * size, -(170f * size + 81f) / 2f + (66f - 63f) * size)
        assertTrue("${corner(k)}", corner(k) <= 133f)
        assertTrue("${corner(k + BadgeFit.STEP)}", corner(k + BadgeFit.STEP) > 133f)
        // Never so small that it can't be read.
        assertEquals(BadgeFit.LEAST, BadgeFit.size(133f, listOf(box(900f, 63f, 0f, 66f)), 170f, small, 81f), 1e-3f)
    }

    @Test
    fun `a badge's words are on two lines only where a space is between them`() {
        assertTrue("one line", BadgeFit.betweenWords(emptyList(), "18:01"))
        assertTrue(BadgeFit.betweenWords(listOf(5), "6:01 PM"))
        assertTrue("the space a clock may have, narrow and not to be broken", BadgeFit.betweenWords(listOf(5), "6:01\u202FPM"))
        assertTrue(BadgeFit.betweenWords(listOf(6), "28 de jan."))
        assertFalse("before its last letter", BadgeFit.betweenWords(listOf(4), "1月28日"))
        assertFalse("a place that is none", BadgeFit.betweenWords(listOf(0), "18:01"))
    }

    @Test
    fun `small words that fit at no size don't make the main ones smaller`() {
        val main = listOf(box(60f, 63f, 0f, 66f))
        val far = listOf(box(300f, 24f, 7f, 45f))
        assertEquals(1f, BadgeFit.size(133f, main, 85f, far, 81f))
        // But where smaller main words bring them inside, they do: the small ones stand higher then.
        val low = listOf(box(95f, 24f, 7f, 45f))
        val k = BadgeFit.size(133f, listOf(box(40f, 63f, 0f, 66f), box(40f, 63f, 0f, 150f)), 170f, low, 81f)
        assertTrue("$k", k < 1f)
        assertTrue(kotlin.math.hypot(95f, -(170f * k + 81f) / 2f + 170f * k + 45f + 7f) <= 133f)
    }

    @Test
    fun `the badge and the song's bar take their sizes from there`() {
        val folder = "src/main/java/com/dd3boh/outertune/ui/screens/recap/"
        val badge = File(folder + "RecapSlides.kt").readText().substringAfter("internal fun Badge(").substringBefore("/** A label of ink")
        assertTrue(badge.contains("fittedDp(size, 1f)") && badge.contains("fitted(11f)") && badge.contains("fittedLine(13.dp, 11f)"))
        assertTrue("its letters no further apart in larger text", badge.contains("letterSpacing = spacing.em"))
        assertFalse("a size that grows with the text size", badge.contains(".sp"))
        assertTrue("two lines for a long word or two, inside the circle", badge.contains("maxLines = 2") && badge.contains("widthIn(max = side * BadgeFit.SMALL)"))
        assertTrue("measured, and drawn at the size that fits", badge.contains("BadgeFit.size(") && badge.contains("style = mainStyle(fit)"))
        assertTrue("on the lines it has at its usual size", badge.contains("BadgeFit.broken(layout, main).joinToString(\"\\n\") to fit") && badge.contains("Text(words, style = mainStyle(fit)"))
        assertTrue("broken at a space or not at all", badge.contains("if (BadgeFit.breaksAtSpaces(wrapped, main)) wrapped else") && badge.contains("maxLines = 2, softWrap = false)"))
        val bar = File(folder + "RecapScreen.kt").readText().substringAfter("private fun SongPill(").substringBefore("private fun SoundBars(")
        assertTrue(bar.contains("fitted(13.5f, RecapFit.BAR_MOST)") && bar.contains("fitted(12f, RecapFit.BAR_MOST)"))
        // In em (fittedLine), never 24 dp written in sp: that was 28 dp at 1.5, and the artist ran over the bar's border.
        assertTrue(bar.contains(".height(RecapFit.BAR)"))
        assertTrue(bar.contains("fittedLine(RecapFit.BAR_LINE, 13.5f, RecapFit.BAR_MOST)") && bar.contains("fittedLine(RecapFit.BAR_LINE, 12f, RecapFit.BAR_MOST)"))
        assertFalse(bar.contains("toSp()"))
        val line = File(folder + "RecapSlides.kt").readText().substringAfter("internal fun fittedLine(").substringBefore("@Composable")
        assertTrue(line.contains(".em") && !line.contains("toSp()"))
    }

    private fun top(id: String, plays: Int) = TopSong(id, plays, plays * 180_000L, 100, 0, 3, 120, 2, 2, 120, mapOf(7 to plays))

    @Test
    fun `the hour's sun and its ring are sized from the dial they sit in`() {
        val r = Recap(
            year = 2026, firstYear = true, sinceDay = 100, lastDay = 223,
            firstSong = FirstSong("first", 100, 691), playedMs = 1L, plays = 900, songs = 10, artists = 5,
            msByDay = List(124) { 1L }, biggestDay = DayAmount(120, 1L), mostTime = SongAmount("long", 1L, 37),
            msByHour = List(24) { 1L }, peakHour = 18, peakSong = SongAmount("evening", 1L, 9), lateNights = null,
            streak = null, topSongs = listOf(top("one", 90), top("two", 87)), alsoPlayed = emptyList(), topArtists = emptyList(),
            newArtists = null, auto = null, recognition = null, rooms = null,
        )
        val ids = listOf("first", "long", "evening") + r.topSongs.map { it.songId }
        val shown = RecapShown(r, ids.associateWith { RecapSongShown(it, it.uppercase(), "Someone", null, 200) }, emptyMap())
        val slides = planSlides(shown)
        val stage = RecapStage(slides, still = false, startAt = 1, startStep = 0).apply { resize(1080f, 2340f) }
        val hour = slides.indexOfFirst { it.kind == SlideKind.HOUR } + 1
        stage.go(hour, 0, How.ON)
        // A dial drawn 500 px across, smaller than the design's 320 would be on this screen.
        stage.anchors.put(stage.current.visit, Spot.DIAL, Rect(290f, 900f, 790f, 1400f))
        repeat(3) { stage.frame(16.0, paused = false) }
        assertEquals(500f * 128f / 320f, stage.actors[ActorId.D.ordinal].s.target, 0.5f)
        assertEquals(500f * 300f / 320f, stage.actors[ActorId.R.ordinal].s.target, 0.5f)
        assertEquals(540f, stage.actors[ActorId.D.ordinal].x.target, 0.5f)
        assertEquals(1150f, stage.actors[ActorId.D.ordinal].y.target, 0.5f)
        // A piece not sitting on a part: the design's band of bars on the bars, the rest under them.
        stage.top = 120f
        stage.chrome = 170f
        val minutes = slides.indexOfFirst { it.kind == SlideKind.MINUTES } + 1
        stage.go(minutes, 0, How.ON)
        repeat(6) { stage.frame(16.0, paused = false) }
        assertEquals(120f + 170f + (248f - 48f) / (736f - 48f) * (2340f - 120f - 170f), stage.actors[ActorId.B.ordinal].y.target, 0.5f)
        assertEquals(380f / 414f * 1080f, stage.actors[ActorId.B.ordinal].x.target, 0.5f)
        assertEquals(120f + 85f, stage.pieceY(24f), 0.5f)
        // On a short screen, a piece the design puts under its bars stays under the bars here.
        stage.resize(2340f, 1080f)
        for (y in listOf(74f, 88f, 90f, 98f)) assertTrue("$y", stage.pieceY(y) > 120f + 170f)
        // The start screen's pieces go by the whole height, as its words do.
        stage.go(0, 0, How.INSTANT)
        assertEquals(116f / 736f * 1080f, stage.pieceY(116f), 0.5f)
    }
}
