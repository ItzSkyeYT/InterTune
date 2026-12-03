/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.constants.EndReason
import com.dd3boh.outertune.recs.PoolRecall
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.random.Random

/**
 * The engine over many listeners, not one: the public Last.fm 1K log, turned by
 * experiments/features/recs-crowd/make_crowd.py into what the engine reads. Gated on
 * `ENGINE_CROWD=<that folder>`, so the ordinary run needs nothing.
 *
 * Every listener is scored at the bake-off's session starts: the row is built from the plays that
 * started before `t`, at the priors, as a new install would build it, and a hit is the session's
 * first song inside the row's twenty cards. A scrobble is a song heard well, so each play is a
 * whole listen of a song of unknown length. Related lists come from other listeners (the bake-off's
 * A half), each pair known from the first time one of them played it; no song has a title, so the
 * tag features say nothing, and nobody has liked anything.
 *
 * `ENGINE_CROWD_ARMS` names the rows, comma separated, as [TrialArm] reads them (default
 * AUTO,FAMILIAR; MIX is Familiar first with the mix learned),
 * `ENGINE_CROWD_USERS` keeps that many listeners spread over the list, `ENGINE_CROWD_EVALS` that
 * many session starts a listener, `ENGINE_CROWD_OUT` writes one line per start and arm (listener,
 * t, new, arm, rank or -1, lane of the hit, new cards in the row, cards, new cards the listener
 * went on to play within a week, familiar cards played again within a week) for pairing with the
 * bake-off's rows by listener and start.
 *
 * The week is a second yardstick, for the new cards: a new song is almost never the first of the
 * next session, so that count cannot tell good new cards from bad ones; whether the listener came
 * to play the song in the next seven days, however they found it, can.
 *
 * `ENGINE_CROWD_EXTRA=<edges file>` (20 Nov 2026, the 0.14 engine's step 4) adds a second source in edges.bin's
 * format, as experiments/features/recs-014/lb_crowd/lb_edges.py makes ListenBrainz's: a seed with a list there takes
 * that list, tagged as the second source, and keeps the crowd's own only when it has none, the way the app falls back
 * to YouTube per seed (RelatedSql.ENGINE_EDGES). Its lists are today's, so known at every moment. With
 * `ENGINE_CROWD_EXTRA_MODE=merge` a seed keeps the crowd's own list as well, the two sources side by side for the
 * learned mix (SourceMix), as the app holds YouTube's and Last.fm's.
 *
 * Every start also builds the 0.14 engine's candidate pool from the same input (PoolSources, 3 Dec 2026), whatever the
 * arms, and counts whether the session's first song was in it at all and which sources had offered it (PoolRecall): the
 * ceiling no ranker can pass, printed after the arms. Since step 3 it also holds every card of every arm, and every card
 * of its pool, to that pool: a card's origins, which the build works out for its cards alone, are its song's there.
 */
class EngineCrowdTrial {
    private class Event(val user: Int, val t: Long, val target: Int, val new: Boolean)

    /** A lean, or MIX, with changes: see [TrialArm]. */
    private class Arm(val name: String) {
        val lean: Lean = TrialArm.lean(name)
        val p: EngineParams = TrialArm.params(name)
    }

    private class Tally {
        var events = 0; var hits = 0; var newTargets = 0; var newHits = 0; var newCards = 0L; var cards = 0L; var nanos = 0L
        var newWeek = 0L; var famCards = 0L; var famWeek = 0L
        val perUser = HashMap<Int, IntArray>()   // events, hits
        val laneHits = IntArray(Lane.entries.size)
        val laneCards = IntArray(Lane.entries.size)
    }

    @Test
    fun crowd() {
        val dir = System.getenv("ENGINE_CROWD")?.takeIf { it.isNotBlank() }?.let(::File)
        assumeTrue("ENGINE_CROWD not set", dir != null && dir.isDirectory)
        dir!!
        val arms = (System.getenv("ENGINE_CROWD_ARMS")?.takeIf { it.isNotBlank() } ?: "AUTO,FAMILIAR").split(',').map { Arm(it.trim()) }
        val userLimit = System.getenv("ENGINE_CROWD_USERS")?.toIntOrNull()
        val evalLimit = System.getenv("ENGINE_CROWD_EVALS")?.toIntOrNull()
        val out = System.getenv("ENGINE_CROWD_OUT")?.takeIf { it.isNotBlank() }?.let { File(it).printWriter() }
        val started = System.nanoTime()

        val artistOf = readInts(File(dir, "artist.bin"))
        // Related lists, sorted by seed: a seed's rows are seedStart[i] until seedStart[i + 1].
        val edgeFile = File(dir, "edges.bin")
        val nEdges = (edgeFile.length() / 20).toInt()
        val eSeed = IntArray(nEdges); val eRel = IntArray(nEdges); val eKnown = LongArray(nEdges)
        map(edgeFile).let { b -> for (i in 0 until nEdges) { eSeed[i] = b.getInt(); eRel[i] = b.getInt(); eKnown[i] = b.getLong(); b.getInt() } }
        val seedFirst = HashMap<Int, Int>()
        for (i in nEdges - 1 downTo 0) seedFirst[eSeed[i]] = i
        val extraFile = System.getenv("ENGINE_CROWD_EXTRA")?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.isFile }
        val nExtra = ((extraFile?.length() ?: 0L) / 20).toInt()
        val xSeed = IntArray(nExtra); val xRel = IntArray(nExtra)
        extraFile?.let { f -> map(f).let { b -> for (i in 0 until nExtra) { xSeed[i] = b.getInt(); xRel[i] = b.getInt(); b.getLong(); b.getInt() } } }
        val xFirst = HashMap<Int, Int>()
        for (i in nExtra - 1 downTo 0) xFirst[xSeed[i]] = i
        // Of the songs heard before each start that have a list at all, how many took the second source's.
        var seedsWithList = 0L; var seedsFromExtra = 0L
        val mergeExtra = System.getenv("ENGINE_CROWD_EXTRA_MODE") == "merge"

