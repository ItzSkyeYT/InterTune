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
 * Schema 30, the library search's own history (LibrarySearchHistory): one new table, library_search_history, and nothing
 * existing touched. The database of 29 is taken through Room's own step, as the phone runs it, with YouTube Music's
 * search history and a song in it: every row comes out as it was, the new table empty, and the whole as a database made
 * new at 30. MigrationFromReleasedTest and RecorderMigrationTest take the older ones all the way here too.
 */
class LibrarySearchHistoryMigrationTest {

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
    fun `the database of 29 takes the library's history, every row as it was`() {
        val old = SchemaDb.open(version = 29)
        old.exec("INSERT INTO search_history(id, `query`) VALUES (1, 'daft punk'), (2, 'abba')")
        old.exec("INSERT INTO song(id, title, duration, liked, inLibrary) VALUES ('s1', 'One More Time', 320, 1, 5)")
        val tables = listOf("search_history", "song")
        val before = tables.associateWith { old.rows("SELECT * FROM $it ORDER BY 1") }

        val step = InternalDatabase_AutoMigration_29_30_Impl()
        assertEquals(29, step.startVersion)
        assertEquals(30, step.endVersion)
        step.migrate(SupportSQLiteConnection(JdbcSupportDatabase(old)))

        for (table in tables) assertEquals(table, before[table], old.rows("SELECT * FROM $table ORDER BY 1"))
        assertEquals("YouTube Music's searches stay in their own list", listOf(listOf("0")), old.rows("SELECT COUNT(*) FROM library_search_history"))
        val fresh = shape(SchemaDb.open(version = 30))
        val migrated = shape(old)
        assertEquals(fresh.keys, migrated.keys)
        for (key in fresh.keys) assertEquals(key, fresh[key], migrated[key])
    }

    @Test
    fun `after the step the same words can be in both searches' histories, once in each`() {
        val old = SchemaDb.open(version = 29)
        old.exec("INSERT INTO search_history(`query`) VALUES ('daft punk')")
        InternalDatabase_AutoMigration_29_30_Impl().migrate(SupportSQLiteConnection(JdbcSupportDatabase(old)))
        old.exec("INSERT INTO library_search_history(`query`) VALUES ('daft punk')")
        assertEquals(listOf(listOf("1", "daft punk")), old.rows("SELECT id, `query` FROM library_search_history"))
        assertEquals(listOf(listOf("daft punk")), old.rows("SELECT `query` FROM search_history"))
        // Words are in the library's list once: the entity's unique index, which the keep (REPLACE) relies on.
        assertThrows(SQLException::class.java) { old.exec("INSERT INTO library_search_history(`query`) VALUES ('daft punk')") }
    }
}
