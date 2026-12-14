/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback.downloadManager

import com.dd3boh.outertune.playback.downloadManager.DownloadOwnership.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The record of the files the app wrote into a download folder (WrittenFiles), kept in the no-backup folder across runs.
 * 0.13.5 kept each file's document id alone, and trusted the path: a file of the person's own put there since, under the
 * same name, went as the app's (the 0.13.5 scan, item 2). It now keeps each file's size and time as written. What 0.13.5
 * wrote on phones still loads, and is never taken for more than it says.
 */
class WrittenFilesTest {
    @get:Rule val tmp = TemporaryFolder()

    private val opus = "primary:Music/InterTune/Rick Astley - Never Gonna Give You Up.opus"
    private val m4a = "primary:Music/InterTune/Rick Astley - Together Forever.m4a"
    private val mka = "1234-5678:Music/Never Gonna Give You Up [dQw4w9WgXcQ].mka"

    /** 0.13.5's reading of the record, as it is in WrittenFiles.load at c6480deed (0.13.5). */
    private fun readAs0135(file: File): Set<String> {
        val ids = HashSet<String>()
        for (line in file.readLines()) {
            when {
                line.startsWith("+") && line.length > 1 -> ids.add(line.substring(1))
                line.startsWith("-") && line.length > 1 -> ids.remove(line.substring(1))
            }
        }
        return ids
    }

    @Test
    fun `the record 0_13_5 wrote loads, its files known as written but with no size or time`() {
        // Word for word what 0.13.5 appends: "+id" as it writes a file, "-id" as it deletes one.
        val file = File(tmp.root, "download-files-written.txt")
        file.writeText("+$opus\n+$m4a\n+$mka\n+primary:Music/InterTune/Gone.opus\n-primary:Music/InterTune/Gone.opus\n")
        val record = WrittenFiles(file)
        assertTrue(opus in record); assertTrue(m4a in record); assertTrue(mka in record)
        assertFalse("primary:Music/InterTune/Gone.opus" in record)
        assertNull(record.stampOf(opus)); assertNull(record.stampOf(m4a)); assertNull(record.stampOf(mka))
        // With no size and time, the path proves nothing: the file there may have been put in its place since. Its own old
        // name, or InterTune's mark (DownloadOwnershipTest), still is the app's; a song file with neither stays.
        val id = "dQw4w9WgXcQ"
        assertEquals(Verdict.OWN_NAME, DownloadOwnership.verdict("Never Gonna Give You Up [$id].mka", id, record.stampOf(mka), FileStamp(9, NOON)) { null })
        assertEquals(Verdict.MARKED, DownloadOwnership.verdict("Rick Astley - Never Gonna Give You Up.opus", id, record.stampOf(opus), FileStamp(9, NOON)) { id })
        assertEquals(Verdict.NOT_PROVEN, DownloadOwnership.verdict("Rick Astley - Together Forever.m4a", id, record.stampOf(m4a), FileStamp(9, NOON)) { id })
        // The file itself is left as 0.13.5 wrote it until the record has something to add.
        assertEquals(5, file.readLines().size)
    }

    @Test
    fun `each file is kept with its size and time, and found again after the app's end`() {
        val file = File(tmp.root, "written.txt")
        val first = WrittenFiles(file)
        first.add(opus, FileStamp(4_123_456, NOON))
        first.add(m4a, FileStamp(3_000_000, NOON + 1_000))
        first.add(mka)
        val again = WrittenFiles(file)
        assertEquals(FileStamp(4_123_456, NOON), again.stampOf(opus))
        assertEquals(FileStamp(3_000_000, NOON + 1_000), again.stampOf(m4a))
        assertTrue(mka in again)
        assertNull("written where the folder gave no size or time", again.stampOf(mka))
        // The id last, so that it may hold spaces.
        assertTrue(file.readLines().contains("=4123456 $NOON $opus"))
    }

