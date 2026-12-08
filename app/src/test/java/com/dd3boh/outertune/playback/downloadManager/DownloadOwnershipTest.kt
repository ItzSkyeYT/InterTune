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
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * #348 (3 Dec 2026): "The app deleted the entire contents of my music folder on my SD card." Whatever happened there, the
 * app took files it only recognised for its own downloads (an id in the name as yt-dlp writes it, the link yt-dlp keeps
 * in the tags, a recorded path), and Remove download deleted whatever it took. From then on a file in a download folder
 * goes only when InterTune can prove it wrote it and that it is still what it wrote (DownloadOwnership). The 0.13.5 scan
 * (7 Dec 2026) found the two holes this closes: the .opus files 0.13 and 0.13.1 saved could no longer be removed at all
 * (item 1), and a file of the person's own put in the place of one the app wrote, under the same name, was deleted as
 * the app's (item 2). The files here are made by the very writers 0.13 used (SongFiles' Ogg Opus, FlacFileEncoder,
 * M4aWriter), unchanged since.
 */
class DownloadOwnershipTest {
    @get:Rule val tmp = TemporaryFolder()

    private val id = "dQw4w9WgXcQ"
    private val other = "aaaaaaaaaaa"

    /** A JPEG that is no picture but has a frame header with a size, which is all a cover is read for. */
    private val jpeg: ByteArray = byteArrayOf(
        0xFF.toByte(), 0xD8.toByte(),
        0xFF.toByte(), 0xC0.toByte(), 0, 17, 8, 2, 32, 2, 32, 3,
        1, 0x22, 0, 2, 0x11, 1, 3, 0x11, 1,
    ) + ByteArray(40_000) { (it * 7).toByte() }

    /** The song's tags as a download writes them (DownloadUtil.songTags), its cover included. */
    private val tags = SongTags(id, "Never Gonna Give You Up", listOf("Rick Astley"), "Whenever You Need Somebody", 1987, 1, Cover.of(jpeg))

    /** An .opus as OggOpusWriter writes it: [vendor] and [comments] in its comment header, then a few seconds of packets. */
    private fun opus(vendor: String, comments: List<String>): ByteArray {
        val out = ByteArrayOutputStream()
        OggOpusWriter(out, 7).apply {
            writeHeaders(OggOpusWriter.opusHead(2, 312), OggOpusWriter.opusTags(vendor, comments))
            repeat(200) { writeAudio(byteArrayOf((31 shl 3).toByte(), 1, 2, 3), 960) }
            finish()
        }
        return out.toByteArray()
    }

    /** An .opus as 0.13 and 0.13.1 saved a download (SongFiles.write): InterTune's vendor, the song's tags, link and cover. */
    private fun opusOf013(songTags: SongTags = tags) = opus("InterTune", songTags.vorbisComments())

    /** The same song as yt-dlp saves it with --embed-metadata: ffmpeg's vendor, the same link in COMMENT and PURL. */
    private val ytDlp = opus(
        "Lavf61.7.100",
        listOf("encoder=Lavf61.7.100", "title=Never Gonna Give You Up", "artist=Rick Astley", "date=19871116",
            "comment=https://music.youtube.com/watch?v=$id", "purl=https://music.youtube.com/watch?v=$id"),
    )

    /** A FLAC as 0.13 converted a download to (FlacFileEncoder): a short tone. */
    private fun flacOf013(songTags: SongTags = tags): ByteArray {
        val file = tmp.newFile()
        FlacFileEncoder(file, songTags).use { encoder ->
            encoder.start(44100, 2)
            val frames = 4410
            val samples = ShortArray(frames * 2) { i -> (sin(2 * PI * 440.0 * (i / 2) / 44100) * 12000).toInt().toShort() }
            encoder.add(samples, frames)
            encoder.finish()
        }
        return file.readBytes()
    }

    /** An .m4a as 0.13 saved an AAC download (M4aWriter): no vendor of any kind. */
    private fun m4aOf013(): ByteArray {
        val track = M4aTrack(byteArrayOf(0x12, 0x10), 44_100, 2, IntArray(200) { 300 }, IntArray(200) { 1024 })
        val out = ByteArrayOutputStream()
        M4aWriter.write(out, track, tags) { o -> repeat(200) { o.write(ByteArray(300)) } }
        return out.toByteArray()
    }

    /** What the mark in [bytes], a file called [name], says the file was made for, as the delete reads it. */
    private fun markedFor(name: String, bytes: ByteArray): String? = SongFileIds.madeFor(name, bytes.inputStream(), DownloadOwnership.VENDOR)

    /** The verdict on a file the record knows nothing of: as the delete asks it, the mark read from [bytes]. */
    private fun unrecorded(name: String, bytes: ByteArray = ByteArray(0), mediaId: String = id): Verdict =
        DownloadOwnership.verdict(name, mediaId, written = null, now = FileStamp(bytes.size.toLong(), NOON)) { markedFor(name, bytes) }

