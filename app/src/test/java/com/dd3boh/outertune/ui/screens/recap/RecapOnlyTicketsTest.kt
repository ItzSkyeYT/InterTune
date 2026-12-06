/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.recap

import com.dd3boh.outertune.recap.AutoFinds
import com.dd3boh.outertune.recap.DayAmount
import com.dd3boh.outertune.recap.FirstSong
import com.dd3boh.outertune.recap.FromRow
import com.dd3boh.outertune.recap.HeardSong
import com.dd3boh.outertune.recap.Recap
import com.dd3boh.outertune.recap.RecapShown
import com.dd3boh.outertune.recap.RecapSongShown
import com.dd3boh.outertune.recap.Recognitions
import com.dd3boh.outertune.recap.Rooms
import com.dd3boh.outertune.recap.SongAmount
import com.dd3boh.outertune.recap.TopSong
import com.dd3boh.outertune.recap.WhereFrom
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

/**
 * Only on InterTune, his pick of 3 Dec 2026 ("Tickets"): each song named by ear a paper ticket stub under a heading that
 * counts them, and the year's other things only InterTune does a line each under them. Tester Ti-Die's year had a paper
 * flower and one line for 12 s ("that's all on that screen?? it feels useless"). Which parts a year gets, by its shape:
 * thin, full, Auto's find alone, rooms alone. Made-up songs only.
 */
class RecapOnlyTicketsTest {
    private fun day(month: Int, d: Int) = LocalDate.of(2026, month, d).toEpochDay()
    private val nov12 = day(11, 12)

    private val find = AutoFinds(null, 31, 9, 4, List(31) { 0 }, SongAmount("warp", 1L, 23), day(3, 2))

    /** Ti-Die's two songs, named on one evening and matched to no YouTube song. */
    private val tiDie = Recognitions(
        2, nov12, nov12, emptyList(),
        listOf(HeardSong("Big Apple", "drug bug", nov12, null, 2), HeardSong("Nothing’s Gonna Hurt You Baby", "Cigarettes After Sex", nov12, null, 1)),
    )

    /** Fourteen from 3 May to 28 November, the latest three each with its place. */
    private val fourteen = Recognitions(
        14, day(5, 3), day(11, 28), listOf("free", "five"),
        listOf(
            HeardSong("Freestyler", "Bomfunk MC's", day(11, 28), "free", 14),
            HeardSong("Five More Hours", "Deorro, Chris Brown", day(10, 9), "five", 13),
            HeardSong("Dreiton", "Daniel Rosenfeld", day(9, 14), null, 12),
        ),
    )

    private fun recap(
        auto: AutoFinds? = null,
        recognition: Recognitions? = null,
        rooms: Rooms? = null,
        localPlays: Int? = null,
        widgetPlays: Int? = null,
        whereFrom: WhereFrom? = null,
    ) = Recap(
        year = 2026, firstYear = false, sinceDay = day(1, 1), lastDay = day(12, 2),
        firstSong = FirstSong("first", day(1, 1), 600), playedMs = 1L, plays = 900, songs = 10, artists = 5,
        msByDay = List(336) { 1L }, biggestDay = DayAmount(day(6, 1), 1L), mostTime = null,
        msByHour = List(24) { 1L }, peakHour = 18, peakSong = SongAmount("evening", 1L, 9), lateNights = null,
        streak = null, topSongs = listOf(TopSong("one", 90, 1L, day(1, 2), 0, 3, day(6, 1), 2, 2, day(6, 1), mapOf(6 to 90))),
        alsoPlayed = emptyList(), topArtists = emptyList(), newArtists = null,
        auto = auto, recognition = recognition, rooms = rooms, whereFrom = whereFrom, localPlays = localPlays, widgetPlays = widgetPlays,
    )

    private fun shown(r: Recap, songs: Map<String, RecapSongShown> = emptyMap()) = RecapShown(r, songs, emptyMap())

    @Test
    fun `Ti-Die's thin year, his two songs as big tickets, the latest first, and his own files on the one line under them`() {
        val plan = onlyPlan(shown(recap(recognition = tiDie, localPlays = 40)))!!
        assertEquals(OnlyTop.TICKETS, plan.top)
        assertEquals(
            listOf(Ticket(2, "Big Apple", "drug bug", nov12), Ticket(1, "Nothing’s Gonna Hurt You Baby", "Cigarettes After Sex", nov12)),
            plan.tickets,
        )
        assertEquals(listOf(OnlyLine.OWN_FILES), plan.lines)
        assertTrue("two tickets and a line stand big", plan.big)
    }

