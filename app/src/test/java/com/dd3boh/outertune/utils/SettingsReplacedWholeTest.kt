/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * A restored backup's settings take the place of the ones there were whole or not at all (SettingsFile.replace): a phone with
 * no room left, where the library was put just before, keeps its settings and its sign-ins.
 */
class SettingsReplacedWholeTest {
    @get:Rule
    val dir = TemporaryFolder()

    private val before = ByteArray(40_000) { 1 }
    private val restored = ByteArray(90_000) { 2 }
    private lateinit var file: File

    @Before
    fun settings() {
        file = File(dir.newFolder("datastore"), "settings.preferences_pb").apply { writeBytes(before) }
    }

    /** What the folder holds, which is the settings and nothing else, however it went. */
    private fun alone() = assertEquals(listOf("settings.preferences_pb"), file.parentFile!!.list()!!.toList())

    /** A disk with room for [room] bytes more. */
    private class Full(file: File, private val room: Int) : FileOutputStream(file) {
        override fun write(b: ByteArray) {
            super.write(b, 0, minOf(room, b.size))
            if (room < b.size) throw IOException("write failed: ENOSPC (No space left on device)")
        }
    }

    @Test
    fun `the restored settings take the place of the old ones, and nothing is left beside them`() {
        SettingsFile.replace(file, restored)
        assertArrayEquals(restored, file.readBytes())
        alone()
        // A phone that has none yet gets them the same way.
        file.delete()
        SettingsFile.replace(file, restored)
        assertArrayEquals(restored, file.readBytes())
        alone()
    }

    @Test
    fun `a phone that is full keeps the settings it had, whole, and says why`() {
        for (room in listOf(0, 1, 40_000, 89_999)) {
            val said = assertThrows(IOException::class.java) { SettingsFile.replace(file, restored) { Full(it, room) } }
            assertTrue(said.message, "ENOSPC" in said.message!!)
            assertArrayEquals("with room for $room", before, file.readBytes())
            alone()
        }
        // With room for all of it the same way of writing puts them in place.
        SettingsFile.replace(file, restored) { Full(it, 90_000) }
        assertArrayEquals(restored, file.readBytes())
    }

    @Test
    fun `while the new ones are written the old ones are there to be read`() {
        SettingsFile.replace(file, restored) { beside ->
            assertFalse(beside == file)
            // DataStore's own name for the change it is writing.
            assertFalse(beside.name, beside.name.endsWith(".tmp"))
            object : FileOutputStream(beside) {
                override fun write(b: ByteArray) {
                    super.write(b, 0, b.size / 2)
                    assertArrayEquals(before, file.readBytes())
                    super.write(b, b.size / 2, b.size - b.size / 2)
                    assertArrayEquals(before, file.readBytes())
                }
            }
        }
        assertArrayEquals(restored, file.readBytes())
    }

    @Test
    fun `a name that cannot be taken is a failure too, not a restore said to be done`() {
        // A folder of that name with something in it stands in for a move the phone refuses.
        file.delete()
        File(file, "in the way").apply { parentFile!!.mkdirs() }.writeText("kept")
        assertThrows(IOException::class.java) { SettingsFile.replace(file, restored) }
        assertEquals("kept", File(file, "in the way").readText())
        alone()
    }

    @Test
    fun `a restore writes them that way, and never into the live file`() {
        val restore = File("src/main/java/com/dd3boh/outertune/viewmodels/BackupRestoreViewModel.kt").readText()
        val write = restore.substringAfter("private fun writeSettings(bytes: ByteArray) {").substringBefore("\n    }\n")
        assertTrue(write, "SettingsFile.replace(context.filesDir / \"datastore\" / SETTINGS_FILENAME, " in write)
        assertFalse(write, "outputStream" in write || "writeBytes" in write)
        // The one place there is: both kinds of restore go through it.
        assertEquals(1, Regex("""/ SETTINGS_FILENAME\b""").findAll(restore).count())
        assertEquals(2, Regex("""\bwriteSettings\((?!bytes: )""").findAll(restore).count())
    }
}
