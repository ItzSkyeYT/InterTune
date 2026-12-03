/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db

import com.dd3boh.outertune.db.MusicDatabase.Companion.MUSIC_DATABASE_VERSION
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.sql.Connection
import java.sql.DriverManager

/**
 * The recommendation SQL, run on the JVM against the schema Room exported for the current database
 * version, with foreign keys enforced as they are on the device.
 *
 * Both queries were broken in ways no amount of looking at the Home screen would reveal, because a
 * wrong recommendation row still looks like a recommendation row. This is where they are pinned.
 */
class RecommendationSqlTest {

    private lateinit var db: Connection
    private val now = 1_757_570_000_000L
    private val day = 86_400_000L

    @Before
    fun open() {
        db = DriverManager.getConnection("jdbc:sqlite::memory:")
        // The real schema, not an imitation of it: a hand-written CREATE TABLE here would drift from
        // the app the first time a column changed, and the test would go on passing against a
        // database that no longer exists.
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

    private fun exec(sql: String) = db.createStatement().use { it.execute(sql) }

    private fun song(vararg ids: String) = ids.forEach {
        exec("INSERT INTO song(id, title, duration, liked) VALUES ('$it', '$it', 200, 0)")
    }

    private fun play(id: String, daysAgo: Double, playTimeMs: Long = 200_000) =
        exec("INSERT INTO event(songId, timestamp, playTime) VALUES ('$id', ${now - (daysAgo * day).toLong()}, $playTimeMs)")

    private fun related(seed: String, vararg to: String) = to.forEach {
        exec("INSERT INTO related_song_map(songId, relatedSongId) VALUES ('$seed', '$it')")
    }

    /** Every :now in a query shares one parameter index in SQLite, so one bind covers them all. */
    private fun ids(sql: String): List<String> = db.prepareStatement(sql).use { ps ->
        ps.setLong(1, now)
        ps.executeQuery().use { rs -> buildList { while (rs.next()) add(rs.getString("id")) } }
    }

    // Quick picks

    /** S1 and S2 are the seeds. X is related to both; Y to S1 and to three songs that are not seeds. */
    private fun quickPicksWorld(yEdgesSeedLast: Boolean) {
        song("S1", "S2", "OLD1", "OLD2", "OLD3", "X", "Y")
        play("S1", daysAgo = 0.1)
        play("S2", daysAgo = 0.05)
        related("S1", "X")
        related("S2", "X")
        val oldEdges = { related("OLD1", "Y"); related("OLD2", "Y"); related("OLD3", "Y") }
        if (yEdgesSeedLast) { oldEdges(); related("S1", "Y") } else { related("S1", "Y"); oldEdges() }
    }

    @Test
    fun `quick picks ranks by how many seeds point at a song`() {
        quickPicksWorld(yEdgesSeedLast = true)
        assertEquals(listOf("X", "Y"), ids(RecommendationSql.QUICK_PICKS))
    }

    @Test
    fun `quick picks does not depend on the order rows were written`() {
        // The inherited query read songId as a bare column in a GROUP BY, which SQLite fills from an
        // arbitrary row. Written one way round it dropped Y; written the other it ranked Y first on
        // a count of four. Identical data has to give an identical row.
        quickPicksWorld(yEdgesSeedLast = true)
        val one = ids(RecommendationSql.QUICK_PICKS)
        close(); open()
        quickPicksWorld(yEdgesSeedLast = false)
        assertEquals(one, ids(RecommendationSql.QUICK_PICKS))
    }

    @Test
    fun `quick picks ignores edges from songs that are not seeds`() {
        song("S1", "OLD1", "C")
        play("S1", daysAgo = 0.1)
        related("OLD1", "C")
        assertFalse("C" in ids(RecommendationSql.QUICK_PICKS))
    }

    /**
     * His word of 23 Nov 2026: songs others put in a listening room's queue don't count towards your recommendations
     * (together/WhoAdded). Their plays are written as listens not to learn from, and the classic row seeds from none
     * of them, nor from a queue told "Don't learn from this" or a session forgotten. Still counted plays.
     */
    @Test
    fun `quick picks seeds from no play whose listen is not to be learned from`() {
        song("MINE", "THEIRS", "M1", "T1")
        play("MINE", daysAgo = 0.1)
        play("THEIRS", daysAgo = 0.05)
        related("MINE", "M1")
        related("THEIRS", "T1")
        assertEquals(setOf("M1", "T1"), ids(RecommendationSql.QUICK_PICKS).toSet())
        // the listens written for the two plays: the guest's song, heard in the room, not to be learned from
        fun listen(id: String, learn: Int) = exec(
            "INSERT INTO listen(songId, startedAt, endedAt, tzOffsetMin, playedMs, durationMs, ratio, endReason, origin, originSlot, " +
                "queueId, autoplayDepth, sessionId, counted, learn, sourceEventId) VALUES ('$id', 1, 2, 0, 200000, 200000, 1.0, 1, 0, -1, " +
                "0, 0, 1, 1, $learn, (SELECT id FROM event WHERE songId = '$id'))"
        )
        listen("MINE", learn = 1)
        listen("THEIRS", learn = 0)
        assertEquals(listOf("M1"), ids(RecommendationSql.QUICK_PICKS))
    }

    @Test
    fun `quick picks counts only YouTube's own edges`() {
        song("seed", "X", "Y"); play("seed", 0.1)
        related("seed", "X")
        exec("INSERT INTO related_song_map(songId, relatedSongId, source) VALUES ('seed', 'Y', 1)")
        assertEquals(listOf("X"), ids(RecommendationSql.QUICK_PICKS))
    }

    @Test
    fun `a pair stored twice counts as one seed`() {
        // Z is related to S1 three times over; W to two different seeds. Two seeds agreeing is the
        // stronger signal. A plain COUNT would score Z three and put it first, so this fails on
        // anything short of counting distinct seeds (the first version stored the pair twice, tied
        // at two, and passed on the broken query by tie-break luck).
        song("S1", "S2", "Z", "W")
        play("S1", daysAgo = 0.1)
        play("S2", daysAgo = 0.05)
        related("S1", "Z", "Z", "Z", "W")
        related("S2", "W")
        assertEquals(listOf("W", "Z"), ids(RecommendationSql.QUICK_PICKS))
    }

    // Forgotten favourites

    private fun loved(id: String, playsBefore: Int, playTimeMs: Long = 210_000) =
        repeat(playsBefore) { play(id, daysAgo = 60.0 + it, playTimeMs = playTimeMs) }

    @Test
    fun `a favourite stopped entirely is found`() {
        // The case the row exists for, and the one the inherited inner join could never return.
        song("FORGOTTEN")
        loved("FORGOTTEN", playsBefore = 10)
        assertEquals(listOf("FORGOTTEN"), ids(RecommendationSql.FORGOTTEN_FAVORITES))
    }

    @Test
    fun `a favourite merely cut back is still found`() {
        song("REDUCED")
        loved("REDUCED", playsBefore = 10)
        play("REDUCED", daysAgo = 7.0, playTimeMs = 40_000)
        assertEquals(listOf("REDUCED"), ids(RecommendationSql.FORGOTTEN_FAVORITES))
    }

    @Test
    fun `something heard once is not a forgotten favourite`() {
        song("ONEOFF")
        play("ONEOFF", daysAgo = 60.0, playTimeMs = 40_000)
        assertTrue(ids(RecommendationSql.FORGOTTEN_FAVORITES).isEmpty())
    }

    @Test
    fun `something still in rotation is not forgotten`() {
        song("CURRENT")
        loved("CURRENT", playsBefore = 5)
        repeat(5) { play("CURRENT", daysAgo = 2.0 + it) }
        assertTrue(ids(RecommendationSql.FORGOTTEN_FAVORITES).isEmpty())
    }

    @Test
    fun `the most loved come first so the limit keeps the best hundred`() {
        song("LIGHT", "HEAVY")
        loved("LIGHT", playsBefore = 3)
        loved("HEAVY", playsBefore = 12)
        assertEquals(listOf("HEAVY", "LIGHT"), ids(RecommendationSql.FORGOTTEN_FAVORITES))
    }

    // Every other row made from what was played (29 Nov 2026: only Quick picks left these plays out)

    /** A counted play with its listen, which says whether to learn from it. */
    private fun playAs(id: String, daysAgo: Double, learn: Boolean, playTimeMs: Long = 200_000) {
        play(id, daysAgo, playTimeMs)
        val at = now - (daysAgo * day).toLong()
        exec(
            "INSERT INTO listen(songId, startedAt, endedAt, tzOffsetMin, playedMs, durationMs, ratio, endReason, origin, originSlot, " +
                "queueId, autoplayDepth, sessionId, counted, learn, sourceEventId) VALUES ('$id', $at, ${at + playTimeMs}, 0, $playTimeMs, 200000, " +
                "1.0, 1, 0, -1, 0, 0, 1, 1, ${if (learn) 1 else 0}, (SELECT MAX(id) FROM event))"
        )
    }

    private fun ids(sql: String, vararg values: Long): List<String> = db.prepareStatement(sql).use { ps ->
        values.forEachIndexed { i, v -> ps.setLong(i + 1, v) }
        ps.executeQuery().use { rs -> buildList { while (rs.next()) add(rs.getString("id")) } }
    }

    @Test
    fun `forgotten favourites are this phone's own, and what others played lately hides none of them`() {
        song("OWN", "THEIRS", "OLD")
        repeat(3) { playAs("OWN", 60.0 + it, learn = true) }
        repeat(5) { playAs("THEIRS", 60.0 + it, learn = false) }
        // From before listens were kept: no listen, and it counts as ever.
        repeat(3) { play("OLD", 70.0 + it) }
        repeat(4) { playAs("OWN", 1.0 + it, learn = false) }
        assertEquals(setOf("OWN", "OLD"), ids(RecommendationSql.FORGOTTEN_FAVORITES).toSet())
    }

    @Test
    fun `keep listening's albums are this phone's own`() {
        song("OWN", "THEIRS")
        for ((album, id) in listOf("A_OWN" to "OWN", "A_THEIRS" to "THEIRS")) {
            exec("INSERT INTO album(id, title, songCount, duration, lastUpdateTime) VALUES ('$album', '$album', 1, 200, 0)")
            exec("UPDATE song SET albumId = '$album' WHERE id = '$id'")
        }
        playAs("OWN", 1.0, learn = true)
        repeat(6) { playAs("THEIRS", 0.5, learn = false) }
        assertEquals(listOf("A_OWN"), ids(RecommendationSql.KEEP_LISTENING_ALBUMS, 0, 10, 0))
    }

    @Test
    fun `the artists played most, whose rows Home asks YouTube for, go by this phone's own plays`() {
        song("OWN", "THEIRS")
        exec("UPDATE song SET inLibrary = 1")
        for ((artist, id) in listOf("B_OWN" to "OWN", "A_THEIRS" to "THEIRS")) {
            exec("INSERT INTO artist(id, name, lastUpdateTime, isLocal) VALUES ('$artist', '$artist', 0, 0)")
            exec("INSERT INTO song_artist_map(songId, artistId, position) VALUES ('$id', '$artist', 0)")
        }
        exec("INSERT INTO playCount(song, year, month, count) VALUES ('OWN', 2026, 11, 3), ('THEIRS', 2026, 11, 10)")
        val ranked = { ids(RecommendationSql.MOST_PLAYED_ARTISTS, 0, 1, 10) }
        assertEquals("by the counter alone", listOf("A_THEIRS", "B_OWN"), ranked())
        repeat(9) { playAs("THEIRS", 0.5, learn = false) }
        assertEquals(listOf("B_OWN", "A_THEIRS"), ranked())
    }

    @Test
    fun `every row and radio made from what was played asks whether to learn from it`() {
        val made = mapOf(
            "QUICK_PICKS" to RecommendationSql.QUICK_PICKS, "FORGOTTEN_FAVORITES" to RecommendationSql.FORGOTTEN_FAVORITES,
            "KEEP_LISTENING_ALBUMS" to RecommendationSql.KEEP_LISTENING_ALBUMS, "MOST_PLAYED_ARTISTS" to RecommendationSql.MOST_PLAYED_ARTISTS,
            "MOST_PLAYED_SONGS" to com.dd3boh.outertune.db.daos.SongsDao.MOST_PLAYED_SONGS,
            "HEARD_WITH" to RadioSql.HEARD_WITH, "BY_ITS_ARTISTS" to RadioSql.BY_ITS_ARTISTS,
        )
        for ((name, sql) in made) assertTrue(name, "learn = 0" in sql || "learn = 1" in sql)
        // The queries Home, the widget and Android Auto call are these.
        fun dao(name: String) = java.io.File("src/main/java/com/dd3boh/outertune/db/daos/$name.kt").readText()
        assertTrue("@Query(RecommendationSql.KEEP_LISTENING_ALBUMS)\n    fun mostPlayedAlbums(" in dao("AlbumsDao"))
        assertTrue("@Query(RecommendationSql.MOST_PLAYED_ARTISTS)\n    fun mostPlayedArtists(" in dao("ArtistsDao"))
        assertTrue("@Query(MOST_PLAYED_SONGS)\n    fun mostPlayedSongs(" in dao("SongsDao"))
    }
}