    @Test
    fun `a file written again under the same name is the newer one, and a removal forgets it`() {
        val file = File(tmp.root, "written.txt")
        val record = WrittenFiles(file)
        record.add(opus, FileStamp(4_123_456, NOON))
        record.add(opus, FileStamp(4_200_000, NOON + DAY))
        assertEquals(FileStamp(4_200_000, NOON + DAY), WrittenFiles(file).stampOf(opus))
        // Written again where the folder gave no size or time: no size or time is known of the file there now.
        record.add(opus)
        assertNull(WrittenFiles(file).stampOf(opus))
        assertTrue(opus in WrittenFiles(file))
        record.add(opus, FileStamp(1, NOON))
        record.remove(opus)
        val reloaded = WrittenFiles(file)
        assertFalse(opus in reloaded)
        assertNull(reloaded.stampOf(opus))
        // The same again writes nothing more.
        val lines = file.readLines().size
        record.add(m4a, FileStamp(2, NOON)); record.add(m4a, FileStamp(2, NOON))
        assertEquals(lines + 1, file.readLines().size)
    }

    @Test
    fun `0_13_5 reads the new record as files it did not write, the safe way to be wrong`() {
        val file = File(tmp.root, "written.txt")
        file.writeText("+$mka\n")
        val record = WrittenFiles(file)
        record.add(opus, FileStamp(4_123_456, NOON))
        record.add(m4a, FileStamp(3_000_000, NOON))
        record.remove(m4a)
        // Should a 0.13.5 ever read it again: what it wrote is still there, and nothing written since counts.
        assertEquals(setOf(mka), readAs0135(file))
    }

    @Test
    fun `a line cut short or garbled is passed over, and the rest still count`() {
        val file = File(tmp.root, "written.txt")
        file.writeText(
            "garbage without a sign\n" +
                "=12 $NOON\n" +
                "=twelve $NOON primary:Music/a.opus\n" +
                "=-5 $NOON primary:Music/b.opus\n" +
                "=12\n" +
                "=\n" +
                "+\n" +
                "-\n" +
                "=7 $NOON primary:Music/Spaced  name .opus\n" +
                "+$m4a\n",
        )
        val record = WrittenFiles(file)
        assertFalse("primary:Music/a.opus" in record)
        assertFalse("primary:Music/b.opus" in record)
        assertEquals(FileStamp(7, NOON), record.stampOf("primary:Music/Spaced  name .opus"))
        assertTrue(m4a in record)
    }

    @Test
    fun `the record of written files survives the app's end, a removal included`() {
        val file = File(tmp.root, "written.txt")
        val first = WrittenFiles(file)
        first.add("a"); first.add("b", FileStamp(2, NOON)); first.add("c"); first.remove("b")
        val again = WrittenFiles(file)
        assertTrue("a" in again); assertFalse("b" in again); assertTrue("c" in again)
        file.appendText("garbage without a sign\n+d\n")
        val third = WrittenFiles(file)
        assertTrue("d" in third); assertTrue("a" in third)
    }

    @Test
    fun `the record is made short again once removals fill it, sizes and times kept`() {
        val file = File(tmp.root, "written.txt")
        file.writeText("+old-$opus\n")
        val record = WrittenFiles(file)
        repeat(300) { record.add("song-$it", FileStamp(it.toLong(), NOON + it)) }
        repeat(290) { record.remove("song-$it") }
        val reloaded = WrittenFiles(file)
        assertEquals(10, (0 until 300).count { "song-$it" in reloaded })
        assertEquals(FileStamp(295, NOON + 295), reloaded.stampOf("song-295"))
        assertTrue("0.13.5's line is kept as it was", "old-$opus" in reloaded)
        assertNull(reloaded.stampOf("old-$opus"))
        assertTrue("old-$opus" in readAs0135(file))
        // Never more than 64 lines, or twice the files still recorded: 591 lines written, far fewer kept.
        val kept = file.readLines().size
        assertTrue("compacted: $kept lines", kept <= maxOf(64, 2 * 11 + 1))
    }

    private companion object {
        /** 7 Dec 2026, 12:00 UTC. */
        const val NOON = 1_796_644_800_000L
        const val DAY = 24 * 60 * 60 * 1000L
    }
}
