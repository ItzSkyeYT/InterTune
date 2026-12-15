/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.constants.SimilarSource
import java.util.TimeZone

/**
 * The engine's input kept between builds and brought up to date with what changed since, instead of read again whole
 * (12 Dec 2026, his "refreshing to get new songs in quick picks IS TOO SLOW"; experiments/features/speed-1203/
 * RESULTS-home-fast.md). EngineLoader.load reads every song and every edge, the biggest read on Home: about half a
 * second on a PC for a library of 66,000 songs and 140,000 edges, seconds on a phone, and a pull of the engine's row paid
 * it every time. Kept here, a build reads only what is new:
 * - the songs written since (a new row, or one replaced: the song table's rowid only grows), and every song liked, saved
 *   to the library or downloaded now, so a like, an unlike, a save or a download counts at the very next build;
 * - the lists of the seeds with an edge written since (a list fetched or replaced: the edge id only grows), each read
 *   again whole and put in place of the one kept, so the songs related to what was just played are there;
 * - the listens, through the caller's [Reads.listens] (HomeViewModel's reads only the new and the still open ones), and
 *   the rows of the songs played since the last build and of the one playing then, read again: the player changes a
 *   song's row in place as it plays (a title or an artist it fetched), with no new rowid (a review, 12 Dec 2026);
 * - the small parts whole: the exclusions (and the songs YouTube no longer serves), the version links, the cards seen in
 *   the last 14 days, the seeds of the last 3 hours, the part of the day.
 *
 * Read whole: the first time; under another [Key] (where similar songs come from, the files' twins switch); when the song
 * or edge mark has gone back (rows deleted at the top, a database put back); when the files' twins changed, or one of
 * their files can no longer play or can again (every edge to its YouTube twin points
 * elsewhere then); when more than [MOST_SEEDS] lists changed at once (a catch-up), or more than [MOST_PLAYED] songs were
 * played since (listens brought in at once); after [forget]; and once
 * [wholeReadDue], past [maxAgeMs], which the caller does off the build's way. Each seed's edges come in the order the
 * whole read gives them; only the order of the seeds in the list can differ, which nothing reads (each reader groups by
 * seed or counts). A list emptied with no new one written and a song deleted wait for the next whole read: neither adds
 * anything a build could offer, and a card for a song gone is dropped where the row's songs are read, as today. So does a
 * song changed in place that was not played, or whose play failed (an artist renamed changes every song of theirs: those
 * played are read again).
 *
 * Not thread-safe: the caller holds one lock around it (HomeViewModel.engineInputLock).
 */
class EngineInputKeeper(private val reads: Reads, private val maxAgeMs: Long = MAX_AGE_MS) {

    /** What the input is read under: another one is a whole read. */
    data class Key(val mode: SimilarSource, val twins: Boolean)

    /** What a build needs of the database, EngineLoader's queries (EngineLoader.KeptReads); the tests stand in with JDBC. */
    interface Reads {
        /** The whole input at [now] under [key], as EngineLoader.load reads it. */
        fun whole(now: Long, key: Key): EngineInput

        /** The song table's newest rowid, 0 with none. */
        fun songMark(): Long

        /** The newest edge's id, 0 with none. */
        fun edgeMark(): Long

        /** The songs written after the song mark was [after], as input rows, [gone] the songs YouTube no longer serves. */
        fun songsAfter(after: Long, gone: Set<String>): List<SongRow>

        /** Every song liked, in the library or downloaded now, as input rows. */
        fun flagged(gone: Set<String>): List<SongRow>

        /** [ids]' rows, read again: a song that YouTube stopped or started serving again, a song played. */
        fun songs(ids: Collection<String>, gone: Set<String>): List<SongRow>

        /** The seeds with an edge written after the edge mark was [after]. */
        fun seedsAfter(after: Long): List<String>

        /** [seeds]' edges under [key], each seed's in the whole read's order, the files' twins not yet applied. */
        fun edgesOf(seeds: List<String>, key: Key): List<Edge>

        /** The files matched to YouTube songs (LocalTwins), every one; read only under [Key.twins]. */
        fun twins(): List<LocalTwins.Twin>

