/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db

import androidx.sqlite.driver.SupportSQLiteConnection
import org.junit.Assert.assertEquals
import org.junit.Test
import java.sql.Connection

/**
 * Schema 29, the 0.14 engine's local part (Unreleased.NEW_ENGINE): one new table, local_match, and nothing existing
 * touched. The podcasts' database (28) is taken through Room's own step, as the phone runs it, with rows in the song,
 * listen and related tables: every row comes out as it was, the new table empty, and the whole as a database made new
 * at 29. MigrationFromReleasedTest and RecorderMigrationTest take the older ones all the way here too.
 */
class LocalMatchMigrationTest {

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

    @Test
    fun `the podcasts' database takes the new table, every row as it was`() {
        val old = SchemaDb.open(version = 28)
        old.exec("INSERT INTO song(id, title, duration, liked, isLocal, localPath) VALUES ('s1', 'One', 200, 1, 0, NULL), ('LSfile00001', 'Instant Crush', 337, 0, 1, '/Music/a.flac')")
        old.exec("""INSERT INTO listen(id, songId, startedAt, endedAt, tzOffsetMin, playedMs, durationMs, ratio, endReason, origin, originSlot,
            queueId, autoplayDepth, sessionId, counted, learn, runId, endPositionMs, contextChip, output)
            VALUES (5, 'LSfile00001', 1000, 338000, 60, 337000, 337000, 1.0, 1, 2, 3, 77, 0, 1000, 1, 1, 9, 337000, 0, 2)""")
        old.exec("INSERT INTO related_song_map(songId, relatedSongId, fetchedAt, source) VALUES ('s1', 'LSfile00001', 42, 0)")
        old.exec("INSERT INTO song_version_map(songId, versionId, fetchedAt) VALUES ('s1', 'v1', 42)")
        val tables = listOf("song", "listen", "related_song_map", "song_version_map")
        val before = tables.associateWith { old.rows("SELECT * FROM $it ORDER BY 1") }

        val step = InternalDatabase_AutoMigration_28_29_Impl()
        assertEquals(28, step.startVersion)
        assertEquals(29, step.endVersion)
        step.migrate(SupportSQLiteConnection(JdbcSupportDatabase(old)))

        for (table in tables) assertEquals(table, before[table], old.rows("SELECT * FROM $table ORDER BY 1"))
        assertEquals(listOf(listOf("0")), old.rows("SELECT COUNT(*) FROM local_match"))
        val fresh = shape(SchemaDb.open(version = 29))
        val migrated = shape(old)
        assertEquals(fresh.keys, migrated.keys)
        for (key in fresh.keys) assertEquals(key, fresh[key], migrated[key])
    }

    @Test
    fun `an answer written after the step takes the defaults the entity gives, and goes with its song`() {
        val old = SchemaDb.open(version = 28)
        InternalDatabase_AutoMigration_28_29_Impl().migrate(SupportSQLiteConnection(JdbcSupportDatabase(old)))
        old.exec("PRAGMA foreign_keys = ON")
        old.exec("INSERT INTO song(id, title, duration, liked, isLocal) VALUES ('LSfile00001', 'Instant Crush', 337, 0, 1)")
        old.exec("INSERT INTO local_match(songId, youtubeId, how, score, tags, matchedAt) VALUES ('LSfile00001', 'ytMatch0001', 1, 0.94, -12345, 7)")
        assertEquals(listOf(listOf("LSfile00001", "ytMatch0001", "1", "0.94", "-12345", "7", "0")), old.rows("SELECT * FROM local_match"))
        old.exec("DELETE FROM song WHERE id = 'LSfile00001'")
        assertEquals(listOf(listOf("0")), old.rows("SELECT COUNT(*) FROM local_match"))
    }
}
