/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import java.io.File
import java.net.URLDecoder
import java.net.URLEncoder

/*
 * Visits to Home and the visit score, the 0.14 engine's step 2 (Unreleased.NEW_ENGINE; experiments/features/recs-think-1217
 * /STEP2.md). His word of 17 Dec 2026: "the user might just not pick any song from Quick picks, and that's the biggest
 * failure", which hit@20 cannot see. A visit is Home in view until it is left; it counts when a card of Quick picks
 * stayed half in view for 500 ms, or was tapped; it has a play when a tap became a play. Kept in a file on the phone
 * (VisitLog), read for How it's doing's For developers (VisitScore). Nothing here builds or orders a row. Plain Kotlin,
 * so the JVM tests cover it (VisitsTest).
 */

/** A tap on a card of Quick picks: its moment, which the listen it opens carries (listen.tappedAt), and the card's song. */
data class VisitTap(val at: Long, val songId: String)

/** A visit to Home, as kept. */
data class Visit(
    val startedAt: Long,
    val endedAt: Long,
    /** The row it counted on, its first card seen or tapped: ENGINE_ROW_KEY, LIBRARY_ROW_KEY, YOUTUBE_ROW_KEY or COMPARE_ROW_KEY. */
    val rowKey: Int,
    /** The [Lean] code chosen under Quick picks when it started, as chosen (Auto is Auto). */
    val lean: Int,
    /** The songs of the cards that stayed half in view for 500 ms, first seen first, each once. */
    val seen: List<String>,
    val taps: List<VisitTap>,
)

/** A listen a tap on a card opened: its row and the tap's moment (EngineSql.LISTEN_TAPS). */
data class ListenTap(val id: Long, val tappedAt: Long)

/**
 * The visit open now, from Home's own calls: [start] when Home comes into view, [seen] and [tapped] for its cards,
 * [end] when it is left. Only a visit a card counted on comes out of [end]; one started while it may not be kept
 * ([start]'s counted: the history paused, or Learn from listening off) keeps nothing at all.
 */
class VisitRecorder {
    private class Open(val startedAt: Long, val lean: Int) {
        var rowKey = 0
        val seen = LinkedHashSet<String>()
        val taps = ArrayList<VisitTap>()
    }

    private var open: Open? = null

    @Synchronized
    fun start(at: Long, lean: Int, counted: Boolean) {
        open = if (counted) Open(at, lean) else null
    }

    /** A card of the row [rowKey] has stayed half in view for 500 ms. */
    @Synchronized
    fun seen(songId: String, rowKey: Int) {
        val v = open ?: return
        if (v.rowKey == 0) v.rowKey = rowKey
        v.seen += songId
    }

    /** A card of the row [rowKey] was tapped at [at]: it was on screen, so the visit counts. */
    @Synchronized
    fun tapped(songId: String, rowKey: Int, at: Long) {
        val v = open ?: return
        if (v.rowKey == 0) v.rowKey = rowKey
        v.taps += VisitTap(at, songId)
    }

    /** The visit left at [at], to keep, or null: none open, or no card counted on. */
    @Synchronized
    fun end(at: Long): Visit? {
        val v = open ?: return null
        open = null
        if (v.rowKey == 0) return null
        return Visit(v.startedAt, at, v.rowKey, v.lean, v.seen.toList(), v.taps.toList())
    }
}

/**
 * The visits as kept, one line each in [FILE] under noBackupFilesDir/[DIR]: never in Android's backup or a transfer, nor in
 * the app's own backup, so they stay on the phone, and no table, so no migration. Every call catches its own errors: a
 * visit lost is the worst it does. [read] gives the last [KEEP_DAYS] days, at most [MAX] visits; once the file passes
 * [TRIM_AT_BYTES] it is written again with the newest of those that fit in half of it, so a trim is rare whatever the
 * visits hold. Clear listen history deletes it (LibraryFrag).
 *
 * A line: "1", start, end, row key, lean, the seen songs and the taps (moment:song), tab-separated, the lists
 * comma-separated and each song URL-encoded. A line that does not read whole, one cut off as it was written among them,
 * is skipped.
 */