        /** The exclusions in force at [now]: the songs YouTube no longer serves, and the others (EngineLoader.splitGone). */
        fun exclusions(now: Long): Pair<Set<String>, List<ExclusionRow>>

        /** Every listen as a build reads it at [now] (EngineListens.forBuild). */
        fun listens(now: Long): List<ListenRow>

        fun versionLinks(): List<VersionLink>

        fun seen(since: Long): List<SeenCard>

        fun pastSeeds(since: Long): List<PastSeeds>
    }

    /**
     * What was read, and where each part goes on from. Never changed once made: an update makes a new one, so a [State]
     * handed out ([state]) can be written to a snapshot (EngineInputSnapshot) while builds go on.
     */
    class State(
        val key: Key,
        /** When it was read whole: the [MAX_AGE_MS] rule counts from here, also for a state restored from a snapshot. */
        val readAt: Long,
        val songs: Map<String, SongRow>,
        val edges: List<Edge>,
        val songMark: Long,
        val edgeMark: Long,
        val flagged: Set<String>,
        val gone: Set<String>,
        val twins: List<LocalTwins.Twin>,
        /** Each matched YouTube id's file, as the edges were pointed with it (LocalTwins.files). */
        val files: Map<String, String>,
        /** The newest listen read: its song and the songs of every listen after it are read again at the next build. */
        val listenMark: Long,
    )

    /** Written under the caller's lock; read without it only to tell whether a whole read is due. */
    @Volatile
    private var kept: State? = null

    /** How the last [get] read: for the timing lines and the tests. */
    var lastRead: Read = Read.NONE
        private set

    enum class Read { NONE, WHOLE, UPDATED }

    /** The input at [now] under [key]: kept and brought up to date, or read whole when it must be. */
    fun get(now: Long, key: Key): EngineInput {
        val k = kept
        if (k == null || k.key != key) return whole(now, key)
        val twins = if (key.twins) reads.twins() else emptyList()
        if (twins != k.twins) return whole(now, key)
        // Each mark before what it marks is read: a write landing during the read is read again next time.
        val songMark = reads.songMark()
        val edgeMark = reads.edgeMark()
        // A mark gone back: rows at the top deleted, or the table replaced (a backup put back under a snapshot): whole.
        if (songMark < k.songMark || edgeMark < k.edgeMark) return whole(now, key)
        val seeds = if (edgeMark > k.edgeMark) reads.seedsAfter(k.edgeMark) else emptyList()
        if (seeds.size > MOST_SEEDS) return whole(now, key)
        val (gone, exclusions) = reads.exclusions(now)
        // The listens before the songs: each song played since the last build, and the one playing then, is read again
        // below, after its listen, so a row the player changed as it played is the row the build gets.
        val listens = reads.listens(now)
        val played = HashSet<String>()
        for (l in listens) if (l.id >= k.listenMark) played += l.songId
        if (played.size > MOST_PLAYED) return whole(now, key)

        // The songs, copied once if anything in them changed: an input handed to a build is never changed under it.
        var songs: HashMap<String, SongRow>? = null
        fun put(row: SongRow) {
            (songs ?: HashMap(k.songs).also { songs = it })[row.id] = row
        }
        fun songOf(id: String): SongRow? = (songs ?: k.songs)[id]
        if (songMark > k.songMark) for (row in reads.songsAfter(k.songMark, gone)) put(row)
        val flagged = reads.flagged(gone).associateBy { it.id }
        for (id in k.flagged + flagged.keys) {
            val was = songOf(id)
            val next = flagged[id] ?: was?.copy(liked = false, likedAt = null, inLibrary = false, downloaded = false) ?: continue
            if (next != was) put(next)
        }
        val turned = (gone - k.gone) + (k.gone - gone)
        val again = turned + played
        if (again.isNotEmpty()) for (row in reads.songs(again, gone)) if (row != songOf(row.id)) put(row)
        val songsNow: Map<String, SongRow> = songs ?: k.songs
        // A file that can no longer play (or can again) changes where every edge to its YouTube twin points: whole.
        val files = if (key.twins) LocalTwins.files(twins) { songsNow[it]?.playable == true } else emptyMap()
        if (files != k.files) return whole(now, key)

        var edges = k.edges
        if (seeds.isNotEmpty()) {
            val fresh = LocalTwins.apply(reads.edgesOf(seeds, key), files)
            val replaced = seeds.toHashSet()
            edges = ArrayList<Edge>(k.edges.size + fresh.size).apply {
                for (e in k.edges) if (e.seedId !in replaced) add(e)
                addAll(fresh)
            }
        }
        kept = State(key, k.readAt, songsNow, edges, maxOf(songMark, k.songMark), maxOf(edgeMark, k.edgeMark), flagged.keys, gone, twins, files,
            maxOf(k.listenMark, listenMarkOf(listens)))
        lastRead = Read.UPDATED
        return assemble(now, songsNow, listens, edges, exclusions)
    }

