/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.viewmodels

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A backup made by a newer InterTune says so, and what to do, instead of "Could not restore incompatible database"
 * (17 Dec 2026: a Tester backup, database 30, refused by 0.13.5 at 27).
 */
class BackupVersionTest {
    private val source = File("src/main/java/com/dd3boh/outertune/viewmodels/BackupRestoreViewModel.kt").readText()

    @Test
    fun `only a database above this app's is newer, and an unreadable one is not`() {
        assertTrue(BackupVersion.isNewer(31, current = 30))
        assertFalse(BackupVersion.isNewer(30, current = 30))
        assertFalse(BackupVersion.isNewer(27, current = 30))
        assertFalse(BackupVersion.isNewer(null, current = 30))
    }

    @Test
    fun `a refused backup that is newer is named as one, with the update to make`() {
        assertTrue("backupVersion = BackupVersion.of(probeFile)" in source)
        assertTrue("if (databaseFound && BackupVersion.isNewer(backupVersion)) throw NewerBackupPicked(backupVersion!!)" in source)
        assertTrue("if (it is NewerBackupPicked) {" in source)
        assertTrue("R.string.err_restore_newer_backup" in source)
        // Read against this app's own schema version, not a number written here.
        assertTrue("current: Int = MusicDatabase.MUSIC_DATABASE_VERSION" in source)
    }
}