    /** Counts what was read, to show how little it is. */
    private class Counted(input: InputStream) : FilterInputStream(input) {
        var read = 0L
        override fun read(): Int = super.read().also { if (it >= 0) read++ }
        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) read += it }
    }

    // ---- The old downloads' own name

    @Test
    fun `the old downloads' own name is the app's, numbered by the folder either way`() {
        assertEquals(Verdict.OWN_NAME, unrecorded("Never Gonna Give You Up [$id].mka"))
        assertEquals(Verdict.OWN_NAME, unrecorded("Never Gonna Give You Up [$id] (1).mka"))
        assertEquals(Verdict.OWN_NAME, unrecorded("Never Gonna Give You Up [$id].MKA"))
        // 0.12.11's copies: made with the type "audio/mka", which Android does not know, the phone's storage numbered them
        // after the whole name (DownloadCopies). 0.13.5 refused them.
        assertEquals(Verdict.OWN_NAME, unrecorded("Never Gonna Give You Up [$id].mka (1)"))
        assertEquals(Verdict.OWN_NAME, unrecorded("Never Gonna Give You Up [$id].mka (12)"))
        assertTrue(DownloadOwnership.isOwnDownloadName("Never Gonna Give You Up [$id].mka (1)", id))
        // Another song's, a name only near the end, another kind of file numbered: not this song's download.
        for (name in listOf("Other [$other].mka", "Other [$other].mka (1)", "[$id].mka.mp3", "Song [$id].mka (1).mp3",
            "Song [$id].mp3 (1)", "Song [$id].mka (one)", "Song [$id].mka(1)")) {
            assertEquals(name, Verdict.NOT_PROVEN, unrecorded(name))
        }
    }

    // ---- InterTune's mark (item 1)

    @Test
    fun `an opus saved before the record, with InterTune's mark and the song's link, is the app's and goes`() {
        val file = opusOf013()
        assertEquals(id, markedFor("Rick Astley - Never Gonna Give You Up.opus", file))
        val verdict = unrecorded("Rick Astley - Never Gonna Give You Up.opus", file)
        assertEquals(Verdict.MARKED, verdict)
        assertTrue(verdict.mayDelete)
        // The same file, a numbered name: it is what is inside that counts.
        assertEquals(Verdict.MARKED, unrecorded("Rick Astley - Never Gonna Give You Up (1).opus", file))
    }

    @Test
    fun `a FLAC a download was converted to before the record carries the mark too`() {
        val file = flacOf013()
        assertEquals(id, markedFor("Rick Astley - Never Gonna Give You Up.flac", file))
        assertEquals(Verdict.MARKED, unrecorded("Rick Astley - Never Gonna Give You Up.flac", file))
    }

    @Test
    fun `the mark is the song's own, and InterTune's file of another song stays`() {
        // Song B's download renamed over song A's name: the app took it for A's (a recorded path), and it is not A's download.
        val songB = opusOf013(tags.copy(videoId = other))
        assertEquals(Verdict.NOT_PROVEN, unrecorded("Rick Astley - Never Gonna Give You Up.opus", songB))
        assertEquals(Verdict.MARKED, unrecorded("Rick Astley - Never Gonna Give You Up.opus", songB, mediaId = other))
    }

    @Test
    fun `what yt-dlp saves, with the same name, link and tags, is never the app's`() {
        assertNull("ffmpeg's vendor, not InterTune's", markedFor("Rick Astley - Never Gonna Give You Up.opus", ytDlp))
        assertEquals(Verdict.NOT_PROVEN, unrecorded("Rick Astley - Never Gonna Give You Up.opus", ytDlp))
        assertEquals(Verdict.NOT_PROVEN, unrecorded("Never Gonna Give You Up [$id].opus", ytDlp))
        // The app's reader still takes it for the song's download (SongFileIds.read): that is why the mark is the proof.
        assertEquals(id, SongFileIds.read("Rick Astley - Never Gonna Give You Up.opus", ytDlp.inputStream()))
        for (name in listOf("Song [$id].mp3", "Song [$id].m4a", "Song [$id].webm", "Song [$id].flac", "song.mp3", "Artist - Song.wav")) {
            assertEquals(name, Verdict.NOT_PROVEN, unrecorded(name))
        }
    }

    @Test
    fun `an exported copy carries InterTune's vendor but no link, and is never a download`() {
        val exported = opusOf013(tags.copy(keepLink = false))
        assertNull(markedFor("Rick Astley - Never Gonna Give You Up.opus", exported))
        assertEquals(Verdict.NOT_PROVEN, unrecorded("Rick Astley - Never Gonna Give You Up.opus", exported))
        assertEquals(Verdict.NOT_PROVEN, unrecorded("Rick Astley - Never Gonna Give You Up.flac", flacOf013(tags.copy(keepLink = false))))
    }

    @Test
    fun `an opus with InterTune's vendor but no link, a garbled one and an empty one are nobody's download`() {
        assertEquals(Verdict.NOT_PROVEN, unrecorded("Song.opus", opus("InterTune", listOf("TITLE=Song", "COMMENT=lovely"))))
        assertEquals(Verdict.NOT_PROVEN, unrecorded("Song.opus", opus("InterTunes", tags.vorbisComments())))
        assertEquals(Verdict.NOT_PROVEN, unrecorded("Song.opus", opus("Inter", tags.vorbisComments())))
        assertEquals(Verdict.NOT_PROVEN, unrecorded("Song.opus", opusOf013().copyOf(60)))
        assertEquals(Verdict.NOT_PROVEN, unrecorded("Song.opus", ByteArray(5000) { 7 }))
        assertEquals(Verdict.NOT_PROVEN, unrecorded("Song.opus", ByteArray(0)))
        assertEquals(Verdict.NOT_PROVEN, unrecorded("Song.flac", ByteArray(5000) { 7 }))
    }

    @Test
    fun `an m4a, mp3 or wav saved before the record carries no mark, and stays`() {
        // M4aWriter, the MP3 and the WAV writers put no vendor: nothing in such a file tells the app's from yt-dlp's.
        val m4a = m4aOf013()
        assertNull(markedFor("Rick Astley - Never Gonna Give You Up.m4a", m4a))
        assertEquals(Verdict.NOT_PROVEN, unrecorded("Rick Astley - Never Gonna Give You Up.m4a", m4a))
        for (name in listOf("Rick Astley - Never Gonna Give You Up.mp3", "Rick Astley - Never Gonna Give You Up.wav")) {
            assertEquals(name, Verdict.NOT_PROVEN, unrecorded(name))
        }
    }

    @Test
    fun `the mark is read from the first bytes only, and not at all where it cannot be`() {
        // A big cover, as the comment header holds it after the link: read up to the first page of comments, never all of it.
        val picture = "METADATA_BLOCK_PICTURE=" + base64(Random(1).nextBytes(300_000))
        val ours = opus("InterTune", tags.copy(cover = null).vorbisComments() + picture)
        val counted = Counted(ours.inputStream())
        assertEquals(id, SongFileIds.madeFor("x.opus", counted, DownloadOwnership.VENDOR))
        assertTrue("read ${counted.read} of ${ours.size} bytes", counted.read < 70_000)
        // Another vendor: settled by its first page of comments, the link never looked for.
        val theirs = opus("Lavf61.7.100", listOf(picture, "comment=https://music.youtube.com/watch?v=$id"))
        val read = Counted(theirs.inputStream())
        assertNull(SongFileIds.madeFor("x.opus", read, DownloadOwnership.VENDOR))
        assertTrue("read ${read.read} of ${theirs.size} bytes", read.read < 70_000)
        // Only an .opus or a .flac is opened, and only when no size and time were recorded.
        var asked = 0
        for (name in listOf("Song.m4a", "Song.mp3", "Song.wav", "Song [$id].mka", "Song.mka (1)", "Song")) {
            DownloadOwnership.verdict(name, id, written = null, now = FileStamp(1, NOON)) { asked++; id }
        }
        DownloadOwnership.verdict("Song.opus", id, written = FileStamp(1, NOON), now = FileStamp(1, NOON)) { asked++; id }
        assertEquals(0, asked)
    }

    // ---- The record's size and time (item 2)

    @Test
    fun `a file the app wrote goes while it is still what it wrote, whatever its name`() {
        val written = FileStamp(4_123_456, NOON)
        for (name in listOf("Artist - Song.opus", "Artist - Song.m4a", "Artist - Song.mp3", "Song.wav", "Title [$id].mka")) {
            val verdict = DownloadOwnership.verdict(name, id, written, now = FileStamp(4_123_456, NOON)) { null }
            assertEquals(name, Verdict.AS_WRITTEN, verdict)
            assertTrue(verdict.mayDelete)
        }
    }

    @Test
    fun `a file put in the place of the app's own, under the same name, is never deleted`() {
        val written = FileStamp(4_123_456, NOON)
        // A rip or a spotDL file: another size, written later.
        val ripped = FileStamp(6_543_210, NOON + 3 * DAY)
        assertEquals(Verdict.CHANGED, DownloadOwnership.verdict("Artist - Song.mp3", id, written, ripped) { null })
        // The same size, by chance or tags edited within their padding: its time gives it away.
        assertEquals(Verdict.CHANGED, DownloadOwnership.verdict("Artist - Song.mp3", id, written, FileStamp(4_123_456, NOON + 37 * MINUTE)) { null })
        assertEquals(Verdict.CHANGED, DownloadOwnership.verdict("Artist - Song.mp3", id, written, FileStamp(4_123_456, NOON + 3 * DAY)) { null })
        // The same time, another size.
        assertEquals(Verdict.CHANGED, DownloadOwnership.verdict("Artist - Song.mp3", id, written, FileStamp(4_123_457, NOON)) { null })
        // The folder no longer says its size and time: nothing is proven.
        assertEquals(Verdict.CHANGED, DownloadOwnership.verdict("Artist - Song.mp3", id, written, null) { null })
        // Not even under the app's own old name, nor with InterTune's mark and the song's link (InterTune's file of the
        // same song from elsewhere): the record knows what it wrote here, and this is not it. The mark is not even read.
        var read = 0
        assertEquals(Verdict.CHANGED, DownloadOwnership.verdict("Title [$id].mka", id, written, ripped) { read++; id })
        assertEquals(Verdict.CHANGED, DownloadOwnership.verdict("Artist - Song.opus", id, written, ripped) { read++; id })
        assertEquals(0, read)
        for (verdict in listOf(Verdict.CHANGED, Verdict.NOT_PROVEN)) assertFalse(verdict.mayDelete)
    }

    @Test
    fun `a FAT card's two seconds and its time zone moves leave the app's own file its own`() {
        val written = FileStamp(4_123_456, NOON + 1_345)
        fun at(modified: Long) = DownloadOwnership.verdict("Artist - Song.opus", id, written, FileStamp(4_123_456, modified)) { null }
        // FAT keeps two seconds: read back after the card is mounted again, the time comes back cut down.
        assertEquals(Verdict.AS_WRITTEN, at(NOON))
        assertEquals(Verdict.AS_WRITTEN, at(NOON + 1_345 + 2_000))
        // Mounted again after summer time, or in another time zone (vold's time_offset): moved by whole quarter hours.
        assertEquals(Verdict.AS_WRITTEN, at(NOON + 1_345 + HOUR))
        assertEquals(Verdict.AS_WRITTEN, at(NOON - HOUR))
        assertEquals(Verdict.AS_WRITTEN, at(NOON + 5 * HOUR + 30 * MINUTE + 1_000))
        assertEquals(Verdict.AS_WRITTEN, at(NOON + 1_345 - 13 * HOUR - 45 * MINUTE))
        assertEquals(Verdict.AS_WRITTEN, at(NOON + 1_345 + 26 * HOUR))
        // Anything else is a file written since.
        assertEquals(Verdict.CHANGED, at(NOON + 1_345 + 3_500))
        assertEquals(Verdict.CHANGED, at(NOON + 1_345 + HOUR + 5_000))
        assertEquals(Verdict.CHANGED, at(NOON + 1_345 + 7 * MINUTE))
        assertEquals(Verdict.CHANGED, at(NOON + 1_345 + 27 * HOUR))
        assertEquals(Verdict.CHANGED, at(NOON + 1_345 + 30 * DAY))
    }

    @Test
    fun `no record at all, the app's own old names and marks are still its, and nothing else is`() {
        val record = WrittenFiles(File(tmp.root, "missing/never-written.txt"))
        assertFalse("x" in record)
        assertNull(record.stampOf("x"))
        assertEquals(Verdict.OWN_NAME, DownloadOwnership.verdict("Title [$id].mka", id, record.stampOf("x"), FileStamp(1, NOON)) { null })
        assertEquals(Verdict.MARKED, unrecorded("Title.opus", opusOf013()))
        assertEquals(Verdict.NOT_PROVEN, DownloadOwnership.verdict("Title.m4a", id, record.stampOf("x"), FileStamp(1, NOON)) { null })
        assertEquals(Verdict.NOT_PROVEN, DownloadOwnership.verdict(null, id, null, FileStamp(1, NOON)) { id })
    }

    @Test
    fun `the vendor the guard reads is the one the writers write`() {
        assertEquals("InterTune", DownloadOwnership.VENDOR)
        val writers = File("src/main/java/com/dd3boh/outertune/playback/downloadManager")
        val songFiles = File(writers, "SongFiles.kt").readText()
        assertTrue(songFiles.contains("private const val VENDOR = \"InterTune\""))
        assertTrue(songFiles.contains("OggOpusWriter.opusTags(VENDOR, tags.vorbisComments())"))
        assertTrue(File(writers, "FlacFileEncoder.kt").readText().contains("val vendor = \"InterTune\".toByteArray(Charsets.UTF_8)"))
    }

    private companion object {
        /** 7 Dec 2026, 12:00 UTC. */
        const val NOON = 1_796_644_800_000L
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
        const val DAY = 24 * HOUR
    }
}
