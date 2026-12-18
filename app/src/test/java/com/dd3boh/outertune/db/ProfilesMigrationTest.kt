/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db

import androidx.sqlite.driver.SupportSQLiteConnection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.sql.Connection
import java.sql.SQLException

/**
 * Schema 31, listening profiles (Unreleased.PROFILES): the profile table, a profileId on each table that holds a person's
 * own rows (ProfileSql.TABLES), and the views that keep reads to the active profile. Nothing anyone has may be lost: the
 * database of 30, with a row in every one of those tables, is taken through Room's own step, as the phone runs it, and
 * every row comes out as it was, profile 1's, with profile 1 made and active, and the whole as a database made new at 31.
 * MigrationFromReleasedTest and RecorderMigrationTest take the older ones all the way here too.
 */
class ProfilesMigrationTest {

    private fun Connection.rows(sql: String): List<List<String?>> = createStatement().use { st ->
        st.executeQuery(sql).use { rs ->
            val n = rs.metaData.columnCount
            buildList { while (rs.next()) add((1..n).map { rs.getString(it) }) }
        }
    }

    private fun Connection.exec(sql: String) {
        createStatement().use { it.execute(sql) }
    }

    /** Every table's columns and indices and every view, as two databases can be compared by: as MigrationFromReleasedTest. */
    private fun shape(db: Connection): Map<String, Any> {
        val objects = db.rows("SELECT type, name, sql FROM sqlite_master WHERE name NOT LIKE 'sqlite_%' AND name NOT IN ('android_metadata', 'room_master_table') ORDER BY type, name")
        return objects.associate { (type, name, sql) ->
            "$type $name" to when (type) {
                "table" -> db.rows("PRAGMA table_info(`$name`)").map { c -> c.drop(1).toMutableList().also { if (it[3] == "NULL") it[3] = null } }.sortedBy { it[0] }
                "view" -> sql!!.substringAfter(" AS ").trim()
                else -> db.rows("PRAGMA index_info(`$name`)").map { it[2] } to (sql ?: "")
            }
        }
    }

    /** A database at 30 with a row in every table that becomes a person's, and in impression, which goes with its build. */
    private fun thirty(): Connection = SchemaDb.open(version = 30).apply {
        exec("INSERT INTO song(id, title, duration, liked, inLibrary) VALUES ('s1', 'One More Time', 320, 1, 5)")
        exec("""INSERT INTO listen(id, songId, startedAt, endedAt, tzOffsetMin, playedMs, durationMs, ratio, endReason, origin, originSlot,
            queueId, autoplayDepth, sessionId, counted, learn, runId, endPositionMs, contextChip, sourceEventId, output)
            VALUES (7, 's1', 1000, 321000, 60, 320000, 320000, 1.0, 1, 2, 0, 3, 0, 1000, 1, 1, 4, 320000, 0, 9, 2)""")
        exec("INSERT INTO event(id, songId, timestamp, playTime) VALUES (9, 's1', 321000, 320000)")
        exec("INSERT INTO playCount(song, year, month, count) VALUES ('s1', 2026, 12, 3)")
        exec("INSERT INTO listen_signal(id, listenId, songId, kind, positionMs, value, at) VALUES (2, 7, 's1', 1, 60000, -10.0, 61000)")
        exec("INSERT INTO row_build(id, builtAt, rowKey, sessionId, bucket, contextChip, dial, engineVersion, seeds, weights, shownIds) VALUES (5, 900, 1, 1000, 3, 0, 15, 2, '[]', '{}', 's1')")
        exec("INSERT INTO impression(id, buildId, songId, slot, team, visibleAt, outcome) VALUES (6, 5, 's1', 0, 1, 950, 1)")
        exec("INSERT INTO engine_weight(name, value, prior, lo, hi, updates) VALUES ('x_like', 0.7, 0.5, 0.0, 2.0, 12)")
        exec("INSERT INTO recommendation_exclusion(id, kind, targetId, label, reason, createdAt, expiresAt) VALUES (3, 1, 's1', 'One More Time', 2, 500, 9000)")
        exec("INSERT INTO search_history(id, `query`) VALUES (1, 'daft punk')")
        exec("INSERT INTO library_search_history(id, `query`) VALUES (1, 'discovery')")
        exec("""INSERT INTO recent_activity(id, title, thumbnail, explicit, shareLink, type, playlistId, radioPlaylistId, shufflePlaylistId, date)
            VALUES ('MPREb_1', 'Discovery', NULL, 0, 'https://music.youtube.com/browse/MPREb_1', 'ALBUM', 'OLAK', NULL, NULL, 1700000000000)""")
    }

    private val tables = ProfileSql.TABLES + "impression" + "song"

