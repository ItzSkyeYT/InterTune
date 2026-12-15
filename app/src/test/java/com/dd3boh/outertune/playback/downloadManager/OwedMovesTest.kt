/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback.downloadManager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * #453: a song downloaded while it played, the app closed before it was let go, stayed inside the app for good. The
 * moves still owed outlive the app (OwedMoves), and the next start makes them (DownloadUtil).
 */
class OwedMovesTest {
    @get:Rule
    val dir = TemporaryFolder()

    @Test
    fun `what is owed outlives the app, and what is settled goes`() {
        val file = File(dir.root, "owed.txt")
        OwedMoves(file).apply {
            owe("aaaaaaaaaaa")
            owe("bbbbbbbbbbb")
            owe("aaaaaaaaaaa")
        }
        val again = OwedMoves(file)
        assertEquals(setOf("aaaaaaaaaaa", "bbbbbbbbbbb"), again.all())
        again.settled(listOf("aaaaaaaaaaa", "never-owed"))
        assertEquals(setOf("bbbbbbbbbbb"), OwedMoves(file).all())
        assertFalse("nothing left behind it", File(dir.root, "owed.txt.new").exists())
    }

    @Test
    fun `a list that can't be read is an empty one`() {
        assertEquals(emptySet<String>(), OwedMoves(File(dir.root, "none.txt")).all())
        val odd = File(dir.root, "odd.txt").apply { writeText("\n  ok_id-123 \nwith space\n" + "x".repeat(500) + "\n") }
        assertEquals(setOf("ok_id-123"), OwedMoves(odd).all())
        val folder = dir.newFolder("a-folder")
        assertEquals(emptySet<String>(), OwedMoves(folder).all())
    }

    @Test
    fun `the player's first word about what it has open is heard`() {
        val held = HeldWhilePlaying()
        assertFalse(held.heard)
        held.playerHas(emptySet())
        assertTrue(held.heard)
    }

    @Test
    fun `every finished download owes its move, and the next start makes the moves still owed`() {
        val util = File("src/main/java/com/dd3boh/outertune/playback/DownloadUtil.kt").readText()
        val changed = util.substringAfter("override fun onDownloadChanged(").substringBefore("\n                }\n")
        assertTrue(changed, "owedMoves.owe(download.request.id)" in changed)
        // At the start, once the downloads are listed: moved, or nothing owed without a folder.
        val init = util.substringAfter("    init {").substringBefore("\n        downloadManager.addListener(")
        assertTrue(init, init.indexOf("moveOwed()") > init.indexOf("rescanDownloads()"))
        val owed = util.substringAfter("private suspend fun moveOwed() {").substringBefore("\n    }\n")
        assertTrue(owed, "migrateDownloads(quiet = true, only = owed)" in owed)
        // Never before the player has said what it has open: a song it plays again from inside the app waits (HeldWhilePlaying).
        assertTrue(owed, owed.indexOf("while (!inPlay.heard") in 0 until owed.indexOf("migrateDownloads("))
        assertTrue(owed, "owedMoves.settled(owed)" in owed)
        // Settled as each one moves or is removed, and those no longer downloaded, never one the folder refused.
        val migrate = util.substringAfter("suspend fun migrateDownloads(").substringBefore("\n    private suspend fun saveSongFile(")
        assertTrue(migrate, "FolderMove.MOVED -> {\n                        movedCount++\n                        owedMoves.settled(listOf(s.key))" in migrate)
        assertTrue(migrate, "owedMoves.settled(only - completed.keys)" in migrate)
        assertFalse(migrate.substringAfter("FolderMove.NOT_WRITTEN").substringBefore("\n"), "settled" in migrate.substringAfter("FolderMove.NOT_WRITTEN").substringBefore("\n"))
    }
}
