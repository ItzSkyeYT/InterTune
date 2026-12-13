/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.constants.EndReason
import com.dd3boh.outertune.constants.SimilarSource
import com.dd3boh.outertune.db.MusicDatabase.Companion.MUSIC_DATABASE_VERSION
import com.dd3boh.outertune.db.RelatedSql
import com.dd3boh.outertune.db.daos.LocalMatchSql
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet
import java.util.TimeZone
import kotlin.random.Random

/**
 * The engine's input kept across builds (EngineInputKeeper, 12 Dec 2026, his pull of Quick picks "TOO SLOW"): brought up
 * to date with what changed instead of read whole, it must be the input a whole read of the same database gives, after
 * every kind of write the app makes between two builds (a song played and the one playing, a like and an unlike, a save,
 * a download, a song new or replaced, a list fetched, replaced or added in a second source, a song YouTube stopped
 * serving and serving again, a version link, a card seen, a row built), under each source of similar songs and with the
 * files' twins. Over the schema Room exported, with EngineSql's and RelatedSql's own queries: what invalidates what is
 * proved here, not assumed. Only the order of the seeds in the edge list may differ; each seed's edges come in the whole
 * read's order.
 */
class EngineInputKeeperTest {

    private lateinit var db: Connection

    @Before
    fun open() {
        db = DriverManager.getConnection("jdbc:sqlite::memory:")
        val schemaFile = File("schemas/com.dd3boh.outertune.db.InternalDatabase/$MUSIC_DATABASE_VERSION.json")
        val schema = Json.parseToJsonElement(schemaFile.readText()).jsonObject["database"]!!.jsonObject
        db.createStatement().use { st ->
            st.execute("PRAGMA foreign_keys = ON")
            for (entity in schema["entities"]!!.jsonArray.map { it.jsonObject }) {
                val table = entity["tableName"]!!.jsonPrimitive.content
                st.execute(entity["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", table))
                entity["indices"]?.jsonArray?.forEach { index ->
                    st.execute(index.jsonObject["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", table))
                }
            }
        }
    }

    @After
    fun close() = db.close()

    private fun exec(sql: String): Int = db.createStatement().use { it.executeUpdate(sql) }

    private fun <T> query(sql: String, row: ResultSet.() -> T): List<T> = db.createStatement().use { st ->
        st.executeQuery(sql).use { rs -> buildList { while (rs.next()) add(rs.row()) } }
    }

    private fun long(sql: String): Long = query(sql) { getLong(1) }.single()

