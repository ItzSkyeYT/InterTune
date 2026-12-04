/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.recap

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The Recap at large text, as the walk of 4 Dec 2026 found it at text size 2.0 (and 1.3 where said): the thank-you page's
 * last words and buttons under the screen, the hour's and the artists' notes cut at their foot, the countdown's rows cutting
 * the feet off their letters, the streak's months under its squares, and a date broken over two lines at 1.3.
 */
class RecapLargeTextTest {
    private val dir = "src/main/java/com/dd3boh/outertune/ui/screens/recap"
    private val code = File("$dir/RecapSlides.kt").readText()
    private fun body(name: String) = code.substringAfter(name).substringBefore("\n}\n")

    @Test
    fun `a date or a time is one word in a sentence, and keeps its spaces only where a place sets it on lines`() {
        assertEquals("December 3", RecapWords.together("December 3"))
        assertEquals("3 décembre", RecapWords.together("3 décembre"))
        assertEquals("6:00 PM", RecapWords.together("6:00 PM"))
        assertEquals("18:00", RecapWords.together("18:00"))
        assertEquals("6:00 PM", RecapWords.together("6:00 PM"))
        val words = File("$dir/RecapWords.kt").readText()
        assertTrue(words.contains("fun day(epochDay: Long): String = together(dayOnLines(epochDay))"))
        assertTrue(words.contains("fun time(minuteOfDay: Int): String = together(timeOnLines(minuteOfDay))"))
        assertTrue(words.contains("fun hour(hour: Int): String = time(hour * 60)"))
        // The first song's badge sets its time on two lines, the first slide's strip may wrap its day, the card keeps its own.
        val since = body("internal fun SinceSlide(")
        assertTrue(since.contains("if (r.firstYear) w.timeOnLines(r.firstSong.minute) else w.dayShort(r.firstSong.day), s, at = 3.4f"))
        assertTrue(since.contains("strip = if (r.firstYear) w.dayOnLines(r.sinceDay) else r.year.toString()"))
        val cards = File("$dir/RecapCards.kt").readText()
        assertFalse(cards.contains("words.day("))
        assertEquals(2, Regex("""words\.dayOnLines\(recap\.sinceDay\)""").findAll(cards).count())
        // The streak's line, where "3." stood alone at text size 1.3.
        assertTrue(body("internal fun StreakSlide(").contains("stringResource(R.string.recap_streak_line, w.day(streak.firstDay), w.day(streak.lastDay))"))
    }

    @Test
    fun `the slides that ran past their room at large text measure themselves and are drawn smaller to fit`() {
        for (slide in listOf(
            "internal fun SinceSlide(", "internal fun MinutesSlide(", "internal fun HourSlide(", "internal fun StreakSlide(",
            "internal fun ArtistsSlide(", "internal fun CountdownSlide(", "internal fun NumberOneSlide(",
        )) {
            assertTrue(slide, body(slide).contains("SlideColumn(fitContent = true) { room ->"))
        }
        // The moments' slides too: a long title or line at large text ran past them as well.
        val moments = File("$dir/RecapMomentSlides.kt").readText()
        for (slide in listOf("internal fun SeasonsSlide(", "internal fun NightSlide(", "internal fun WeekSlide(", "internal fun CameBackSlide(")) {
            assertTrue(slide, moments.substringAfter(slide).substringBefore("\n}\n").contains("SlideColumn(fitContent = true) { room ->"))
        }
        assertTrue(body("internal fun ThanksSlide(").contains("SlideColumn(fitContent = true, fewest = 1) { room ->"))
        // The number one's confetti keeps each layout's own lines: one remembered outside would be the measured one's.
        assertTrue(body("internal fun NumberOneSlide(").substringAfter("SlideColumn(fitContent = true) { room ->").contains("val foundLines = remember { TextLines() }"))
        // Only the tickets slide ends on a blank gap it may run into.
        assertTrue(body("internal fun SlideColumn(").contains("FittedSlide(zoom, maxWidth, maxHeight, fontScale, fewest, slack, content)"))
        assertTrue(code.contains("internal fun SlideColumn(fitContent: Boolean = false, fewest: Int = 0, slack: Dp = 0.dp,"))
        assertEquals(1, Regex("""slack = RecapFit\.SLACK""").findAll(code).count())
    }

    @Test
    fun `a slide drawn smaller is measured again at that size, and made smaller still where it runs past, never below the floor`() {
        // Drawn smaller, a slide is laid out in a taller room, where what is sized from the room grows (the hour's sun, the
        // countdown's number): 800 px at zoom 1 in a room of 600, but 880 px tall for each px of zoom once drawn at 0.75.
        val grows = { _: Int, at: Float -> if (at < 1f) 880f * at else 800f }
        assertEquals("smaller again, as far as it needs", RecapFit.LEAST, RecapFit.fitFewer(1f, true, 600f, 2f, 0, 0f, grows).second, 0.0001f)
        val grows1 = { _: Int, at: Float -> if (at < 1f) 840f * at else 800f }
        assertEquals(600f / 840f, RecapFit.fitFewer(1f, true, 600f, 2f, 0, 0f, grows1).second, 0.0001f)
        // Where it fits at the size worked out, it stays at that size.
        val wraps = { _: Int, at: Float -> if (at < 1f) 780f * at else 800f }
        assertEquals(0.75f, RecapFit.fitFewer(1f, true, 600f, 2f, 0, 0f, wraps).second, 0.0001f)
        // On its side it scrolls, as ever.
        assertEquals(1f, RecapFit.fitFewer(1f, false, 600f, 2f, 0, 0f, grows).second, 0f)
    }

