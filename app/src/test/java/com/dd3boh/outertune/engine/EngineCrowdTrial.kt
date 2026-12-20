/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.constants.EndReason
import com.dd3boh.outertune.engine.rank.LtrArm
import com.dd3boh.outertune.engine.rank.LtrDump
import com.dd3boh.outertune.recs.CandidatePool
import com.dd3boh.outertune.recs.Origin
import com.dd3boh.outertune.recs.PoolRecall
import com.dd3boh.outertune.recs.Pooled
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.Locale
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
 *
 * `ENGINE_CROWD_PROBE=<file>` (step 4, 3 Dec 2026): at every start whose song is new to the listener and in the pool, one
 * line on the first arm's row: whether it placed the song, which of its lanes held it at what place, its features, and
 * what each candidate signal for new songs says of it against every other new song of the pool and of its lane
 * ([probeLine]). For choosing the one signal step 4 tries; nothing is judged by it.
 *
 * Since step 7 (4 Dec 2026) the probe also says, for each lane that held the song inside its quota while the row left it
 * out, which rule of the assembly kept it out ([StopReasons], from what the assembly tells [TargetTrace]).
 *
 * `ENGINE_CROWD_HOP2=all,50,10` (step 5, 4 Dec 2026): two steps out. At every start the pool is built again with the
 * related lists of the related songs ([SecondHop]): of the songs the lists of every song heard name ("all"), or of the
 * last N songs heard; each such song not heard is one more list a phone would ask for. Its recall is printed beside the
 * pool's own, with its size, the time it takes, and how many of the songs asked about have a list in the crowd's data at
 * all (the rest bring nothing here, so the gain is a floor). `ENGINE_CROWD_ARMS=none` builds no row, for a run that only
 * measures pools.
 *
 * Track B, the learned ranker (STEP-LTR.md, 4 Dec 2026): an arm LTR... is built by rank/LtrArm from the same input and pool,
 * and `ENGINE_CROWD_LTR_DUMP=<dir>` with `ENGINE_CROWD_LTR_SPLIT=<split.tsv>` writes the trainer's data at the starts
 * rank/LtrDump picks (run it with ENGINE_CROWD_EVALS unset and ENGINE_CROWD_ARMS=none).
 */
class EngineCrowdTrial {
    private class Event(val user: Int, val t: Long, val target: Int, val new: Boolean)

    /** A lean, or MIX, with changes: see [TrialArm]. */
    private class Arm(val name: String) {
        val lean: Lean = TrialArm.lean(name)
        val p: EngineParams = TrialArm.params(name)
        val learned = TrialArm.learned(name)
    }