    @Test
    fun `a full year, the latest three as smaller tickets, then Auto's find, the rooms, the files and the widget`() {
        val plan = onlyPlan(shown(recap(auto = find, recognition = fourteen, rooms = Rooms(3, 5), localPlays = 312, widgetPlays = 18)))!!
        assertEquals(OnlyTop.TICKETS, plan.top)
        assertEquals(listOf(14, 13, 12), plan.tickets.map { it.number })
        assertEquals(listOf("Freestyler", "Five More Hours", "Dreiton"), plan.tickets.map { it.title })
        assertEquals(listOf(OnlyLine.AUTO, OnlyLine.ROOMS, OnlyLine.OWN_FILES, OnlyLine.WIDGET), plan.lines)
        assertFalse(plan.big)
    }

    @Test
    fun `two tickets stand big only with two lines or fewer under them, and three never do`() {
        val two = recap(recognition = tiDie, localPlays = 40, widgetPlays = 3)
        assertTrue(onlyPlan(shown(two))!!.big)
        assertFalse(onlyPlan(shown(two.copy(auto = find)))!!.big)
        assertFalse(onlyPlan(shown(recap(recognition = fourteen)))!!.big)
    }

    @Test
    fun `a year with an Auto find and nothing named by ear keeps Auto's find at the top, the new lines under it`() {
        val plan = onlyPlan(shown(recap(auto = find, localPlays = 312, widgetPlays = 18)))!!
        assertEquals(OnlyTop.AUTO, plan.top)
        assertEquals(emptyList<Ticket>(), plan.tickets)
        // Its find leads, so it has no line of its own.
        assertEquals(listOf(OnlyLine.OWN_FILES, OnlyLine.WIDGET), plan.lines)
        assertEquals(listOf(OnlyLine.ROOMS), onlyPlan(shown(recap(auto = find, rooms = Rooms(1, 1))))!!.lines)
    }

    @Test
    fun `a year of rooms alone has the huddle at the top, the rooms' line and the others under it`() {
        val plan = onlyPlan(shown(recap(rooms = Rooms(3, 5), widgetPlays = 2)))!!
        assertEquals(OnlyTop.ROOMS, plan.top)
        assertEquals(listOf(OnlyLine.ROOMS, OnlyLine.WIDGET), plan.lines)
    }

    @Test
    fun `own files and the widget only join a slide that is there, alone they make none, and where-from takes its place`() {
        val f = WhereFrom(null, listOf(FromRow(WhereFrom.Source.LIBRARY, 30, "one", 9), FromRow(WhereFrom.Source.SEARCH, 10, "first", 2)))
        val r = recap(localPlays = 312, widgetPlays = 18, whereFrom = f)
        assertNull(onlyPlan(shown(r)))
        val kinds = planSlides(shown(r)).map { it.kind }
        assertTrue(SlideKind.WHERE_FROM in kinds)
        assertFalse(SlideKind.ONLY_HERE in kinds)
    }

    @Test
    fun `the slide carries its plan, which its shapes go by`() {
        val s = shown(recap(recognition = tiDie, localPlays = 40))
        assertEquals(onlyPlan(s), planSlides(s).single { it.kind == SlideKind.ONLY_HERE }.only)
        assertTrue(planSlides(s).filter { it.kind != SlideKind.ONLY_HERE }.all { it.only == null })
    }

    @Test
    fun `where the history was cleared a ticket has the song's own names, and one with no title at all is left out`() {
        val cleared = Recognitions(
            3, day(10, 2), day(10, 9), listOf("r3", "r2"),
            listOf(HeardSong("", "", day(10, 9), "r3", 3), HeardSong("", "", day(10, 5), "r2", 2), HeardSong("", "", day(10, 2), "gone", 1)),
        )
        val songs = mapOf(
            "r3" to RecapSongShown("r3", "Latch", "Disclosure, Sam Smith", null, 240),
            "r2" to RecapSongShown("r2", "", "Nobody", null, 200),
        )
        val plan = onlyPlan(shown(recap(recognition = cleared), songs))!!
        assertEquals(listOf(Ticket(3, "Latch", "Disclosure, Sam Smith", day(10, 9))), plan.tickets)
    }