    @Test
    fun `the hour's sun is measured at its least and drawn as large as the room the words leave it`() {
        val hour = body("internal fun HourSlide(")
        assertTrue(hour.contains("val most = minOf(320.dp, room.width, room.height * 0.42f)"))
        assertTrue(hour.contains("Dial(s, if (room.measuring) least else minOf(most, least + maxOf(0.dp, room.spare)), room.width, Modifier.align(Alignment.CenterHorizontally))"))
        // A smaller sun with large text: the minutes' tag moves left, its right end clear of the hour "18", never off the slide.
        val dial = body("private fun Dial(")
        assertTrue(dial.contains("val clear = (116f * k.value).dp.toPx() - leftHourHalf - 6.dp.toPx() - tag.width"))
        assertTrue(dial.contains("tag.place(maxOf(edge, minOf(design, clear)).roundToInt(), y.roundToPx())"))
        assertTrue(dial.contains("val design = -(37f * k.value).dp.toPx()"))
        assertTrue(code.contains("private val SUN_LEAST = 200.dp"))
        // The room left is what the measure at the size drawn leaves over, in the dp the slide is drawn in.
        val fitted = body("private fun FittedSlide(")
        assertTrue(fitted.contains("measured.spare = ((constraints.maxHeight - need(fewer, drawn)) / drawn).toDp()"))
        assertTrue(fitted.contains("heights.getOrPut(\"\$step@\$at\")"))
    }

    @Test
    fun `the countdown's rows grow with large text, and every step is measured with every song, so its list stays put`() {
        val countdown = body("internal fun CountdownSlide(")
        assertTrue(countdown.contains(".heightIn(min = 32.dp)"))
        assertFalse(countdown.contains(".height(32.dp)"))
        assertTrue(countdown.contains("fontSize = 14.5.sp, lineHeight = 1.25.em, fontWeight = FontWeight.Medium"))
        assertTrue(countdown.contains("Text(w.plays(other.plays), fontSize = 12.5.sp, lineHeight = 1.25.em,"))
        assertTrue(countdown.contains("if (room.measuring) Box { for (k in 0 until r.topSongs.size - 1) Column { CountdownSong(s, k) } }"))
        assertTrue(countdown.contains("else CountdownSong(s, step)"))
        assertTrue(countdown.contains("if (room.measuring) Box { TapFor(3); TapFor(2) } else TapFor(rank)"))
    }

    @Test
    fun `the streak's squares start under the months' names, however tall the text size draws them`() {
        assertEquals("as the design has it", 16.dp, StreakTags.gridTop(14.33.dp))
        assertEquals(19.8.dp.value, StreakTags.gridTop(18.3.dp).value, 0.001f)
        assertEquals(29.6.dp.value, StreakTags.gridTop(28.1.dp).value, 0.001f)
        val calendar = body("private fun Calendar(")
        assertTrue(calendar.contains("StreakTags.gridTop(with(density) { tallest.toDp() })"))
        assertTrue(calendar.contains("Box(Modifier.fillMaxWidth().height(top + gridHeight + 44.dp))"))
        assertTrue(calendar.contains("val pinTop = top + gridHeight + 8.dp"))
        assertFalse(calendar.contains("16.dp + gridHeight"))
    }

    @Test
    fun `at its step the thank-you page sets its title at a heading's size and its words never smaller than usual at the floor`() {
        val thanks = body("internal fun ThanksSlide(")
        assertTrue(thanks.contains("fontSize = if (room.fewer > 0) fitted(18f, THANKS_MOST) else 18.sp, lineHeight = 1.45.em"))
        assertTrue(thanks.contains("RecapType.h1.copy(fontSize = if (room.fewer > 0) RecapType.h1.fontSize else 84.sp,"))
        assertTrue("drawn at the floor, the words are still at least their usual size", RecapFit.LEAST * THANKS_MOST >= 1f)
    }

    @Test
    fun `the thank-you title starts under the play triangle however small the page is drawn`() {
        // Drawn smaller to fit at text size 2.0, the title rose under the triangle the shapes hang high on the left (4 Dec 2026).
        val thanks = body("internal fun ThanksSlide(")
        assertTrue(thanks.contains("(stage.pieceY(Choreography.THANKS_TRI_Y) + Choreography.under(Paper.TRI, Choreography.THANKS_TRI_SIZE, ActorId.C) * stage.unit - stage.top).toDp()"))
        assertTrue(thanks.contains("} - SLIDE_TOP + 8.dp"))
        assertTrue(thanks.contains("Spacer(Modifier.height(maxOf(if (room.tall) 8.dp else 18.dp, clear / drawn)))"))
        assertTrue(thanks.indexOf("clear / drawn") < thanks.indexOf("Words("))
        val choreography = File("$dir/RecapChoreography.kt").readText()
        assertTrue(choreography.contains("C to pose(Paper.TRI, 42f, THANKS_TRI_Y, THANKS_TRI_SIZE, 16f,"))
        assertTrue(body("internal fun SlideColumn(").contains(".padding(top = SLIDE_TOP, bottom = 76.dp)"))
    }
}
