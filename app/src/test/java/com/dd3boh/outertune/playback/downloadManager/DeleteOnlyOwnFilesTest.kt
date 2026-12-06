/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback.downloadManager

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Where the rule of DownloadOwnershipTest is kept (#348): the one delete of a song's file asks it before anything goes,
 * both writes record what they wrote, the outcome has a name of its own that ends nothing, and the person is told the
 * file is theirs, in English and in French.
 */
class DeleteOnlyOwnFilesTest {
    private val main = File("src/main/java/com/dd3boh/outertune")
    private val manager = File(main, "playback/downloadManager/DirectoryMangerOt.kt").readText()

    @Test
    fun `the delete asks whose the file is before it deletes anything`() {
        val delete = manager.substringAfter("fun deleteFile(mediaId: String): FileRemoval {").substringBefore("\n    fun ")
        val asked = delete.indexOf("DownloadOwnership.mayDelete(")
        val deleted = delete.indexOf("file.delete()")
        assertTrue(delete, asked in 0 until deleted)
        assertTrue(delete, "return FileRemoval.NOT_OURS" in delete)
        assertTrue("a deleted file leaves the record", "written.remove(" in delete)
    }

    @Test
    fun `both writes record what they wrote`() {
        val save = manager.substringAfter("fun saveFile(").substringBefore("\n    fun ")
        val song = manager.substringAfter("fun saveSongFile(").substringBefore("\n    fun ")
        assertTrue(save, "written.add(" in save)
        assertTrue(song, "written.add(" in song)
    }

    @Test
    fun `not the app's file ends nothing, and the person is told it is theirs`() {
        assertTrue(manager.contains("NOT_OURS(false)"))
        val util = File(main, "playback/DownloadUtil.kt").readText()
        val deleteSong = util.substringAfter("private fun deleteSong(id: String) {").substringBefore("\n    }\n")
        assertTrue(deleteSong, "FileRemoval.NOT_OURS" in deleteSong && "R.string.remove_download_not_ours" in deleteSong)
    }

    @Test
    fun `the words are in English and in French, short, without a dash`() {
        for (folder in listOf("values", "values-fr")) {
            val text = File("src/main/res/$folder/strings-ot.xml").readText()
            val line = Regex("""<string name="remove_download_not_ours"[^>]*>(.*?)</string>""").find(text)?.groupValues?.get(1)
            assertTrue("$folder has no remove_download_not_ours", line != null)
            assertFalse("—" in line!! || "–" in line)
            assertTrue(line.split(Regex("""(?<=[.!?])\s+""")).count { it.isNotBlank() } <= 2)
        }
    }
}