    @Test
    fun `the tickets' shapes have a place or a way out each, and with many lines the flower goes up out of their way`() {
        for (lines in listOf(emptyList(), listOf(OnlyLine.OWN_FILES), listOf(OnlyLine.AUTO, OnlyLine.WIDGET), OnlyLine.entries.toList())) {
            val sets = Choreography.of(SlideKind.ONLY_HERE, 0, OnlyPlan(OnlyTop.TICKETS, emptyList(), lines))
            assertEquals(1, sets.size)
            assertEquals(ActorId.entries.toSet(), sets.single().set.keys)
            for ((id, pose) in sets.single().set) if (!pose.hide) {
                if (id.kind == ActorKind.SHAPE) assertTrue("$lines $id has colours", pose.c.isNotEmpty())
                assertFalse("$lines $id has a size", pose.s.isNaN())
                assertTrue("$lines $id has a place", pose.at != null || (!pose.x.isNaN() && !pose.y.isNaN()))
                if (pose.spin > 0f) assertTrue(pose.spin >= RecapMotion.Rest.SLOWEST_TURN_S)
            }
        }
        val flower = { lines: List<OnlyLine> -> Choreography.of(SlideKind.ONLY_HERE, 0, OnlyPlan(OnlyTop.TICKETS, emptyList(), lines)).single().set.getValue(ActorId.A) }
        // One line: on the right beside it, as the mock's thin year, where the slide measures it clear of the line's words.
        // More: up by the first ticket's end, hung under the heading, clear of its words.
        assertEquals(Spot.TICKETS_FLOWER, flower(listOf(OnlyLine.OWN_FILES)).at)
        assertEquals(TicketsFlower.X, flower(listOf(OnlyLine.OWN_FILES)).x)
        assertEquals(Spot.UNDER_HEADING, flower(listOf(OnlyLine.AUTO, OnlyLine.OWN_FILES)).at)
        // The burst and the triangle hang under the heading, across where the mock has them, each by its own reach and drift.
        for (few in listOf(true, false)) {
            val set = Choreography.of(SlideKind.ONLY_HERE, 0, OnlyPlan(OnlyTop.TICKETS, emptyList(), if (few) emptyList() else OnlyLine.entries.toList())).single().set
            val burst = set.getValue(ActorId.B)
            assertEquals(Spot.UNDER_HEADING, burst.at)
            assertEquals(if (few) 372f else 380f, burst.x)
            assertEquals(Choreography.ticketBurst(few), burst.s)
            assertEquals(Choreography.under(Paper.BURST, burst.s, ActorId.B), burst.dy)
            val tri = set.getValue(ActorId.C)
            assertEquals(Spot.UNDER_HEADING, tri.at)
            assertEquals(Choreography.under(Paper.TRI, tri.s, ActorId.C), tri.dy)
        }
        // Auto's and the rooms' years keep the flower on what leads them.
        assertEquals(Spot.FOUND, Choreography.of(SlideKind.ONLY_HERE, 0, OnlyPlan(OnlyTop.AUTO, emptyList(), OnlyLine.entries.toList())).single().set.getValue(ActorId.A).at)
    }

    private val code = File("src/main/java/com/dd3boh/outertune/ui/screens/recap/RecapSlides.kt").readText()
    private fun body(name: String) = code.substringAfter(name).substringBefore("\n}\n")

    @Test
    fun `a ticket is cut out of its paper at the stub, and casts a shadow it draws itself, never Android's`() {
        // Its outline has two bites, so it is concave: a concave shadow from Android froze the Recap (#319).
        val outline = body("internal fun ticketOutline(")
        assertTrue(outline.contains("PathOperation.Difference"))
        val stub = body("private fun TicketStub(")
        assertFalse(stub.contains(".shadow("))
        assertTrue(stub.contains("ticketShadow(outline)"))
        assertTrue("its paper's grain", stub.contains("drawPath(outline, grain)"))
        assertTrue("the dashed perforation", stub.contains("PathEffect.dashPathEffect"))
        // The stub sits at the start of a right-to-left line, and its bites with it.
        assertTrue(stub.contains("val stubX = if (rtl) stub.toPx() else size.width - stub.toPx()"))
        // Flown in and thrown off with the slide, read as one: its place, title, artist and day.
        assertTrue(stub.contains("Entrance.FLY") && stub.contains("toss = Toss("))
        assertTrue(stub.contains("clearAndSetSemantics { contentDescription = said }"))
    }