    /** Whether a whole read is due: none yet, or the one kept is older than [maxAgeMs]. */
    fun wholeReadDue(now: Long): Boolean = kept.let { it == null || now - it.readAt > maxAgeMs }

    /** Whether the next [get] under [key] reads whole: nothing kept yet, or kept under another key. */
    fun readsWhole(key: Key): Boolean = kept.let { it == null || it.key != key }

    /** What is kept goes: the next [get] reads whole. */
    fun forget() {
        kept = null
    }

    /** What is kept now, for a snapshot that outlives the process (EngineInputSnapshot); null with nothing kept. */
    fun state(): State? = kept

    /**
     * A state kept by an earlier process (EngineInputSnapshot) put in place, as if this keeper had read it whole at its
     * [State.readAt] and brought it up to date since: the next [get] reads only what changed after it, by the same marks
     * and rules, and reads whole where they say so ([MAX_AGE_MS] from its own whole read, another key, a mark gone back).
     * The caller restores the listen log the state's listens were read through along with it (ListenLog.restore).
     */
    fun restore(state: State) {
        kept = state
        lastRead = Read.NONE
    }

    /** A whole read now, kept for the next [get]: the first, or one the caller asks for off a build's way. */
    fun whole(now: Long, key: Key): EngineInput {
        // Before the read, as the marks: a song gone or back during it is read again next time.
        val songMark = reads.songMark()
        val edgeMark = reads.edgeMark()
        val gone = reads.exclusions(now).first
        val twins = if (key.twins) reads.twins() else emptyList()
        val input = reads.whole(now, key)
        val flagged = input.songs.values.filter { it.liked || it.inLibrary || it.downloaded }.mapTo(HashSet()) { it.id }
        val files = if (key.twins) LocalTwins.files(twins) { input.songs[it]?.playable == true } else emptyMap()
        kept = State(key, now, input.songs, input.edges, songMark, edgeMark, flagged, gone, twins, files, listenMarkOf(input.listens))
        lastRead = Read.WHOLE
        return input
    }

    private fun listenMarkOf(listens: List<ListenRow>): Long = listens.maxOfOrNull { it.id } ?: 0L

    private fun assemble(now: Long, songs: Map<String, SongRow>, listens: List<ListenRow>, edges: List<Edge>, exclusions: List<ExclusionRow>): EngineInput {
        val tz = TimeZone.getDefault().getOffset(now) / 60_000
        return EngineInput(
            now = now,
            songs = songs,
            listens = listens,
            edges = edges,
            versionLinks = reads.versionLinks(),
            seen = reads.seen(now - SEEN_DAYS * DAY_MS),
            exclusions = exclusions,
            pastSeeds = reads.pastSeeds(now - PAST_SEEDS_MS),
            bucket = dayPartBucket(now, tz),
            tzOffsetMin = tz,
        )
    }

    companion object {
        /** Past this, a whole read is due: what a kept input may have missed (a list emptied, a song gone) comes back. */
        const val MAX_AGE_MS = 6 * 3_600_000L

        /** More lists than this changed at once (a catch-up of similar songs): one whole read is cheaper. */
        const val MOST_SEEDS = 2_000

        /** More songs than this played since the last build (listens brought in at once): one whole read is cheaper. */
        const val MOST_PLAYED = 2_000

        /** EngineLoader.load's windows: the cards seen in 14 days, the seeds of the last 3 hours. */
        const val SEEN_DAYS = 14L
        const val PAST_SEEDS_MS = 3 * 3_600_000L
        private const val DAY_MS = 86_400_000L
    }
}
