/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.constants.SimilarSource
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.db.MusicDatabase
import com.dd3boh.outertune.db.entities.RelatedSongMap
import java.io.File
import java.util.TimeZone

/** One song as the engine needs it, straight from the database. */
data class EngineSongRow(
    val id: String,
    val title: String,
    val artistId: String?,
    val artistName: String?,
    val liked: Boolean,
    /** As Converters stored it: the local wall clock read as UTC. */
    val likedDate: Long?,
    val inLibrary: Long?,
    val isLocal: Boolean,
    val localPath: String?,
    /** As Converters stored it; set means downloaded. */
    val dateDownload: Long? = null,
)

/** [sources] is the edge's [Provenance] bits: 1 YouTube's list holds it, 2 Last.fm's, 3 both. */
data class EngineEdgeRow(val songId: String, val relatedSongId: String, val sources: Int)
data class EngineSeenRow(val songId: String, val visibleAt: Long)
data class EngineExclusionRow(val kind: Int, val targetId: String, val label: String, val reason: Int = 1)
data class EngineSeedsRow(val builtAt: Long, val seeds: String)

/**
 * Reads the whole engine input from Room in a handful of queries, on the calling (background)
 * thread. Nothing here scores anything: the engine takes plain rows so the JVM tests can feed it
 * the same shapes from a copy of a real database.
 */
object EngineLoader {
    /**
     * [mode] is where similar songs come from; the caller has already applied similarSourceOf. Its second source is
     * Last.fm's lists, or ListenBrainz's in their place with [listenBrainz] (Unreleased.LB_SIMILAR). With [localTwins]
     * (Unreleased.NEW_ENGINE and Similar songs for your files on), an edge to a YouTube song the listener has as a file
     * points at the file (LocalTwins).
     */
    fun load(
        database: MusicDatabase,
        now: Long = System.currentTimeMillis(),
        bucket: Int? = null,
        chip: Int = ContextChip.AUTO,
        mode: SimilarSource = SimilarSource.YOUTUBE,
        listenBrainz: Boolean = Unreleased.LB_SIMILAR,
        localTwins: Boolean = false,
        /** The listens as already read for [now] (KeptReads reads them a little at a time); null reads them here. */
        readListens: List<ListenRow>? = null,
        /**
         * The played-together lists (Unreleased.PLAYED_TOGETHER, PlayedTogether.edges): each seed's neighbours on the phone
         * become edges beside its own, the index built again from the songs read here. Null: the edges as stored.
         */
        together: PlayedTogetherEdges? = null,
    ): EngineInput {
        val tz = TimeZone.getDefault().getOffset(now) / 60_000
        val (gone, exclusions) = splitGone(database.engineExclusions(now))
        val songs = HashMap<String, SongRow>()
        for (r in database.engineSongs()) songs[r.id] = songRow(r, gone)
        // A row still open is the song playing now: it ends, for the engine's purposes, now. A play
        // that failed is left out.
        val listens = readListens ?: EngineListens.forBuild(database.engineListens(), now)
        val day = 86_400_000L
        val stored = when (mode) {
            SimilarSource.YOUTUBE -> database.engineEdges(0)
            SimilarSource.LASTFM -> database.engineEdges(if (listenBrainz) RelatedSongMap.SOURCE_LISTENBRAINZ else 1)
            SimilarSource.BOTH -> if (listenBrainz) database.engineEdgesAllListenBrainz() else database.engineEdgesAll()
        }.map { Edge(it.songId, it.relatedSongId, it.sources) }
        // Before the files' twins, so an edge to a song the listener has as a file points at the file here too.
        val edges = if (together == null) stored else together.also { it.reset(songs.values) }.merge(stored)
        return EngineInput(
            now = now,
            songs = songs,
            listens = listens,
            edges = if (!localTwins) edges else LocalTwins.apply(
                edges,
                LocalTwins.files(database.localTwins().map { LocalTwins.Twin(it.songId, it.youtubeId) }) { songs[it]?.playable == true },
            ),
            versionLinks = database.engineVersionLinks().map { VersionLink(it.songId, it.versionId) },
            seen = database.engineSeen(now - 14 * day).map { SeenCard(it.songId, it.visibleAt) },
            exclusions = exclusions,
            pastSeeds = database.engineRecentSeeds(now - 3 * 3_600_000L).map { PastSeeds(it.builtAt, parseSeeds(it.seeds)) },
            bucket = bucket ?: dayPartBucket(now, tz),
            tzOffsetMin = tz,
            chip = chip,
        )
    }