object VisitLog {
    const val DIR = "engine"
    const val FILE = "visits.tsv"
    const val KEEP_DAYS = 60
    const val MAX = 4000
    const val TRIM_AT_BYTES = 1024 * 1024L
    private const val DAY_MS = 86_400_000L

    private fun enc(id: String): String = URLEncoder.encode(id, "UTF-8")
    private fun dec(text: String): String = URLDecoder.decode(text, "UTF-8")

    fun encode(v: Visit): String = listOf(
        "1", v.startedAt.toString(), v.endedAt.toString(), v.rowKey.toString(), v.lean.toString(),
        v.seen.joinToString(",") { enc(it) }, v.taps.joinToString(",") { "${it.at}:${enc(it.songId)}" },
    ).joinToString("\t")

    fun decode(line: String): Visit? = runCatching {
        val f = line.split("\t")
        if (f.size < 7 || f[0] != "1") return null
        Visit(
            startedAt = f[1].toLong(), endedAt = f[2].toLong(), rowKey = f[3].toInt(), lean = f[4].toInt(),
            seen = f[5].split(",").filter { it.isNotEmpty() }.map { dec(it) },
            taps = f[6].split(",").filter { it.isNotEmpty() }.map { t ->
                val colon = t.indexOf(':')
                require(colon > 0 && colon < t.length - 1) { "a tap cut off" }
                VisitTap(t.substring(0, colon).toLong(), dec(t.substring(colon + 1)))
            },
        )
    }.getOrNull()

    /** The visits kept at [now]: the last [KEEP_DAYS] days, at most [MAX], oldest first. */
    fun kept(visits: List<Visit>, now: Long): List<Visit> =
        visits.filter { it.startedAt >= now - KEEP_DAYS * DAY_MS }.sortedBy { it.startedAt }.takeLast(MAX)

    @Synchronized
    fun append(dir: File, visit: Visit, now: Long) {
        runCatching {
            dir.mkdirs()
            val file = File(dir, FILE)
            file.appendText(encode(visit) + "\n")
            if (file.length() > TRIM_AT_BYTES) write(dir, kept(readAll(file), now))
        }
    }

    /** What [append] kept, as [kept] has it at [now]: nothing when there is no file or it cannot be read. */
    @Synchronized
    fun read(dir: File, now: Long): List<Visit> = runCatching { kept(readAll(File(dir, FILE)), now) }.getOrDefault(emptyList())

    @Synchronized
    fun clear(dir: File) {
        runCatching { File(dir, FILE).delete(); File(dir, "$FILE.tmp").delete() }
    }

    private fun readAll(file: File): List<Visit> = if (!file.exists()) emptyList() else file.readLines().mapNotNull { decode(it) }

    /** [visits] written in place of the file, the newest that fit in half of [TRIM_AT_BYTES]. */
    private fun write(dir: File, visits: List<Visit>) {
        val lines = ArrayDeque<String>()
        var size = 0L
        for (v in visits.asReversed()) {
            val line = encode(v) + "\n"
            size += line.length
            if (size > TRIM_AT_BYTES / 2) break
            lines.addFirst(line)
        }
        val tmp = File(dir, "$FILE.tmp")
        tmp.writeText(lines.joinToString(""))
        if (!tmp.renameTo(File(dir, FILE))) tmp.delete()
    }
}

/** What came of a visit. */
enum class VisitOutcome {
    /** A tap became a play: a play from the row. */
    PLAYED,
    /** Nothing tapped: the failure his word of 17 Dec names. */
    NOTHING,
    /** Taps, none played yet, and one may still: its play still going, or failed and still resumable, or none yet. */
    WAITING,
    /** Taps, and none became a play: failed, never started, or asked not to teach. Neither a play nor a failure. */
    LEFT_OUT,
}

/** A visit and what came of it: its [plays] from the row, and how many of them were heard well ([goodPlays]). */
data class SettledVisit(val visit: Visit, val outcome: VisitOutcome, val plays: Int = 0, val goodPlays: Int = 0)