    @Test
    fun `a ticket's words stand clear of the ticket laid over its foot`() {
        // On the emulator the first ticket's month ran under the second ticket (3 Dec 2026): the words now stand in the middle
        // of what can be seen, and the stub's day and month on baselines of their own, as close together as the mock has them.
        val pile = body("private fun Tickets(")
        assertTrue(pile.contains("covered = if (i < tickets.lastIndex) lap else 0.dp"))
        assertTrue(pile.contains("Modifier.overlapAbove(lap)"))
        val stub = body("private fun TicketStub(")
        assertTrue(stub.contains(".padding(bottom = covered)"))
        assertEquals(2, Regex("""\.baselineAt\(""").findAll(stub).count())
    }

    @Test
    fun `the burst and the triangle hang under the heading's measured foot, their highest points 12 dp clear of its letters`() {
        // Beside the heading's last line, as the mock had it, "reconnus à l'oreille" ran into the burst in French, and at text
        // size 2.0 the triangle stood 4 dp under "named" (3 Dec 2026).
        val s = shown(recap(recognition = tiDie, localPlays = 40))
        val slides = planSlides(s)
        val stage = RecapStage(slides, false, 0, 0).apply { resize(1080f, 2340f) }
        stage.go(slides.indexOfFirst { it.kind == SlideKind.ONLY_HERE } + 1, 0, How.INSTANT)
        val foot = 600f
        val air = 36f
        // The slide's marks: a box of a pixel 12 dp under the heading's foot, as TicketsHeading puts it, and the flower's.
        stage.anchors.put(stage.current.visit, Spot.UNDER_HEADING, Rect(1079f, foot + air - 0.5f, 1080f, foot + air + 0.5f))
        stage.anchors.put(stage.current.visit, Spot.TICKETS_FLOWER, Rect(1068f, 1900f, 1069f, 1901f))
        repeat(8) { stage.frame(16.0, false) }
        for ((id, x) in listOf(ActorId.B to 372f, ActorId.C to 24f)) {
            val p = stage.actors[id.ordinal].last!!
            assertEquals("$id across, where the mock has it", x / 414f * 1080f, p.x, 0.5f)
            // Its highest point at the top of its drift at rest, whatever its turn: the air from there to the heading's foot.
            val paper = if (id == ActorId.B) Paper.BURST else Paper.TRI
            val highest = p.y - PaperShapes.reach(paper) * p.s - RecapMotion.Rest.drift.getValue(id).ay * stage.unit
            assertEquals("$id", foot + air, highest, 0.5f)
        }
        // The slide marks the spot under the foot of the whole heading, from day to day included, as laid out.
        val heading = body("private fun TicketsHeading(")
        assertTrue(heading.contains("s.stage.anchors.put(s.visit, Spot.UNDER_HEADING, Rect(b.right - 1f, b.bottom + air - 0.5f, b.right, b.bottom + air + 0.5f))"))
        assertTrue(heading.contains("val air = SHAPE_AIR.value * LocalContext.current.resources.displayMetrics.density"))
        val measured = heading.substringAfter("Spot.UNDER_HEADING")
        assertTrue(measured.contains("Words(after") && measured.contains("recap_by_ear_from_to"))
        assertEquals(12.dp, SHAPE_AIR)
    }