    private fun quoted(ids: Collection<String>) = ids.joinToString(",") { "'${it.replace("'", "''")}'" }

    private fun ResultSet.songRow() = EngineSongRow(
        id = getString("id"), title = getString("title"), artistId = getString("artistId"), artistName = getString("artistName"),
        liked = getInt("liked") != 0, likedDate = getLong("likedDate").takeUnless { wasNull() }, inLibrary = getLong("inLibrary").takeUnless { wasNull() },
        isLocal = getInt("isLocal") != 0, localPath = getString("localPath"), dateDownload = getLong("dateDownload").takeUnless { wasNull() },
    )

    private fun ResultSet.edge() = Edge(getString("songId"), getString("relatedSongId"), getInt("sources"))

    private fun ResultSet.listen() = ListenRow(
        songId = getString("songId"), startedAt = getLong("startedAt"), endedAt = getLong("endedAt"),
        playedMs = getLong("playedMs"), durationMs = getLong("durationMs"), endReason = getInt("endReason"),
        origin = getInt("origin"), autoplayDepth = getInt("autoplayDepth"), sessionId = getLong("sessionId"),
        tzOffsetMin = getInt("tzOffsetMin"), learn = getInt("learn") != 0, runId = getLong("runId"),
        queueId = getLong("queueId"), impressionId = getLong("impressionId").takeUnless { wasNull() },
        contextChip = getInt("contextChip"), id = getLong("id"),
        continuesListenId = getLong("continuesListenId").takeUnless { wasNull() },
    )

    private fun exclusions(now: Long) = EngineLoader.splitGone(query("SELECT kind, targetId, label, reason FROM recommendation_exclusion WHERE expiresAt IS NULL OR expiresAt > $now") {
        EngineExclusionRow(getInt("kind"), getString("targetId"), getString("label"), getInt("reason"))
    })

    /** The edges of the source chosen, as EngineLoader.load asks for them, whole or for [seeds] alone. */
    private fun edges(key: EngineInputKeeper.Key, listenBrainz: Boolean, seeds: List<String>?): List<Edge> {
        val second = if (listenBrainz) 2 else 1
        val sql = if (seeds == null) when (key.mode) {
            SimilarSource.YOUTUBE -> RelatedSql.ENGINE_EDGES.replace(":source", "0")
            SimilarSource.LASTFM -> RelatedSql.ENGINE_EDGES.replace(":source", "$second")
            SimilarSource.BOTH -> if (listenBrainz) RelatedSql.ENGINE_EDGES_ALL_LISTENBRAINZ else RelatedSql.ENGINE_EDGES_ALL
        } else when (key.mode) {
            SimilarSource.YOUTUBE -> RelatedSql.ENGINE_EDGES_OF.replace(":source", "0")
            SimilarSource.LASTFM -> RelatedSql.ENGINE_EDGES_OF.replace(":source", "$second")
            SimilarSource.BOTH -> if (listenBrainz) RelatedSql.ENGINE_EDGES_ALL_LISTENBRAINZ_OF else RelatedSql.ENGINE_EDGES_ALL_OF
        }.replace(":seeds", quoted(seeds))
        return query(sql) { edge() }
    }

    private fun twinsNow() = query(LocalMatchSql.TWINS) {
        LocalTwins.Twin(getString("songId"), getString("youtubeId"))
    }

    /**
     * The whole read, as EngineLoader.load makes it over Room: the same queries, the same song rule (EngineLoader.songRow),
     * the files' twins applied to the edges, the same windows.
     */
    private fun wholeInput(now: Long, key: EngineInputKeeper.Key, listenBrainz: Boolean, readListens: List<ListenRow>? = null): EngineInput {
        val tz = TimeZone.getDefault().getOffset(now) / 60_000
        val (gone, excl) = exclusions(now)
        val songs = HashMap<String, SongRow>()
        for (r in query(EngineSql.SONGS) { songRow() }) songs[r.id] = EngineLoader.songRow(r, gone)
        val edges = edges(key, listenBrainz, null)
        return EngineInput(
            now = now,
            songs = songs,
            listens = readListens ?: EngineListens.forBuild(query(EngineSql.LISTENS) { listen() }, now),
            edges = if (!key.twins) edges else LocalTwins.apply(edges, LocalTwins.files(twinsNow()) { songs[it]?.playable == true }),
            versionLinks = query("SELECT songId, versionId, fetchedAt FROM song_version_map") { VersionLink(getString(1), getString(2)) },
            seen = query(EngineSql.SEEN.replace(":since", "${now - 14 * 86_400_000L}")) { SeenCard(getString("songId"), getLong("visibleAt")) },
            exclusions = excl,
            pastSeeds = query("SELECT builtAt, seeds FROM row_build WHERE rowKey IN (1, 4) AND builtAt >= ${now - 3 * 3_600_000L}") {
                PastSeeds(getLong(1), EngineLoader.parseSeeds(getString(2)))
            },
            bucket = dayPartBucket(now, tz),
            tzOffsetMin = tz,
        )
    }

    /** EngineLoader.KeptReads over JDBC: the same queries, each parameter written in as Room binds it. */
    private inner class Reads(private val listenBrainz: Boolean = false) : EngineInputKeeper.Reads {
        var wholeReads = 0
        val log = ListenLog()
        private val logSource = object : ListenLog.Source {
            override fun all() = query(EngineSql.LISTENS_IN_ORDER) { listen() }
            override fun newOrOpen(after: Long, open: Collection<Long>) =
                query(EngineSql.LISTENS_NEW_OR_OPEN.replace(":after", "$after").replace(":open", open.joinToString(","))) { listen() }
            override fun mark(upTo: Long, except: Collection<Long>): ListenLog.Mark =
                query(EngineSql.LISTEN_MARK.replace(":upTo", "$upTo").replace(":except", except.joinToString(","))) {
                    ListenLog.Mark(getLong("count"), getLong("sumA"), getLong("sumB"))
                }.single()
        }

        override fun whole(now: Long, key: EngineInputKeeper.Key): EngineInput {
            wholeReads++
            return wholeInput(now, key, listenBrainz, listens(now))
        }

        override fun songMark() = long(EngineSql.SONG_MARK)
        override fun edgeMark() = long(RelatedSql.EDGE_MARK)
        override fun songsAfter(after: Long, gone: Set<String>) = query(EngineSql.SONGS_AFTER.replace(":after", "$after")) { songRow() }.map { EngineLoader.songRow(it, gone) }
        override fun flagged(gone: Set<String>) = query(EngineSql.SONGS_FLAGGED) { songRow() }.map { EngineLoader.songRow(it, gone) }
        override fun songs(ids: Collection<String>, gone: Set<String>) =
            query(EngineSql.SONGS_BY_IDS.replace(":ids", quoted(ids))) { songRow() }.map { EngineLoader.songRow(it, gone) }
        override fun seedsAfter(after: Long) = query(RelatedSql.SEEDS_AFTER.replace(":after", "$after")) { getString(1) }
        override fun edgesOf(seeds: List<String>, key: EngineInputKeeper.Key) = edges(key, listenBrainz, seeds)
        override fun twins() = twinsNow()
        override fun exclusions(now: Long) = this@EngineInputKeeperTest.exclusions(now)
        override fun listens(now: Long) = EngineListens.forBuild(log.read(logSource), now)
        override fun versionLinks() = query("SELECT songId, versionId, fetchedAt FROM song_version_map") { VersionLink(getString(1), getString(2)) }
        override fun seen(since: Long) = query(EngineSql.SEEN.replace(":since", "$since")) { SeenCard(getString("songId"), getLong("visibleAt")) }
        override fun pastSeeds(since: Long) = query("SELECT builtAt, seeds FROM row_build WHERE rowKey IN (1, 4) AND builtAt >= $since") {
            PastSeeds(getLong(1), EngineLoader.parseSeeds(getString(2)))
        }
    }

    /** A library that the app's own kinds of writes go on changing. */
    private inner class Library(private val r: Random) {
        var clock = 1_790_000_000_000L
        private var nextSong = 0
        private var session = 1L
        val songs = ArrayList<String>()
        val artists = ArrayList<String>()

        fun addSong(local: Boolean = false): String {
            val id = if (local) "file$nextSong" else "yt${nextSong}x${r.nextInt(1000)}"
            nextSong++
            if (artists.isEmpty() || r.nextInt(4) == 0) {
                val a = "UC${artists.size}"
                exec("INSERT INTO artist(id, name, lastUpdateTime, isLocal) VALUES ('$a', 'Artist ${artists.size}', 0, 0)")
                artists += a
            }
            exec("INSERT INTO song(id, title, duration, liked, isLocal, localPath) VALUES ('$id', 'Song ${songs.size % 13}', 200, 0, ${if (local) 1 else 0}, NULL)")
            exec("INSERT INTO song_artist_map(songId, artistId, position) VALUES ('$id', '${artists[r.nextInt(artists.size)]}', 0)")
            songs += id
            return id
        }

        fun listen(open: Boolean = false, song: String = songs[r.nextInt(songs.size)]) {
            if (r.nextInt(5) == 0) session++
            clock += r.nextLong(1_000, 400_000)
            val played = r.nextLong(1_000, 300_000)
            val reason = if (open) EndReason.OPEN else listOf(EndReason.ENDED, EndReason.SKIPPED, EndReason.ERROR, EndReason.STOPPED).random(r)
            exec(
                "INSERT INTO listen(songId, startedAt, endedAt, tzOffsetMin, playedMs, durationMs, ratio, endReason, origin, originSlot, queueId, " +
                    "autoplayDepth, sessionId, counted, learn, runId, endPositionMs, contextChip) VALUES ('$song', $clock, ${clock + played}, 60, $played, " +
                    "240000, 0.5, $reason, 0, -1, 1, 0, $session, 1, 1, 0, -1, 0)"
            )
        }

        /**
         * A seed's list from [source], written as the app writes one: the old one of that source deleted first, then at
         * least one song (a list emptied with nothing new waits for the next whole read, see EngineInputKeeper).
         */
        fun list(seed: String, source: Int, size: Int = r.nextInt(1, 8)) {
            exec("DELETE FROM related_song_map WHERE songId = '$seed' AND source = $source")
            val others = songs.filter { it != seed }
            repeat(size) {
                exec("INSERT INTO related_song_map(songId, relatedSongId, fetchedAt, source) VALUES ('$seed', '${others[r.nextInt(others.size)]}', $clock, $source)")
            }
        }

        /** The player's write as a song plays: its title and first artist fetched, into the same row (no new rowid). */
        fun retitle(song: String) {
            exec("UPDATE song SET title = 'Retitled $clock' WHERE id = '$song'")
            exec("UPDATE song_artist_map SET artistId = '${artists.random(r)}' WHERE songId = '$song' AND position = 0")
        }

        fun build() {
            exec("INSERT INTO row_build(builtAt, rowKey, sessionId, bucket, contextChip, dial, engineVersion, seeds, weights) VALUES ($clock, 1, $session, 0, 0, 50, 1, '[\"${songs.random(r)}\",\"${songs.random(r)}\"]', '{}')")
        }

        fun seen(song: String = songs.random(r)) {
            if (long("SELECT COALESCE(MAX(id), 0) FROM row_build") == 0L) build()
            exec("INSERT INTO impression(buildId, songId, slot, visibleAt) VALUES (${long("SELECT MAX(id) FROM row_build")}, '$song', ${r.nextInt(20)}, $clock)")
        }

        fun start(seeds: Int = 40) {
            repeat(60) { addSong() }
            repeat(4) { addSong(local = true) }
            repeat(120) { listen() }
            listen(open = true)
            for (s in songs.shuffled(r).take(seeds)) list(s, 0)
            for (s in songs.shuffled(r).take(seeds / 3)) list(s, 1)
            for (s in songs.shuffled(r).take(seeds / 4)) list(s, 2)
            for (s in songs.shuffled(r).take(5)) exec("UPDATE song SET liked = 1, likedDate = $clock WHERE id = '$s'")
            for (s in songs.shuffled(r).take(5)) exec("UPDATE song SET inLibrary = $clock WHERE id = '$s'")
            exec("INSERT INTO recommendation_exclusion(kind, targetId, label, reason, createdAt, expiresAt) VALUES (2, '${artists.first()}', 'a', 1, 0, NULL)")
            exec("INSERT INTO song_version_map(songId, versionId, fetchedAt) VALUES ('${songs[0]}', '${songs[1]}', 0)")
            build()
            seen()
            exec("INSERT INTO local_match(songId, youtubeId, how, score, tags, matchedAt) VALUES ('${songs.first { it.startsWith("file") }}', '${songs[2]}', 1, 1.0, 0, 0)")
        }

        /** One of the app's writes between two builds, named. */
        fun change(): String {
            val open = query("SELECT id FROM listen WHERE endReason = ${EndReason.OPEN}") { getLong(1) }
            return when (r.nextInt(15)) {
                0 -> { if (open.isNotEmpty()) exec("UPDATE listen SET endedAt = endedAt + 5000, endReason = ${EndReason.ENDED} WHERE id = ${open.last()}"); listen(open = true); "the song playing ended, the next one started" }
                1 -> { repeat(r.nextInt(1, 5)) { listen() }; "songs played" }
                2 -> { val s = songs.random(r); exec("UPDATE song SET liked = 1, likedDate = $clock WHERE id = '$s'"); "a like" }
                3 -> { val s = query("SELECT id FROM song WHERE liked = 1") { getString(1) }.randomOrNull(r); if (s != null) exec("UPDATE song SET liked = 0 WHERE id = '$s'"); "an unlike" }
                4 -> { val s = songs.random(r); exec("UPDATE song SET inLibrary = ${if (r.nextBoolean()) "$clock" else "NULL"}, dateDownload = ${if (r.nextBoolean()) "$clock" else "NULL"} WHERE id = '$s'"); "saved or downloaded, or not" }
                5 -> { val s = addSong(); listen(song = s); list(s, 0); "a new song played, its list fetched" }
                6 -> { list(songs.random(r), 0); "a list replaced" }
                7 -> { list(songs.random(r), r.nextInt(1, 3)); "a second source's list" }
                8 -> { val s = songs.filter { !it.startsWith("file") }.random(r); exec("INSERT OR IGNORE INTO recommendation_exclusion(kind, targetId, label, reason, createdAt, expiresAt) VALUES (1, '$s', 'g', ${EngineLoader.REASON_GONE}, 0, NULL)"); "a song YouTube no longer serves" }
                9 -> { exec("DELETE FROM recommendation_exclusion WHERE id = (SELECT MAX(id) FROM recommendation_exclusion WHERE reason = ${EngineLoader.REASON_GONE})"); "a song served again" }
                10 -> { addSong(local = r.nextInt(5) == 0); "a song seen (a feed's card, a search's), not played" }
                11 -> { exec("INSERT OR IGNORE INTO song_version_map(songId, versionId, fetchedAt) VALUES ('${songs.random(r)}', '${songs.random(r)}', $clock)"); "a version link" }
                12 -> { seen(); clock += 60_000; "a card seen" }
                13 -> {
                    val newest = query("SELECT songId, endReason FROM listen ORDER BY id DESC LIMIT 1") { getString(1) to getInt(2) }.firstOrNull()
                    if (newest != null && newest.second == EndReason.OPEN && r.nextBoolean()) {
                        retitle(newest.first); "the song playing retitled in place"
                    } else {
                        if (open.isNotEmpty()) exec("UPDATE listen SET endedAt = endedAt + 5000, endReason = ${EndReason.ENDED} WHERE id = ${open.last()}")
                        val s = songs.random(r)
                        listen(open = true, song = s)
                        retitle(s)
                        "the next song started, retitled in place as it plays"
                    }
                }
                else -> { build(); "a row built" }
            }
        }
    }

    private fun assertSame(why: String, whole: EngineInput, kept: EngineInput) {
        assertEquals("$why: the songs", whole.songs, kept.songs)
        assertEquals("$why: the listens", whole.listens, kept.listens)
        assertEquals("$why: each seed's edges, in order", whole.edges.groupBy { it.seedId }, kept.edges.groupBy { it.seedId })
        assertEquals("$why: the edges", whole.edges.size, kept.edges.size)
        assertEquals("$why: the version links", whole.versionLinks, kept.versionLinks)
        assertEquals("$why: the cards seen", whole.seen, kept.seen)
        assertEquals("$why: the exclusions", whole.exclusions, kept.exclusions)
        assertEquals("$why: the seeds of the last hours", whole.pastSeeds, kept.pastSeeds)
        assertEquals("$why: the part of the day", whole.bucket, kept.bucket)
        assertEquals("$why: the clock", whole.now, kept.now)
    }

    @Test
    fun `after every kind of write between two builds, the kept input is the one a whole read gives, read whole only once`() {
        for (key in listOf(
            EngineInputKeeper.Key(SimilarSource.YOUTUBE, twins = false),
            EngineInputKeeper.Key(SimilarSource.LASTFM, twins = false),
            EngineInputKeeper.Key(SimilarSource.BOTH, twins = true),
        )) for (listenBrainz in listOf(false, true)) for (seed in 1..3) {
            db.createStatement().use { st -> for (t in listOf("impression", "row_build", "listen", "related_song_map", "song_version_map", "local_match", "recommendation_exclusion", "song_artist_map", "song", "artist")) st.execute("DELETE FROM $t") }
            val lib = Library(Random(seed * 31 + key.hashCode()))
            lib.start()
            val reads = Reads(listenBrainz)
            val keeper = EngineInputKeeper(reads)
            keeper.get(lib.clock, key)
            assertEquals(EngineInputKeeper.Read.WHOLE, keeper.lastRead)
            repeat(60) { step ->
                val what = (0 until Random(step).nextInt(1, 4)).joinToString(", ") { lib.change() }
                lib.clock += 30_000
                val kept = keeper.get(lib.clock, key)
                assertEquals("$key lb=$listenBrainz, step $step ($what): no whole read", EngineInputKeeper.Read.UPDATED, keeper.lastRead)
                assertSame("$key lb=$listenBrainz, step $step ($what)", wholeInput(lib.clock, key, listenBrainz), kept)
            }
            assertEquals("$key: one whole read for the whole visit", 1, reads.wholeReads)
        }
    }

    @Test
    fun `a pull with nothing written since reads nothing whole and hands the same songs and edges`() {
        val lib = Library(Random(7)).apply { start() }
        val keeper = EngineInputKeeper(Reads())
        val key = EngineInputKeeper.Key(SimilarSource.YOUTUBE, twins = false)
        val first = keeper.get(lib.clock, key)
        val second = keeper.get(lib.clock + 1_000, key)
        assertEquals(EngineInputKeeper.Read.UPDATED, keeper.lastRead)
        // Not copied: nothing changed in them.
        assertTrue(first.songs === second.songs)
        assertTrue(first.edges === second.edges)
        assertEquals(lib.clock + 1_000, second.now)
    }

    @Test
    fun `new listens and likes reach the next build, the songs table and the lists are not read again`() {
        val lib = Library(Random(11)).apply { start() }
        val reads = Reads()
        val keeper = EngineInputKeeper(reads)
        val key = EngineInputKeeper.Key(SimilarSource.YOUTUBE, twins = false)
        val before = keeper.get(lib.clock, key)
        val liked = lib.songs.first { before.songs[it]?.liked == false }
        exec("UPDATE song SET liked = 1, likedDate = ${lib.clock} WHERE id = '$liked'")
        lib.listen(song = liked)
        lib.clock += 10_000
        val after = keeper.get(lib.clock, key)
        assertEquals(1, reads.wholeReads)
        assertTrue(after.songs.getValue(liked).liked)
        assertEquals(before.listens.size + 1, after.listens.size)
        assertEquals(liked, after.listens.last().songId)
        // The lists untouched: the same list object.
        assertTrue(before.edges === after.edges)
    }

    @Test
    fun `a song changed in place as it plays reaches the next build, one changed without a play waits for the whole read`() {
        val lib = Library(Random(13)).apply { start() }
        val keeper = EngineInputKeeper(Reads())
        val key = EngineInputKeeper.Key(SimilarSource.YOUTUBE, twins = false)
        val first = keeper.get(lib.clock, key)
        val plain = lib.songs.filter { id -> !id.startsWith("file") && first.songs.getValue(id).let { !it.liked && !it.inLibrary && !it.downloaded } }
        val played = plain.first()
        val notPlayed = plain.last()
        lib.listen(open = true, song = played)
        lib.retitle(played)
        lib.retitle(notPlayed)
        lib.clock += 10_000
        val kept = keeper.get(lib.clock, key)
        val whole = wholeInput(lib.clock, key, false)
        assertEquals(EngineInputKeeper.Read.UPDATED, keeper.lastRead)
        assertEquals(whole.songs.getValue(played), kept.songs.getValue(played))
        // Not played, nor liked, saved or downloaded: the next whole read brings it (EngineInputKeeper's rule).
        assertNotEquals(whole.songs.getValue(notPlayed), kept.songs.getValue(notPlayed))
        // The song still playing at that build, changed again before the next one: read again too.
        lib.clock += 10_000
        lib.retitle(played)
        assertEquals(wholeInput(lib.clock, key, false).songs.getValue(played), keeper.get(lib.clock, key).songs.getValue(played))
    }

    @Test
    fun `another source of similar songs, the files' twins, a catch-up of many lists or a forget read whole again`() {
        val lib = Library(Random(5)).apply { start() }
        val reads = Reads()
        val keeper = EngineInputKeeper(reads)
        val youtube = EngineInputKeeper.Key(SimilarSource.YOUTUBE, twins = true)
        keeper.get(lib.clock, youtube)
        keeper.get(lib.clock, EngineInputKeeper.Key(SimilarSource.LASTFM, twins = true))
        assertEquals(EngineInputKeeper.Read.WHOLE, keeper.lastRead)
        keeper.get(lib.clock, EngineInputKeeper.Key(SimilarSource.LASTFM, twins = false))
        assertEquals(EngineInputKeeper.Read.WHOLE, keeper.lastRead)
        // A file matched since: every edge to its YouTube twin now points at it.
        keeper.get(lib.clock, youtube)
        val file = lib.songs.last { it.startsWith("file") }
        exec("INSERT OR REPLACE INTO local_match(songId, youtubeId, how, score, tags, matchedAt) VALUES ('$file', '${lib.songs[5]}', 1, 1.0, 0, 0)")
        val withTwin = keeper.get(lib.clock, youtube)
        assertEquals(EngineInputKeeper.Read.WHOLE, keeper.lastRead)
        assertSame("a file matched", wholeInput(lib.clock, youtube, false), withTwin)
        // A matched file that can no longer play (here held as gone, which plays no more either): its twin's edges point
        // back at the YouTube song.
        exec("INSERT INTO recommendation_exclusion(kind, targetId, label, reason, createdAt, expiresAt) VALUES (1, '$file', 'g', ${EngineLoader.REASON_GONE}, 0, NULL)")
        val fileGone = keeper.get(lib.clock, youtube)
        assertEquals(EngineInputKeeper.Read.WHOLE, keeper.lastRead)
        assertSame("a matched file gone", wholeInput(lib.clock, youtube, false), fileGone)
        // More lists than a catch-up of a few hundred: one whole read.
        repeat(EngineInputKeeper.MOST_SEEDS + 1) { lib.addSong() }
        for (s in lib.songs.takeLast(EngineInputKeeper.MOST_SEEDS + 1)) lib.list(s, 0, size = 1)
        keeper.get(lib.clock, youtube)
        assertEquals(EngineInputKeeper.Read.WHOLE, keeper.lastRead)
        keeper.forget()
        keeper.get(lib.clock, youtube)
        assertEquals(EngineInputKeeper.Read.WHOLE, keeper.lastRead)
        // Two keys, back to the first, the file matched, the file gone, the catch-up, the forget: eight in all.
        assertEquals(8, reads.wholeReads)
    }

    @Test
    fun `a whole read is due when nothing is kept or what is kept is old`() {
        val lib = Library(Random(3)).apply { start() }
        val keeper = EngineInputKeeper(Reads(), maxAgeMs = 60_000)
        val key = EngineInputKeeper.Key(SimilarSource.YOUTUBE, twins = false)
        assertTrue(keeper.wholeReadDue(lib.clock))
        assertTrue(keeper.readsWhole(key))
        keeper.get(lib.clock, key)
        assertEquals(false, keeper.wholeReadDue(lib.clock + 59_000))
        assertEquals(false, keeper.readsWhole(key))
        assertTrue(keeper.readsWhole(EngineInputKeeper.Key(SimilarSource.BOTH, twins = false)))
        assertTrue(keeper.wholeReadDue(lib.clock + 61_000))
        // Brought up to date, it stays as old as its whole read.
        keeper.get(lib.clock + 30_000, key)
        assertTrue(keeper.wholeReadDue(lib.clock + 61_000))
    }

    @Test
    fun `each source's lists for some seeds are its whole lists cut down to those seeds, in the same order`() {
        val lib = Library(Random(19)).apply { start(seeds = 50) }
        for (listenBrainz in listOf(false, true)) for (mode in SimilarSource.entries) {
            val key = EngineInputKeeper.Key(mode, twins = false)
            val whole = edges(key, listenBrainz, null).groupBy { it.seedId }
            val some = whole.keys.shuffled(Random(1)).take(whole.size / 2) + "not a seed"
            val cut = edges(key, listenBrainz, some).groupBy { it.seedId }
            assertEquals("$mode lb=$listenBrainz", whole.filterKeys { it in some }, cut)
        }
    }

    /** A new process's keeper, from [file] as the app reads it back (HomeViewModel.restoreSnapshot): its own reads and log. */
    private fun restored(file: ByteArray, listenBrainz: Boolean = false): Pair<EngineInputKeeper, Reads> {
        val snap = checkNotNull(EngineInputSnapshot.decode(file, "this app")) { "the snapshot did not read back" }
        val reads = Reads(listenBrainz)
        reads.log.restore(snap.log)
        return EngineInputKeeper(reads).apply { restore(snap.keeper) } to reads
    }

    /** As the app writes one, right after a whole read: the base titles worked out first, then the keeper's state and its log. */
    private fun snapshotOf(keeper: EngineInputKeeper, reads: Reads): ByteArray {
        val state = keeper.state()!!
        for (s in state.songs.values) s.baseTitle
        return EngineInputSnapshot.encode(EngineInputSnapshot.Snap("this app", state, reads.log.state()))
    }

    @Test
    fun `a snapshot read back by a new process is brought up to date by the same marks, a whole read's input after every write`() {
        // 12 Dec 2026, his "make it FASTER": a new process goes on from the last one's kept input instead of reading the
        // library whole. Written after a whole read, the old process going on with writes and builds after it, then let go
        // with writes it never built from; the new one must never read whole and always hold a whole read's input.
        for (key in listOf(
            EngineInputKeeper.Key(SimilarSource.YOUTUBE, twins = false),
            EngineInputKeeper.Key(SimilarSource.LASTFM, twins = false),
            EngineInputKeeper.Key(SimilarSource.BOTH, twins = true),
        )) for (listenBrainz in listOf(false, true)) for (seed in 1..2) {
            db.createStatement().use { st -> for (t in listOf("impression", "row_build", "listen", "related_song_map", "song_version_map", "local_match", "recommendation_exclusion", "song_artist_map", "song", "artist")) st.execute("DELETE FROM $t") }
            val lib = Library(Random(seed * 17 + key.hashCode()))
            lib.start()
            val oldReads = Reads(listenBrainz)
            val old = EngineInputKeeper(oldReads)
            old.get(lib.clock, key)
            val file = snapshotOf(old, oldReads)
            repeat(15) { lib.change(); lib.clock += 30_000; old.get(lib.clock, key) }
            repeat(Random(seed).nextInt(0, 4)) { lib.change() }
            lib.clock += 60_000
            val (kept, reads) = restored(file, listenBrainz)
            assertEquals(false, kept.readsWhole(key))
            assertSame("$key lb=$listenBrainz seed $seed: the first build of the new process", wholeInput(lib.clock, key, listenBrainz), kept.get(lib.clock, key))
            assertEquals(EngineInputKeeper.Read.UPDATED, kept.lastRead)
            repeat(30) { step ->
                val what = (0 until Random(step).nextInt(1, 4)).joinToString(", ") { lib.change() }
                lib.clock += 30_000
                val input = kept.get(lib.clock, key)
                assertEquals("$key lb=$listenBrainz, step $step ($what): no whole read", EngineInputKeeper.Read.UPDATED, kept.lastRead)
                assertSame("$key lb=$listenBrainz, step $step ($what)", wholeInput(lib.clock, key, listenBrainz), input)
            }
            assertEquals("$key: the new process never read whole", 0, reads.wholeReads)
        }
    }

    @Test
    fun `a snapshot reads back as written, base titles included, and only as this app's whole file`() {
        val lib = Library(Random(23)).apply { start() }
        val reads = Reads()
        val keeper = EngineInputKeeper(reads)
        keeper.get(lib.clock, EngineInputKeeper.Key(SimilarSource.BOTH, twins = true))
        repeat(10) { lib.change(); lib.clock += 30_000; keeper.get(lib.clock, EngineInputKeeper.Key(SimilarSource.BOTH, twins = true)) }
        val state = keeper.state()!!
        val file = snapshotOf(keeper, reads)
        val back = EngineInputSnapshot.decode(file, "this app")!!
        assertEquals(state.key, back.keeper.key)
        assertEquals(listOf(state.readAt, state.songMark, state.edgeMark, state.listenMark),
            listOf(back.keeper.readAt, back.keeper.songMark, back.keeper.edgeMark, back.keeper.listenMark))
        assertEquals(state.songs, back.keeper.songs)
        assertEquals("the edges, in their order", state.edges, back.keeper.edges)
        assertEquals(state.flagged, back.keeper.flagged)
        assertEquals(state.gone, back.keeper.gone)
        assertEquals(state.twins, back.keeper.twins)
        assertEquals(state.files, back.keeper.files)
        // Each song's base title as worked out from its own title and artist, held without working it out again.
        for (s in back.keeper.songs.values) {
            assertTrue(s.id, s.baseKnown)
            assertEquals(s.id, com.dd3boh.outertune.utils.SongVersions.baseTitle(s.title, s.artistName), s.baseTitle)
        }
        // The log as it was read: its rows, its top, the rows still open, its mark.
        val log = reads.log.state()
        assertEquals(log.rows, back.log.rows)
        assertEquals(log.top, back.log.top)
        assertEquals(log.open, back.log.open)
        assertEquals(log.settled, back.log.settled)
        // Another app's (version, install, schema or database file), a byte changed, a file cut short: none.
        assertEquals(null, EngineInputSnapshot.decode(file, "another app"))
        for (at in listOf(9, file.size / 2, file.size - 3)) {
            val bad = file.copyOf().also { it[at] = (it[at] + 1).toByte() }
            assertEquals("a byte changed at $at", null, EngineInputSnapshot.decode(bad, "this app"))
        }
        assertEquals(null, EngineInputSnapshot.decode(file.copyOf(file.size - 100), "this app"))
        assertEquals(null, EngineInputSnapshot.decode(ByteArray(0), "this app"))
    }

    @Test
    fun `a snapshot stands six hours from its whole read, never from a clock set back, and a mark gone back reads whole`() {
        val read = 1_790_000_000_000L
        assertTrue(EngineInputSnapshot.young(read, read))
        assertTrue(EngineInputSnapshot.young(read, read + EngineInputKeeper.MAX_AGE_MS - 1))
        assertFalse(EngineInputSnapshot.young(read, read + EngineInputKeeper.MAX_AGE_MS))
        assertFalse(EngineInputSnapshot.young(read, read - 1))
        // Restored, it is as old as its own whole read (below).
        val lib = Library(Random(29)).apply { start() }
        val key = EngineInputKeeper.Key(SimilarSource.YOUTUBE, twins = false)
        val oldReads = Reads()
        val old = EngineInputKeeper(oldReads)
        old.get(lib.clock, key)
        // Songs written after the whole read, that the snapshot holds once the old process brought them in...
        repeat(3) { lib.addSong() }
        lib.clock += 1_000
        old.get(lib.clock, key)
        val file = snapshotOf(old, oldReads)
        val (kept, reads) = restored(file)
        assertFalse(kept.wholeReadDue(lib.clock))
        assertTrue(kept.wholeReadDue(kept.state()!!.readAt + EngineInputKeeper.MAX_AGE_MS + 1))
        // ...and gone from the database it is read over (rows at the top deleted, a library put back): read whole.
        for (id in lib.songs.takeLast(3)) {
            exec("DELETE FROM song_artist_map WHERE songId = '$id'")
            exec("DELETE FROM song WHERE id = '$id'")
        }
        assertSame("the songs gone", wholeInput(lib.clock, key, false), kept.get(lib.clock, key))
        assertEquals(EngineInputKeeper.Read.WHOLE, kept.lastRead)
        assertEquals(1, reads.wholeReads)
    }
}
