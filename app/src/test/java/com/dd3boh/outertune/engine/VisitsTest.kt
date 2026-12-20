/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.constants.EndReason
import com.dd3boh.outertune.constants.PlayOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The visits to Home and the visit score (Visits.kt, the 0.14 engine's step 2): his word of 17 Dec 2026, "the user might
 * just not pick any song from Quick picks, and that's the biggest failure", made something How it's doing can count.
 */
class VisitsTest {
    private val now = 1_800_000_000_000L
    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour
    private val songs = mapOf(
        "a" to SongRow("a", "Africa", "t", "Toto"),
        "a2" to SongRow("a2", "Africa (Live)", "t", "Toto"),
        "b" to SongRow("b", "Rosanna", "t", "Toto"),
        "c" to SongRow("c", "Hold the Line", "t", "Toto"),
        "d" to SongRow("d", "Pamela", "t", "Toto"),
    )
    private val groups = VersionGroups(songs.values)

    private fun visit(at: Long, seen: List<String> = listOf("a", "b"), taps: List<VisitTap> = emptyList(), rowKey: Int = ENGINE_ROW_KEY, lean: Int = 0, length: Long = minute) =
        Visit(at, at + length, rowKey, lean, seen, taps)

    private var nextId = 100L
    private fun listen(song: String, startedAt: Long, playedMs: Long = 200_000, endReason: Int = EndReason.ENDED, depth: Int = 0, learn: Boolean = true, impressionId: Long? = null, id: Long = nextId++, continues: Long? = null) =
        ListenRow(song, startedAt, if (endReason == EndReason.OPEN) 0L else startedAt + playedMs, playedMs, 200_000, endReason, PlayOrigin.QUICK_PICKS.code, depth, 1, 0, learn,
            impressionId = impressionId, id = id, continuesListenId = continues)

    private fun settleOne(v: Visit, listens: List<ListenRow>, taps: List<ListenTap>, at: Long = now) = VisitScore.settle(listOf(v), listens, taps, songs, groups, at).single()

    // ---- The recorder.

    @Test
    fun `a visit is kept when a card stayed in view or was tapped, and only then`() {
        val r = VisitRecorder()
        r.start(now, lean = 5, counted = true)
        assertNull("Home left before any card counted", r.end(now + 400))
        r.start(now, lean = 5, counted = true)
        r.seen("a", ENGINE_ROW_KEY); r.seen("b", ENGINE_ROW_KEY); r.seen("a", ENGINE_ROW_KEY)
        assertEquals(Visit(now, now + minute, ENGINE_ROW_KEY, 5, listOf("a", "b"), emptyList()), r.end(now + minute))
        assertNull("nothing open any more", r.end(now + 2 * minute))
        // A card tapped before it settled was on screen: the visit counts.
        r.start(now, lean = 0, counted = true)
        r.tapped("c", YOUTUBE_ROW_KEY, now + 300)
        assertEquals(Visit(now, now + minute, YOUTUBE_ROW_KEY, 0, emptyList(), listOf(VisitTap(now + 300, "c"))), r.end(now + minute))
    }

    @Test
    fun `with the history paused or learning off nothing is kept, and the first row a card counted on is the visit's`() {
        val r = VisitRecorder()
        r.start(now, lean = 0, counted = false)
        r.seen("a", ENGINE_ROW_KEY); r.tapped("a", ENGINE_ROW_KEY, now + 1000)
        assertNull(r.end(now + minute))
        r.seen("a", ENGINE_ROW_KEY)
        assertNull("no visit open: a card seen outside one is nothing", r.end(now + minute))
        r.start(now, lean = 0, counted = true)
        r.seen("a", ENGINE_ROW_KEY); r.seen("x", LIBRARY_ROW_KEY)
        assertEquals(ENGINE_ROW_KEY, r.end(now + minute)?.rowKey)
    }

    @Test
    fun `two visits less than a second apart are one, a leave and a return are two`() {
        val first = visit(now, seen = listOf("a", "b"), length = minute)
        val blink = visit(now + minute + 800, seen = listOf("b", "c"), taps = listOf(VisitTap(now + minute + 5000, "c")), length = minute)
        val back = visit(now + 2 * minute + 800 + 2500, seen = listOf("d"))   // home key, then the app again: 2.5 s at the quickest
        val joined = VisitScore.joined(listOf(back, blink, first))
        assertEquals(2, joined.size)
        assertEquals(Visit(now, now + 2 * minute + 800, ENGINE_ROW_KEY, 0, listOf("a", "b", "c"), listOf(VisitTap(now + minute + 5000, "c"))), joined[0])
        assertEquals(back, joined[1])
    }

    // ---- What came of a visit.

    @Test
    fun `no tap is a visit without a play, a tap heard well is a play from the row`() {
        assertEquals(VisitOutcome.NOTHING, settleOne(visit(now - hour), emptyList(), emptyList()).outcome)
        val tap = now - hour + 10_000
        val heard = listen("a", tap + 2000, playedMs = 190_000, id = 1)
        val s = settleOne(visit(now - hour, taps = listOf(VisitTap(tap, "a"))), listOf(heard), listOf(ListenTap(1, tap)))
        assertEquals(SettledVisit(visit(now - hour, taps = listOf(VisitTap(tap, "a"))), VisitOutcome.PLAYED, plays = 1, goodPlays = 1), s)
        // Left in seconds: still a play from the row, not one played well.
        val quick = listen("a", tap + 2000, playedMs = 4000, endReason = EndReason.SKIPPED, id = 2)
        val q = settleOne(visit(now - hour, taps = listOf(VisitTap(tap, "a"))), listOf(quick), listOf(ListenTap(2, tap)))
        assertEquals(VisitOutcome.PLAYED, q.outcome); assertEquals(1, q.plays); assertEquals(0, q.goodPlays)
    }

    @Test
    fun `a tap is linked by its moment, so the kept row's taps count, and a card tapped on two visits is each visit's own`() {
        val v1 = visit(now - 40 * hour, taps = listOf(VisitTap(now - 40 * hour + 9000, "a")))
        val v2 = visit(now - 30 * hour, taps = listOf(VisitTap(now - 30 * hour + 9000, "a")))
        // One card of one build tapped at both visits: both listens carry the same impression, each its own tap's moment.
        val first = listen("a", now - 40 * hour + 10_000, impressionId = 7, id = 1)
        val second = listen("a", now - 30 * hour + 10_000, playedMs = 2000, endReason = EndReason.ERROR, impressionId = 7, id = 2)
        val taps = listOf(ListenTap(1, now - 40 * hour + 9000), ListenTap(2, now - 30 * hour + 9000))
        val s = VisitScore.settle(listOf(v1, v2), listOf(first, second), taps, songs, groups, now)
        assertEquals(VisitOutcome.PLAYED, s[0].outcome)
        assertEquals("the second play failed over a day ago: no play, left out", VisitOutcome.LEFT_OUT, s[1].outcome)
        // The kept row writes no impression: its listen has the moment alone.
        val kept = listen("b", now - hour + 3000, id = 3)
        assertEquals(VisitOutcome.PLAYED, settleOne(visit(now - hour, taps = listOf(VisitTap(now - hour + 1000, "b"))), listOf(kept), listOf(ListenTap(3, now - hour + 1000))).outcome)
    }

    @Test
    fun `a play still going, or failed and still resumable, or not started yet, waits`() {
        val tap = now - 3 * minute
        val v = visit(now - 4 * minute, taps = listOf(VisitTap(tap, "a")))
        assertEquals(VisitOutcome.WAITING, settleOne(v, listOf(listen("a", tap + 1000, endReason = EndReason.OPEN, id = 1)), listOf(ListenTap(1, tap))).outcome)
        assertEquals(VisitOutcome.WAITING, settleOne(v, listOf(listen("a", tap + 1000, playedMs = 5000, endReason = EndReason.ERROR, id = 2)), listOf(ListenTap(2, tap))).outcome)
        assertEquals("no listen yet, a day not over", VisitOutcome.WAITING, settleOne(v, emptyList(), emptyList()).outcome)
        // A failed play picked up where it stood is one play, graded by the whole of it.
        val earlier = now - 20 * minute
        val failed = listen("a", earlier + 1000, playedMs = 5000, endReason = EndReason.ERROR, id = 3)
        val resumed = listen("a", earlier + 30_000, playedMs = 180_000, id = 4, continues = 3)
        val s = settleOne(visit(earlier - minute, taps = listOf(VisitTap(earlier, "a"))), listOf(failed, resumed), listOf(ListenTap(3, earlier)))
        assertEquals(VisitOutcome.PLAYED, s.outcome); assertEquals(1, s.goodPlays)
    }

    @Test
    fun `taps that never became a play leave the visit out, neither a play nor a failure`() {
        val tap = now - 30 * hour
        val v = visit(now - 30 * hour - minute, taps = listOf(VisitTap(tap, "a")))
        assertEquals("no listen a day on", VisitOutcome.LEFT_OUT, settleOne(v, emptyList(), emptyList()).outcome)
        assertEquals("asked not to teach", VisitOutcome.LEFT_OUT, settleOne(v, listOf(listen("a", tap + 1000, learn = false, id = 1)), listOf(ListenTap(1, tap))).outcome)
        assertEquals("failed for good", VisitOutcome.LEFT_OUT, settleOne(v, listOf(listen("a", tap + 1000, playedMs = 3000, endReason = EndReason.ERROR, id = 2)), listOf(ListenTap(2, tap))).outcome)
    }

    @Test
    fun `a tap whose moment was lost is found by its song just after it, and the songs autoplayed after it add nothing`() {
        val tap = now - hour
        val v = visit(now - hour - minute, taps = listOf(VisitTap(tap, "a")))
        // The moment did not reach the player: a version of the song, started at depth 0 within a minute.
        assertEquals(VisitOutcome.PLAYED, settleOne(v, listOf(listen("a2", tap + 2000, id = 1)), emptyList()).outcome)
        assertEquals("ten minutes on is another play", VisitOutcome.LEFT_OUT, settleOne(v, listOf(listen("a", tap + 10 * minute, id = 2)), emptyList(), at = now + day).outcome)
        // The radio a tap starts plays on: the songs after it carry no tap and are no play from the row.
        val played = listen("a", tap + 2000, id = 3)
        val next = listen("b", tap + 210_000, depth = 1, id = 4)
        val s = settleOne(v, listOf(played, next), listOf(ListenTap(3, tap)))
        assertEquals(1, s.plays)
        // Two cards tapped in one visit: two plays.
        val two = visit(now - hour - minute, taps = listOf(VisitTap(tap, "a"), VisitTap(tap + 300_000, "c")))
        val s2 = settleOne(two, listOf(played, listen("c", tap + 302_000, id = 5)), listOf(ListenTap(3, tap), ListenTap(5, tap + 300_000)))
        assertEquals(2, s2.plays)
    }

    // ---- The score.

    @Test
    fun `each row is counted apart, Best recommendations first, rates only from thirty settled visits`() {
        val settled = List(20) { SettledVisit(visit(now - it * hour), if (it < 5) VisitOutcome.PLAYED else VisitOutcome.NOTHING, plays = if (it < 5) 2 else 0, goodPlays = if (it < 5) 1 else 0) } +
            SettledVisit(visit(now - 21 * hour), VisitOutcome.WAITING) + SettledVisit(visit(now - 22 * hour), VisitOutcome.LEFT_OUT) +
            List(3) { SettledVisit(visit(now - it * hour, rowKey = YOUTUBE_ROW_KEY), VisitOutcome.PLAYED, plays = 1, goodPlays = 1) }
        val rows = VisitScore.rows(settled, groups::groupOf)
        assertEquals(listOf(ENGINE_ROW_KEY, YOUTUBE_ROW_KEY), rows.map { it.rowKey })
        val engine = rows[0]
        assertEquals(5, engine.withPlay); assertEquals(15, engine.without); assertEquals(1, engine.waiting); assertEquals(1, engine.leftOut)
        assertEquals("waiting and left out are not in it", 20, engine.settled)
        assertEquals(false, engine.showsRates)
        val more = VisitScore.rows(settled + List(10) { SettledVisit(visit(now - (30 + it) * hour), VisitOutcome.NOTHING) }, groups::groupOf)[0]
        assertTrue(more.showsRates)
        assertEquals(5.0 / 30, more.playRate, 1e-9)
        assertEquals(10.0 / 30, more.playsPerVisit, 1e-9)
        assertEquals(0.5, more.goodRate, 1e-9)
    }

    @Test
    fun `the cards also seen the visit before, by version group`() {
        val visits = listOf(
            visit(now - 3 * hour, seen = listOf("a", "b")),
            visit(now - 2 * hour, seen = emptyList(), taps = listOf(VisitTap(now - 2 * hour, "c"))),   // tapped only: no cards to compare
            visit(now - hour, seen = listOf("a2", "c")),       // a version of a, seen before; c new: one of two
            visit(now, seen = listOf("a2", "c", "d", "b")),    // a2 and c seen the visit before, d and b not: two of four
        )
        assertEquals((1 + 2).toDouble() / (2 + 4), VisitScore.overlap(visits, groups::groupOf)!!, 1e-9)
        assertNull(VisitScore.overlap(visits.take(1), groups::groupOf))
    }

    @Test
    fun `the two fortnights are compared only with thirty visits in each, by the same test as the cards`() {
        val w = TrendWindows.at(now)
        fun fortnight(from: Long, plays: Int, of: Int, lean: Int = 0, rowKey: Int = ENGINE_ROW_KEY) = List(of) { i ->
            SettledVisit(visit(from + i * hour, lean = lean, rowKey = rowKey), if (i < plays) VisitOutcome.PLAYED else VisitOutcome.NOTHING)
        }
        assertEquals(Trend.TooEarly, VisitScore.trend(fortnight(w.mid, 10, 29) + fortnight(w.from, 5, 40), lean = 0, now))
        assertEquals(Trend.Up(60.0, 20.0), VisitScore.trend(fortnight(w.mid, 24, 40) + fortnight(w.from, 8, 40), lean = 0, now))
        assertEquals(Trend.Down(20.0, 60.0), VisitScore.trend(fortnight(w.mid, 8, 40) + fortnight(w.from, 24, 40), lean = 0, now))
        assertTrue(VisitScore.trend(fortnight(w.mid, 12, 40) + fortnight(w.from, 10, 40), lean = 0, now) is Trend.NoClearChange)
        // Under another lean than the one chosen now: too early since it changed.
        assertEquals(Trend.TooEarlySinceChoice, VisitScore.trend(fortnight(w.mid, 12, 40, lean = 5) + fortnight(w.from, 10, 40, lean = 5), lean = 0, now))
        // Other rows, the last day, waiting and left-out visits are not in it.
        val noise = fortnight(w.mid, 0, 40, rowKey = YOUTUBE_ROW_KEY) + fortnight(w.to + minute, 0, 10) +
            List(40) { SettledVisit(visit(w.mid + it * hour), VisitOutcome.WAITING) } + List(40) { SettledVisit(visit(w.from + it * hour), VisitOutcome.LEFT_OUT) }
        assertEquals(Trend.Up(60.0, 20.0), VisitScore.trend(fortnight(w.mid, 24, 40) + fortnight(w.from, 8, 40) + noise, lean = 0, now))
    }

    @Test
    fun `the report joins, settles and counts, with a trend only for Best recommendations`() {
        assertEquals(VisitReport.EMPTY, VisitScore.report(emptyList(), emptyList(), emptyList(), songs, groups, now, 0))
        val tap = now - 2 * hour + 5000
        val visits = listOf(visit(now - 2 * hour, taps = listOf(VisitTap(tap, "a"))), visit(now - hour), visit(now - 30 * minute, rowKey = YOUTUBE_ROW_KEY))
        val report = VisitScore.report(visits, listOf(listen("a", tap + 1000, id = 1)), listOf(ListenTap(1, tap)), songs, groups, now, 0)
        assertEquals(listOf(RowVisits(ENGINE_ROW_KEY, 1, 1, 0, 0, 1, 1, 1.0), RowVisits(YOUTUBE_ROW_KEY, 0, 1, 0, 0, 0, 0, null)), report.rows)
        assertEquals(Trend.TooEarly, report.trend)
        assertNull(VisitScore.report(listOf(visit(now, rowKey = YOUTUBE_ROW_KEY)), emptyList(), emptyList(), songs, groups, now, 0).trend)
    }
}