    @Test
    fun `the flower beside the one line stays where the mock has it, and goes under the line where its words would reach it`() {
        // In px: the flower at x 1000, y 1800, reaching 150, drifting 20 across and 15 down; 36 of air; the line from 1700 to 1780.
        fun y(wordsRight: Float, top: Float = 1700f, bottom: Float = 1780f) = Choreography.clearOf(1000f, 1800f, 150f, 20f, 15f, 36f, top, bottom, wordsRight)
        assertEquals("the words end well before it", 1800f, y(700f), 0f)
        assertEquals("they end just clear of it", 1800f, y(793f), 0f)
        assertEquals("they reach within 36 of its drift", 1780f + 36f + 150f + 15f, y(800f), 0f)
        assertEquals("long words, but far above it", 1800f, y(1300f, top = 1300f, bottom = 1500f), 0f)
        // The slide measures the lines' words and marks the spot with it; the bold words take two lines rather than be cut.
        val slide = body("internal fun OnlySlide(")
        assertTrue(slide.contains("markTicketsFlower(c.boundsInRoot(), words.widest, s, laid, real)"))
        val words = body("private fun RowScope.LineWords(")
        assertTrue(words.contains("maxLines = 2, overflow = TextOverflow.Ellipsis, onTextLayout = heard"))
        assertEquals("both its texts take two lines rather than be cut", 2, Regex("maxLines = 2").findAll(words).count())
        assertEquals(2, Regex("onTextLayout = heard").findAll(words).count())
    }

    @Test
    fun `a ticket's title and artist are set smaller to fit their lines before they are ever cut`() {
        // On a phone 360 dp wide "Nothing's Gonna Hurt You Baby" was cut to "Nothing's / Gonna Hurt …" (3 Dec 2026).
        // And at text size 2.0, "Cigarettes After Sex" to "Cigarettes A…".
        val stub = body("private fun TicketStub(")
        assertTrue(stub.contains("t.title, RecapType.h2.copy(lineHeight = 0.98.em), RecapInk.Ink, size = if (big) 34f else 27f, most = 1.2f,"))
        assertTrue(stub.contains("least = if (big) 24f / 34f else 20f / 27f, lines = if (big) 2 else 1,"))
        assertTrue(stub.contains("t.artist, TextStyle(lineHeight = 1.25.em), RecapInk.Ink.copy(alpha = 0.74f), size = if (big) 16f else 15f, most = 2f,"))
        val fit = body("private fun FitText(")
        assertTrue(fit.contains(".lineCount > lines) dp -= 0.5f"))
        assertTrue(fit.contains("maxLines = lines, overflow = TextOverflow.Ellipsis"))
    }

    @Test
    fun `the heading never leaves a word alone on a line, whatever the text size`() {
        // At text size 2.0 the full year's heading broke as "[14 songs] named by / ear" (3 Dec 2026). Big, the strip stands
        // alone; smaller, it shares its line only where the strip and the words are measured to fit across.
        val heading = body("private fun TicketsHeading(")
        assertTrue(heading.contains("if (across <= room) {"))
        // Measured word by word, as Words lays them out: as one string, the words' own spaces were narrower than Words'
        // gap at text size 1.3, and the French broke as "[14 titres] reconnus à / l'oreille" (3 Dec 2026).
        assertTrue(heading.contains("measurer.measure(strip, RecapType.h2, softWrap = false).size.width + 2 * 6.dp.roundToPx() +"))
        assertTrue(heading.contains("wordGap(RecapType.h2).roundToPx() + wordsAcross(words, RecapType.h2, measurer, density)"))
        assertFalse(heading.contains("measurer.measure(after,"))
        // The gap is the one Words leaves between its words (one function for both), rounded as FlowRow rounds it; the
        // strip's padding is Strip's.
        assertTrue(code.contains("val gap = with(LocalDensity.current) { wordGap(style) }"))
        // A quarter of the type as drawn: from its size in sp, Android 14's larger text made it about twice as wide at text
        // size 2.0 while the type grew about 1.2 times ("named  by  ear", 3 Dec 2026). The Thanks slide measures with it.
        assertTrue(code.contains("internal fun Density.wordGap(style: TextStyle): Dp = (style.fontSize.toPx() * 0.24f).toDp()"))
        assertTrue(code.contains("val gap = with(density) { wordGap(big).toPx() }"))
        assertTrue(body("internal fun wordsAcross(").contains(
            "words.sumOf { measurer.measure(it, style, softWrap = false).size.width } + wordGap(style).roundToPx() * (words.size - 1).coerceAtLeast(0)"
        ))
        assertTrue(code.contains(".padding(horizontal = 6.dp, vertical = 1.dp)"))
        // Under the strip, big (the thin year) or not, the words keep to one line, a little smaller where they would wrap:
        // the thin year's French broke as "reconnus à / l'oreille" at text size 2.0, and on a phone 360 dp wide at every
        // size (his answer of 3 Dec 2026: "yes, like Thanks").
        assertTrue(heading.contains("OneLineWords(after, s, at = 1.5f, style = RecapType.h1)"))
        assertTrue(heading.contains("OneLineWords(after, s, at = 1.5f, style = RecapType.h2)"))
        assertFalse(Regex("(?<![A-Za-z])Words\\(after,").containsMatchIn(heading))
        val oneLine = body("private fun OneLineWords(")
        assertTrue(oneLine.contains("oneLine(style, room) { wordsAcross(words, it, measurer, density) }"))
        assertTrue(oneLine.contains("Words(text, s, at = at, style = fitted, colour = s.paper.ink)"))
    }