/** One row's visits: with a play, without, still waiting, left out; its plays, and the cards seen the visit before. */
data class RowVisits(
    val rowKey: Int,
    val withPlay: Int,
    val without: Int,
    val waiting: Int,
    val leftOut: Int,
    val plays: Int,
    val goodPlays: Int,
    /** Of the cards seen at its visits, the share seen at its visit before; null with no two visits that saw cards. */
    val overlap: Double?,
) {
    /** The visits the score is of: with a play or without. */
    val settled: Int get() = withPlay + without
    val showsRates: Boolean get() = settled >= VisitScore.MIN_VISITS
    val playRate: Double get() = if (settled > 0) withPlay.toDouble() / settled else 0.0
    val playsPerVisit: Double get() = if (settled > 0) plays.toDouble() / settled else 0.0
    val goodRate: Double get() = if (plays > 0) goodPlays.toDouble() / plays else 0.0
}

/** Every row's visits, Best recommendations first, and its two fortnights compared. */
data class VisitReport(val rows: List<RowVisits>, val trend: Trend?) {
    companion object {
        val EMPTY = VisitReport(emptyList(), null)
    }
}

object VisitScore {
    /** Rates from this many settled visits, and the comparison of the fortnights only with this many in each. */
    const val MIN_VISITS = 30

    /**
     * Two visits closer than this are one: Home paused for a blink and back, as when a link or the player's notification
     * reaches the app in front, or a system dialog comes and goes. Never a leave and a return, which take seconds (2.5 s
     * at the quickest, on the emulator's walk of 20 Dec 2026), and a rotation keeps the screen whole (MainActivity
     * handles its own configuration changes).
     */
    const val JOIN_MS = 1_000L

    /** A play heard this well or better is played well: the line Cards played draws (EngineSql.GRADED_BY_TEAM). */
    const val GOOD_PLAY = 0.5

    /** [visits] in order, those that start less than [JOIN_MS] after the one before ends joined to it. */
    fun joined(visits: List<Visit>): List<Visit> {
        val out = ArrayList<Visit>()
        for (v in visits.sortedBy { it.startedAt }) {
            val last = out.lastOrNull()
            if (last != null && v.startedAt - last.endedAt <= JOIN_MS) {
                out[out.lastIndex] = last.copy(endedAt = maxOf(last.endedAt, v.endedAt), seen = (last.seen + v.seen).distinct(), taps = last.taps + v.taps)
            } else {
                out += v
            }
        }
        return out
    }

    /**
     * What came of each visit at [now]. Each tap is settled as the grading settles a tapped card ([Grading.grade], here on
     * a stand-in card per tap whose id no impression has): its play is the listen it opened, found by the tap's moment
     * ([taps]), or its song started at depth 0 just after it when the moment was lost; followed through its resumes; a
     * play still going or failed and resumable waits; a failed play, one asked not to teach, or none a day on, is no play.
     * Linking by the moment, a tap on the kept row, which writes no impression, counts as any other.
     */
    fun settle(
        visits: List<Visit>,
        listens: List<ListenRow>,
        taps: List<ListenTap>,
        songs: Map<String, SongRow>,
        groups: VersionGroups,
        now: Long,
        p: EngineParams = EngineParams.DEFAULT,
    ): List<SettledVisit> {
        val cardOf = LinkedHashMap<Long, Long>()
        val cards = ArrayList<ImpressionRow>()
        for (v in visits) for (t in v.taps) if (t.at !in cardOf) {
            val id = -1L - cardOf.size
            cardOf[t.at] = id
            cards += ImpressionRow(id, t.songId, 0, null, null, null, t.at, t.at)
        }
        val graded = if (cards.isEmpty()) emptyMap() else {
            // The first listen each tap's moment opened, given that tap's stand-in card as its impression.
            val opened = HashMap<Long, Long>()
            for ((at, ids) in taps.groupBy({ it.tappedAt }, { it.id })) cardOf[at]?.let { opened[ids.min()] = it }
            val linked = EngineListens.forGrading(listens, now).map { l -> opened[l.id]?.let { l.copy(impressionId = it) } ?: l }
            Grading.grade(cards, linked, songs, groups, now, p).associateBy { it.impressionId }
        }
        return visits.map { v ->
            if (v.taps.isEmpty()) return@map SettledVisit(v, VisitOutcome.NOTHING)
            val grades = v.taps.map { cardOf.getValue(it.at) }.distinct().map { graded[it] }
            val played = grades.filterNotNull().filter { it.outcome == Outcome.PLAYED }
            val outcome = when {
                played.isNotEmpty() -> VisitOutcome.PLAYED
                grades.any { it == null || it.outcome == Outcome.WAITING } -> VisitOutcome.WAITING
                else -> VisitOutcome.LEFT_OUT
            }
            SettledVisit(v, outcome, played.size, played.count { it.y >= GOOD_PLAY })
        }
    }