    private fun migrate(db: Connection) {
        val step = InternalDatabase_AutoMigration_30_31_Impl()
        assertEquals(30, step.startVersion)
        assertEquals(31, step.endVersion)
        step.migrate(SupportSQLiteConnection(JdbcSupportDatabase(db)))
    }

    @Test
    fun `the database of 30 takes profiles, every row as it was and all of it profile 1's`() {
        val old = thirty()
        val before = tables.associateWith { old.rows("SELECT * FROM `$it` ORDER BY 1") }
        for (table in tables) assertEquals("a row in $table to keep", 1, before.getValue(table).size)

        migrate(old)

        // Every row, every value: the profileId each table took is its last column, 1 on every row.
        for (table in ProfileSql.TABLES) {
            val after = old.rows("SELECT * FROM `$table` ORDER BY 1")
            assertEquals(table, before[table], after.map { it.dropLast(1) })
            assertEquals(table, listOf(listOf("1")), old.rows("SELECT DISTINCT profileId FROM `$table`"))
        }
        // A card is its build's, and the song is the phone's: neither took a column.
        for (table in listOf("impression", "song")) assertEquals(table, before[table], old.rows("SELECT * FROM `$table` ORDER BY 1"))
        // Profile 1, unnamed (it shows as the account's name, or Me) and the one listening.
        assertEquals(
            listOf(listOf("1", "", ProfileSql.FIRST_COLOUR.toString(), "1")),
            old.rows("SELECT id, name, colour, active FROM profile"),
        )
        assertEquals(1, old.rows("SELECT createdAt FROM profile WHERE createdAt > 1765000000000").size)
    }

    @Test
    fun `after the step every row reads through the active profile's views, as it read before`() {
        val old = thirty()
        migrate(old)
        for ((table, view) in ProfileSql.VIEWS) {
            assertEquals("$view against $table", old.rows("SELECT * FROM `$table` ORDER BY 1"), old.rows("SELECT * FROM `$view` ORDER BY 1"))
        }
    }

    @Test
    fun `after the step the database is the one made new at 31`() {
        val old = thirty()
        migrate(old)
        val fresh = shape(SchemaDb.open(version = 31))
        val migrated = shape(old)
        assertEquals(fresh.keys, migrated.keys)
        for (key in fresh.keys) assertEquals(key, fresh[key], migrated[key])
    }

    @Test
    fun `the first profile is made once, and run again the statements change nothing`() {
        val old = thirty()
        migrate(old)
        val profiles = old.rows("SELECT * FROM profile")
        ProfileSql.ENSURE.forEach { old.exec(it) }
        ProfileSql.ENSURE.forEach { old.exec(it) }
        assertEquals(profiles, old.rows("SELECT * FROM profile"))
    }

    @Test
    fun `after the step two profiles can each hold the same words, month and song, once each`() {
        val old = thirty()
        migrate(old)
        old.exec("INSERT INTO profile(id, name, colour, createdAt, active) VALUES (2, 'Sam', 0, 0, 0)")
        // Keys that were the table's alone are each profile's now.
        old.exec("INSERT INTO search_history(`query`, profileId) VALUES ('daft punk', 2)")
        old.exec("INSERT INTO library_search_history(`query`, profileId) VALUES ('discovery', 2)")
        old.exec("INSERT INTO playCount(song, year, month, count, profileId) VALUES ('s1', 2026, 12, 1, 2)")
        old.exec("INSERT INTO engine_weight(name, value, prior, lo, hi, updates, profileId) VALUES ('x_like', 0.5, 0.5, 0.0, 2.0, 0, 2)")
        old.exec("INSERT INTO recommendation_exclusion(kind, targetId, label, reason, createdAt, profileId) VALUES (1, 's1', 'One More Time', 1, 600, 2)")
        old.exec("""INSERT INTO recent_activity(id, title, thumbnail, explicit, shareLink, type, playlistId, radioPlaylistId, shufflePlaylistId, date, profileId)
            VALUES ('MPREb_1', 'Discovery', NULL, 0, '', 'ALBUM', NULL, NULL, NULL, 1, 2)""")
        for (table in listOf("search_history", "library_search_history", "playCount", "engine_weight", "recommendation_exclusion", "recent_activity")) {
            assertEquals(table, listOf(listOf("1"), listOf("2")), old.rows("SELECT profileId FROM `$table` ORDER BY profileId"))
        }
        // And still once in one profile.
        assertThrows(SQLException::class.java) { old.exec("INSERT INTO search_history(`query`, profileId) VALUES ('daft punk', 2)") }
        assertThrows(SQLException::class.java) { old.exec("INSERT INTO playCount(song, year, month, count, profileId) VALUES ('s1', 2026, 12, 9, 1)") }
    }
}
