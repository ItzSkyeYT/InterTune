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
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
        // One line: low on the right beside it, as the mock's thin year. More: up by the first ticket's end, clear of the lines.
        assertTrue(flower(listOf(OnlyLine.OWN_FILES)).y > 500f)
        assertTrue(flower(listOf(OnlyLine.AUTO, OnlyLine.OWN_FILES)).y < 300f)
        // The burst on the spot the slide measures under its heading, across where the mock has it.
        for (few in listOf(true, false)) {
            val burst = Choreography.of(SlideKind.ONLY_HERE, 0, OnlyPlan(OnlyTop.TICKETS, emptyList(), if (few) emptyList() else OnlyLine.entries.toList()))
                .single().set.getValue(ActorId.B)
            assertEquals(Spot.BURST, burst.at)
            assertEquals(if (few) 372f else 380f, burst.x)
            assertEquals(Choreography.ticketBurst(few), burst.s)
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
    fun `the burst stands below the heading's measured foot, 12 dp clear of its letters with its points and drift`() {
        // Beside the heading's last line, as the mock has it, "reconnus à l'oreille" ran into it in French (3 Dec 2026).
        val s = shown(recap(recognition = tiDie, localPlays = 40))
        val slides = planSlides(s)
        val stage = RecapStage(slides, false, 0, 0).apply { resize(1080f, 2340f) }
        stage.go(slides.indexOfFirst { it.kind == SlideKind.ONLY_HERE } + 1, 0, How.INSTANT)
        val foot = 600f
        val air = 36f
        val below = Choreography.burstBelow(Choreography.ticketBurst(true), stage.unit, air)
        // The slide's mark: a box of a pixel at the spot, as TicketsHeading puts one under its last line.
        stage.anchors.put(stage.current.visit, Spot.BURST, Rect(0f, foot + below - 0.5f, 1f, foot + below + 0.5f))
        repeat(8) { stage.frame(16.0, false) }
        val b = stage.actors[ActorId.B.ordinal].last!!
        assertEquals("across, where the mock has it", 372f / 414f * 1080f, b.x, 0.5f)
        assertEquals(foot + below, b.y, 0.5f)
        // Its highest point at the top of its drift at rest, whatever its turn: the air from there to the heading's foot.
        val highest = b.y - b.s / 2f - RecapMotion.Rest.drift.getValue(ActorId.B).ay * stage.unit
        assertEquals(foot + air, highest, 0.5f)
        // The slide marks the spot by the same rule, under the foot of the whole heading, from day to day included, as laid out.
        val heading = body("private fun TicketsHeading(")
        assertTrue(heading.contains("val belowPx = Choreography.burstBelow(burst, s.unit, air)"))
        assertTrue(heading.contains("s.stage.anchors.put(s.visit, Spot.BURST, Rect(b.right - 1f, b.bottom + belowPx - 0.5f, b.right, b.bottom + belowPx + 0.5f))"))
        val measured = heading.substringAfter("Spot.BURST")
        assertTrue(measured.contains("Words(after") && measured.contains("recap_by_ear_from_to"))
        assertEquals(12.dp, BURST_AIR)
    }

    @Test
    fun `the burst's points reach half its size from its middle, whatever its turn`() {
        val p = PaperShapes.of(Paper.BURST)
        val reach = (0 until PaperShapes.N).maxOf { kotlin.math.hypot(p[2 * it] - 50f, p[2 * it + 1] - 50f) }
        assertEquals(50f, reach, 0.01f)
    }

    @Test
    fun `every line's words start in one place, after a slot of 44 dp, on a line at least 54 dp tall`() {
        assertTrue(body("private fun Lead(").contains("Box(Modifier.size(44.dp)"))
        assertTrue(body("private fun Extra(").contains("heightIn(min = 54.dp)"))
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
