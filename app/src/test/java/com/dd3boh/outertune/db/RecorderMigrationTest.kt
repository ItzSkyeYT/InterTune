/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db

import androidx.room.migration.Migration
import androidx.sqlite.driver.SupportSQLiteConnection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.sql.Connection

/**
 * Schema 27, 0.13.5's recorder (listen.output, playlist_song_map.addedAt, impression.signals), reached from every
 * database the app still opens. A database Room cannot match to the schema it expects is a crash at launch for everyone
 * who updates, so each is taken through Room's own migrations, as the phone runs them, and compared with a database made
 * new at 27 by Room's own rules (TableInfo: columns by name, their affinity, not null, primary key and the default the
 * schema asks for; foreign keys; the indices made by CREATE INDEX; the views' text):
 * - from 26, 0.13's, with rows in the three tables, every value kept and the new columns at "not known";
 * - from 20, the schema of InterTune's first release (0.10.1-intertune.1), the oldest any InterTune install has;
 * - from 2, the oldest schema the app still migrates (its first, 1, was never exported), through the hand-written
 *   migrations and the specs that read with a cursor, on Android's database API over JDBC (JdbcSupportDatabase).
 */
class RecorderMigrationTest {

    private fun Connection.rows(sql: String): List<List<String?>> = createStatement().use { st ->
        st.executeQuery(sql).use { rs ->
            val n = rs.metaData.columnCount
            buildList { while (rs.next()) add((1..n).map { rs.getString(it) }) }
        }
    }

    private fun Connection.exec(sql: String) {
        createStatement().use { it.execute(sql) }
    }

    /** Room's TableInfo affinity of a declared type. */
    private fun affinity(type: String?): String {
        val t = type.orEmpty().uppercase()
        return when {
            "INT" in t -> "INTEGER"
            "CHAR" in t || "CLOB" in t || "TEXT" in t -> "TEXT"
            "BLOB" in t || t.isEmpty() -> "BLOB"
            "REAL" in t || "FLOA" in t || "DOUB" in t -> "REAL"
            else -> "NUMERIC"
        }
    }

    /** A default as Room compares it: no surrounding parentheses, and NULL as none. */
    private fun default(value: String?): String? {
        var v = value?.trim() ?: return null
        while (v.length >= 2 && v.startsWith("(") && v.endsWith(")")) v = v.substring(1, v.length - 1).trim()
        return v.takeUnless { it.equals("NULL", ignoreCase = true) }
    }

    private class Column(val type: String, val notNull: String?, val default: String?, val pk: String?)

    private class Shape(
        val columns: Map<String, Map<String, Column>>,
        val foreignKeys: Map<String, List<String>>,
        val indices: Map<String, List<String>>,
        val views: Map<String, String?>,
    )

    private fun shape(db: Connection): Shape {
        val tables = db.rows("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name NOT IN ('android_metadata', 'room_master_table')").map { it[0]!! }
        return Shape(
            columns = tables.associateWith { t ->
                db.rows("PRAGMA table_info(`$t`)").associate { c -> c[1]!! to Column(affinity(c[2]), c[3], default(c[4]), c[5]) }
            },
            foreignKeys = tables.associateWith { t ->
                db.rows("PRAGMA foreign_key_list(`$t`)").map { f -> "${f[2]}(${f[4]}) <- ${f[3]} on update ${f[5]}, on delete ${f[6]}" }.sorted()
            },
            indices = tables.associateWith { t ->
                db.rows("PRAGMA index_list(`$t`)").filter { it[3] == "c" }.map { i ->
                    "${i[1]} unique=${i[2]} ${db.rows("PRAGMA index_info(`${i[1]}`)").map { it[2] }}"
                }.sorted()
            },
            views = db.rows("SELECT name, sql FROM sqlite_master WHERE type = 'view'").associate { it[0]!! to it[1] },
        )
    }

    /** [migrated] against [fresh], as Room checks a database it has migrated: a fresh column's default only if it has one. */
    private fun assertRoomMatches(fresh: Shape, migrated: Shape) {
        assertEquals("tables", fresh.columns.keys, migrated.columns.keys)
        for ((table, columns) in fresh.columns) {
            val got = migrated.columns.getValue(table)
            assertEquals("columns of $table", columns.keys, got.keys)
            for ((name, want) in columns) {
                val c = got.getValue(name)
                assertEquals("$table.$name type", want.type, c.type)
                assertEquals("$table.$name not null", want.notNull, c.notNull)
                assertEquals("$table.$name primary key", want.pk, c.pk)
                if (want.default != null) assertEquals("$table.$name default", want.default, c.default)
            }
            assertEquals("foreign keys of $table", fresh.foreignKeys[table], migrated.foreignKeys[table])
            assertEquals("indices of $table", fresh.indices[table], migrated.indices[table])
        }
        assertEquals("views", fresh.views, migrated.views)
    }