    /**
     * One song as the engine reads it: liked from when, and playable unless YouTube no longer serves it ([gone]) or it is
     * a file no longer there. The whole read's rule and a kept input's (EngineInputKeeper) alike.
     */
    fun songRow(r: EngineSongRow, gone: Set<String>): SongRow {
        val likedAt = r.likedDate?.let { storedLocalToInstant(it) }
        val playable = r.id !in gone && (!r.isLocal || r.localPath.isNullOrEmpty() || File(r.localPath).exists())
        return SongRow(r.id, r.title, r.artistId, r.artistName, r.liked, likedAt?.takeIf { r.liked }, r.inLibrary != null, r.isLocal, playable, r.dateDownload != null)
    }

    /**
     * What a kept input (EngineInputKeeper) reads, with [load]'s queries: the whole input, or only what changed. The
     * listens through a [ListenLog], so a build reads the rows new or still open since the last one, not the whole log.
     * Blocking, on the calling (background) thread; one caller at a time (HomeViewModel's input lock).
     */
    class KeptReads(
        private val database: MusicDatabase,
        private val listenBrainz: Boolean = Unreleased.LB_SIMILAR,
        /** The played-together lists when they are on and on the phone (PlayedTogether.edges), asked at each read. */
        private val together: () -> PlayedTogetherEdges? = { null },
    ) : EngineInputKeeper.Reads {
        /** The listens as last read, kept with the input; a snapshot (EngineInputSnapshot) keeps it too. */
        val log = ListenLog()

        override fun whole(now: Long, key: EngineInputKeeper.Key): EngineInput =
            load(database, now, mode = key.mode, listenBrainz = listenBrainz, localTwins = key.twins, readListens = listens(now), together = together())

        override fun songMark(): Long = database.engineSongMark()
        override fun edgeMark(): Long = database.engineEdgeMark()
        override fun songsAfter(after: Long, gone: Set<String>): List<SongRow> =
            database.engineSongsAfter(after).map { songRow(it, gone) }.also { rows -> together()?.add(rows) }
        override fun flagged(gone: Set<String>): List<SongRow> = database.engineSongsFlagged().map { songRow(it, gone) }

        override fun songs(ids: Collection<String>, gone: Set<String>): List<SongRow> =
            ids.chunked(IDS_AT_ONCE).flatMap { database.engineSongsByIds(it) }.map { songRow(it, gone) }

        override fun seedsAfter(after: Long): List<String> = database.engineSeedsAfter(after)

        override fun edgesOf(seeds: List<String>, key: EngineInputKeeper.Key): List<Edge> = seeds.chunked(IDS_AT_ONCE).flatMap { chunk ->
            when (key.mode) {
                SimilarSource.YOUTUBE -> database.engineEdgesOf(0, chunk)
                SimilarSource.LASTFM -> database.engineEdgesOf(if (listenBrainz) RelatedSongMap.SOURCE_LISTENBRAINZ else 1, chunk)
                SimilarSource.BOTH -> if (listenBrainz) database.engineEdgesAllListenBrainzOf(chunk) else database.engineEdgesAllOf(chunk)
            }
        }.map { Edge(it.songId, it.relatedSongId, it.sources) }.let { stored ->
            // As a whole read merges them; an input restored from a snapshot builds the index here, from the table, once.
            together()?.also { it.ensure { database.engineSongs().map { r -> songRow(r, emptySet()) } } }?.merge(stored) ?: stored
        }

        override fun twins(): List<LocalTwins.Twin> = database.localTwins().map { LocalTwins.Twin(it.songId, it.youtubeId) }
        override fun exclusions(now: Long): Pair<Set<String>, List<ExclusionRow>> = splitGone(database.engineExclusions(now))

        // A row still open is the song playing now: it ends, for the engine's purposes, now (as load reads them).
        override fun listens(now: Long): List<ListenRow> = EngineListens.forBuild(log.read(RoomListens(database)), now)

        override fun versionLinks(): List<VersionLink> = database.engineVersionLinks().map { VersionLink(it.songId, it.versionId) }
        override fun seen(since: Long): List<SeenCard> = database.engineSeen(since).map { SeenCard(it.songId, it.visibleAt) }
        override fun pastSeeds(since: Long): List<PastSeeds> = database.engineRecentSeeds(since).map { PastSeeds(it.builtAt, parseSeeds(it.seeds)) }

        private companion object {
            /** Host parameters per query: under the 999 older phones' SQLite allows. */
            const val IDS_AT_ONCE = 500
        }
    }