    /** Of the cards seen at each of [visits] after the first, by version group, the share seen at the visit before it. */
    fun overlap(visits: List<Visit>, groupOf: (String) -> String): Double? {
        var both = 0
        var seen = 0
        visits.filter { it.seen.isNotEmpty() }.sortedBy { it.startedAt }.zipWithNext { before, visit ->
            val then = before.seen.mapTo(HashSet(), groupOf)
            val cards = visit.seen.mapTo(HashSet(), groupOf)
            both += cards.count { it in then }
            seen += cards.size
        }
        return if (seen > 0) both.toDouble() / seen else null
    }

    /** Each row's visits, in row key order, so Best recommendations' come first. */
    fun rows(settled: List<SettledVisit>, groupOf: (String) -> String): List<RowVisits> =
        settled.groupBy { it.visit.rowKey }.toSortedMap().map { (key, list) ->
            RowVisits(
                rowKey = key,
                withPlay = list.count { it.outcome == VisitOutcome.PLAYED },
                without = list.count { it.outcome == VisitOutcome.NOTHING },
                waiting = list.count { it.outcome == VisitOutcome.WAITING },
                leftOut = list.count { it.outcome == VisitOutcome.LEFT_OUT },
                plays = list.sumOf { it.plays },
                goodPlays = list.sumOf { it.goodPlays },
                overlap = overlap(list.map { it.visit }, groupOf),
            )
        }

    /**
     * Best recommendations' visits in the two fortnights before yesterday ([TrendWindows], as the card trend has them),
     * those under the [lean] chosen now, compared by How it's doing's own test ([trendOf], 95 in 100), with
     * [MIN_VISITS] settled visits needed in each.
     */
    fun trend(settled: List<SettledVisit>, lean: Int, now: Long): Trend {
        val w = TrendWindows.at(now)
        val counted = settled.filter {
            it.visit.rowKey == ENGINE_ROW_KEY && (it.outcome == VisitOutcome.PLAYED || it.outcome == VisitOutcome.NOTHING) &&
                it.visit.startedAt >= w.from && it.visit.startedAt < w.to
        }
        val (recent, earlier) = counted.partition { it.visit.startedAt >= w.mid }
        fun under(list: List<SettledVisit>) = list.filter { it.visit.lean == lean }.let { l -> CardCounts(l.size, l.count { it.outcome == VisitOutcome.PLAYED }) }
        return trendOf(under(recent), under(earlier), MIN_VISITS, recent.size, earlier.size)
    }

    /** The whole: [visits] joined, settled against the listen log, by row, with Best recommendations' fortnights. */
    fun report(
        visits: List<Visit>,
        listens: List<ListenRow>,
        taps: List<ListenTap>,
        songs: Map<String, SongRow>,
        groups: VersionGroups,
        now: Long,
        lean: Int,
    ): VisitReport {
        if (visits.isEmpty()) return VisitReport.EMPTY
        val settled = settle(joined(visits), listens, taps, songs, groups, now)
        val rows = rows(settled, groups::groupOf)
        return VisitReport(rows, if (rows.any { it.rowKey == ENGINE_ROW_KEY }) trend(settled, lean, now) else null)
    }
}