    /**
     * Room's own migrations over [db], from [from] to the current version, through Android's database API: the tables of
     * the inserts made with ContentValues, which a JVM test cannot read and so leaves out (JdbcSupportDatabase).
     */
    private fun migrate(db: Connection, from: Int): List<String> {
        val all: List<Migration> = listOf(
            InternalDatabase_AutoMigration_2_3_Impl(), InternalDatabase_AutoMigration_3_4_Impl(),
            InternalDatabase_AutoMigration_4_5_Impl(), InternalDatabase_AutoMigration_5_6_Impl(),
            InternalDatabase_AutoMigration_6_7_Impl(), InternalDatabase_AutoMigration_7_8_Impl(),
            InternalDatabase_AutoMigration_8_9_Impl(), InternalDatabase_AutoMigration_9_10_Impl(),
            InternalDatabase_AutoMigration_10_11_Impl(), InternalDatabase_AutoMigration_11_12_Impl(),
            InternalDatabase_AutoMigration_12_13_Impl(), InternalDatabase_AutoMigration_13_14_Impl(),
            MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17,
            InternalDatabase_AutoMigration_17_18_Impl(), InternalDatabase_AutoMigration_18_19_Impl(),
            InternalDatabase_AutoMigration_19_20_Impl(), InternalDatabase_AutoMigration_20_21_Impl(),
            InternalDatabase_AutoMigration_21_22_Impl(), InternalDatabase_AutoMigration_22_23_Impl(),
            InternalDatabase_AutoMigration_23_24_Impl(), InternalDatabase_AutoMigration_24_25_Impl(),
            InternalDatabase_AutoMigration_25_26_Impl(), InternalDatabase_AutoMigration_26_27_Impl(),
            InternalDatabase_AutoMigration_27_28_Impl(), InternalDatabase_AutoMigration_28_29_Impl(),
            InternalDatabase_AutoMigration_29_30_Impl(), InternalDatabase_AutoMigration_30_31_Impl(),
        )
        assertEquals("one step for each version from 2 to now", MusicDatabase.MUSIC_DATABASE_VERSION - 2, all.size)
        val support = JdbcSupportDatabase(db)
        val connection = SupportSQLiteConnection(support)
        var at = from
        for (m in all.dropWhile { it.startVersion < from }) {
            assertEquals(at, m.startVersion)
            m.migrate(connection)
            at = m.endVersion
        }
        assertEquals(MusicDatabase.MUSIC_DATABASE_VERSION, at)
        return support.skippedInserts
    }

    @Test
    fun `the oldest database the app still migrates comes out as a new one`() {
        val old = SchemaDb.open(version = 2)
        // 12 to 13 makes InnerTune's two playlists (its liked songs, its library) even with no songs: rows, not layout.
        assertEquals(listOf("playlist", "playlist"), migrate(old, 2))
        assertRoomMatches(shape(SchemaDb.open()), shape(old))
    }

    @Test
    fun `the first InterTune release's database comes out as a new one`() {
        val old = SchemaDb.open(version = 20)
        assertEquals(emptyList<String>(), migrate(old, 20))
        assertRoomMatches(shape(SchemaDb.open()), shape(old))
    }

    @Test
    fun `0_13's database takes the recorder's columns, every row as it was`() {
        val old = SchemaDb.open(version = 26)
        old.exec("INSERT INTO song(id, title, duration, liked) VALUES ('s1', 'One', 200, 1), ('s2', 'Two', 180, 0)")
        old.exec("""INSERT INTO listen(id, songId, startedAt, endedAt, tzOffsetMin, playedMs, durationMs, ratio, endReason, origin, originSlot,
            queueId, autoplayDepth, sessionId, counted, learn, runId, endPositionMs, contextChip)
            VALUES (5, 's1', 1000, 201000, 60, 200000, 200000, 1.0, 1, 2, 3, 77, 0, 1000, 1, 1, 9, 200000, 0)""")
        old.exec("INSERT INTO playlist(id, name, isEditable, isLocal) VALUES ('LP1', 'Mine', 1, 1)")
        old.exec("INSERT INTO playlist_song_map(id, playlistId, songId, position, setVideoId) VALUES (3, 'LP1', 's2', 0, 'entry')")
        old.exec("INSERT INTO row_build(id, builtAt, rowKey, sessionId, bucket, contextChip, dial, engineVersion, seeds, weights) VALUES (8, 1, 1, 1, 0, 0, 50, 0, '[]', '{}')")
        old.exec("INSERT INTO impression(id, buildId, songId, slot, visibleAt, visibleMs, features, sources) VALUES (4, 8, 's1', 2, 5000, 0, '0.1,0.2', 1)")
        val listenBefore = old.rows("SELECT * FROM listen")
        assertEquals(emptyList<String>(), migrate(old, 26))
        // Every column it had, as it was, and the new one at "not known"; and 31's profile, the first (ProfilesMigrationTest).
        val listen = old.rows("SELECT * FROM listen")
        assertEquals(listenBefore.single(), listen.single().dropLast(2))
        assertEquals(listOf(listOf("0", "1")), old.rows("SELECT output, profileId FROM listen"))
        assertEquals(listOf(listOf("LP1", "s2", "0", "entry", null)), old.rows("SELECT playlistId, songId, position, setVideoId, addedAt FROM playlist_song_map"))
        assertEquals(listOf(listOf("8", "s1", "2", "5000", "0", "0.1,0.2", "1", null)),
            old.rows("SELECT buildId, songId, slot, visibleAt, visibleMs, features, sources, signals FROM impression"))
        assertRoomMatches(shape(SchemaDb.open()), shape(old))
        // A new row takes the defaults the entities give.
        old.exec("""INSERT INTO listen(songId, startedAt, endedAt, tzOffsetMin, playedMs, durationMs, ratio, endReason, origin, originSlot,
            queueId, autoplayDepth, sessionId, counted) VALUES ('s2', 1, 2, 0, 1, 1, 1.0, 1, 0, -1, 0, 0, 1, 0)""")
        assertTrue(old.rows("SELECT output FROM listen WHERE songId = 's2'").single().single() == "0")
    }
}