    /**
     * What the adaptive queue reads of the engine's input, in the service: the listen log, the songs
     * it names with the liked and the excluded ones ([EngineSql.SONGS_HEARD_OR_LIKED]), the
     * exclusions in force with their reasons, and the learned weights (EngineLearning.weights).
     *
     * No edges, version links, impressions or past seeds. [load] reads every song and every edge,
     * about a second and tens of megabytes on a library used for months: fine for Home now and then,
     * too much to repeat in the service while a radio plays. The edges the queue needs are one
     * seed's related list at a time, read where they are needed. Blocking, on the calling thread.
     */
    fun loadHeard(database: MusicDatabase, now: Long = System.currentTimeMillis(), log: ListenLog? = null): HeardRows {
        val tz = TimeZone.getDefault().getOffset(now) / 60_000
        // With [log], only the listens new since its last read and those still open then are
        // fetched, and the rest is the log as it was read: the same list, in id order (ListenLog).
        val rawListens = log?.read(RoomListens(database)) ?: database.engineListens()
        val all = database.engineExclusions(now)
        val (gone, exclusions) = splitGone(all)
        val songs = HashMap<String, SongRow>()
        for (r in database.engineSongsHeardOrLiked()) {
            val likedAt = r.likedDate?.let { storedLocalToInstant(it) }
            val playable = r.id !in gone && (!r.isLocal || r.localPath.isNullOrEmpty() || File(r.localPath).exists())
            songs[r.id] = SongRow(r.id, r.title, r.artistId, r.artistName, r.liked, likedAt?.takeIf { r.liked }, r.inLibrary != null, r.isLocal, playable, r.dateDownload != null)
        }
        val input = EngineInput(
            now = now,
            songs = songs,
            listens = EngineListens.forBuild(rawListens, now),
            edges = emptyList(),
            exclusions = exclusions,
            bucket = dayPartBucket(now, tz),
            tzOffsetMin = tz,
        )
        return HeardRows(input, all, Weights(database.engineWeights().associate { it.name to it.value.toDouble() }))
    }

    /** [ListenLog]'s reads, as the database answers them. */
    private class RoomListens(private val database: MusicDatabase) : ListenLog.Source {
        override fun all() = database.engineListensInOrder()
        override fun newOrOpen(after: Long, open: Collection<Long>) = database.engineListensNewOrOpen(after, open)
        override fun mark(upTo: Long, except: Collection<Long>) = database.engineListenMark(upTo, except)
    }

    /** What [loadHeard] read: the slim input, every exclusion in force with its reason and label, and the weights. */
    data class HeardRows(val input: EngineInput, val exclusions: List<EngineExclusionRow>, val weights: Weights)

    /**
     * The exclusions in force, with the songs YouTube no longer serves taken out and returned by id.
     *
     * A ban covers a song by its title and artist, so that its other uploads go with it. A song
     * that is gone must not: another upload of it is exactly what should be offered in its place.
     * So it is not an exclusion to the row at all, only a song that cannot be played, like a local
     * file that is no longer there.
     */
    fun splitGone(rows: List<EngineExclusionRow>): Pair<Set<String>, List<ExclusionRow>> {
        val (gone, others) = rows.partition { it.kind == 1 && it.reason == REASON_GONE }
        return gone.mapTo(HashSet()) { it.targetId } to others.map { ExclusionRow(it.kind, it.targetId) }
    }

    /** ExclusionsViewModel.REASON_GONE, which this package does not otherwise reach for. */
    const val REASON_GONE = 4

    /**
     * Every song the listener knows ([EngineSql.KNOWN_SONGS]): for a row that promises songs never
     * heard, or shows "New to you", and for the queue of a Discover pick. Read once and kept until a
     * table it comes from changes (MusicDatabase.heardKept), since most builds come with nothing
     * changed. Blocking, on the calling thread, when it has to read.
     */
    fun known(database: MusicDatabase, rows: Map<String, SongRow>? = null): HeardSet = database.heardKept.get { HeardSet.of(database.knownSongs(), rows) }

    /** The seeds column is a JSON array of ids; no library is needed to read one. */
    fun parseSeeds(json: String): List<String> =
        Regex("\"([^\"]+)\"").findAll(json).map { it.groupValues[1] }.toList()

    fun seedsJson(seeds: List<String>): String = seeds.joinToString(",", "[", "]") { "\"$it\"" }
}
