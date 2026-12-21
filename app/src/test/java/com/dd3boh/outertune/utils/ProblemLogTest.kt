/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The lines are a phone's own, of 13 Oct 2026, the day a song was left at 31 s with no message
 * (issue #20), with the song's id and the server's name changed.
 */
class ProblemLogTest {
    private val song = listOf(
        "10-13 18:44:09.734 D/QueueBoard( 6711): Starting database save task",
        "10-13 18:44:09.739 D/MusicService( 6711): PLAYING: song id = aaaaaaaaaaa",
        "10-13 18:44:09.746 D/MusicService( 6711): PLAYING: remote song (online fetch)",
        "10-13 18:44:09.842 D/YTPlayerUtils( 6711): [aaaaaaaaaaa] stream client: VISIONOS, playabilityStatus: OK",
        "10-13 18:44:09.966 I/YTPlayerUtils( 6711): [aaaaaaaaaaa] [VISIONOS] found working stream (200), address issued to IPv4",
        "10-13 18:44:09.966 D/YTPlayerUtils( 6711): [aaaaaaaaaaa] stream url: rr3---sn-2oaig5-5n.googlevideo.com, itag 251, mime audio/webm, expire 1791931449, parameters: 40",
        "10-13 18:44:09.981 W/tertune.preview( 6711): Failed to query component store for system resources: 6",
        "10-13 18:44:09.985 W/tertune.preview( 6711): AIBinder_linkToDeath is being called with a non-null cookie and no onUnlink callback set.",
        "10-13 18:44:09.990 E/tertune.preview( 6711): Failed to query component interface for required system resources: 6",
        "10-13 18:44:09.997 W/LoudnessCodecController( 6711): MediaCodec mime type not supported for loudness annotation",
        "10-13 18:44:10.022 D/AudioTrack( 6711): setVolume(0.265766, 0.265766) pid : 6711",
        "10-13 18:44:10.061 D/MusicService( 6711): PLAYING: song id = aaaaaaaaaaa",
        "10-13 18:44:10.062 D/MusicService( 6711): PLAYING: remote song (temp cache)",
        "10-13 18:44:12.500 I/View    ( 6711): requestLayout is already in process",
        "10-13 18:44:12.600 V/BottomSheetPlayer( 6711): PLR-3.2b",
        "10-13 18:44:20.100 D/CCodecBufferChannel( 6711): [c2.android.opus.decoder#12] work failed to finish",
    )
    private val fault = listOf(
        "10-13 18:44:40.811 E/MediaCodecAudioRenderer( 6711): Audio sink error",
        "10-13 18:44:40.811 E/MediaCodecAudioRenderer( 6711):   androidx.media3.exoplayer.audio.AudioSink\$UnexpectedDiscontinuityException: Unexpected audio track timestamp discontinuity: expected 1000031393500, got 1000154241000",
        "10-13 18:44:40.811 E/MediaCodecAudioRenderer( 6711):       at androidx.media3.exoplayer.audio.DefaultAudioSink.handleBuffer(DefaultAudioSink.java:1061)",
        "10-13 18:44:40.811 E/MediaCodecAudioRenderer( 6711):       at android.os.HandlerThread.run(HandlerThread.java:139)",
    )
    private val after = listOf(
        "10-13 18:44:41.756 D/QueueBoard( 6711): Starting database save task",
        "10-13 18:44:41.760 D/MusicService( 6711): Playback ratio: 0.20481935 Min threshold: 0.3 (duration 155s)",
    )

    private fun words(excerpt: ProblemLog.Excerpt) = excerpt.lines.map { it.toString() }

    @Test
    fun `a song given up after its quiet tries is the fault, with the tries that led to it`() {
        val tries = listOf(
            "10-20 16:14:10.100 W/MusicService( 6711): " + StepLog.stallCut("aaaaaaaaaaa", 6_000, 83_000, 1, 3),
            "10-20 16:14:16.100 W/MusicService( 6711): " + StepLog.stallRoute("aaaaaaaaaaa", 12_000, 83_000, "VISIONOS", 2, 3),
            "10-20 16:14:30.000 W/MusicService( 6711): " + StepLog.quietRetry("aaaaaaaaaaa", "Timeout", 1_000, 3, 3),
        )
        val gaveUp = "10-20 16:14:48.084 E/MusicService( 6711): " + StepLog.gaveUp("aaaaaaaaaaa", 3, "no answer from YouTube's servers")
        val excerpt = ProblemLog.excerpt(song + tries + gaveUp + after)
        val shown = words(excerpt)
        assertEquals(StepLog.gaveUp("aaaaaaaaaaa", 3, "no answer from YouTube's servers"), excerpt.lines[excerpt.faultAt!!].message)
        for (line in tries) assertTrue(line, shown.any { it.endsWith(line.substringAfter("): ")) })
    }

    @Test
    fun `a line of the log is read into its time, its level, who wrote it and what it says`() {
        val line = ProblemLog.parse(fault[0])!!
        assertEquals("18:44:40.811", line.time)
        assertEquals('E', line.level)
        assertEquals("MediaCodecAudioRenderer", line.tag)
        assertEquals("Audio sink error", line.message)
        // A tag padded with spaces, and one with brackets in it.
        assertEquals("View", ProblemLog.parse(song[13])!!.tag)
        assertEquals("VRI[MainActivity]@cf0c640", ProblemLog.parse("10-13 18:44:12.500 I/VRI[MainActivity]@cf0c640( 6711): call setFrameRateCategory")!!.tag)
        assertNull(ProblemLog.parse("--------- beginning of main"))
    }

    @Test
    fun `the song left at 31 s is found, with the lines that say how it was fetched`() {
        val excerpt = ProblemLog.excerpt(song + fault + after)
        val at = excerpt.faultAt!!
        assertEquals("Audio sink error", excerpt.lines[at].message)
        val before = words(excerpt).take(at)
        assertTrue(before.any { "PLAYING: remote song (online fetch)" in it })
        assertTrue(before.any { "found working stream (200)" in it })
        assertTrue(before.any { "PLAYING: remote song (temp cache)" in it })
        // The trace under it, and what the app did next.
        assertTrue(words(excerpt).drop(at).any { "timestamp discontinuity: expected 1000031393500" in it })
        assertTrue(words(excerpt).drop(at).any { "Playback ratio: 0.20481935" in it })
    }

    @Test
    fun `what every phone writes for every song is left out`() {
        val shown = words(ProblemLog.excerpt(song + fault + after)).joinToString("\n")
        listOf("I/View", "BottomSheetPlayer", "CCodecBufferChannel", "AudioTrack", "AIBinder_linkToDeath", "Failed to query component", "LoudnessCodecController")
            .forEach { assertFalse("$it is shown", it in shown) }
    }

    @Test
    fun `an error of the phone's own parts is shown and is not taken for the fault`() {
        val phones = "10-13 18:44:50.000 E/SamsungAudioHal( 6711): something of its own failed"
        val excerpt = ProblemLog.excerpt(song + fault + after + phones)
        assertEquals("Audio sink error", excerpt.lines[excerpt.faultAt!!].message)
        assertTrue(words(excerpt).any { "SamsungAudioHal" in it })
    }

    @Test
    fun `a lyrics video that could not be made is the fault, with the step, the code and the encoder it names`() {
        // As LyricsVideo writes it (Log.i at the start, the export's warning, then once at the error level with its trace).
        // Before 10 Nov 2026 it was a warning under tags the report left out, and a report said "Nothing that looks like a fault".
        val video = listOf(
            "11-11 00:34:10.100 I/LyricsVideo( 9001): Making a 11.0 s video of aaaaaaaaaaa: H.264 encoders c2.mtk.avc.encoder (hardware), c2.android.avc.encoder (software), constant rate held",
            "11-11 00:34:12.300 W/LyricsVideo( 9001): Export to picture.mp4 failed: ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED, video encoder c2.mtk.avc.encoder",
            "11-11 00:34:12.310 E/LyricsVideo( 9001): The lyrics video could not be made: picture, ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED, video encoder c2.mtk.avc.encoder",
            "11-11 00:34:12.310 E/LyricsVideo( 9001): com.dd3boh.outertune.lyrics.LyricsVideo\$Failed: The picture step failed: ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED",
            "11-11 00:34:12.310 E/LyricsVideo( 9001): \tat com.dd3boh.outertune.lyrics.LyricsVideo.make(LyricsVideo.kt:200)",
            "11-11 00:34:12.311 E/LyricsVideo( 9001): Caused by: androidx.media3.transformer.ExportException: Codec exception",
        )
        val excerpt = ProblemLog.excerpt(song + video + after)
        assertTrue("a fault is found", excerpt.faultAt != null)
        val shown = words(excerpt)
        assertTrue(shown.any { it.contains("could not be made: picture, ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED, video encoder c2.mtk.avc.encoder") })
        // what the phone has, and the line before it, from the lines of information
        assertTrue(shown.any { it.contains("H.264 encoders c2.mtk.avc.encoder (hardware)") })
        assertTrue(shown.any { it.contains("Export to picture.mp4 failed") })
        // the sample report of a failing phone says so at the top, not "Nothing that looks like a fault"
        val report = ProblemLog.report(excerpt, build = "0.12.9", device = "Xiaomi", installedFrom = "updater")
        assertTrue(report, report.contains("The last fault and what led up to it:"))
    }

    @Test
    fun `of two faults the later one is the one shown`() {
        val later = listOf(
            "10-13 18:50:00.000 D/MusicService( 6711): PLAYING: song id = bbbbbbbbbbb",
            "10-13 18:50:33.580 E/ExoPlayerImplInternal( 6711): Playback error",
            "10-13 18:50:33.580 E/ExoPlayerImplInternal( 6711):   androidx.media3.exoplayer.ExoPlaybackException: Source error",
            "10-13 18:50:33.580 E/ExoPlayerImplInternal( 6711):   Caused by: java.io.EOFException",
        )
        val excerpt = ProblemLog.excerpt(song + fault + after + later)
        assertEquals("Playback error", excerpt.lines[excerpt.faultAt!!].message)
        // The middle of a trace never begins a fault, its last line least of all.
        assertFalse(ProblemLog.beginsFault(ProblemLog.parse(later[3])!!))
    }

    @Test
    fun `with no fault the last lines are shown as they are`() {
        val excerpt = ProblemLog.excerpt(song + after)
        assertNull(excerpt.faultAt)
        assertTrue(words(excerpt).last().endsWith("(duration 155s)"))
        val many = List(300) { "10-13 19:00:%02d.000 D/MusicService( 6711): line $it".format(it % 60) }
        assertEquals(ProblemLog.TAIL, ProblemLog.excerpt(many).lines.size)
    }

    @Test
    fun `no more than what led up to the fault and its trace is kept`() {
        val long = List(500) { "10-13 18:00:00.000 D/MusicService( 6711): earlier $it" } + fault + List(200) { "10-13 19:00:00.000 D/MusicService( 6711): later $it" }
        val excerpt = ProblemLog.excerpt(long)
        assertEquals(ProblemLog.BEFORE, excerpt.faultAt)
        assertEquals(ProblemLog.BEFORE + 1 + ProblemLog.AFTER, excerpt.lines.size)
        assertEquals("earlier 460", excerpt.lines.first().message)
    }

    @Test
    fun `a failed request's trace on System err is one line, not forty`() {
        val failed = listOf(
            "10-13 18:46:31.527 W/System.err( 6711): io.ktor.client.plugins.ClientRequestException: Client request invalid: 400",
            "10-13 18:46:31.528 W/System.err( 6711): \tat io.ktor.client.plugins.DefaultResponseValidationKt.invokeSuspend(DefaultResponseValidation.kt:54)",
            "10-13 18:46:31.528 W/System.err( 6711): \tat kotlinx.coroutines.DispatchedTask.run(DispatchedTask.kt:100)",
        )
        val shown = words(ProblemLog.excerpt(song + failed))
        assertEquals(1, shown.count { "System.err" in it })
    }

    @Test
    fun `what is copied does not say where the phone is`() {
        val text = ProblemLog.report(ProblemLog.excerpt(song + fault + after), build = "0.11.5 (93, core release)", device = "samsung SM-S938B, Android 16 (API 36)", installedFrom = "F-Droid")
        assertFalse("the server's name is in it", "googlevideo.com" in text)
        assertFalse("sn-2oaig5" in text)
        assertTrue("stream url: a stream host, itag 251" in text)
        // The song's id stays: it is how the fault is found again.
        assertTrue("[aaaaaaaaaaa]" in text)
        assertTrue(text.startsWith("InterTune 0.11.5 (93, core release)\nsamsung SM-S938B, Android 16 (API 36)\nInstalled from: F-Droid\nThe last fault and what led up to it:\n"))
        assertTrue(">>> here\n18:44:40.811 E/MediaCodecAudioRenderer: Audio sink error" in text)
        // An address in a line goes as it does everywhere else.
        val withAddress = ProblemLog.scrub("18:00:00.000 W/MusicService: failed to connect to /192.168.1.20 (port 443) from /10.0.0.7")
        assertFalse("192.168.1.20" in withAddress)
        assertFalse("10.0.0.7" in withAddress)
    }

    @Test
    fun `the server of a song somebody uploaded is no more named than any other`() {
        // Uploads are streamed from YouTube's own site, from servers named as googlevideo.com's are (#282).
        val line = ProblemLog.scrub("10-13 18:44:09.966 D/YTPlayerUtils( 6711): [aaaaaaaaaaa] stream url: rr3---sn-2oaig5-5n.c.youtube.com, itag 141, mime audio/mp4, expire 1791931449, parameters: 40")
        assertFalse(line, "sn-2oaig5" in line)
        assertTrue(line, "stream url: a stream host, itag 141" in line)
        assertEquals("a stream host could not be reached", ProblemLog.scrub("rr3---sn-2oaig5-5n.c.youtube.com could not be reached"))
        // YouTube Music's own address says nothing of where the phone is, and stays.
        assertEquals("Unable to resolve host \"music.youtube.com\"", ProblemLog.scrub("Unable to resolve host \"music.youtube.com\""))
    }

    @Test
    fun `what goes into the form's address is cut from the front, never the fault`() {
        val long = List(40) { "10-13 18:00:00.000 D/MusicService( 6711): earlier line number $it of the forty that led up to it" } + fault
        val report = ProblemLog.report(ProblemLog.excerpt(long), build = "b", device = "d", installedFrom = "F-Droid")
        assertEquals(report, ProblemLog.fitted(report, report.length))
        val cut = ProblemLog.fitted(report, 1200)
        assertTrue(cut.length <= 1200)
        assertTrue(cut.startsWith("InterTune b\nd\nInstalled from: F-Droid\nThe last fault and what led up to it:\n(the earlier lines are left out)\n"))
        assertTrue(cut.endsWith("at android.os.HandlerThread.run(HandlerThread.java:139)"))
        assertTrue(">>> here" in cut)
        // From the start of a line: no half line after the note.
        assertTrue(cut.lines()[5].startsWith("18:00:00.000 D/MusicService: earlier line number"))
    }

    @Test
    fun `with nothing wrong what is copied says so`() {
        val text = ProblemLog.report(ProblemLog.excerpt(song + after), build = "b", device = "d", installedFrom = "F-Droid")
        assertTrue("Nothing that looks like a fault. The last lines:" in text)
        assertFalse(">>> here" in text)
    }

    @Test
    fun `with no fault the phone's own warnings are left out`() {
        // A clean start on the emulator, 14 Oct 2026: with nothing gone wrong these filled the page.
        val phones = listOf(
            "10-14 10:13:42.223 W/tertune.preview( 6711): Unexpected CPU variant for x86: x86_64.",
            "10-14 10:13:43.842 W/System.err( 6711): SLF4J(W): No SLF4J providers were found.",
            "10-14 10:13:44.092 W/libc    ( 6711): Access denied finding property \"ro.vendor.perf.scroll_opt\"",
            "10-14 10:13:44.100 W/HWUI    ( 6711): Failed to initialize 101010-2 format, error = EGL_SUCCESS",
            "10-14 10:13:45.956 E/ActivityThread( 6711): Failed to find provider info for com.google.android.gms.chimera",
        )
        val shown = words(ProblemLog.excerpt(phones + song + after))
        listOf("tertune.preview", "SLF4J", "W/libc", "W/HWUI", "ActivityThread").forEach { name -> assertFalse("$name is shown", shown.any { name in it }) }
        assertTrue(shown.any { "PLAYING: remote song (online fetch)" in it })
        // A failed request's first line stays: it is the app's own.
        val failed = "10-14 10:20:00.000 W/System.err( 6711): io.ktor.client.plugins.ClientRequestException: Client request invalid: 400"
        assertTrue(words(ProblemLog.excerpt(song + failed)).any { "ClientRequestException" in it })
    }
    @Test
    fun `a log for the form's link is cut until escaped it fits, its heading kept`() {
        val heading = "InterTune 0.12.1 (96, core release)\nsamsung SM-S942B, Android 17 (API 37)\n\n"
        val lines = (1..400).joinToString("\n") { "18:35:%02d.324 I/MusicService: PLAYING: song id = Cvlu8cvv3dY (temp cache) [%d]".format(it % 60, it) }
        val report = heading + lines
        val cut = ProblemLog.fittedForLink(report, 5800, 5000)
        assertTrue(ProblemLog.linkLength(cut) <= 5800)
        assertTrue(cut.startsWith("InterTune 0.12.1"))
        assertTrue("the newest lines are the ones kept", cut.trimEnd().endsWith("[400]"))
        // The cut by characters alone, as it was, escapes half as long again: past what the link holds.
        assertTrue(ProblemLog.linkLength(ProblemLog.fitted(report, 5000)) > 7000)
    }

    @Test
    fun `a report without the steps keeps the fault's own first lines for the link, not a trace's last frames (#90)`() {
        // 0.12.9 on a Pixel 11, 6 Nov 2026: the end of the log was the trace's last frames and the
        // player's warning that repeats it, and the line that named the fault was cut away.
        val trace = listOf(
            "11-06 12:59:12.403 E/MediaCodecAudioRenderer( 6711): Audio sink error",
            "11-06 12:59:12.403 E/MediaCodecAudioRenderer( 6711):   K2.r: AudioTrack write failed: -32",
        ) + List(12) { "11-06 12:59:12.403 E/MediaCodecAudioRenderer( 6711):       at M2.B.h$it(SourceFile:91)" }
        val repeated = listOf(
            "11-06 12:59:12.408 W/ExoPlayerImplInternal( 6711): Recoverable renderer error",
            "11-06 12:59:12.408 W/ExoPlayerImplInternal( 6711):   K2.p: MediaCodecAudioRenderer error, index=1, format_supported=YES",
        ) + List(12) { "11-06 12:59:12.408 W/ExoPlayerImplInternal( 6711):       at K2.U.j$it(SourceFile:1570)" }
        val stops = List(8) { "11-06 13:0$it:47 STOPPED: paused because the headphones or speaker disconnected (screen on, in the foreground)" }
        val report = ProblemLog.report(
            ProblemLog.excerpt(song + trace + repeated), build = "0.12.9 (101, core release)", device = "Google Pixel 11, Android 17 (API 37)",
            installedFrom = "Obtainium", stops = stops,
            phoneNow = "mobile data, metered, about 15 Mbps down and 15 Mbps up, no VPN, Data Saver off; battery saver on, Battery use Saver",
        )
        val cut = ProblemLog.fittedForLink(report, 3600, 5000)
        assertTrue(ProblemLog.linkLength(cut) <= 3600)
        assertTrue(cut.startsWith("InterTune 0.12.9 (101, core release)\nGoogle Pixel 11"))
        assertTrue(">>> here" in cut)
        assertTrue("Audio sink error" in cut)
        assertTrue("the line that names the fault", "K2.r: AudioTrack write failed: -32" in cut)
        // With no fault the end is kept, as before.
        val quiet = ProblemLog.report(ProblemLog.excerpt(song + after), build = "b", device = "d", installedFrom = "F-Droid")
        assertEquals(quiet, ProblemLog.fitted(quiet, quiet.length))
        assertTrue(ProblemLog.fitted(quiet, 300).trimEnd().endsWith("Min threshold: 0.3 (duration 155s)"))
    }

    @Test
    fun `escaping counts three for a space, a colon or a letter outside ASCII, one for the rest`() {
        assertEquals(3, ProblemLog.linkLength("abc"))
        assertEquals(9, ProblemLog.linkLength("a b:c"))
        assertEquals(6, ProblemLog.linkLength("é"))
        assertEquals(4, ProblemLog.linkLength("-_.~"))
    }

    @Test
    fun `the form's link is built with the log fitted to what is left of it`() {
        val dialog = java.io.File("src/main/java/com/dd3boh/outertune/ui/component/ProblemReportDialog.kt").readText()
        assertTrue("ProblemLog.fittedForLink(text.orEmpty(), room, FORM_LOG_LIMIT, signInRoom)" in dialog)
    }

    @Test
    fun `the form's link still opens for someone signed out of GitHub`() {
        // GitHub's sign-in page escapes the link again: 4,851 opened on 27 Oct 2026, 5,081 did not.
        val dialog = java.io.File("src/main/java/com/dd3boh/outertune/ui/component/ProblemReportDialog.kt").readText()
        val limit = Regex("""(?:private|internal) const val FORM_LINK_LIMIT = (\d+)""").find(dialog)!!.groupValues[1].toInt()
        assertTrue("$limit", limit <= 4800)
    }

    @Test
    fun `a crash for the issue's link keeps its top, cut at a line's end`() {
        val trace = "InterTune 0.13 (98, core debug)\nGoogle Pixel 5, Android 14 (API 34)\n\n" +
            "java.lang.IllegalStateException: invalid beforeContentPadding\n" +
            (1..300).joinToString("\n") { "\tat androidx.compose.foundation.lazy.LazyListKt.LazyList(LazyList.kt:$it)" }
        val cut = ProblemLog.startForLink(trace, 4000)
        assertTrue(ProblemLog.linkLength(cut) <= 4000)
        assertTrue("the error is kept", "IllegalStateException: invalid beforeContentPadding" in cut)
        assertTrue("cut at a line's end", trace.startsWith(cut) && trace[cut.length] == '\n')
        assertEquals("short enough, left as it is", "a\nb", ProblemLog.startForLink("a\nb", 100))
        assertEquals("", ProblemLog.startForLink("abc", 0))
        // One line longer than the room is cut inside it, never past it, a letter outside ASCII whole.
        val long = "é".repeat(50)
        assertEquals("é".repeat(16), ProblemLog.startForLink(long, 100))
    }

    @Test
    fun `the crash page's link is cut for someone signed out too`() {
        val crash = java.io.File("src/main/java/com/dd3boh/outertune/ui/component/CrashReportDialog.kt").readText()
        assertTrue("FORM_LINK_LIMIT - base.toString().length" in crash)
        assertTrue("ProblemLog.startForLink(text.take(ISSUE_BODY_LIMIT), room, signInRoom)" in crash)
    }

    @Test
    fun `a file on the phone keeps its name but not its folders`() {
        assertEquals(
            "W/LocalMediaScanner: ERROR READING METADATA: bad header for: …/x.mp3",
            ProblemLog.scrub("W/LocalMediaScanner: ERROR READING METADATA: bad header for: /storage/emulated/0/Music/Mel's Phone/Best of (2010)/x.mp3"),
        )
        assertEquals(
            "java.io.FileNotFoundException: …/x.mp3: open failed: ENOENT (No such file or directory)",
            ProblemLog.scrub("java.io.FileNotFoundException: /storage/emulated/0/Music/x.mp3: open failed: ENOENT (No such file or directory)"),
        )
        assertEquals("playing …/c.flac", ProblemLog.scrub("playing file:///storage/emulated/0/Download/a b/c.flac"))
        assertEquals(
            "content://com.android.externalstorage.documents/tree/… failed",
            ProblemLog.scrub("content://com.android.externalstorage.documents/tree/primary%3AMusic%2FMel/document/primary%3AMusic%2FMel%2Fx.mp3 failed"),
        )
        // A folder's name may hold an apostrophe, which the address has as it is, and brackets.
        assertEquals(
            "content://com.android.externalstorage.documents/tree/… failed",
            ProblemLog.scrub("content://com.android.externalstorage.documents/tree/primary%3AJane's%20music%20(old)/document/primary%3AJane's%20music%20(old)%2Fx.mp3 failed"),
        )
        assertEquals(
            "Could not open \"content://com.android.externalstorage.documents/document/…\"",
            ProblemLog.scrub("Could not open \"content://com.android.externalstorage.documents/document/primary%3AJane's%2Fx.mp3\""),
        )
        // What is not a file on the phone is left alone.
        assertEquals("W/LocalMediaScanner: 3/4 read", ProblemLog.scrub("W/LocalMediaScanner: 3/4 read"))
    }

    /** Its lines give numbers. */
    @Test
    fun `the library scan says how many folders, never which`() {
        val scanner = java.io.File("src/main/java/com/dd3boh/outertune/utils/scanners/LocalMediaScanner.kt").readText()
        val calls = logCalls(scanner).map { scanner.substring(it) }
        assertTrue("the line is there", calls.any { "MediaStore gave nothing for \${kept.size} scan folder(s)" in it })
        val folders = Regex("""\$(?:kept|folderPaths|scanPaths|excludedAbsolutePaths|unlistedRoots|answered)\b|\$\{(?:kept|folderPaths|scanPaths|excludedAbsolutePaths|unlistedRoots|answered)(?!\.size)\b""")
        assertEquals(emptyList<String>(), calls.filter { folders.containsMatchIn(it) })
    }

    /**
     * A TV or a speaker is named by whoever owns it: that name stays out of the log's lines, the trace under them and the
     * player's error.
     */
    @Test
    fun `a report never names the receivers this phone knows`() {
        try {
            ProblemLog.leaveOut(listOf("Jane's bedroom", "Living room (Jane)", "TV", " "))
            assertEquals(
                "12-21 21:00:00.000 W/CastSession: Could not connect to a receiver",
                ProblemLog.scrub("12-21 21:00:00.000 W/CastSession: Could not connect to Jane's bedroom"),
            )
            assertEquals("CastLinkException: a receiver hung up", ProblemLog.scrub("CastLinkException: Living room (Jane) hung up"))
            val with = ProblemLog.withPlayerError(
                "InterTune 0.14 (108, core release)\nPhone\n\n12-21 21:00:00.000 I/MusicService: a line",
                listOf("Player error: Jane's bedroom could not play it (1001): "),
                "PlaybackException: Jane's bedroom could not play it",
            )
            assertFalse(with, "Jane" in with)
            assertTrue(with, "Player error: a receiver could not play it (1001)" in with)
            // A name is one only as a whole, and one of two letters stands for nobody: it would be taken out of other words.
            ProblemLog.leaveOut(listOf("Music", "TV"))
            assertEquals("W/MusicService: a TV", ProblemLog.scrub("W/MusicService: a TV"))
        } finally {
            ProblemLog.leaveOut(emptyList())
        }
        assertEquals("Jane's bedroom", ProblemLog.scrub("Jane's bedroom"))
        // The page gives them before anything is read, the receivers seen and cast to alike.
        val page = java.io.File("src/main/java/com/dd3boh/outertune/ui/component/ProblemReportDialog.kt").readText()
        val given = page.indexOf("ProblemLog.leaveOut(RecentReceivers.decode(prefs[CastRecentKey].orEmpty()).map { it.name })")
        assertTrue("given at $given", given in 0 until page.indexOf("choice?.report()"))
    }

    /** The lines a report keeps say which queue by its number, and a search by its length. */
    @Test
    fun `no line a report keeps names a queue or says what was searched`() {
        val named = Regex("""\.title\b|\${'$'}title\b|\${'$'}query\b|\${'$'}\{query\}""")
        for (part in listOf("MusicService", "QueueBoard", "MediaLibrarySessionCallback", "PlayerConnection", "DownloadUtil")) {
            assertTrue(part, part in ProblemLog.TELLING)
            val source = java.io.File("src/main/java/com/dd3boh/outertune/playback/$part.kt").readText()
            val calls = logCalls(source)
            assertTrue("no line of $part was read", calls.isNotEmpty())
            // Lines behind QUEUE_DEBUG are written in no build that leaves this PC.
            val saying = calls.filter { named.containsMatchIn(source.substring(it)) }
                .filterNot { source.substring(0, it.first).trimEnd().endsWith("if (QUEUE_DEBUG)") }
            assertEquals(part, emptyList<String>(), saying.map { source.substring(it) })
        }
        assertFalse("QUEUE_DEBUG is on", com.dd3boh.outertune.constants.QUEUE_DEBUG)
    }

    /** Every call to Log in [source], up to the parenthesis that closes it. Those in a message come in pairs. */
    private fun logCalls(source: String): List<IntRange> = Regex("""\bLog\.[vdiwe]\(""").findAll(source).map { call ->
        var depth = 0
        val end = (call.range.last until source.length).first { at ->
            if (source[at] == '(') depth++ else if (source[at] == ')') depth--
            depth == 0
        }
        call.range.first..end
    }.toList()

    /**
     * 7 Nov 2026: Report a problem opened from the player's error screen carries the player's error, the
     * client the song came from and what each client answered, in the heading every cut keeps, and the
     * error in full at the end.
     */
    @Test
    fun `the player's error sits in the heading a cut keeps, and in full at the end`() {
        val log = (1..400).joinToString("\n") { "11-07 17:${(it / 60).toString().padStart(2, '0')}:${(it % 60).toString().padStart(2, '0')}.000 I/MusicService: line $it of what led up to it" }
        val report = "InterTune 0.12.9 (101, core release)\nsamsung SM-S938B, Android 17 (API 37)\nInstalled from: Google Play\n\n$log"
        val lines = listOf("Player error: Source error (3003): None of the available extractors could read the stream.", "stream client: VISIONOS", "stream chain: VISIONOS OK, HEAD 200")
        val with = ProblemLog.withPlayerError(report, lines, "K2.p: Source error\n  at K2.U.t(SourceFile:17)")
        val head = with.substringBefore("\n\n")
        for (line in lines) assertTrue(line, line in head)
        assertTrue(head.startsWith("InterTune 0.12.9 (101, core release)"))
        assertTrue(with.endsWith("The player's error in full:\nK2.p: Source error\n  at K2.U.t(SourceFile:17)"))
        val cut = ProblemLog.fitted(with, 1500)
        for (line in lines) assertTrue("kept by a cut: $line", line in cut)
        // Without the error in full, nothing is added at the end.
        assertTrue(ProblemLog.withPlayerError(report, lines, null).endsWith("line 400 of what led up to it"))
    }

    /**
     * 26 Nov 2026 (the whole-app scan): the player's error went into the report as it was, so a host
     * that could not be reached named the stream's server, and a file that could not be read its
     * folders, in an issue the relay files in public. Now it says no more than the log's lines do.
     */
    @Test
    fun `the player's error says no more about where the phone is than the log does`() {
        val report = "InterTune 0.13 (104, core release)\nsamsung SM-S938B, Android 16 (API 36)\nInstalled from: F-Droid\n\n11-26 12:00:00.000 I/MusicService: a line of what led up to it"
        val lines = listOf(
            "Player error: Source error (2001): Unable to resolve host \"rr4---sn-2oaig5-5n.googlevideo.com\": No address associated with hostname",
            "stream client: VISIONOS",
        )
        val full = "java.net.UnknownHostException: Unable to resolve host \"rr4---sn-2oaig5-5n.googlevideo.com\"\n" +
            "  at K2.U.t(SourceFile:17)\n" +
            "Caused by: java.io.FileNotFoundException: /storage/emulated/0/Music/Jane Doe/song.mp3: open failed: ENOENT\n" +
            "content://com.android.externalstorage.documents/tree/primary%3AMusic%2FJane"
        val with = ProblemLog.withPlayerError(report, lines, full)
        assertFalse(with, "googlevideo.com" in with)
        assertFalse(with, "sn-2oaig5" in with)
        assertFalse(with, "Jane" in with)
        assertTrue(with, "Unable to resolve host \"a stream host\"" in with.substringBefore("\n\n"))
        assertTrue(with, "…/song.mp3: open failed: ENOENT" in with)
        assertTrue(with, "content://com.android.externalstorage.documents/tree/…" in with)
        // What helps find the fault stays.
        assertTrue(with, "stream client: VISIONOS" in with && "at K2.U.t(SourceFile:17)" in with)
    }

    @Test
    fun `the player's error screen opens Report a problem with the error`() {
        val screen = java.io.File("src/main/java/com/dd3boh/outertune/ui/player/ThumbnailPlaybackError.kt").readText()
        assertTrue("ProblemReportDialog(onDismiss = { reporting = false }, playerError = playerErrorReport(error, song))" in screen)
        assertTrue("R.string.player_error_report" in screen)
        val dialog = java.io.File("src/main/java/com/dd3boh/outertune/ui/component/ProblemReportDialog.kt").readText()
        assertTrue("ProblemLog.withPlayerError(it, playerError!!.lines, playerError.full)" in dialog)
        assertTrue("(if (withPlayer) playerError?.title else null) ?: ReportRelay.title(found)" in dialog)
        // That error's report only: no earlier runs to pick from.
        assertTrue("if (all != null && all.size > 1 && playerError == null) {" in dialog)
    }
    /**
     * #97 (7 Nov 2026) was sent right after the app was opened again: the run picked, this one, had
     * nothing in it, and the fault was in the run before. The newest run in which something went
     * wrong now comes first, is picked, and is marked.
     */
    @Test
    fun `the newest run with a problem comes first and is marked`() {
        val runs = listOf("now" to false, "18:30" to false, "16:19" to true, "16:02" to true)
        val (ordered, marked) = com.dd3boh.outertune.ui.component.latestProblemFirst(runs) { it.second }
        assertEquals(listOf("16:19", "now", "18:30", "16:02"), ordered.map { it.first })
        assertEquals(0, marked)
        // This run with the problem stays where it is, first.
        val (same, markedNow) = com.dd3boh.outertune.ui.component.latestProblemFirst(listOf("now" to true, "18:30" to true)) { it.second }
        assertEquals(listOf("now", "18:30"), same.map { it.first })
        assertEquals(0, markedNow)
        // None with a problem: the order as it was, nothing marked.
        val (asWas, none) = com.dd3boh.outertune.ui.component.latestProblemFirst(listOf("now" to false, "18:30" to false)) { it.second }
        assertEquals(listOf("now", "18:30"), asWas.map { it.first })
        assertEquals(-1, none)
        val dialog = java.io.File("src/main/java/com/dd3boh/outertune/ui/component/ProblemReportDialog.kt").readText()
        assertTrue("color = MaterialTheme.colorScheme.error" in dialog.substringAfter("if (choice.latestProblem) {"))
    }

    @Test
    fun `a trace cut in its middle keeps the exception line and its causes, and gives up frames instead (#187)`() {
        // Ti-Die, 15 Nov 2026: the log was cut to fit the form's link and only the coroutines' last frames were left
        // above the fault, so the line that said why (a response code) was gone.
        val tag = "18:05:14.713 E/LoadTask: "
        val trace = listOf(
            tag + "  androidx.media3.exoplayer.upstream.Loader\$UnexpectedLoaderException: Unexpected IOException: Response code: 403",
            tag + "      at androidx.media3.exoplayer.upstream.Loader\$LoadTask.run(Loader.java:445)",
            tag + "  Caused by: androidx.media3.datasource.HttpDataSource\$InvalidResponseCodeException: Response code: 403",
        ) + List(30) { tag + "      at kotlinx.coroutines.scheduling.CoroutineScheduler\$Worker.step$it(CoroutineScheduler.kt:$it)" }
        val after = listOf("18:05:14.721 E/ExoPlayerImplInternal: Playback error") +
            List(8) { "18:05:14.721 E/ExoPlayerImplInternal:       at androidx.media3.exoplayer.ExoPlayerImplInternal.step$it(ExoPlayerImplInternal.java:$it)" }
        val report = "InterTune 0.12.9 (101, core beta)\nGoogle Pixel 11, Android 17 (API 37)\n\n" +
            (listOf("18:05:00.000 I/MusicService: PLAYING: a song") + trace + listOf(">>> here") + after).joinToString("\n")
        val cut = ProblemLog.fittedForLink(report, 2200, 5000)
        assertTrue(ProblemLog.linkLength(cut) <= 2200)
        assertTrue(">>> here" in cut)
        assertTrue("the exception and its message", "UnexpectedLoaderException: Unexpected IOException: Response code: 403" in cut)
        assertTrue("its cause", "Caused by: androidx.media3.datasource.HttpDataSource\$InvalidResponseCodeException: Response code: 403" in cut)
        assertTrue("frames went instead", "(some frames are left out)" in cut)
        // The trace's frames come back in order, the head before the window.
        assertTrue(cut.indexOf("UnexpectedLoaderException") < cut.indexOf(">>> here"))
        // With room enough nothing is changed.
        assertEquals(report, ProblemLog.fitted(report, report.length))
    }

    @Test
    fun `a line of a trace is a frame when it only says where`() {
        assertTrue(ProblemLog.isFrame("18:05:14.713 E/LoadTask:       at kotlinx.coroutines.scheduling.CoroutineScheduler\$Worker.run(CoroutineScheduler.kt:704)"))
        assertTrue(ProblemLog.isFrame("18:05:14.713 E/LoadTask:       ... 5 more"))
        assertFalse(ProblemLog.isFrame("18:05:14.713 E/LoadTask:   java.io.IOException: Response code: 403"))
        assertFalse(ProblemLog.isFrame("18:05:14.713 E/LoadTask:   Caused by: java.net.SocketTimeoutException: timeout"))
    }

    @Test
    fun `a link that is short enough alone is cut again when the sign-in page would hold it too long (Ti-Die, 15 Nov 2026)`() {
        // Measured against github.com/login with filler links: the address (35 characters and the link escaped
        // again) opens at 6,805 and answers 500 at 7,061. A log of spaces and colons has a link of 4,430 there.
        val heading = "InterTune 0.12.9 (101, core beta)\nGoogle Pixel 11, Android 17 (API 37)\n\n"
        val lines = (1..300).joinToString("\n") { "18:05:%02d.713 I/T: [a] (b) {c} : : : : = = $it".format(it % 60) }
        val report = heading + lines
        val base = 250
        val cut = ProblemLog.fittedForLink(report, 4500 - base, 1900, 6600 - ProblemLog.SIGN_IN_ADDRESS - base)
        assertTrue(ProblemLog.linkLength(cut) <= 4500 - base)
        assertTrue(ProblemLog.signInLength(cut) <= 6600 - ProblemLog.SIGN_IN_ADDRESS - base)
        // Without the second limit the same log was let through at a length the sign-in page turns away.
        val alone = ProblemLog.fittedForLink(report, 4500 - base, 1900)
        assertTrue("alone ${alone.length} chars, link ${ProblemLog.linkLength(alone)}, sign-in ${ProblemLog.signInLength(alone)}", ProblemLog.signInLength(alone) > 6600 - ProblemLog.SIGN_IN_ADDRESS - base)
        assertEquals(5, ProblemLog.signInLength(":"))
        assertEquals(1, ProblemLog.signInLength("a"))
        assertEquals(6, ProblemLog.signInLengthOfLink("a%3A"))
    }
}
