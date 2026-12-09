/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils.scanners

import com.dd3boh.outertune.constants.ScannerMatchCriteria
import com.dd3boh.outertune.utils.ProblemLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * #413 (9 Dec 2026): some songs of a folder never reached the library while the others did, and the report said nothing
 * of the scan. A scan counts two files whose tags name the same song as one, and keeps one of them. What it says now:
 * how many files the last scan found, how many it kept, and why it left out each of the others, in numbers only.
 */
class ScanCountTest {
    private val music = "/storage/emulated/0/Music"
    private val a = "$music/Jane Doe/Song.mp3"
    private val b = "$music/Jane Doe/Song (live).flac"
    private val c = "$music/Other/Track 03.ogg"
    private val titleAndArtists = "Match title and artists"

    private fun count(
        found: List<String>,
        library: Set<String>,
        unreadable: Set<String> = emptySet(),
        merged: Set<String> = emptySet(),
        noPath: Int = 0,
        excluded: Int = 0,
    ) = ScanCount.of(found, unreadable, merged, library, titleAndArtists, noPath = noPath, excluded = excluded)

    @Test
    fun `of two files with the same title and artists one is kept, and the other is said to be the same song`() {
        // The folder's first scan: b was met after a, and left out for it.
        val first = count(listOf(a, b, c), library = setOf(a, c), merged = setOf(b))
        assertEquals(
            ScanCount(found = 3, kept = 2, sameSong = 1, excluded = 0, unreadable = 0, noPath = 0, other = 0, matching = titleAndArtists),
            first,
        )
        assertEquals("3 files, 2 kept, 1 counted as the same song as another (Match title and artists)", first.describe())
    }

    @Test
    fun `the next quick scan moves the song to the other file, and the file it had is the one said`() {
        // b is not in the library, so the quick scan reads it, finds the song by its tags and moves the song to it.
        val next = count(listOf(a, b, c), library = setOf(b, c), merged = setOf(a))
        assertEquals("3 files, 2 kept, 1 counted as the same song as another (Match title and artists)", next.describe())
    }

    @Test
    fun `a file moved to another folder leaves no file out`() {
        // The song takes the moved file's path. Its old path is put down, but no file was found there.
        val moved = "$music/New/Song.mp3"
        assertEquals("1 file, 1 kept", count(listOf(moved), library = setOf(moved), merged = setOf(a)).describe())
    }

    @Test
    fun `files that could not be read, or have no path, are counted apart`() {
        val scan = count(listOf(a, b, c), library = setOf(a), unreadable = setOf(b, c), noPath = 2)
        assertEquals(
            ScanCount(found = 5, kept = 1, sameSong = 0, excluded = 0, unreadable = 2, noPath = 2, other = 0, matching = titleAndArtists),
            scan,
        )
        assertEquals("5 files, 1 kept, 2 could not be read, 2 with no file path", scan.describe())
    }

    @Test
    fun `files met on Excluded scan paths are counted among the files, and said in the list's own words`() {
        // Remove from library puts a file's own line on that list (LocalRemoval), and a scan then leaves it out.
        val scan = count(listOf(a, c), library = setOf(a, c), excluded = 2)
        assertEquals(4, scan.found)
        assertEquals("4 files, 2 kept, 2 in Excluded scan paths", scan.describe())
        assertEquals("Excluded scan paths", text("scan_paths_excl"))
    }

    @Test
    fun `a file that could not be read is said so, whatever else was put down for it`() {
        val scan = count(listOf(a, b), library = setOf(a), unreadable = setOf(b), merged = setOf(b))
        assertEquals(1, scan.unreadable)
        assertEquals(0, scan.sameSong)
    }

    @Test
    fun `a file in the library once the scan is done is kept, whatever was put down for it`() {
        // Put down as the same song as another, then taken back by the song later in the same scan.
        assertEquals("2 files, 2 kept", count(listOf(a, b), library = setOf(a, b), merged = setOf(a)).describe())
    }

    @Test
    fun `a file left out for none of the reasons put down is said so`() {
        val scan = count(listOf(a, b), library = setOf(a))
        assertEquals(1, scan.other)
        assertEquals("2 files, 1 kept, 1 left out for another reason", scan.describe())
    }

    @Test
    fun `a file found twice, through two scan folders, is one file`() {
        assertEquals("1 file, 1 kept", count(listOf(a, a), library = setOf(a)).describe())
    }

    @Test
    fun `the files left out come in the order found, each with its reason`() {
        val out = ScanCount.leftOut(listOf(a, b, c), unreadable = setOf(c), merged = setOf(b), library = setOf(a))
        assertEquals(listOf(b to ScanCount.Why.SAME_SONG, c to ScanCount.Why.UNREADABLE), out)
    }

