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
 * Schema 28, podcasts (Unreleased.PODCASTS): two new tables, podcast and episode, and nothing existing touched. 0.13.5's
 * database (27) is taken through Room's own step, as the phone runs it, with rows in the song, listen and playlist
 * tables: every row comes out as it was, the two tables empty, and the whole as a database made new at 28.
 * RecorderMigrationTest takes the older ones (2, 20, 26) all the way here too.
 */
class PodcastsMigrationTest {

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
    fun `0_13_5's database takes the two podcast tables, every row as it was`() {
        val old = SchemaDb.open(version = 27)
        old.exec("INSERT INTO song(id, title, duration, liked) VALUES ('s1', 'One', 200, 1), ('ep1', 'An episode', 1500, 0)")
        old.exec("""INSERT INTO listen(id, songId, startedAt, endedAt, tzOffsetMin, playedMs, durationMs, ratio, endReason, origin, originSlot,
            queueId, autoplayDepth, sessionId, counted, learn, runId, endPositionMs, contextChip, output)
            VALUES (5, 's1', 1000, 201000, 60, 200000, 200000, 1.0, 1, 2, 3, 77, 0, 1000, 1, 1, 9, 200000, 0, 2)""")
        old.exec("INSERT INTO playlist(id, name, isEditable, isLocal) VALUES ('LP1', 'Mine', 1, 1)")
        old.exec("INSERT INTO playlist_song_map(id, playlistId, songId, position, setVideoId, addedAt) VALUES (3, 'LP1', 's1', 0, 'entry', 42)")
        val tables = listOf("song", "listen", "playlist", "playlist_song_map")
        val before = tables.associateWith { old.rows("SELECT * FROM $it ORDER BY 1") }

        val step = InternalDatabase_AutoMigration_27_28_Impl()
        assertEquals(27, step.startVersion)
        assertEquals(28, step.endVersion)
        step.migrate(SupportSQLiteConnection(JdbcSupportDatabase(old)))

        for (table in tables) assertEquals(table, before[table], old.rows("SELECT * FROM $table ORDER BY 1"))
        assertEquals(listOf(listOf("0")), old.rows("SELECT COUNT(*) FROM podcast"))
        assertEquals(listOf(listOf("0")), old.rows("SELECT COUNT(*) FROM episode"))
        val fresh = shape(SchemaDb.open(version = 28))
        val migrated = shape(old)
        assertEquals(fresh.keys, migrated.keys)
        for (key in fresh.keys) assertEquals(key, fresh[key], migrated[key])
    }

    @Test
    fun `a place written after the step takes the defaults the entity gives`() {
        val old = SchemaDb.open(version = 27)
        InternalDatabase_AutoMigration_27_28_Impl().migrate(SupportSQLiteConnection(JdbcSupportDatabase(old)))
        old.exec("INSERT INTO episode(id, showId) VALUES ('ep1', 'PLshow')")
        assertEquals(listOf(listOf("ep1", "PLshow", "0", "0", null, null)), old.rows("SELECT id, showId, positionMs, durationMs, playedAt, heardAt FROM episode"))
        old.exec("INSERT INTO podcast(id, title, savedAt) VALUES ('PLshow', 'The Daily', 7)")
        assertEquals(listOf(listOf("PLshow", "The Daily", null, null, null, "7")), old.rows("SELECT id, title, author, authorId, thumbnailUrl, savedAt FROM podcast"))
    }
}
