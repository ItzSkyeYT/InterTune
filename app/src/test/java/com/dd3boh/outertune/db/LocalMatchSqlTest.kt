/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db

import com.dd3boh.outertune.db.daos.LocalMatchSql
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.sql.Connection

/**
 * The matcher's queries (LocalMatchDao, the 0.14 engine's local part), on the schema Room exports for this version with
 * foreign keys on, as on the device: which files it reads and with what, the answers it keeps, and that what it takes
 * away is only ever a file's own.
 */
class LocalMatchSqlTest {
    private lateinit var db: Connection

    @Before
    fun open() {
        db = SchemaDb.open()
    }

    @After
    fun close() = db.close()

    private fun exec(sql: String) = db.createStatement().use { it.execute(sql) }

    private fun rows(sql: String): List<List<String?>> = db.createStatement().use { st ->
        st.executeQuery(sql).use { rs ->
            val n = rs.metaData.columnCount
            buildList { while (rs.next()) add((1..n).map { rs.getString(it) }) }
        }
    }

    private fun long(sql: String): Long = rows(sql).single().single()!!.toLong()

    /** Room's named parameters, filled in for JDBC. */
    private fun bind(sql: String, vararg values: Pair<String, Any>): String =
        values.fold(sql) { text, (name, value) -> text.replace(":$name", if (value is String) "'$value'" else "$value") }

    private fun song(id: String, local: Boolean = true, inLibrary: Long? = 100, path: String? = "/Music/$id.flac", liked: Boolean = false, album: String? = null) =
        exec("""INSERT INTO song(id, title, duration, isLocal, inLibrary, localPath, liked, albumName)
            VALUES ('$id', 'Title $id', 200, ${if (local) 1 else 0}, ${inLibrary ?: "NULL"}, ${path?.let { "'$it'" } ?: "NULL"}, ${if (liked) 1 else 0}, ${album?.let { "'$it'" } ?: "NULL"})""")

    private fun artist(id: String) = exec("INSERT INTO artist(id, name, lastUpdateTime, isLocal) VALUES ('$id', 'Name $id', 0, 1)")

    private fun by(songId: String, artistId: String, position: Int) =
        exec("INSERT INTO song_artist_map(songId, artistId, position) VALUES ('$songId', '$artistId', $position)")

    private var listenId = 0L
    private fun listen(songId: String, startedAt: Long, playedMs: Long) {
        listenId++
        exec("""INSERT INTO listen(id, songId, startedAt, endedAt, tzOffsetMin, playedMs, durationMs, ratio, endReason, origin,
            originSlot, queueId, autoplayDepth, sessionId, counted, learn, runId)
            VALUES ($listenId, '$songId', $startedAt, ${startedAt + playedMs}, 0, $playedMs, 200000, 0.5, 1, 0, -1, 0, 0, 1, 0, 1, 0)""")
    }

    private fun match(songId: String, youtubeId: String?, how: Int, matchedAt: Long = 1000, listAt: Long = 0) =
        exec("INSERT INTO local_match(songId, youtubeId, how, score, tags, matchedAt, listAt) VALUES ('$songId', ${youtubeId?.let { "'$it'" } ?: "NULL"}, $how, 1.0, 7, $matchedAt, $listAt)")

    private fun edge(seed: String, to: String, source: Int) =
        exec("INSERT INTO related_song_map(songId, relatedSongId, fetchedAt, source) VALUES ('$seed', '$to', 5, $source)")

    private fun version(songId: String, versionId: String) =
        exec("INSERT INTO song_version_map(songId, versionId, fetchedAt) VALUES ('$songId', '$versionId', 5)")

    @Test
    fun `the files read are the library's local songs with a file, with their tags and when each was last heard for half a minute`() {
        song("LSheard0001", album = "Random Access Memories", liked = true)
        song("LSnever0001", inLibrary = 300)
        song("LSgone00001", inLibrary = null)
        song("LSnopath001", path = null)
        song("ytStream001", local = false)
        listen("LSheard0001", 1_000, 200_000)
        listen("LSheard0001", 9_000, 31_000)
        // Started and left at once: not heard.
        listen("LSheard0001", 50_000, 4_000)
        listen("LSnever0001", 60_000, 29_999)
        assertEquals(
            listOf(
                listOf("LSheard0001", "Title LSheard0001", "200", "/Music/LSheard0001.flac", "Random Access Memories", "1", "100", "9000"),
                listOf("LSnever0001", "Title LSnever0001", "200", "/Music/LSnever0001.flac", null, "0", "300", null),
            ),
            rows("SELECT id, title, duration, localPath, album, liked, addedAt, heardAt FROM (${LocalMatchSql.FILES}) ORDER BY id"),
        )
    }