    @Test
    fun `the line says numbers and the setting's words, and nothing of the files`() {
        val line = count(listOf(a, b, c), library = setOf(a), unreadable = setOf(c), merged = setOf(b), noPath = 1, excluded = 1).describe()
        assertEquals(
            "5 files, 1 kept, 1 counted as the same song as another (Match title and artists), 1 in Excluded scan paths, " +
                "1 could not be read, 1 with no file path",
            line,
        )
        for (word in listOf("/", "storage", "Music", "Jane", "Doe", "Song", "live", "Other", "Track", ".mp3", ".flac", ".ogg")) {
            assertFalse("$word in: $line", word in line)
        }
    }

    // The sensitivity, in its setting's own words: a report is read in English.

    private val en = File("src/main/res/values/strings-ot.xml").readText()

    private fun text(name: String): String =
        Regex("""<string name="$name">([^<]*)</string>""").find(en)?.groupValues?.get(1) ?: error("$name is missing")

    @Test
    fun `the sensitivity in use is named in its setting's words`() {
        fun matching(level: ScannerMatchCriteria, names: Boolean = false, paths: Boolean = false) =
            ScanCount.matching(level, strictFileNames = names, strictFilePaths = paths)
        assertEquals(text("scanner_sensitivity_L1"), matching(ScannerMatchCriteria.LEVEL_1))
        assertEquals(text("scanner_sensitivity_L2"), matching(ScannerMatchCriteria.LEVEL_2))
        assertEquals(text("scanner_sensitivity_L3"), matching(ScannerMatchCriteria.LEVEL_3))
        assertEquals(titleAndArtists, text("scanner_sensitivity_L2"))
        assertEquals(
            text("scanner_sensitivity_L2") + ", with " + text("scanner_strict_file_name_title").lowercase(),
            matching(ScannerMatchCriteria.LEVEL_2, names = true),
        )
        // With file paths matched the other two are off, as the settings grey them out.
        for (level in ScannerMatchCriteria.entries) {
            assertEquals(text("scanner_strict_file_paths_title"), matching(level, names = true, paths = true))
        }
    }

    // Report a problem.

    @Test
    fun `the report says the last scan under this run's playback, in the heading a cut keeps`() {
        val line = "3 files, 2 kept, 1 counted as the same song as another (Match title and artists)"
        val log = (1..400).map { "12-09 15:${(it / 60).toString().padStart(2, '0')}:${(it % 60).toString().padStart(2, '0')}.000 I/MusicService( 6711): line $it" }
        val report = ProblemLog.report(
            ProblemLog.excerpt(log), build = "0.13.6 (107, core debug)", device = "Google Pixel 5, Android 14 (API 34)",
            installedFrom = "F-Droid", phoneNow = "Wi-Fi", playback = "3 songs", scan = line,
        )
        val lines = report.lines()
        assertEquals("Playback this run: 3 songs", lines[4])
        assertEquals("Last local scan: $line", lines[5])
        assertTrue("Last local scan: $line" in ProblemLog.fitted(report, 1500))
        // No scan this run, no line.
        assertFalse("Last local scan" in ProblemLog.report(ProblemLog.excerpt(log), build = "b", device = "d", installedFrom = "F-Droid"))
    }

    @Test
    fun `Report a problem gives this run's report the last scan, and an earlier run's none`() {
        val dialog = File("src/main/java/com/dd3boh/outertune/ui/component/ProblemReportDialog.kt").readText()
        assertTrue("val scan = ScanCount.last?.describe()" in dialog)
        val now = dialog.substringAfter("val now = LogChoice(").substringBefore("\n            )")
        assertTrue(now, "scan = scan" in now)
        val earlier = dialog.substringAfter("RunLogs.earlier(context).map {").substringBefore("} else emptyList()")
        assertFalse(earlier, "scan =" in earlier)
        val report = dialog.substringAfter("fun report(): String = ProblemLog.report(").substringBefore("\n    )")
        assertTrue(report, "scan = scan" in report)
        // This run's log picked first and marked, because something went wrong in it, keeps the line.
        val marked = dialog.substringAfter("private fun LogChoice.marked(older: Boolean) =").substringBefore("\n\n")
        assertTrue(marked, "playback, scan, settings, trail," in marked)
    }

    // The scanner.

    private val scanner = File("src/main/java/com/dd3boh/outertune/utils/scanners/LocalMediaScanner.kt").readText()

    private fun body(start: String, end: String) = scanner.substringAfter(start).substringBefore(end)