    @Test
    fun `a heading's words are set just small enough to keep to one line, never below the floor`() {
        val style = TextStyle(fontSize = 46.sp)
        // As Android 14 draws large text: a part of the width does not shrink with the size, so k times smaller is wider
        // than k times as wide.
        val across = { s: TextStyle -> (s.fontSize.value * 8f + 120f).toInt() }
        assertSame("it fits: as it is", style, oneLine(style, 600, across = across))
        val fitted = oneLine(style, 400, across = across)
        assertTrue("on one line: ${across(fitted)}", across(fitted) <= 400)
        assertTrue("only as much smaller as it needs: ${across(fitted)}", across(fitted) > 380)
        assertEquals("never below the floor", 46f * 0.6f, oneLine(style, 100, across = across).fontSize.value, 0.001f)
    }

    @Test
    fun `three tickets that don't fit even at the floor become the two newest, and the floor stays`() {
        // His answer of 3 Dec 2026, "one ticket fewer": French at text size 2.0 on a phone 360 dp wide ran half a line under
        // the song's bar. At zoom 1: 1000 px with three tickets, 820 with two, in a room of 650 (the floor gives 700).
        val need = { fewer: Int, at: Float -> (if (fewer == 0) 1000f else 820f) * at }
        val (fewer, zoom) = RecapFit.fitFewer(1f, true, 650f, 1f, 1, 0f, need)
        assertEquals(1, fewer)
        assertEquals("two, drawn just small enough", 650f / 820f, zoom, 0.0001f)
        assertEquals("three that fit at the floor stay three", 0 to 0.75f, RecapFit.fitFewer(1f, true, 750f, 1f, 1, 0f, need))
        assertEquals("never more steps than the slide allows", 0, RecapFit.fitFewer(1f, true, 650f, 1f, 0, 0f, need).first)
        assertEquals("on its side it scrolls with all three", 0 to 1f, RecapFit.fitFewer(1f, false, 650f, 1f, 1, 0f, need))
        assertEquals("two that still don't fit stay at the floor and scroll", 1 to RecapFit.LEAST, RecapFit.fitFewer(1f, true, 400f, 1f, 1, 0f, need))
        // Drawn smaller, the slide is wider in its own dp and wraps less: three tickets that fit once measured at the floor
        // stay three, though measured at zoom 1 they seemed not to.
        val wraps = { fewer: Int, at: Float -> if (fewer == 0) (if (at < 1f) 640f else 1000f) else 820f * at }
        assertEquals(0 to RecapFit.LEAST, RecapFit.fitFewer(1f, true, 650f, 1f, 1, 0f, wraps))
        // Running past the room only by the slide's last gap cuts nothing seen: three stay (English at 2.0 on a 360 dp phone,
        // 3 Dec 2026, 5 px past at the floor, where the gap is 8 dp). A step further past, one goes.
        val past = { fewer: Int, at: Float -> if (fewer == 0) (if (at < 1f) 655f else 1000f) else 820f * at }
        assertEquals(0 to RecapFit.LEAST, RecapFit.fitFewer(1f, true, 650f, 1f, 1, 8f, past))
        assertEquals(1, RecapFit.fitFewer(1f, true, 650f, 1f, 1, 0f, past).first)
        assertTrue(code.contains("val SLACK = 8.dp"))
        assertTrue(body("internal fun ColumnScope.Grow(").contains("Spacer(Modifier.height(if (room.tall) 8.dp else 18.dp))"))
        // The slide: one step fewer where it has three tickets, the two newest (latest first), numbered as they were.
        val only = body("internal fun OnlySlide(")
        assertTrue(only.contains("SlideColumn(fitContent = true, fewest = if (plan.tickets.size > 2) 1 else 0, slack = RecapFit.SLACK) { room ->"))
        assertTrue(only.contains("Tickets(if (room.fewer > 0) plan.tickets.take(2) else plan.tickets, plan.big, s)"))
        val fitted = body("private fun FittedSlide(")
        assertTrue(fitted.contains("RecapFit.fitFewer(zoom, maxWidth < maxHeight, constraints.maxHeight.toFloat(), fontScale, fewest, slack.toPx(), need)"))
        assertTrue(fitted.contains("subcompose(\"need\$step@\$at\") { SlideBody(at, maxWidth, maxHeight, fontScale, measuring = true, step, 0.dp, content) }"))
        assertTrue(fitted.contains("SlideBody(measured.zoom, maxWidth, maxHeight, fontScale, measuring = false, measured.fewer, measured.spare, content)"))
        assertTrue(body("private fun SlideBody(").contains("SlideRoom(minOf(width, 480.dp) - 48.dp, height, 540.dp * maxOf(1f, fontScale), fewer, measuring, spare)"))
    }