    @Test
    fun `each file's artists come in the order its tags give them, and only the files'`() {
        song("LSfile00001"); song("ytStream001", local = false)
        listOf("LAfirst", "LAsecond", "LAstream").forEach(::artist)
        by("LSfile00001", "LAsecond", 1)
        by("LSfile00001", "LAfirst", 0)
        by("ytStream001", "LAstream", 0)
        assertEquals(listOf(listOf("LSfile00001", "Name LAfirst"), listOf("LSfile00001", "Name LAsecond")), rows(LocalMatchSql.FILE_ARTISTS))
    }

    @Test
    fun `the engine reads the files found on YouTube Music, by their tags or the id they carry, and nothing else`() {
        listOf("LStags00001", "LSid0000001", "LSnone00001", "LSnotags001").forEach { song(it) }
        match("LStags00001", "ytTags00001", 1)
        match("LSid0000001", "ytById00001", 2)
        match("LSnone00001", null, 0)
        match("LSnotags001", null, 3)
        assertEquals(listOf(listOf("LSid0000001", "ytById00001"), listOf("LStags00001", "ytTags00001")), rows("${LocalMatchSql.TWINS} ORDER BY songId"))
        assertEquals(listOf(listOf("LStags00001", "ytTags00001", "1", "1.0", "7", "1000", "0")), rows(bind(LocalMatchSql.ONE, "songId" to "LStags00001")))
    }

    @Test
    fun `the day's requests count a look for each file looked for, none for one with no tags, and two for each list`() {
        listOf("LSold000001", "LStoday0001", "LSnotags001", "LSlisted001").forEach { song(it) }
        match("LSold000001", "ytOld000001", 1, matchedAt = 10)
        match("LStoday0001", null, 0, matchedAt = 2_000)
        match("LSnotags001", null, 3, matchedAt = 2_000)
        match("LSlisted001", "ytListed001", 1, matchedAt = 10, listAt = 2_000)
        assertEquals(1L + 2L, long(bind(LocalMatchSql.ASKS_SINCE, "since" to 1_000)))
        exec(bind(LocalMatchSql.SET_LIST_AT, "songId" to "LSold000001", "at" to 3_000))
        assertEquals(1L + 4L, long(bind(LocalMatchSql.ASKS_SINCE, "since" to 1_000)))
    }

    @Test
    fun `a file's versions go when its match changes, and never a streamed song's`() {
        song("LSfile00001"); song("ytStream001", local = false)
        version("LSfile00001", "ytOld000001"); version("LSfile00001", "ytLive00001"); version("ytStream001", "ytOther0001")
        exec(bind(LocalMatchSql.DROP_FILE_VERSIONS, "songId" to "LSfile00001"))
        exec(bind(LocalMatchSql.DROP_FILE_VERSIONS, "songId" to "ytStream001"))
        assertEquals(listOf(listOf("ytStream001", "ytOther0001")), rows("SELECT songId, versionId FROM song_version_map"))
    }

    @Test
    fun `turned off, the files' similar songs go, and every other list stays`() {
        song("LSfile00001"); song("ytStream001", local = false); song("ytNew000001", local = false)
        match("LSfile00001", "ytMatch0001", 1, listAt = 2_000)
        edge("LSfile00001", "ytNew000001", 0)
        // A file's list from Last.fm or ListenBrainz (their catch-up, with the second source on) is theirs to keep.
        edge("LSfile00001", "ytStream001", 2)
        edge("ytStream001", "ytNew000001", 0)
        edge("ytStream001", "LSfile00001", 0)
        exec(LocalMatchSql.DROP_FILE_LISTS)
        exec(LocalMatchSql.UNLIST_ALL)
        assertEquals(
            listOf(listOf("LSfile00001", "ytStream001", "2"), listOf("ytStream001", "LSfile00001", "0"), listOf("ytStream001", "ytNew000001", "0")),
            rows("SELECT songId, relatedSongId, source FROM related_song_map ORDER BY songId, relatedSongId"),
        )
        // What was found stays: it never leaves the phone. Only the list is asked for again.
        assertEquals(listOf(listOf("ytMatch0001", "0")), rows("SELECT youtubeId, listAt FROM local_match"))
    }

    @Test
    fun `a file's answer goes with its song`() {
        song("LSfile00001"); song("LSother0001")
        match("LSfile00001", "ytMatch0001", 1); match("LSother0001", null, 0)
        exec("DELETE FROM song WHERE id = 'LSfile00001'")
        assertEquals(listOf(listOf("LSother0001")), rows("SELECT songId FROM local_match"))
    }
}
