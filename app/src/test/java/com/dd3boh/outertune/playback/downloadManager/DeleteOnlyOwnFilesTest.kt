/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback.downloadManager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Where the rule of DownloadOwnershipTest is kept (#348, the 0.13.5 scan): the one delete of a song's file asks it before
 * anything goes, with the record's size and time and the folder's of the file as it is now; both writes record what they
 * wrote with its size and time; nothing outside the main download folder is read or deleted; the outcome has a name of its
 * own that ends nothing, and the person is told the file stays, never that InterTune did not save it, in English and in French.
 */
class DeleteOnlyOwnFilesTest {
    private val main = File("src/main/java/com/dd3boh/outertune")
    private val manager = File(main, "playback/downloadManager/DirectoryMangerOt.kt").readText()
    private val delete = manager.substringAfter("fun deleteFile(mediaId: String): FileRemoval {").substringBefore("\n    }\n")

    @Test
    fun `the delete asks whose the file is, as it is now, before it deletes anything`() {
        val asked = delete.indexOf("DownloadOwnership.verdict(")
        val deleted = delete.indexOf("file.delete()")
        assertTrue(delete, asked in 0 until deleted)
        // The record's size and time of it, and the folder's now: a file put in the place of the app's own is told apart.
        assertTrue(delete, delete.contains("val stamp = docId?.let(written::stampOf)"))
        assertTrue(delete, delete.contains("DownloadOwnership.verdict(now.name, mediaId, stamp, now.stamp)"))
        assertTrue(delete, delete.indexOf("val now = described(file.uri)") in 0 until asked)
        assertTrue(delete, delete.contains("if (!verdict.mayDelete) {"))
        assertTrue(delete, "return FileRemoval.NOT_OURS" in delete)
        assertFalse("the path alone proves nothing any more", "written::contains" in manager)
    }

    @Test
    fun `a file gone already ends its download without a delete, and a deleted or gone one leaves the record`() {
        // No answer from the folder for the file: nothing is deleted, and fileRemoval tells gone from out of reach.
        assertTrue(delete, delete.contains("deleted = now != null && file.delete(),"))
        val over = delete.indexOf("if (removal.over) {")
        assertTrue(over > 0)
        assertTrue("a deleted file leaves the record", delete.indexOf("written.remove(") > over)
    }

    @Test
    fun `both writes record what they wrote, with its size and time`() {
        val save = manager.substringAfter("fun saveFile(").substringBefore("\n    fun ")
        val song = manager.substringAfter("fun saveSongFile(").substringBefore("\n    fun ")
        assertTrue(save, "written.add(it, stampOf(newFile))" in save)
        assertTrue(song, "written.add(it, stampOf(newFile))" in song)
        // As the folder gives them once the file is whole and named: after the write, never before.
        assertTrue(save, save.indexOf("writeWhole(") in 0 until save.indexOf("written.add("))
        assertTrue(song, song.indexOf("writeWhole(") in 0 until song.indexOf("written.add("))
        assertTrue(manager.contains("private fun stampOf(file: DocumentFile): FileStamp? = described(file.uri)?.stamp"))
    }

    @Test
    fun `nothing outside the main download folder is ever read or deleted`() {
        val inMain = delete.indexOf("if (!isInMainDir(file)) return FileRemoval.READ_ONLY")
        assertTrue(delete, inMain > 0)
        for (call in listOf("described(file.uri)", "DownloadOwnership.verdict(", "markedFor(file", "file.delete()")) {
            assertTrue(call, delete.indexOf(call) > inMain)
        }
        // The mark is read, never written.
        val marked = manager.substringAfter("private fun markedFor(").substringBefore("}.getOrNull()")
        assertTrue(marked, marked.contains("openInputStream(file.uri)"))
        for (write in listOf("openOutputStream", "delete", "rename", "createFile", "createDocument")) assertFalse(write, marked.contains(write))
        // And no new way to delete: every delete in the folder manager is one of these, as before.
        val deletes = Regex("""\.delete\(\)|deleteDocument\(""").findAll(manager).map { m ->
            Regex("""\bfun (\w+)\(""").findAll(manager.substring(0, m.range.first)).last().groupValues[1]
        }.toSet()
        assertEquals(setOf("deleteFile", "writeWhole", "ownFileAt", "removeCopy", "getAvailableFiles"), deletes)
    }

    @Test
    fun `not the app's file ends nothing, and the person is told it stays`() {
        assertTrue(manager.contains("NOT_OURS(false)"))
        val util = File(main, "playback/DownloadUtil.kt").readText()
        val deleteSong = util.substringAfter("private fun deleteSong(id: String) {").substringBefore("\n    }\n")
        assertTrue(deleteSong, "FileRemoval.NOT_OURS" in deleteSong && "R.string.remove_download_not_ours" in deleteSong)
    }

    @Test
    fun `the words say the file stays, never that InterTune did not save it, in English and in French`() {
        val words = mapOf(
            // 0.13.5 said "InterTune didn't save this file", of files 0.13 and 0.13.1 had saved.
            "values" to Regex("""(didn'?t|did not|never|not) (save|saved|create|created|make|made|download|downloaded)|stays""", RegexOption.IGNORE_CASE),
            "values-fr" to Regex("""(n'a pas|n’a pas|jamais|pas) (créé|enregistré|téléchargé|fait)|reste""", RegexOption.IGNORE_CASE),
        )
        for ((folder, said) in words) {
            val text = File("src/main/res/$folder/strings-ot.xml").readText()
            val line = Regex("""<string name="remove_download_not_ours"[^>]*>(.*?)</string>""").find(text)?.groupValues?.get(1)
            assertTrue("$folder has no remove_download_not_ours", line != null)
            val plain = line!!.replace("\\'", "'")
            assertEquals("$folder: $plain", listOf(if (folder == "values") "stays" else "reste"), said.findAll(plain).map { it.value.lowercase() }.toList())
            assertFalse("—" in plain || "–" in plain)
            assertTrue(plain.split(Regex("""(?<=[.!?])\s+""")).count { it.isNotBlank() } <= 2)
        }
    }
}