    @Test
    fun `the slide measures itself and is drawn just small enough to fit, never below the floor, never on its side`() {
        // On a phone 360 dp wide a full year's last line was cut by the screen's edge (3 Dec 2026).
        assertEquals("it fits: as it was", 0.98f, RecapFit.fit(0.98f, true, 1770f, 1700f, 1f), 0f)
        assertEquals("30 dp too tall: that much smaller", 0.98f * 1770f / 1860f, RecapFit.fit(0.98f, true, 1770f, 1860f, 1f), 0.0001f)
        assertEquals("never below the floor", RecapFit.LEAST, RecapFit.fit(1f, true, 1000f, 5000f, 1f), 0f)
        assertEquals("large text never below its usual size", 1f / 1.3f, RecapFit.fit(1f, true, 1000f, 5000f, 1.3f), 0.0001f)
        assertEquals("on its side it scrolls", 1f, RecapFit.fit(1f, false, 1000f, 5000f, 1f), 0f)
        assertTrue(body("internal fun OnlySlide(").contains("SlideColumn(fitContent = true, fewest = "))
        // Measured once for each size of room, with nothing spread out and nothing scrolling.
        val fitted = body("private fun FittedSlide(")
        assertTrue(fitted.contains("if (measured.room != room) {"))
        assertTrue(fitted.contains("SlideBody(at, maxWidth, maxHeight, fontScale, measuring = true, step, 0.dp, content)"))
        assertTrue(body("private fun SlideBody(").contains("if (measuring) Modifier else Modifier.verticalScroll(scroll, enabled = scroll.maxValue > 0).heightIn(min = height)"))
    }

    @Test
    fun `each shape's reach is its outline's farthest point, whatever its turn`() {
        assertEquals(0.5f, PaperShapes.reach(Paper.BURST), 0.0001f)
        assertEquals(0.5f, PaperShapes.reach(Paper.FLOWER), 0.0001f)
        // The rounded triangle is drawn round a middle that is not its own, and reaches 0.44 of its box from it.
        assertEquals(0.442f, PaperShapes.reach(Paper.TRI), 0.001f)
        assertEquals(PaperShapes.reach(Paper.TRI) * 50f + RecapMotion.Rest.drift.getValue(ActorId.C).ay, Choreography.under(Paper.TRI, 50f, ActorId.C), 0.0001f)
    }

    @Test
    fun `every line's words start in one place, after a slot of 44 dp, on a line at least 54 dp tall`() {
        assertTrue(code.contains("private val LEAD = 44.dp\nprivate val LEAD_GAP = 14.dp"))
        assertTrue(body("private fun Lead(").contains("Box(Modifier.size(LEAD)"))
        val extra = body("private fun Extra(")
        assertTrue(extra.contains("heightIn(min = 54.dp).padding(vertical = 6.dp)") && extra.contains("Arrangement.spacedBy(LEAD_GAP)"))
        // Where the words start is what the flower's measure counts from.
        assertTrue(code.contains("box.left + (LEAD + LEAD_GAP).value * laid + widest"))
        val lines = body("private fun OnlyLines(")
        for (line in OnlyLine.entries) assertTrue("$line", lines.contains("OnlyLine.$line -> "))
        assertEquals("each line's picture is in a slot", OnlyLine.entries.size, Regex("""\bLead \{""").findAll(lines).count())
        assertTrue(lines.contains("Icons.Rounded.SdCard") && lines.contains("Icons.Rounded.Widgets"))
    }