        val index = File(dir, "index.tsv").readLines().filter { it.isNotBlank() }.map { l -> l.split('\t').let { Triple(it[0].toInt(), it[1].toLong(), it[2].toInt()) } }
        val events = File(dir, "events.tsv").readLines().filter { it.isNotBlank() }.map { l -> l.split('\t').let { Event(it[0].toInt(), it[1].toLong(), it[2].toInt(), it[3] == "1") } }.groupBy { it.user }
        val listeners = index.let { all -> if (userLimit != null && userLimit < all.size) (0 until userLimit).map { all[(it.toLong() * all.size / userLimit).toInt()] } else all }
        val plays = map(File(dir, "plays.bin"))
        val tallies = arms.associateWith { Tally() }
        val recall = PoolRecall()
        var poolNanos = 0L
        var originCards = 0L; var originsDiffer = 0L

        for ((user, first, count) in listeners) {
            val ts = LongArray(count); val song = IntArray(count)
            plays.position((first * 16).toInt())
            for (i in 0 until count) { ts[i] = plays.getLong(); song[i] = plays.getInt(); plays.getInt() }
            // One session per run of plays less than half an hour apart, as the bake-off cuts them.
            var session = 0L
            val listens = ArrayList<ListenRow>(count)
            for (i in 0 until count) {
                if (i > 0 && ts[i] - ts[i - 1] > GAP_MS) session++
                listens += ListenRow("s${song[i]}", ts[i], ts[i] + PLAY_MS, PLAY_MS, PLAY_MS, EndReason.ENDED, 0, 0, session, 0)
            }
            // Every play time of each song, for the week after a row.
            val playsOf = HashMap<Int, MutableList<Long>>()
            for (i in 0 until count) playsOf.getOrPut(song[i]) { ArrayList() } += ts[i]
            fun playedWithin(id: Int, from: Long, to: Long): Boolean {
                val times = playsOf[id] ?: return false
                val k = lowerBound(times, from)
                return k < times.size && times[k] < to
            }
            val mine = events[user].orEmpty().let { all -> if (evalLimit != null && evalLimit < all.size) (0 until evalLimit).map { all[(it.toLong() * all.size / evalLimit).toInt()] } else all }
            for (ev in mine) {
                val k = lowerBound(ts, ev.t)
                if (k == 0) continue
                val heard = HashSet<Int>()
                for (i in 0 until k) heard += song[i]
                val songs = HashMap<String, SongRow>(heard.size * 3)
                val edges = ArrayList<Edge>()
                fun songRow(id: Int) = songs.getOrPut("s$id") { SongRow("s$id", "s$id", artistOf.getOrNull(id)?.takeIf { it >= 0 }?.let { "a$it" }, artistOf.getOrNull(id)?.takeIf { it >= 0 }?.let { "a$it" }) }
                for (id in heard) {
                    songRow(id)
                    val xFrom = xFirst[id]
                    if (xFrom != null) {
                        var j = xFrom
                        while (j < nExtra && xSeed[j] == id) { songRow(xRel[j]); edges += Edge("s$id", "s${xRel[j]}", Provenance.LASTFM); j++ }
                        seedsWithList++; seedsFromExtra++
                        if (!mergeExtra) continue
                    }
                    val from = seedFirst[id] ?: continue
                    if (xFrom == null) seedsWithList++
                    var j = from
                    while (j < nEdges && eSeed[j] == id) {
                        if (eKnown[j] <= ev.t) { songRow(eRel[j]); edges += Edge("s$id", "s${eRel[j]}") }
                        j++
                    }
                }
                val input = EngineInput(ev.t, songs, listens.subList(0, k), edges, bucket = dayPartBucket(ev.t, 0), tzOffsetMin = 0)
                val target = "s${ev.target}"
                val p0 = System.nanoTime()
                val pool = PoolSources.pool(input)
                recall.add(pool, target, ev.new)
                poolNanos += System.nanoTime() - p0
                for (arm in arms) {
                    val tally = tallies.getValue(arm)
                    val t0 = System.nanoTime()
                    val row = EngineRow.build(input, p = arm.p, random = Random(ev.user * 1_000_003L + ev.t), stored = arm.lean)
                    tally.nanos += System.nanoTime() - t0
                    // Step 3: every card's origins, worked out by the build for its cards alone, are the pool's for its song.
                    for (c in row.cards + row.pool) { originCards++; if (c.origins != (pool[c.songId]?.origins ?: 0)) originsDiffer++ }
                    val ids = row.cards.map { it.songId }
                    val rank = ids.indexOf(target)
                    val cardSongs = row.cards.map { it.songId.substring(1).toInt() }
                    val newCards = cardSongs.count { it !in heard }
                    val newWeek = cardSongs.count { it !in heard && playedWithin(it, ev.t, ev.t + WEEK_MS) }
                    val famWeek = cardSongs.count { it in heard && playedWithin(it, ev.t, ev.t + WEEK_MS) }
                    tally.events++; tally.cards += ids.size; tally.newCards += newCards
                    tally.newWeek += newWeek; tally.famCards += ids.size - newCards; tally.famWeek += famWeek
                    if (ev.new) tally.newTargets++
                    val u = tally.perUser.getOrPut(user) { IntArray(2) }
                    u[0]++
                    for (c in row.cards) tally.laneCards[c.lane.ordinal]++
                    if (rank >= 0) {
                        tally.hits++; u[1]++
                        if (ev.new) tally.newHits++
                        tally.laneHits[row.cards[rank].lane.ordinal]++
                    }
                    out?.println("$user\t${ev.t}\t${if (ev.new) 1 else 0}\t${arm.name}\t$rank\t${if (rank >= 0) row.cards[rank].lane.name else "-"}\t$newCards\t${ids.size}\t$newWeek\t$famWeek")
                }
            }
        }
        out?.close()
        val secs = (System.nanoTime() - started) / 1e9
        println("crowd: ${listeners.size} listeners, ${"%.0f".format(secs)} s, ${nEdges} related rows; hit = the session's first song in the row of twenty")
        if (extraFile != null) println("  second source: ${extraFile.name}, $nExtra rows for ${xFirst.size} songs, ${if (mergeExtra) "beside" else "in place of"} the crowd's own; it gave the list of %.1f%% of the seeds with one".format(100.0 * seedsFromExtra / maxOf(1L, seedsWithList)))
        for ((arm, t) in tallies) {
            val perUser = t.perUser.values.map { it[1].toDouble() / it[0] }
            println("  %-9s hit@20 %.3f over %d starts, mean per listener %.3f, new songs found %d of %d new starts, new cards a row %.1f of %.1f, build %.0f ms".format(
                arm.name, t.hits.toDouble() / t.events, t.events, perUser.average(), t.newHits, t.newTargets, t.newCards.toDouble() / t.events, t.cards.toDouble() / t.events, t.nanos / 1e6 / t.events))
            println("    within a week: %.1f%% of new cards played, %.1f%% of familiar cards played again".format(100.0 * t.newWeek / maxOf(1L, t.newCards), 100.0 * t.famWeek / maxOf(1L, t.famCards)))
            println("    by lane: " + Lane.entries.joinToString(", ") { "${it.name.lowercase()} ${t.laneHits[it.ordinal]} hits of ${t.laneCards[it.ordinal]} cards" })
        }
        print(recall.report("  pool, every list the phone would hold, built in %.1f ms a start".format(poolNanos / 1e6 / maxOf(1, recall.starts))))
        println("  cards and pool cards of every arm: $originCards, of them $originsDiffer with origins other than the pool's for their song")
        assertEquals("cards whose origins are not the pool's", 0L, originsDiffer)
    }

    private fun map(f: File) = RandomAccessFile(f, "r").use { it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length()).order(ByteOrder.LITTLE_ENDIAN) }

    private fun readInts(f: File): IntArray = map(f).let { b -> IntArray((f.length() / 4).toInt()) { b.getInt() } }

    /** The first index whose start is at or after [t]. */
    private fun lowerBound(ts: LongArray, t: Long): Int {
        var lo = 0; var hi = ts.size
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (ts[mid] < t) lo = mid + 1 else hi = mid }
        return lo
    }

    private fun lowerBound(ts: List<Long>, t: Long): Int {
        var lo = 0; var hi = ts.size
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (ts[mid] < t) lo = mid + 1 else hi = mid }
        return lo
    }

    private companion object {
        const val GAP_MS = 30 * 60_000L
        const val WEEK_MS = 7 * 86_400_000L
        /** A scrobble is a song heard well; its length is unknown, so every play is three minutes and twenty seconds, heard whole. */
        const val PLAY_MS = 200_000L
    }
}
