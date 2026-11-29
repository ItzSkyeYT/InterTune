/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.viewmodels

import com.dd3boh.outertune.utils.BackupWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.sql.Connection
import java.sql.DriverManager

/**
 * Restoring a damaged backup emptied the library (the end-to-end test of 29 Nov 2026). Room opens a file SQLite cannot
 * read by deleting it and making an empty database in its place, and that empty one passed the check and was moved in.
 * The backup's database is checked by itself before Room sees it. What SQLite says of each damaged file is asked of
 * SQLite itself (sqlite-jdbc); Android's own open cannot run on the JVM, so where the check stands is read from the
 * source, and the whole of it was to be tried on a device.
 */
class RestoreDamagedBackupTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun open(db: File): Connection = DriverManager.getConnection("jdbc:sqlite:${db.path}")

    private fun Connection.one(sql: String): String? =
        createStatement().use { s -> s.executeQuery(sql).use { if (it.next()) it.getString(1) else null } }

    /** A library of [songs] songs, large enough to span many pages. */
    private fun library(songs: Int): File = File(folder.root, "library.db").also { file ->
        open(file).use { c ->
            c.createStatement().use { s ->
                s.execute("CREATE TABLE song (id TEXT PRIMARY KEY NOT NULL, title TEXT NOT NULL)")
                s.execute("PRAGMA user_version = 26")
            }
            c.autoCommit = false
            c.prepareStatement("INSERT INTO song VALUES (?, ?)").use { insert ->
                for (i in 1..songs) {
                    insert.setString(1, "song$i")
                    insert.setString(2, "A title long enough to fill the pages of the file, number $i")
                    insert.execute()
                }
            }
            c.commit()
        }
    }

    /** What librarySongs asks of a file, asked of SQLite: the number of songs, or null for what it refuses. */
    private fun songsBySqlite(file: File): Long? = runCatching {
        open(file).use { c ->
            val version = c.one("PRAGMA user_version")!!.toInt()
            val table = c.one("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'song'") != null
            if (version <= 0 || !table || c.one("PRAGMA integrity_check") != "ok") null
            else c.one("SELECT COUNT(*) FROM song")!!.toLong()
        }
    }.getOrNull()

    @Test
    fun `a whole library passes with its songs, an empty one too`() {
        assertEquals(4000L, songsBySqlite(library(4000)))
        File(folder.root, "library.db").delete()
        assertEquals(0L, songsBySqlite(library(0)))
    }

    @Test
    fun `a file that is no database, one cut in half, and one with nothing in it are all refused`() {
        val junk = folder.newFile("junk.db").apply { writeBytes(ByteArray(8192) { (it * 31 + 7).toByte() }) }
        assertEquals("not a database", null, songsBySqlite(junk))

        val whole = library(4000)
        val half = File(folder.root, "half.db").apply { writeBytes(whole.readBytes().copyOf((whole.length() / 2).toInt())) }
        assertEquals("cut in half", null, songsBySqlite(half))

        // SQLite takes an empty file for a new, empty database, with nothing wrong with it: only its version and its
        // tables tell it from a library, and Room would have made both.
        val empty = folder.newFile("empty.db")
        open(empty).use { c ->
            assertEquals("ok", c.one("PRAGMA integrity_check"))
            assertEquals("0", c.one("PRAGMA user_version"))
        }
        assertEquals("an empty file", null, songsBySqlite(empty))
        assertNotEquals(null, songsBySqlite(whole))
    }

    @Test
    fun `a library that held songs and has none once Room opened it is refused`() {
        assertFalse(BackupWriter.keepsSongs(before = 151, after = 0))
        assertTrue(BackupWriter.keepsSongs(before = 151, after = 151))
        assertTrue("a migration may leave some out", BackupWriter.keepsSongs(before = 151, after = 150))
        assertTrue("an empty library's backup is one", BackupWriter.keepsSongs(before = 0, after = 0))
    }

    @Test
    fun `the backup's database is checked by itself before Room opens it, with a handler that deletes nothing`() {
        val restore = File("src/main/java/com/dd3boh/outertune/viewmodels/BackupRestoreViewModel.kt").readText()
            .substringAfter("private suspend fun restoreValidatedDatabase(").substringBefore("\n    }\n")
        val copied = restore.indexOf("inputStream.copyTo(outputStream)")
        val alone = restore.indexOf("val songs = BackupWriter.librarySongs(probeFile)")
        val room = restore.indexOf("InternalDatabase.newTestInstance(")
        assertTrue("$copied, $alone, $room", copied in 0 until alone && alone < room)
        assertTrue(restore.contains("databaseValidated = songs != null && try {"))
        assertTrue(restore.contains("opened.isDatabaseIntegrityOk && BackupWriter.keepsSongs(songs, kept)"))

        val writer = File("src/main/java/com/dd3boh/outertune/utils/BackupWriter.kt").readText()
        val check = writer.substringAfter("internal fun librarySongs(file: File): Long? = try {").substringBefore("\n    /**")
        assertTrue(check, check.contains(") { Log.w(TAG, \"SQLite found \${file.name} damaged\") }.use { db ->"))
        assertTrue(check, check.contains("if (db.version <= 0 || !hasSongs || !db.isDatabaseIntegrityOk) {"))
    }
}