    // ---- the texts

    private val english = File("src/main/res/values/strings-ot.xml").readText()
    private val french = File("src/main/res/values-fr/strings-ot.xml").readText()

    private fun forms(text: String, name: String): Map<String, String> {
        val body = Regex("""<plurals name="$name"[^>]*>(.*?)</plurals>""", RegexOption.DOT_MATCHES_ALL).find(text)?.groupValues?.get(1)
            ?: return emptyMap()
        return Regex("""<item quantity="(\w+)">(.*?)</item>""", RegexOption.DOT_MATCHES_ALL).findAll(body).associate { it.groupValues[1] to it.groupValues[2] }
    }

    private fun placeholders(text: String) = Regex("""%(\d)\$[sd]""").findAll(text).map { it.groupValues[1].toInt() }.toSet()

    @Test
    fun `each new count is a plural in English and French that keeps every placeholder`() {
        val made = mapOf(
            "recap_by_ear_strip" to setOf(1),
            "recap_by_ear_after" to emptySet(),
            "recap_auto_plays_since_line" to setOf(1, 2),
            "recap_own_files" to setOf(1),
            "recap_widget_plays" to setOf(1),
        )
        for ((name, all) in made) {
            val en = forms(english, name)
            val fr = forms(french, name)
            assertEquals("$name in English", setOf("one", "other"), en.keys)
            assertEquals("$name in French", setOf("one", "many", "other"), fr.keys)
            for ((quantity, text) in en + fr.mapKeys { "fr ${it.key}" }) assertEquals("$name, $quantity", all, placeholders(text))
            for (text in en.values + fr.values) assertFalse("$name: no em dash", '—' in text)
        }
        // The words agree with the count in French: one song "reconnu", several "reconnus".
        assertEquals("reconnu à l\\'oreille", forms(french, "recap_by_ear_after").getValue("one"))
        assertEquals("reconnus à l\\'oreille", forms(french, "recap_by_ear_after").getValue("other"))
        // Its count is on the strip before it, so its "one", which in French also holds 0, has no number: lint's
        // ImpliedQuantity is told so, as for the units (recap_plays_unit). Unmarked, it failed the full check's lint (3 Dec 2026).
        assertTrue(french.contains("<plurals name=\"recap_by_ear_after\" tools:ignore=\"ImpliedQuantity\">"))
    }

    @Test
    fun `the slide gives each plural the count it is about`() {
        assertTrue(code.contains("R.plurals.recap_by_ear_strip, heard.count, w.number(heard.count)"))
        assertTrue(code.contains("R.plurals.recap_by_ear_after, heard.count)"))
        assertTrue(code.contains("R.plurals.recap_auto_plays_since_line, auto.stuck.plays, w.number(auto.stuck.plays), w.day(auto.stuckFirstDay)"))
        assertTrue(code.contains("R.plurals.recap_own_files, plays, w.number(plays)"))
        assertTrue(code.contains("R.plurals.recap_widget_plays, plays, w.number(plays)"))
    }

    @Test
    fun `the plain texts are short and have their French`() {
        for (name in listOf("recap_ticket_number", "recap_own_files_line", "recap_widget_line")) {
            val en = Regex("""<string name="$name">(.*?)</string>""").find(english)?.groupValues?.get(1)
            val fr = Regex("""<string name="$name">(.*?)</string>""").find(french)?.groupValues?.get(1)
            assertTrue("$name in English", !en.isNullOrBlank() && en.length <= 30)
            assertTrue("$name in French", !fr.isNullOrBlank() && fr.length <= 30)
        }
        assertEquals("No. %1\$s", Regex("""<string name="recap_ticket_number">(.*?)</string>""").find(english)?.groupValues?.get(1))
        // The line the tickets took the place of is gone, in both languages.
        for (gone in listOf("recap_by_ear\"", "recap_by_ear_on\"", "recap_by_ear_both_on\"", "recap_by_ear_all_on\"")) {
            assertFalse(gone, "name=\"$gone" in english || "name=\"$gone" in french)
        }
    }
}
