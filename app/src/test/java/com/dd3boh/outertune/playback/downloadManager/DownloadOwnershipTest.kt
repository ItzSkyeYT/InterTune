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
 * #348 (3 Dec 2026): "The app deleted the entire contents of my music folder on my SD card." Whatever happened there, the
 * app took files it only recognised for its own downloads (an id in the name as yt-dlp writes it, the link yt-dlp keeps
 * in the tags, a recorded path), and Remove download deleted whatever it took. From now on a file in a download folder
 * goes only when InterTune wrote it: recorded as it was written (WrittenFiles), or under the old downloads' own name,
 * "Title [id].mka". Anything else is the person's, and stays whatever is asked.
 */
class DownloadOwnershipTest {
    @get:Rule val tmp = TemporaryFolder()

    private val id = "dQw4w9WgXcQ"

    @Test
    fun `the old downloads' own name is the app's, numbered by the folder or not`() {
        val none: (String) -> Boolean = { false }
        assertTrue(DownloadOwnership.mayDelete("Never Gonna Give You Up [$id].mka", id, null, none))
        assertTrue(DownloadOwnership.mayDelete("Never Gonna Give You Up [$id] (1).mka", id, null, none))
        assertTrue(DownloadOwnership.mayDelete("Never Gonna Give You Up [$id].MKA", id, null, none))
        // Another song's name, or the name only near the end, is not this song's download.
        assertFalse(DownloadOwnership.mayDelete("Other [aaaaaaaaaaa].mka", id, null, none))
        assertFalse(DownloadOwnership.mayDelete("[$id].mka.mp3", id, null, none))
    }

    @Test
    fun `what yt-dlp and others name or tag the same way is never the app's`() {
        val none: (String) -> Boolean = { false }
        for (name in listOf("Song [$id].mp3", "Song [$id].m4a", "Song [$id].opus", "Song [$id].webm", "Song [$id].flac",
            "Artist - Song.opus", "Artist - Song.m4a", "song.mp3")) {
            assertFalse(name, DownloadOwnership.mayDelete(name, id, "primary:Music/$name", none))
        }
        assertFalse("no name, nothing known", DownloadOwnership.mayDelete(null, id, null, none))
    }

    @Test
    fun `a file the app wrote is the app's by its document id, whatever its name`() {
        val written = setOf("1234-5678:Music/Artist - Song.opus")
        assertTrue(DownloadOwnership.mayDelete("Artist - Song.opus", id, "1234-5678:Music/Artist - Song.opus", written::contains))
        assertFalse(DownloadOwnership.mayDelete("Artist - Song.opus", id, "1234-5678:Music/Other.opus", written::contains))
    }

    @Test
    fun `the record of written files survives the app's end, a removal included`() {
        val file = File(tmp.root, "written.txt")
        val first = WrittenFiles(file)
        first.add("a"); first.add("b"); first.add("c"); first.remove("b")
        val again = WrittenFiles(file)
        assertTrue("a" in again); assertFalse("b" in again); assertTrue("c" in again)
        // A line it cannot read is passed over, and the rest still count.
        file.appendText("garbage without a sign\n+d\n")
        val third = WrittenFiles(file)
        assertTrue("d" in third); assertTrue("a" in third)
    }

    @Test
    fun `the record is made short again once removals fill it`() {
        val file = File(tmp.root, "written.txt")
        val record = WrittenFiles(file)
        repeat(300) { record.add("song-$it") }
        repeat(290) { record.remove("song-$it") }
        val reloaded = WrittenFiles(file)
        assertEquals(10, (0 until 300).count { "song-$it" in reloaded })
        // Never more than 64 lines, or twice the files still recorded: 590 lines written, far fewer kept.
        val kept = file.readLines().size
        assertTrue("compacted: $kept lines", kept <= maxOf(64, 2 * 10 + 1))
    }

    @Test
    fun `no record at all, the app's own old names are still its, and nothing else is`() {
        val record = WrittenFiles(File(tmp.root, "missing/never-written.txt"))
        assertFalse("x" in record)
        assertTrue(DownloadOwnership.mayDelete("Title [$id].mka", id, "x", record::contains))
        assertFalse(DownloadOwnership.mayDelete("Title.opus", id, "x", record::contains))
    }
}
