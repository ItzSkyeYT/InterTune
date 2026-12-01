/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics

import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/**
 * A lyrics video is made and kept in the app's own files. Up to 0.13 that was the cache, which
 * Android empties when the phone is short of space, a file still being written included. A picture
 * that had taken 31 s to make was gone when it came to be joined to its sound, and all that was
 * said of it was "Failed to instantiate extractor" (#310).
 */
@UnstableApi
class LyricsVideoFolderTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val main = File("src/main")

    /** A file's code without its comments, so that a sentence about the cache is not taken for a use of it. */
    private fun code(path: String) = File(main, "java/com/dd3boh/outertune/$path").readText()
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.substringBefore("//") }

    private val video = code("lyrics/LyricsVideo.kt")

    private val now = 1_796_082_330_285L
    private fun minutes(n: Long) = n * 60_000

    /** A video made at [at], in its folder under [files]. */
    private fun made(files: File, at: Long): File {
        val own = File(files, "${LyricsVideo.FOLDER}/$at").apply { assertTrue(mkdirs()) }
        File(own, "Song.mp4").writeText("video")
        // After the file, which changes the folder's own time.
        assertTrue(own.setLastModified(at))
        return own
    }

    @Test
    fun `a video is made in a folder of its own in the app's files, and nothing of it is in the cache`() {
        val files = temp.newFolder("files")
        val own = LyricsVideo.newFolder(files, now)
        assertEquals(File(files, "lyrics-videos/$now"), own)
        assertTrue(own.isDirectory)

        assertTrue("where make() makes it", "newFolder(context.filesDir)" in video)
        assertFalse("the cache, which Android empties", "cacheDir" in video)
    }

    @Test
    fun `a video stays an hour for the app it was sent to, and goes with the next one or the app's next start`() {
        val files = temp.newFolder("files")
        val old = made(files, now - minutes(61))
        val recent = made(files, now - minutes(59))
        val next = LyricsVideo.newFolder(files, now)
        assertFalse("over an hour old", old.exists())
        assertTrue("an app may still be reading it", File(recent, "Song.mp4").isFile)
        assertTrue(next.isDirectory)

        val left = made(files, now - minutes(62))
        LyricsVideo.clearOld(files, now)
        assertFalse(left.exists())
        assertTrue(File(recent, "Song.mp4").isFile)
        // No video was ever made, as on most phones: nothing to clear, and no folder made for it.
        val none = temp.newFolder("none")
        LyricsVideo.clearOld(none, now)
        assertEquals(emptyList<String>(), none.list().orEmpty().toList())

        // Android clears nothing in the app's files, so the start does, the cache they used to be in too.
        val start = code("App.kt").substringAfter("override fun onCreate()")
        assertTrue("for (place in listOf(filesDir, cacheDir)) LyricsVideo.clearOld(place)" in start)
    }

    @Test
    fun `the finished video can be shared from there, and no other of the app's files can`() {
        val paths = File(main, "res/xml/provider_paths.xml").readText()
        val shared = Regex("""<files-path\s+name="[^"]+"\s+path="([^"]*)"\s*/>""").findAll(paths).map { it.groupValues[1] }.toList()
        assertEquals(listOf("${LyricsVideo.FOLDER}/"), shared)
        assertEquals("no other way of writing one", 1, Regex("<files-path").findAll(paths).count())
        assertFalse("<root-path" in paths)
    }

    @Test
    fun `a video stays out of the cloud backup and out of a transfer`() {
        val kept = Regex("""<exclude\s+domain="file"\s+path="${LyricsVideo.FOLDER}/"\s*/>""")
        val rules = File(main, "res/xml/data_extraction_rules.xml").readText()
        assertTrue("cloud backup", kept.containsMatchIn(rules.substringAfter("<cloud-backup>").substringBefore("</cloud-backup>")))
        assertTrue("transfer", kept.containsMatchIn(rules.substringAfter("<device-transfer>").substringBefore("</device-transfer>")))
        assertTrue("Android 11 and earlier", kept.containsMatchIn(File(main, "res/xml/backup_rules.xml").readText()))
    }

    @Test
    fun `a part that is gone or empty is named before the join, and the log says how much room there was`() {
        fun refused(vararg parts: File) = assertThrows(IOException::class.java) { LyricsVideo.checkParts(*parts) }
        val sound = temp.newFile("sound.m4a").apply { writeText("sound") }
        val picture = File(temp.root, "picture.mp4")

        val gone = refused(picture, sound)
        assertEquals("picture.mp4 is gone", gone.message)
        // What the window and the report say of it, where they said "Failed to instantiate extractor".
        assertEquals("IOException: picture.mp4 is gone", LyricsVideo.said(gone))
        assertTrue(picture.createNewFile())
        assertEquals("picture.mp4 is empty", refused(picture, sound).message)
        // All of them: one gone alone is another fault than everything gone at once.
        assertTrue(sound.delete())
        assertEquals("picture.mp4 is empty, sound.m4a is gone", refused(picture, sound).message)

        picture.writeText("picture")
        sound.writeText("sound")
        LyricsVideo.checkParts(picture, sound)

        assertTrue(
            "checked first, in the join's own step",
            Regex("""inStep\(Step\.JOIN\) \{\s*checkParts\(picture, sound\)\s*join\(picture, sound, video\)\s*\}""").containsMatchIn(video),
        )
        assertTrue("the line a report shows", Regex("""Log\.i\(TAG, "Making a [^\n]* MB free"""").containsMatchIn(video))
    }
}
