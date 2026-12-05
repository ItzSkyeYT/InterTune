/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.recap

import androidx.compose.ui.geometry.Rect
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
        assertTrue(body("internal fun ThanksSlide(").contains("SlideColumn(fitContent = true, fewest = 2) { room ->"))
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
        val z1 = RecapFit.fitFewer(1f, true, 600f, 2f, 0, 0f, grows1).second
        assertTrue("it fits: ${grows1(0, z1)}", grows1(0, z1) <= 600f)
        assertEquals("no more than a hundredth smaller than it needs", 600f / 840f, z1, 600f / 840f * RecapFit.SETTLE_UNDER + 0.0001f)
        // Where it fits at the size worked out, it stays at that size.
        val wraps = { _: Int, at: Float -> if (at < 1f) 780f * at else 800f }
        assertEquals(0.75f, RecapFit.fitFewer(1f, true, 600f, 2f, 0, 0f, wraps).second, 0.0001f)
        // On its side it scrolls, as ever.
        assertEquals(1f, RecapFit.fitFewer(1f, false, 600f, 2f, 0, 0f, grows).second, 0f)
    }

    @Test
    fun `a slide whose parts grow as it is drawn smaller is measured again until it fits, not just once`() {
        // What is sized from the room (a cover a third of its height, a chart, a sun) keeps its px as the slide is drawn
        // smaller: 204 px of 600 here, the rest 500 px for each unit of zoom. Measured at zoom 1 it needs 704 px, so it is drawn
        // at 0.852, where it needs 630; one measure more made it 0.812, still 610 px tall, and at text size 1.0 to 2.0 on a
        // phone 360 dp wide five slides ran a few dp past the screen so (4 Dec 2026).
        val grows = { _: Int, at: Float -> 500f * at + 204f }
        assertTrue("one measure more was not enough", grows(0, 0.8523f * 600f / 630f) > 600f)
        val z = RecapFit.fitFewer(1f, true, 600f, 1f, 0, 0f, grows).second
        assertTrue("it fits: ${grows(0, z)}", grows(0, z) <= 600f)
        assertTrue("no more than a hundredth smaller than it needs: $z", z >= 0.792f * (1f - RecapFit.SETTLE_UNDER))
        // Never below the floor: where even the floor is not enough, it stays there and scrolls.
        assertEquals(RecapFit.LEAST, RecapFit.fitFewer(1f, true, 600f, 1f, 0, 0f) { _, at -> 700f * at + 300f }.second, 0.0001f)
        // A slide a px past its room after rounding is made just smaller, not a hundredth.
        val rounding = { _: Int, at: Float -> if (at < 1f) 800f * at + 1f else 800f }
        val z2 = RecapFit.fitFewer(1f, true, 600f, 1f, 0, 0f, rounding).second
        assertTrue(rounding(0, z2) <= 600f)
        assertTrue("$z2", z2 > 0.75f * (1f - RecapFit.SETTLE_UNDER / 2f))
        assertEquals(4, RecapFit.SETTLE_ROUNDS)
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
        assertTrue(thanks.contains("fontSize = if (room.fewer > 0) fitted(18f, THANKS_MOST) else 18.sp, lineHeight = if (tight) 1.3.em else 1.45.em"))
        assertTrue(thanks.contains("val big = titled(if (room.fewer > 0) RecapType.h1.fontSize else THANKS_TITLE_SIZE)"))
        assertEquals(84f, THANKS_TITLE_SIZE.value)
        assertTrue("drawn at the floor, the words are still at least their usual size", RecapFit.LEAST * THANKS_MOST >= 1f)
        // The see-you line too: French at 2.0 on a phone 360 dp wide lost Watch again and Done under the screen where the first
        // song's title made it four lines (4 Dec 2026).
        assertTrue(thanks.contains("tight -> RecapType.quiet.copy(fontSize = fitted(14.5f, THANKS_MOST), lineHeight = 1.3.em)"))
        assertTrue(thanks.contains("room.fewer > 0 -> RecapType.quiet.copy(fontSize = fitted(14.5f, THANKS_MOST))"))
        assertTrue(thanks.contains("else -> RecapType.quiet"))
    }

    @Test
    fun `where a step is not enough the thank-you page takes a second, its card and lines closer, and nothing smaller`() {
        val thanks = body("internal fun ThanksSlide(")
        assertTrue(thanks.contains("val tight = room.fewer > 1"))
        assertTrue(thanks.contains(".padding(top = if (tight) 16.dp else 22.dp, bottom = if (tight) 8.dp else 14.dp)"))
        assertTrue(thanks.contains(".padding(start = 18.dp, end = 18.dp, top = if (tight) 14.dp else 20.dp, bottom = if (tight) 12.dp else 18.dp)"))
        assertTrue(thanks.contains("modifier = Modifier.padding(top = if (tight) 6.dp else 10.dp).onGloballyPositioned { spots.mel = it.size; place() }"))
        // The buttons keep their 14 dp under the see-you line, the title its gap over the card's shadow.
        assertTrue(thanks.contains("Modifier.padding(top = 14.dp).enter(s, Entrance.UP, 3.8f)"))
        // The gap over the see-you line at its least, as in a tall room.
        val gap = thanks.substringAfter("if (tight) {").substringBefore("Text(")
        assertTrue(gap.contains("Spacer(Modifier.height(8.dp))") && gap.contains("Spacer(Modifier.weight(1f))") && gap.contains("Grow(room)"))
        // The buttons and the title's size stay as they are at the first step.
        assertEquals(2, Regex("""\.height\(46\.dp\)""").findAll(thanks).count())
        assertFalse(thanks.contains("if (tight) RecapType.h"))
    }

    @Test
    fun `the thank-you page's burst and squiggle sit by its card, as the design has them where there is room`() {
        // The 448 dp phone at text size 1.0: 3 px a dp, 3.246 px for one of the design's, drawn at its size.
        val unit = 448f / 414f * 3f
        val card = Rect(72f, 1125f, 1272f, 1920f)
        val inside = ThanksInside(54f, 54f, 30f)
        val mel = ThanksPieces.mel(card, 111f, 87f, inside, rtl = false)
        assertEquals(Rect(126f, 1779f, 237f, 1866f), mel)
        val burst = ThanksPieces.burst(card, mel.top - inside.gap, 2376f, unit, 1f, 12f, rtl = false)
        assertEquals(card.right - 38f * unit, burst.center.x, 0.01f)
        assertEquals(card.bottom + 33f * unit, burst.center.y, 0.01f)
        assertEquals(92f * unit, burst.width, 0.01f)
        val squiggle = ThanksPieces.squiggle(card, mel, burst, 2376f, unit, 1f, 12f, rtl = false)
        assertEquals(card.left + 86f * unit, squiggle.center.x, 0.01f)
        assertEquals(card.bottom + 25f * unit, squiggle.center.y, 0.01f)
        assertEquals(90f * unit, squiggle.width, 0.01f)
        // The burst's box is its outline: a 12-point star reaching half its size from its middle.
        assertEquals(0.5f, PaperShapes.reach(Paper.BURST), 0.001f)
        // Drawn smaller with the slide.
        assertEquals(92f * unit * 0.8f, ThanksPieces.burst(card, mel.top - inside.gap, 2376f, unit, 0.8f, 12f, rtl = false).width, 0.01f)
        // Hung on their spots, as big as their boxes.
        val choreography = File("$dir/RecapChoreography.kt").readText()
        assertTrue(choreography.contains("B to pose(Paper.BURST, s = ThanksPieces.BURST, c = listOf(Lemon), spin = 60f, at = Spot.THANKS_BURST, fit = 1f),"))
        assertTrue(choreography.contains("Q to pose(s = ThanksPieces.SQUIGGLE, r = -8f, c = listOf(Lemon), at = Spot.THANKS_SQUIGGLE, fit = 1f),"))
        assertFalse(choreography.contains("352f, 506f"))
        // Where the card and the see-you line rest, before they come in.
        val thanks = body("internal fun ThanksSlide(")
        assertTrue(thanks.contains(".onGloballyPositioned { spots.card = it.boundsInRoot(); place() }\n                .enter(s, Entrance.FLY, 2f, -1.2f, fy = 300f, fr = 8f)"))
        assertTrue(thanks.contains(".onGloballyPositioned { spots.seeYouTop = it.boundsInRoot().top; place() }\n                .enter(s, Entrance.UP, 3.4f)"))
        assertTrue(thanks.contains("s.stage.anchors.put(s.visit, Spot.THANKS_BURST, burst)"))
        assertTrue(thanks.contains("s.stage.anchors.put(s.visit, Spot.THANKS_SQUIGGLE, ThanksPieces.squiggle(card, mel, burst, spots.seeYouTop, stage.unit, drawn, air, rtl))"))
    }

    @Test
    fun `where the room under the card is short, the burst rises onto its corner and the squiggle goes beside the signature`() {
        // French at 2.0 on a phone 360 dp wide, at its second step: drawn at 0.7, 2.1 px a dp, the see-you line 33.6 px under
        // the card. Placed on the design's 736, the burst covered the see-you line and the squiggle the words' last line.
        val unit = 360f / 414f * 3f
        val card = Rect(86f, 790f, 994f, 1860f)
        val inside = ThanksInside(37.8f, 25.2f, 12.6f)
        val mel = ThanksPieces.mel(card, 114f, 91f, inside, rtl = false)
        val wordsFoot = mel.top - inside.gap
        val seeYou = card.bottom + 33.6f
        val air = 12f
        val burst = ThanksPieces.burst(card, wordsFoot, seeYou, unit, 0.7f, air, rtl = false)
        val driftB = RecapMotion.Rest.drift.getValue(ActorId.B)
        assertTrue("clear of the words: ${burst.top}", burst.top - driftB.ay * unit >= wordsFoot + air - 0.01f)
        assertTrue("clear of the see-you line: ${burst.bottom}", burst.bottom + driftB.ay * unit <= seeYou - air + 0.01f)
        assertTrue("on the card's corner", burst.center.y < card.bottom && burst.bottom > card.bottom)
        assertTrue("smaller than the design, never a speck: ${burst.width}", burst.width < 92f * unit * 0.7f && burst.width >= 92f * unit * 0.7f * ThanksPieces.BURST_LEAST)
        assertEquals(card.right - 38f * unit * 0.7f, burst.center.x, 0.01f)
        val squiggle = ThanksPieces.squiggle(card, mel, burst, seeYou, unit, 0.7f, air, rtl = false)
        val driftQ = RecapMotion.Rest.drift.getValue(ActorId.Q)
        assertEquals("on the signature's line", mel.center.y, squiggle.center.y, 0.01f)
        val reach = ThanksPieces.SQUIGGLE_SIDE * squiggle.width + driftQ.ax * unit
        assertTrue("after the signature", squiggle.center.x - reach >= mel.right + air - 0.01f)
        assertTrue("before the burst", squiggle.center.x + reach <= burst.center.x - burst.width / 2f - driftB.ax * unit - air + 0.01f)
        val half = ThanksPieces.SQUIGGLE_HALF * squiggle.width + driftQ.ay * unit
        assertTrue("clear of the words", squiggle.center.y - half >= wordsFoot)
        assertTrue("clear of the see-you line", squiggle.center.y + half <= seeYou - air)
        // A page that reads from the right: the signature on the right, the burst on the card's left corner.
        val melR = ThanksPieces.mel(card, 114f, 91f, inside, rtl = true)
        assertEquals(card.right - inside.side, melR.right, 0.01f)
        val burstR = ThanksPieces.burst(card, wordsFoot, seeYou, unit, 0.7f, air, rtl = true)
        assertEquals(card.left + 38f * unit * 0.7f, burstR.center.x, 0.01f)
        val squiggleR = ThanksPieces.squiggle(card, melR, burstR, seeYou, unit, 0.7f, air, rtl = true)
        assertTrue(squiggleR.center.x + reach <= melR.left - air + 0.01f)
        assertTrue(squiggleR.center.x - reach >= burstR.center.x + burstR.width / 2f + driftB.ax * unit + air - 0.01f)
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