    /** One way of going two steps out (ENGINE_CROWD_HOP2): from every song heard, or from the last [recent] heard. */
    private class Hop(name: String) {
        val recent: Int? = if (name == "all") null else name.toInt()
        val label = if (recent == null) "every song heard" else "the last $recent songs heard"
        val recall = PoolRecall()
        var nanos = 0L; var asked = 0L; var withList = 0L; var lifted = 0; var liftedPlayedArtist = 0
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
        val arms = (System.getenv("ENGINE_CROWD_ARMS")?.takeIf { it.isNotBlank() } ?: "AUTO,FAMILIAR").takeIf { it != "none" }?.split(',')?.map { Arm(it.trim()) }.orEmpty()
        val hops = System.getenv("ENGINE_CROWD_HOP2")?.takeIf { it.isNotBlank() }?.split(',')?.map { Hop(it.trim()) }.orEmpty()
        val userLimit = System.getenv("ENGINE_CROWD_USERS")?.toIntOrNull()
        val evalLimit = System.getenv("ENGINE_CROWD_EVALS")?.toIntOrNull()
        val out = System.getenv("ENGINE_CROWD_OUT")?.takeIf { it.isNotBlank() }?.let { File(it).printWriter() }
        val probe = System.getenv("ENGINE_CROWD_PROBE")?.takeIf { it.isNotBlank() }?.let { File(it).printWriter() }
        probe?.println(PROBE_HEADER)
        val ltrDump = System.getenv("ENGINE_CROWD_LTR_DUMP")?.takeIf { it.isNotBlank() }?.let {
            LtrDump(File(it), File(System.getenv("ENGINE_CROWD_LTR_SPLIT")), System.getenv("ENGINE_CROWD_LTR_EVERY")?.toIntOrNull() ?: 3)
        }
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
        // For the probe since step 6: how many of the crowd's own lists named each song by a time, and when each song first
        // turned up in them at all (as a list's song or as the song it is of).
        val named = if (probe == null) null else NewSongSignals.Named.of(artistOf.size, eRel, eKnown)
        val firstSeen = if (probe == null) LongArray(0) else LongArray(artistOf.size) { Long.MAX_VALUE }.also { f ->
            for (j in 0 until nEdges) { if (eKnown[j] < f[eSeed[j]]) f[eSeed[j]] = eKnown[j]; if (eKnown[j] < f[eRel[j]]) f[eRel[j]] = eKnown[j] }
        }
        // Of the songs heard before each start that have a list at all, how many took the second source's.
        var seedsWithList = 0L; var seedsFromExtra = 0L
        val mergeExtra = System.getenv("ENGINE_CROWD_EXTRA_MODE") == "merge"
        // The bit the second source's edges carry: Last.fm's by default, as on 20 Nov; ENGINE_CROWD_EXTRA_BIT=512 tags
        // them as the played-together lists' own list (Provenance.TOGETHER), the way the app loads those (20 Dec 2026).
        val extraBit = System.getenv("ENGINE_CROWD_EXTRA_BIT")?.toIntOrNull() ?: Provenance.LASTFM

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
            for ((j, ev) in mine.withIndex()) {
                // A run that only writes the learned ranker's data skips the starts it does not write.
                if (arms.isEmpty() && hops.isEmpty() && ltrDump != null && !ltrDump.wants(user, j, mine.size)) continue
                val k = lowerBound(ts, ev.t)
                if (k == 0) continue
                val heard = HashSet<Int>()
                for (i in 0 until k) heard += song[i]
                val songs = HashMap<String, SongRow>(heard.size * 3)
                val edges = ArrayList<Edge>()
                fun rowOf(id: Int) = SongRow("s$id", "s$id", artistOf.getOrNull(id)?.takeIf { it >= 0 }?.let { "a$it" }, artistOf.getOrNull(id)?.takeIf { it >= 0 }?.let { "a$it" })
                fun songRow(id: Int) = songs.getOrPut("s$id") { rowOf(id) }
                for (id in heard) {
                    songRow(id)
                    val xFrom = xFirst[id]
                    if (xFrom != null) {
                        var j = xFrom
                        while (j < nExtra && xSeed[j] == id) { songRow(xRel[j]); edges += Edge("s$id", "s${xRel[j]}", extraBit); j++ }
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
                ltrDump?.add(user, j, mine.size, ev.t, ev.target, ev.new, input, pool, song, ts, k)
                for (arm in arms) {
                    val tally = tallies.getValue(arm)
                    val trace = if (probe != null && arm === arms[0] && ev.new && target in pool) TargetTrace(target) else null
                    val t0 = System.nanoTime()
                    val row = if (LtrArm.handles(arm.name)) LtrArm.build(arm.name, input, pool, Random(ev.user * 1_000_003L + ev.t), "$user")
                        else EngineRow.build(input, p = arm.p, random = Random(ev.user * 1_000_003L + ev.t), stored = arm.lean, trace = trace, learned = arm.learned)
                    tally.nanos += System.nanoTime() - t0
                    if (trace != null) probe!!.println(probeLine(ev, input, pool, row, trace, arm.p, heard, song, ts, k, artistOf, named!!, firstSeen))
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
                // Step 5: the pool again with the related lists of the related songs, a song's list taken as the heard
                // songs' are (the second source's in place of the crowd's own, or beside it), known at the start.
                if (hops.isNotEmpty()) {
                    val heardIds = heard.mapTo(HashSet(heard.size * 2)) { "s$it" }
                    for (h in hops) {
                        val asked = SecondHop.firstHop(input.edges, h.recent?.let { SecondHop.lastHeard(input.listens, it) } ?: heardIds, heardIds)
                        val songs2 = HashMap(songs)
                        val edges2 = ArrayList<Edge>(input.edges.size + asked.size * 5)
                        edges2 += input.edges
                        var withList = 0
                        for (a in asked) {
                            val id = a.substring(1).toInt()
                            val before = edges2.size
                            val xFrom = xFirst[id]
                            if (xFrom != null) {
                                var j = xFrom
                                while (j < nExtra && xSeed[j] == id) { songs2.getOrPut("s${xRel[j]}") { rowOf(xRel[j]) }; edges2 += Edge(a, "s${xRel[j]}", extraBit); j++ }
                            }
                            val from = seedFirst[id]
                            if (from != null && (xFrom == null || mergeExtra)) {
                                var j = from
                                while (j < nEdges && eSeed[j] == id) {
                                    if (eKnown[j] <= ev.t) { songs2.getOrPut("s${eRel[j]}") { rowOf(eRel[j]) }; edges2 += Edge(a, "s${eRel[j]}") }
                                    j++
                                }
                            }
                            if (edges2.size > before) withList++
                        }
                        val h0 = System.nanoTime()
                        val pool2 = PoolSources.pool(input.copy(songs = songs2, edges = edges2))
                        h.nanos += System.nanoTime() - h0
                        h.recall.add(pool2, target, ev.new)
                        h.asked += asked.size; h.withList += withList
                        if (ev.new && target !in pool && target in pool2) {
                            h.lifted++
                            if (pool2[target]!!.from(Origin.ARTIST_SONGS)) h.liftedPlayedArtist++
                        }
                    }
                }
            }
        }
        out?.close()
        probe?.close()
        ltrDump?.close()
        val secs = (System.nanoTime() - started) / 1e9
        println("crowd: ${listeners.size} listeners, ${"%.0f".format(secs)} s, ${nEdges} related rows; hit = the session's first song in the row of twenty")
        ltrDump?.let { println("  learned ranker's data: ${it.dumped} starts written, %.1f ms a start".format(it.nanos / 1e6 / maxOf(1, it.dumped))) }
        if (extraFile != null) println("  second source: ${extraFile.name}, $nExtra rows for ${xFirst.size} songs, ${if (mergeExtra) "beside" else "in place of"} the crowd's own; it gave the list of %.1f%% of the seeds with one".format(100.0 * seedsFromExtra / maxOf(1L, seedsWithList)))
        for ((arm, t) in tallies) {
            val perUser = t.perUser.values.map { it[1].toDouble() / it[0] }
            println("  %-9s hit@20 %.3f over %d starts, mean per listener %.3f, new songs found %d of %d new starts, new cards a row %.1f of %.1f, build %.0f ms".format(
                arm.name, t.hits.toDouble() / t.events, t.events, perUser.average(), t.newHits, t.newTargets, t.newCards.toDouble() / t.events, t.cards.toDouble() / t.events, t.nanos / 1e6 / t.events))
            println("    within a week: %.1f%% of new cards played, %.1f%% of familiar cards played again".format(100.0 * t.newWeek / maxOf(1L, t.newCards), 100.0 * t.famWeek / maxOf(1L, t.famCards)))
            println("    by lane: " + Lane.entries.joinToString(", ") { "${it.name.lowercase()} ${t.laneHits[it.ordinal]} hits of ${t.laneCards[it.ordinal]} cards" })
        }
        LtrArm.report()?.let(::println)
        print(recall.report("  pool, every list the phone would hold, built in %.1f ms a start".format(poolNanos / 1e6 / maxOf(1, recall.starts))))
        for (h in hops) {
            val starts = maxOf(1, h.recall.starts)
            print(h.recall.report("  two steps out, with the related lists of the songs the lists of ${h.label} name, built in %.1f ms a start".format(h.nanos / 1e6 / starts)))
            println("    asked about: %.1f songs a start (each one list a phone would fetch), %.1f%% of them with a list in the crowd's data; new songs brought in only by the second hop: %d (%d of them by an artist the listener plays)".format(
                h.asked.toDouble() / starts, 100.0 * h.withList / maxOf(1L, h.asked), h.lifted, h.liftedPlayedArtist))
        }
        println("  cards and pool cards of every arm: $originCards, of them $originsDiffer with origins other than the pool's for their song")
        assertEquals("cards whose origins are not the pool's", 0L, originsDiffer)
    }

    /**
     * The probe's line for one start whose song [ev] names is new and in [pool]: see [PROBE_HEADER]. Each candidate signal
     * is a number, higher better, for every new song of the pool: how many distinct sources offered it (agree), how many
     * songs heard before name it in a related list (vias), how few songs were heard since the latest of those (recent),
     * the votes of those songs weighed by how recently each was heard (recentVote, step 4's) and by Familiar first's
     * score (famVote), its best place in a related list (place); since step 6 also the listener's plays of its artist
     * (artistPlays), whether a song of the last session names it (lastSession), how few minutes ago the latest song naming
     * it was heard (minutes), how many of the crowd's lists named it by then (crowdPop: how far everyone had taken to it),
     * and how recently it first turned up in the crowd's lists at all (newer). For each [VIEWS] (a signal, or several in
     * turn), the songs that beat the target and that tie it, among the pool's new songs and among the candidates of the
     * lane that held it.
     */
    private fun probeLine(ev: Event, input: EngineInput, pool: CandidatePool, row: BuiltRow, trace: TargetTrace, p: EngineParams, heard: Set<Int>, song: IntArray, ts: LongArray, k: Int,
                          artistOf: IntArray, named: NewSongSignals.Named, firstSeen: LongArray): String {
        val target = "s${ev.target}"
        val lanes = trace.lanes
        // Distinct songs played since each heard song's last play: 0 for the last song played; and when that play was.
        val since = HashMap<String, Int>()
        val lastAt = HashMap<String, Long>()
        for (i in k - 1 downTo 0) { val id = "s${song[i]}"; if (id !in since) { since[id] = since.size; lastAt[id] = ts[i] } }
        // The last session's songs, and the listener's plays of each artist.
        val lastSessionId = input.listens[k - 1].sessionId
        val lastSession = HashSet<String>()
        for (i in k - 1 downTo 0) { if (input.listens[i].sessionId != lastSessionId) break; lastSession += "s${song[i]}" }
        val artistPlays = HashMap<Int, Int>()
        for (i in 0 until k) artistOf.getOrNull(song[i])?.takeIf { it >= 0 }?.let { artistPlays.merge(it, 1, Int::plus) }
        val stats = LibraryStats(input, p)
        val lists = listOf(Origin.YOUTUBE_RELATED, Origin.LASTFM_SIMILAR, Origin.LISTENBRAINZ_SIMILAR)
        val sourceBits = Origin.ALL_BITS and Origin.HEARD.bit.inv()
        val day = 86_400_000.0
        fun isNew(id: String) = id.substring(1).toInt() !in heard
        fun signals(e: Pooled): DoubleArray {
            val vias = LinkedHashSet<String>()
            for (o in lists) vias += e.vias(o)
            val newest = vias.minOfOrNull { since[it] ?: Int.MAX_VALUE } ?: Int.MAX_VALUE
            val best = lists.mapNotNull { e.bestRank(it) }.minOrNull() ?: 99
            val id = e.songId.substring(1).toInt()
            val minutes = vias.minOfOrNull { lastAt[it]?.let { at -> (ev.t - at) / 60_000.0 } ?: Double.MAX_VALUE } ?: Double.MAX_VALUE
            val seen = firstSeen.getOrElse(id) { Long.MAX_VALUE }
            return doubleArrayOf(
                Integer.bitCount(e.origins and sourceBits).toDouble(),
                vias.size.toDouble(),
                -minOf(newest, 100_000).toDouble(),
                vias.sumOf { 1.0 / (1 + (since[it] ?: 100_000)) },
                vias.sumOf { stats.songs[it]?.familiarScore ?: 0.0 },
                -best.toDouble(),
                (artistPlays[artistOf.getOrElse(id) { -1 }] ?: 0).toDouble(),
                if (vias.any { it in lastSession }) 1.0 else 0.0,
                -minOf(minutes, 1e9),
                named.at(id, ev.t).toDouble(),
                if (seen == Long.MAX_VALUE) -1e9 else -((ev.t - seen) / day),
            )
        }
        val all = HashMap<String, DoubleArray>()
        for (e in pool.all) if (isNew(e.songId)) all[e.songId] = signals(e)
        val t = all[target] ?: return "${ev.user}\t${ev.t}\tNOT_NEW"
        fun beat(among: Collection<DoubleArray>, keys: IntArray): String =
            NewSongSignals.beat(t, among, keys).let { (better, ties) -> "$better\t${ties - 1}" }
        // The target's features as the build saw them: its referrers among the build's seeds only, as x_seed counts them.
        val groups = VersionGroups(input.songs.values, input.versionLinks)
        val seeds = row.seeds.toHashSet()
        val referrers = HashMap<String, MutableList<String>>()
        for (e in input.edges) if (e.seedId in seeds) referrers.getOrPut(e.songId) { ArrayList() }.add(e.seedId)
        val x = Features.of(target, Features.Context(stats, groups, input, referrers, p))
        val artist = input.songs[target]?.artistId
        val artistRank = if (artist == null || (stats.artists[artist]?.strength ?: 0.0) <= 0) -1
            else stats.artists.values.count { it.strength > stats.artists.getValue(artist).strength }
        val rank = row.cards.indexOfFirst { it.songId == target }
        val cols = ArrayList<String>()
        cols += listOf("${ev.user}", "${ev.t}", "$rank", if (rank >= 0) row.cards[rank].lane.name else "-", "${pool[target]!!.origins}")
        cols += t.map(::f4)
        cols += listOf("${referrers[target]?.size ?: 0}", "$artistRank")
        cols += listOf(Features.SEED, Features.ART, Features.NOVEL, Features.CO, Features.CTX, Features.OVER).map { f4(x[it]) }
        cols += f4(Scorer.z(x, Weights.PRIORS))
        for ((_, keys) in VIEWS) cols += beat(all.values, keys)
        for (lane in listOf(Lane.RELATED, Lane.ARTIST, Lane.EXPLORE)) {
            val l = lanes[lane].orEmpty()
            val at = l.indexOfFirst { it.songId == target }
            cols += listOf("$at", "${l.size}", "${row.quotas[lane] ?: 0}")
            // Among the lane's new candidates, by each view: only where the lane held the target.
            val inLane = l.filter { isNew(it.songId) }.mapNotNull { all[it.songId] }
            for ((_, keys) in VIEWS) cols += if (at >= 0) beat(inLane, keys) else "-1\t-1"
        }
        val newCards = row.cards.filter { isNew(it.songId) }.mapNotNull { all[it.songId] }
        cols += listOf("${all.size}", "${newCards.size}")
        for (s in t.indices) cols += if (newCards.isEmpty()) "nan" else f4(newCards.map { it[s] }.average())
        // Step 7: for each lane that held it inside its quota while the row left it out, the rule that kept it out.
        for (lane in listOf(Lane.RELATED, Lane.ARTIST, Lane.EXPLORE)) {
            val at = lanes[lane].orEmpty().indexOfFirst { it.songId == target }
            cols += if (rank >= 0 || at < 0 || at >= (row.quotas[lane] ?: 0)) "-" else StopReasons.of(trace.seen[lane].orEmpty(), at)
        }
        return cols.joinToString("\t")
    }

    /**
     * The probe's trace (steps 4 and 7): the lanes just before the assembly, and every pick of a lane that holds [target],
     * seen from it ([StopReasons.Seen]), with the rule that kept it out named, and whether the cards it shared that rule
     * with were familiar ones (Again and Rediscover) or other new ones.
     */
    private class TargetTrace(val target: String) : EngineRow.LaneTrace {
        var lanes: Map<Lane, List<Candidate>> = emptyMap()
        val seen = HashMap<Lane, MutableList<StopReasons.Seen>>()

        override fun lanes(seeds: List<String>, lanes: Map<Lane, List<Candidate>>) {
            this.lanes = lanes; seen.clear()
        }

        override fun pick(lane: Lane, slot: Int, open: List<Candidate>, chosen: Candidate?, sampled: Boolean, breadth: Int, placed: List<Candidate>, blockedBy: (Candidate) -> Assembly.Block?) {
            val list = lanes[lane] ?: return
            val pos = list.indexOfFirst { it.songId == target }
            if (pos < 0) return
            val me = list[pos]
            val at = open.indexOfFirst { it === me }
            val chosenPos = if (chosen == null) -1 else list.indexOfFirst { it === chosen }
            val block = if (at >= 0) null else label(blockedBy(me), me, slot, placed)
            seen.getOrPut(lane) { ArrayList() } += StopReasons.Seen(sampled, chosenPos, at >= 0, at in 0 until breadth, block)
        }

        private fun familiar(c: Candidate) = c.lane == Lane.AGAIN || c.lane == Lane.REDISCOVER

        private fun label(b: Assembly.Block?, me: Candidate, slot: Int, placed: List<Candidate>): String = when (b) {
            null -> "narrowed by the split"
            Assembly.Block.GROUP -> "duplicate"
            Assembly.Block.ARTIST_CAP -> if (placed.any { it.artistId == me.artistId && familiar(it) }) "artist cap, familiar cards among them" else "artist cap, new cards only"
            Assembly.Block.COLUMN -> {
                val columns = EngineParams.DEFAULT.columns
                if (placed.withIndex().any { (i, c) -> i / columns == slot / columns && c.artistId == me.artistId && familiar(c) }) "one artist a column, a familiar card"
                else "one artist a column, a new card"
            }
            Assembly.Block.SEED_CAP -> "seed cap, the related lane's own"
        }
    }

    /** A number for the probe's file, with a point whatever the machine's language. */
    private fun f4(v: Double): String = String.format(Locale.ROOT, "%.4f", v)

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
        /** The probe's signals, in the order [probeLine] works them out: see there. */
        val SIGNALS = listOf("agree", "vias", "recent", "recentVote", "famVote", "place", "artistPlays", "lastSession", "minutes", "crowdPop", "newer")

        /** Each signal alone, then a few in turn (the second decides where the first ties): what the probe ranks songs by. */
        val VIEWS: List<Pair<String, IntArray>> = SIGNALS.mapIndexed { i, name -> name to intArrayOf(i) } + listOf(
            "recentVote>place", "recentVote>crowdPop", "recentVote>artistPlays", "lastSession>crowdPop",
        ).map { v -> v to v.split('>').map { SIGNALS.indexOf(it) }.toIntArray() }

        /** The probe's columns: see [probeLine]. */
        val PROBE_HEADER = (listOf("user", "t", "rank", "hitLane", "origins") + SIGNALS + listOf("seedsNaming", "artistRank",
            "x_seed", "x_art", "x_novel", "x_co", "x_ctx", "x_over", "z") + VIEWS.flatMap { (v, _) -> listOf("pool_${v}_better", "pool_${v}_ties") } +
            listOf("related", "artist", "explore").flatMap { lane -> listOf("${lane}_at", "${lane}_size", "${lane}_quota") + VIEWS.flatMap { (v, _) -> listOf("${lane}_${v}_better", "${lane}_${v}_ties") } } +
            listOf("poolNew", "rowNew") + SIGNALS.map { "rowNew_$it" } + listOf("related_stop", "artist_stop", "explore_stop")).joinToString("\t")
        const val GAP_MS = 30 * 60_000L
        const val WEEK_MS = 7 * 86_400_000L
        /** A scrobble is a song heard well; its length is unknown, so every play is three minutes and twenty seconds, heard whole. */
        const val PLAY_MS = 200_000L
    }
}