    @Test
    fun `the scan puts down each file it counts as the same song as another, and decides as it did`() {
        val sync = body("suspend fun syncDB(", "suspend fun quickSync(")
        // Within the scan: the first file met of a song is kept, as before, and each other one is put down with it.
        assertTrue(sync, "if (strictFilePaths) {\n            finalSongs.addAll(newSongs)" in sync)
        assertTrue(sync, "val same = finalSongs.firstOrNull { s -> compareSong(song.song, s.song, matchStrength, strictFileNames) }" in sync)
        assertTrue(sync, "if (same == null) {\n                    finalSongs.add(song)\n                } else {\n                    countMerged(song.song.song.localPath, same.song.song.localPath)" in sync)
        // Against the library: the song a file's tags match takes the file, and the file it had is put down.
        assertTrue(sync, "compareSong(it, song.song, matchStrength, strictFileNames, strictFilePaths)" in sync)
        assertTrue(sync, "oldSong.localPath?.let { countMerged(it, song.song.song.localPath) }" in sync)
        // A file that could not be read is put down where that is decided.
        assertTrue("unreadablePaths.add(path)" in body("suspend fun advancedScan(\n        file: File,", "fun scanLocal("))
        // And one on Excluded scan paths by each scanner's walk, in the record of the folder it was met in.
        val walk = body("fun getScanFiles(", "fun scanDfRecursive(")
        assertTrue(walk, "excludedHere = songsHere.size - keptHere.size" in walk)
        assertTrue(walk, "report?.add(ScanReport.Folder(folderName(context, path), listed, foundHere, excluded = excludedHere))" in walk)
        val store = body("suspend fun fullMediaStoreSync(", "suspend fun localToRemoteArtist(")
        assertTrue(store, "if (isPathExcluded(path, excludedAbsolutePaths)) {\n                    excludedPaths.add(path)\n                    continue" in store)
        assertTrue(store, "excluded = if (path == null) 0 else excludedPaths.count { it.startsWith(path.trimEnd('/') + \"/\") }," in store)
        assertTrue("noPath = elsewhere.get(), excluded = lastFolders.sumOf { it.excluded }," in body("private fun countScan(", "\n    }\n"))
    }

    @Test
    fun `every scan is counted once the library is written, and starts from nothing`() {
        val quick = body("suspend fun quickSync(", "suspend fun fullSync(")
        assertTrue(quick, quick.indexOf("countScan(database, converted, ") > quick.indexOf("finalize(database)"))
        val full = body("suspend fun fullSync(", "suspend fun fullMediaStoreSync(")
        assertTrue(full, full.indexOf("countScan(database, finalSongs.mapNotNull { it.song.song.localPath } + unreadablePaths, ") > full.indexOf("syncDB(database, finalSongs, "))
        val store = body("suspend fun fullMediaStoreSync(", "suspend fun localToRemoteArtist(")
        assertTrue(store, store.indexOf("countScan(database, answered, ") > store.indexOf("finalize(database)"))
        // Where the counts of the scan's note start again, these do.
        val resets = scanner.split("elsewhere.set(0)").size - 1
        assertEquals(2, resets)
        assertEquals(resets, Regex("""elsewhere\.set\(0\)\n\s*startCount\(\)""").findAll(scanner).count())
        assertTrue("ScanCount.last = null" in body("private fun startCount(", "\n    }\n"))
    }

    @Test
    fun `the library is read for the count behind the scan's own writes`() {
        // The scan writes its new songs through MusicDatabase.transaction, which queues them on Room's transaction
        // executor and returns. Read at once, they were not in the library yet and showed as left out (the walk of
        // 9 Dec 2026: "6 files, 3 kept, 1 counted as the same song as another, 2 left out for another reason", with
        // both in the library). That executor runs its blocks one at a time and in order, so the count goes the same way.
        val counting = body("private fun countScan(", "\n    }\n")
        val queued = counting.indexOf("database.transaction {")
        assertTrue(counting, queued >= 0)
        assertTrue(counting, counting.indexOf("allLocalSongs()") > queued)
        assertFalse(counting, "database.allLocalSongs()" in counting)
        val db = File("src/main/java/com/dd3boh/outertune/db/MusicDatabase.kt").readText()
        assertTrue(db, "transactionExecutor.execute {" in db)
        // Room's own transaction executor is the serial one: none of the app's replaces it.
        assertFalse(db, "setTransactionExecutor" in db)
    }

    @Test
    fun `a path goes to the debug log only, and the numbers to the log and the report`() {
        val counting = body("private fun countScan(", "\n    }\n")
        assertTrue(counting, "ScanCount.last = count" in counting)
        assertTrue(counting, "Log.d(" in counting)
        // A release build keeps these: they name no file.
        val kept = Regex("""Log\.[iwe]\(TAG, "([^"]*)"""").findAll(counting).map { it.groupValues[1] }.toList()
        assertEquals(listOf("Last scan: \${count.describe()}", "The scan could not be counted: \${e.message}"), kept)
    }
}
