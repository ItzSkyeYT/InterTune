/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import android.os.Build
import com.dd3boh.outertune.BuildConfig
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What the app wrote to the phone's log since it was opened, cut down to the last thing that
 * went wrong and what led up to it: the part of a log worth pasting into a bug report.
 *
 * A fault with no message on screen made a report nobody could act on: "it skips at 30 seconds,
 * no error" (issue #20). The answer was in the log all along, a dozen lines of it, and the person
 * had no way to get at them without a computer. Android lets an app read its own lines, so this
 * reads them, finds the last one that says something failed, and keeps the lines before it.
 *
 * Nothing is kept anywhere and nothing is sent. The text is shown, and it leaves the phone when
 * the person copies it or opens the form themselves. Network addresses and the names of the
 * servers a song came from are taken out first: see [scrub].
 *
 * A release build has no debug lines (R8 takes Log.d and Log.v out), so what leads up to a fault
 * there is whatever was written as information, a warning or an error.
 */
object ProblemLog {
    /** The line that stands before the fault's first line in a report. */
    const val FAULT_MARK = ">>> here"

    /** Lines kept before the fault's first line, and after it: a trace with its causes is two dozen. */
    const val BEFORE = 40
    const val AFTER = 24

    /** With nothing that looks like a fault, the last lines as they are. */
    const val TAIL = 60

    private const val READ_AT_MOST = 5000

    class Line(val time: String, val level: Char, val tag: String, val message: String) {
        override fun toString() = "$time $level/$tag: $message"
    }

    /** [lines] to show, and where among them the fault begins: null when nothing looked like one. */
    class Excerpt(val lines: List<Line>, val faultAt: Int?)

    /** `logcat -v time`: "10-13 18:44:40.811 E/MediaCodecAudioRenderer( 6711): Audio sink error". */
    private val SHAPE = Regex("""^\d\d-\d\d (\d\d:\d\d:\d\d\.\d+) ([VDIWEF])/(.*?)\(\s*\d+\): ?(.*)$""")

    /**
     * Whose ordinary lines say what the app was doing with a song or with the network. Everything
     * else is kept only when it is a warning or an error: the views and the audio codec write
     * thousands of lines an hour that say nothing about a fault.
     */
    val TELLING = setOf(
        "MusicService", "YTPlayerUtils", "QueueBoard", "StandIns", "Throttle", "DownloadUtil",
        "PlayerConnection", "MediaLibrarySessionCallback", "App", "MainActivity", "LibraryImport",
        // Sharing lyrics as a picture or a video, and saving them: each said why it failed as a warning
        // under these three, which no report held. "The video could not be made" (#general, 10 Nov
        // 2026) came with a log that showed nothing.
        "LyricsVideo", "LyricsCard", "LyricsSave",
    )

    /**
     * Whose lines from information up say what was done with a song, and whose debug lines are a
     * request's every field: SABR's. Without them a song over SABR left no trace in the run's file
     * but its failures, and the phone's own log has rolled past the rest within the hour.
     */
    val TELLING_FROM_INFO = setOf("SabrOver", "SabrDataSource", "Together")

    /**
     * Whose errors count as a fault: the app's own and the player's. Every phone has parts that
     * write errors of their own all day long, and the last of those is not what went wrong.
     */
    private val FAULTS_OF = TELLING + setOf(
        "ExoPlayerImplInternal", "MediaCodecAudioRenderer", "MediaCodecRenderer", "LoadTask", "DefaultAudioSink",
        "SimpleCache", "CacheDataSink", "AndroidRuntime",
        // A failure the person was told about: see FailureLog.
        FailureLog.TAG,
        // A listening room's own failures (TogetherSession.failed): a room never takes the app down, so a report is
        // where they show (his word of 21 Nov 2026).
        "Together",
    )

    /** Warnings every phone writes for every song, whatever happens next. */
    private val CHATTER = setOf("AudioTrack", "LoudnessCodecController", "MediaCodec", "CCodec", "Codec2Client", "BufferQueueProducer")
    private val CHATTER_WORDS = listOf("AIBinder_linkToDeath", "Failed to query component", "SLF4J")

    fun parse(raw: String): Line? = SHAPE.find(raw)?.destructured?.let { (time, level, tag, message) ->
        Line(time, level[0], tag.trim(), message)
    }

    /** A line of a trace under the line that began it. */
    private fun continues(message: String) =
        message.isEmpty() || message[0].isWhitespace() || message.startsWith("at ") || message.startsWith("Caused by") || message.startsWith("...")

    /** Whether a line is worth showing: every warning and error but the chatter, what [TELLING] says, and [TELLING_FROM_INFO]'s information. */
    fun keep(line: Line): Boolean = when (line.level) {
        'W', 'E', 'F' -> CHATTER_WORDS.none { it in line.message } &&
            !(line.level == 'W' && line.tag in CHATTER) &&
            // printStackTrace writes a failed request's whole trace here, frame by frame.
            !(line.tag == "System.err" && continues(line.message))
        else -> line.tag in TELLING || (line.level == 'I' && line.tag in TELLING_FROM_INFO)
    }

    /** The first line of something that failed: an error of the app's or the player's, not the middle of a trace. */
    fun beginsFault(line: Line): Boolean =
        (line.level == 'E' || line.level == 'F') && line.tag in FAULTS_OF && !continues(line.message)

    /**
     * The last fault among [raw] with what led up to it, or the last lines when there is none.
     *
     * With no fault, only the app's and the player's own lines and the first line of a failed
     * request: the phone's warnings around a fault can explain it, but on their own they are a
     * page of noise (a clean start on the emulator filled the page with the graphics driver's and
     * the C library's).
     */
    fun excerpt(raw: List<String>): Excerpt {
        val kept = raw.mapNotNull(::parse).filter(::keep)
        val at = kept.indexOfLast(::beginsFault)
        if (at < 0) return Excerpt(kept.filter { it.tag in FAULTS_OF || it.tag == "System.err" }.takeLast(TAIL), null)
        // What led up to it with the frames of its traces cut short, so that they leave room for the steps.
        val before = framesCut(kept.subList(0, at)).takeLast(BEFORE)
        return Excerpt(before + kept.subList(at, (at + 1 + AFTER).coerceAtMost(kept.size)), before.size)
    }

    /**
     * [lines] with the frames of each trace in them cut to the first under each of its heads (the exception's
     * line and each "Caused by", which say what failed; the first frame says where), and the rest of a run of
     * frames counted in one line in its place: "... 37 more frames left out".
     *
     * Before the fault a trace is most often the player's own report of the same failure, written a frame to a
     * line, and its frames took every one of the [BEFORE] lines kept. In #138's report (11 Nov 2026, signed in,
     * a VPN) the 40 lines before "gave up after 3 tries" were all the player's trace, and not one line of the walk
     * that led to it was left: which client said what, whether a new visitorData was tried. The fault's own trace,
     * after it, is not touched.
     */
    internal fun framesCut(lines: List<Line>): List<Line> {
        val out = ArrayList<Line>(lines.size)
        val held = ArrayList<Line>()
        // The frames held under the first one of a run, in one line; a single one is shown as it is.
        fun flush() {
            if (held.size == 1) out += held[0]
            else if (held.size > 1) held.last().let { out += Line(it.time, it.level, it.tag, "      ... ${held.sumOf { f -> framesIn(f.message) }} more frames left out") }
            held.clear()
        }
        for ((i, line) in lines.withIndex()) {
            // A frame right under another one is counted, not shown. The first under a head stays.
            if (i > 0 && framesIn(line.message) > 0 && framesIn(lines[i - 1].message) > 0) {
                held += line
                continue
            }
            flush()
            out += line
        }
        flush()
        return out
    }

    /** "at pkg.Class.method(File.kt:12)" or "... 5 more", in a message: the frames it stands for. 0 for any other line. */
    private fun framesIn(message: String): Int {
        val frame = FRAME_MESSAGE.find(message) ?: return 0
        return frame.groupValues[1].toIntOrNull() ?: 1
    }

    private val FRAME_MESSAGE = Regex("""^\s*(?:at [\w$.<>/]+\(|\.\.\. (\d+) more)""")

    /**
     * A stream server's name: under googlevideo.com, or under c.youtube.com for a song somebody
     * uploaded to YouTube Music (StreamCipher.isUploadAddress), whose servers are named the same
     * way. YouTube Music's own address, music.youtube.com, says nothing of the phone and stays.
     */
    private val STREAM_HOST = Regex("""[A-Za-z0-9-]+(?:\.[A-Za-z0-9-]+)*\.(?:googlevideo|c\.youtube)\.com""")

    /**
     * A file's folders on the phone, up to its name: a folder can be named after whoever owns the
     * phone. A warning of any part is kept, and the library scan's names the file it could not read.
     * Inside a path a colon has no space after it: Java writes "path: open failed".
     */
    private val FOLDERS = Regex("""(?:file://)?/(?:storage|sdcard|mnt)/(?:[^"\n:]|:(?! ))*/""")

    /**
     * A file or folder picked through Android's own picker: its path is inside the address, up to the first space or
     * double quote. An apostrophe in a folder's name stands there as itself.
     */
    private val PICKED = Regex("""(content://[^\s"'/]+/(?:tree|document)/)[^\s"]+""")

    /** The names given to [leaveOut], as whole words. */
    @Volatile
    private var receivers: Regex? = null

    /**
     * The TVs and speakers this phone knows, by the [names] their owners gave them ("Jane's bedroom"): given before a
     * report is made, and [scrub] leaves them out. One of two letters, a "TV", says nothing of anybody.
     */
    fun leaveOut(names: Collection<String>) {
        val telling = names.map { it.trim() }.filter { it.length > 2 }.distinct().sortedByDescending { it.length }
        receivers = if (telling.isEmpty()) null
            else Regex(telling.joinToString("|", """(?<!\w)(?:""", """)(?!\w)""") { Regex.escape(it) })
    }

    /**
     * Without what says where the phone is or whose it is: network addresses ([ErrorText]), the
     * name of the server a song came from, which names the provider and the town, the folders
     * of a file on the phone, and the names of the receivers it casts to ([leaveOut]). Song ids
     * stay: the fault is often one song's, and the id is how it is found again.
     */
    fun scrub(text: String): String = ErrorText.withoutAddresses(text)
        .replace(STREAM_HOST, "a stream host")
        .replace(FOLDERS, "…/")
        .replace(PICKED, "$1…")
        .let { said -> receivers?.replace(said, "a receiver") ?: said }

    /**
     * A report opened from the player's error screen: the player's [lines] (its error, the client
     * the song's stream came from, what each client answered) at the end of the heading block,
     * which [fitted] always keeps, and the error in [full] as the last block. Both [scrub]bed as the
     * log's lines are: the player's error names the stream's server when a host cannot be reached,
     * and a file's folders when one cannot be read, and the relay files the report in public.
     */
    fun withPlayerError(report: String, lines: List<String>, full: String?): String {
        val cut = report.indexOf("\n\n")
        val head = if (cut < 0) report.trimEnd() else report.substring(0, cut)
        val rest = if (cut < 0) "" else report.substring(cut).trimEnd()
        return buildString {
            append(head)
            lines.forEach { append('\n').append(scrub(it)) }
            append(rest)
            full?.trim()?.takeIf { it.isNotEmpty() }?.let { append("\n\nThe player's error in full:\n").append(scrub(it)) }
        }
    }

    /**
     * What is copied: the build, the phone and where the app came from ([installedFrom]), the
     * [settings] that bear on the problem, then the [trail] of what was done before it, then the
     * lines, then the last times the music stopped with nobody asking
     * ([com.dd3boh.outertune.playback.StopReasons]). Those come last because [fitted] keeps the
     * end, and they outlive the process the lines above belong to. The settings and the steps are
     * [ReportExtras]; without them the report is as it was.
     */
    fun report(
        excerpt: Excerpt,
        build: String = build(),
        device: String = device(),
        installedFrom: String,
        stops: List<String> = emptyList(),
        started: Date? = null,
        /** The connection and the battery when the report is made ([PhoneState]); a run's own are in its lines. */
        phoneNow: String? = null,
        /** How playback has gone this run, for this run's report only (PlayHealth); an earlier run's is in its lines. */
        playback: String? = null,
        /**
         * What the last local scan did with the files it found (ScanCount), in numbers: for this run's report only, as
         * they are kept in memory. In the heading, which every cut keeps (#413).
         */
        scan: String? = null,
        /** The settings that matter for what went wrong ([ReportSettings.lines]), changed from the default first. */
        settings: List<String> = emptyList(),
        /** The steps before the problem ([ReportTrail.View.text]): this run's only, they are not kept past it. */
        trail: String? = null,
    ): String = buildString {
        appendLine("InterTune $build")
        appendLine(device)
        appendLine("Installed from: $installedFrom")
        phoneNow?.let { appendLine("Phone now: $it") }
        playback?.let { appendLine("Playback this run: $it") }
        scan?.let { appendLine("Last local scan: $it") }
        settings.forEach { appendLine(it) }
        // A run before this one: which, since its lines carry the time of day and not the date.
        started?.let { appendLine("From the run that began ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(it)}") }
        // With the steps, they stand between the heading block and the log, in a block of their own.
        if (trail != null) {
            appendLine()
            appendLine(trail)
            appendLine()
        }
        appendLine(if (excerpt.faultAt == null) "Nothing that looks like a fault. The last lines:" else "The last fault and what led up to it:")
        appendLine()
        excerpt.lines.forEachIndexed { i, line ->
            if (i == excerpt.faultAt) appendLine(FAULT_MARK)
            appendLine(scrub(line.toString()))
        }
        if (stops.isNotEmpty()) {
            appendLine()
            appendLine("Stops nobody asked for, the latest last:")
            stops.forEach { appendLine(scrub(it)) }
        }
    }.trimEnd()

    /**
     * [report] in no more than [limit] characters: its heading, the lines above the first empty
     * one, then as much of the end as fits, from the start of a line. The end is where the fault is.
     * A report with the steps before the problem keeps them too, within a share of the room.
     */
    fun fitted(report: String, limit: Int): String {
        if (report.length <= limit) return report
        val blocks = report.split("\n\n")
        val at = blocks.indexOfFirst { it.startsWith(ReportTrail.HEADER_START) }
        // With the steps before the problem in it, they keep a share of the room: see fittedWithSteps.
        if (at >= 1) return fittedWithSteps(blocks, at, limit)
        // Without them the fault is kept as it is with them. The end of the log was a trace's last
        // frames and the player's warning repeating it, and the line that named the fault was cut
        // away (#90). With nothing that looked like a fault, the end, as fittedAroundFault has it.
        val around = fittedAroundFault(report, limit)
        return if (around.length <= limit) around else fittedLog(report, limit)
    }

    /** The heading block, a note, and as much of the end as fits from the start of a line. */
    private fun fittedLog(report: String, limit: Int): String {
        val heading = report.lineSequence().takeWhile { it.isNotEmpty() }.count()
        val head = report.lineSequence().take(heading).joinToString("\n") + "\n(the earlier lines are left out)\n"
        val tail = report.takeLast((limit - head.length).coerceAtLeast(0))
        return head + tail.substringAfter('\n', tail)
    }

    /** The share of the room, after the heading block, that the steps may take. */
    private const val STEPS_SHARE_PERCENT = 40

    /**
     * A report with the steps before the problem in it, in [limit] characters: the heading block with the
     * settings stays, the steps keep up to [STEPS_SHARE_PERCENT] of what is left (the lines nearest the
     * problem), and the log takes the rest as [fittedLog] does. Without the steps the form's link had no
     * room for anything but the log; with them, a report that fits only as a link still says what was done.
     */
    private fun fittedWithSteps(blocks: List<String>, at: Int, limit: Int): String {
        val head = blocks[0]
        val room = limit - head.length - 2
        if (room <= 0) return head
        val steps = fittedSteps(blocks[at], room * STEPS_SHARE_PERCENT / 100)
        val rest = (blocks.subList(1, at) + blocks.subList(at + 1, blocks.size)).joinToString("\n\n")
        val restRoom = room - (steps?.let { it.length + 2 } ?: 0)
        val log = if (rest.length <= restRoom) rest else if (restRoom > 0) fittedAroundFault(rest, restRoom) else ""
        return listOfNotNull(head, steps, log.takeIf { it.isNotEmpty() }).joinToString("\n\n")
    }

    /** Lines of the log kept after the fault's marker at least, when the room allows: its own line and the first that follow it. */
    private const val AFTER_FAULT = 5

    /**
     * The log part of a report, [rest] (its heading, the log's lines and the stops after them), in [room]
     * characters, kept around the fault and not at the end: the fault's line and the first that follow, then what
     * led up to it, the newest first, then more of what follows with what room is left. The end of the log is not
     * where the fault is, since up to [AFTER] lines follow it, and with the steps and the settings in the form's
     * link there is room for few lines. The stops, which outlive the process, stay when they take a third of the
     * room or less. With no marker (nothing looked like a fault) the end, as [fittedLog] has it.
     */
    private fun fittedAroundFault(rest: String, room: Int): String {
        if (rest.length <= room) return rest
        val blocks = rest.split("\n\n")
        val at = blocks.indexOfFirst { block -> block.lineSequence().any { it == FAULT_MARK } }
        if (at < 1) return fittedLog(rest, room)
        val heading = blocks[0]
        val lines = blocks[at].lines()
        val stops = blocks.drop(at + 1).joinToString("\n\n")
        val stopsRoom = if (stops.isNotEmpty() && stops.length + 2 <= room / 3) stops.length + 2 else 0
        // The heading and its line break, the stops, and room for the two notes of what is left out.
        val budget = room - heading.length - 1 - stopsRoom - 2 * (LATER_LEFT_OUT.length + 1)
        val m = lines.indexOf(FAULT_MARK)
        fun size(from: Int, to: Int) = (from..to).sumOf { lines[it].length + 1 }
        var lo = m
        // The marker and the fault's line stay whatever the room; the lines after them while they fit.
        val fault = minOf(m + 1, lines.lastIndex)
        var hi = minOf(m + 1 + AFTER_FAULT, lines.lastIndex)
        while (hi > fault && size(lo, hi) > budget) hi--
        while (lo > 0 && size(lo - 1, hi) <= budget) lo--
        while (hi < lines.lastIndex && size(lo, hi + 1) <= budget) hi++
        // A trace cut in its middle lost the line that says why (the exception and its message, the "Caused by"
        // lines, #187): those come back, and the frames nearest the cut go instead, never the fault's own lines.
        var pinned = if (lo in 1 until m && isFrame(lines[lo])) traceHeads(lines, lo) else emptyList()
        if (pinned.isNotEmpty()) {
            fun need() = pinned.sumOf { lines[it].length + 1 } + (if (pinned.last() == lo - 1) 0 else FRAMES_LEFT_OUT.length + 1) + size(lo, hi)
            while (lo < m - 1 && need() > budget) lo++
            if (need() > budget) pinned = emptyList()
        }
        val out = StringBuilder(heading)
        if (lo > 0) out.append('\n').append(EARLIER_LEFT_OUT)
        if (pinned.isNotEmpty()) {
            pinned.forEach { out.append('\n').append(lines[it]) }
            if (pinned.last() != lo - 1) out.append('\n').append(FRAMES_LEFT_OUT)
        }
        out.append('\n').append(lines.subList(lo, hi + 1).joinToString("\n"))
        if (hi < lines.lastIndex) out.append('\n').append(LATER_LEFT_OUT)
        if (stopsRoom > 0) out.append("\n\n").append(stops)
        return out.toString()
    }

    private const val EARLIER_LEFT_OUT = "(the earlier lines are left out)"
    private const val LATER_LEFT_OUT = "(the later lines are left out)"
    private const val FRAMES_LEFT_OUT = "(some frames are left out)"

    private val FRAME = Regex(""":\s+(at [\w$.<>/]+\(|\.\.\. \d+ more)""")
    private val CAUSED_BY = Regex(""":\s+(Caused by|Suppressed): """)

    /** A line of a stack trace that only says where: "at pkg.Class.method(File.kt:12)" or "... 5 more". */
    internal fun isFrame(line: String) = FRAME.containsMatchIn(line)

    /**
     * The lines of the trace that ends just before [from] which say what went wrong and not where: the exception's
     * line with its message, and each "Caused by", oldest first, at most [MOST_HEADS] of them. Empty when the line
     * before [from] is not part of a trace.
     */
    internal fun traceHeads(lines: List<String>, from: Int): List<Int> {
        val heads = ArrayDeque<Int>()
        var i = from - 1
        while (i >= 0 && heads.size < MOST_HEADS) {
            if (isFrame(lines[i])) { i--; continue }
            heads.addFirst(i)
            // The exception's own line ends the trace; a "Caused by" continues it into the one before.
            if (!CAUSED_BY.containsMatchIn(lines[i])) break
            i--
        }
        return heads.toList()
    }

    private const val MOST_HEADS = 6

    /**
     * The steps block in [room] characters: its header, and the lines nearest the marker, the farthest
     * dropped first. Null when the header and one line do not fit.
     */
    internal fun fittedSteps(block: String, room: Int): String? {
        if (block.length <= room) return block
        val lines = block.lines()
        val header = lines.first()
        val body = lines.drop(1).toMutableList()
        val marker = body.indexOfFirst { it.endsWith(">>> here") || it.endsWith(">>> now") }.takeIf { it >= 0 } ?: (body.size - 1)
        var anchor = marker
        fun size() = header.length + body.sumOf { it.length + 1 }
        while (body.size > 1 && size() > room) {
            // The farthest from the marker goes; on a tie, the earlier one.
            if (anchor >= body.size - 1 - anchor) { body.removeAt(0); anchor-- } else body.removeAt(body.size - 1)
        }
        return if (body.isNotEmpty() && size() <= room) header + "\n" + body.joinToString("\n") else null
    }

    /**
     * How long [text] is once escaped for a link: a letter, a digit or one of - _ . ~ stays one
     * character, every other byte of it becomes three (a space is %20, a colon %3A).
     */
    fun linkLength(text: String): Int = text.toByteArray(Charsets.UTF_8).sumOf { byte ->
        val c = byte.toInt() and 0xFF
        val plain = c in 'a'.code..'z'.code || c in 'A'.code..'Z'.code || c in '0'.code..'9'.code ||
            c == '-'.code || c == '_'.code || c == '.'.code || c == '~'.code
        if (plain) 1 else 3
    }

    /**
     * How long [text] is once escaped for a link and that link escaped again, as GitHub's sign-in page holds it
     * in the address it sends a signed-out person to: a plain character stays one, every other byte is %XX in the
     * link and %25XX in the address (five). Measured on 15 Nov 2026 against github.com/login: the address is 35
     * characters and the link escaped as above, and from about 6,900 of them the sign-in answers 500 (Ti-Die's
     * "Looks like something went wrong"); the link on its own was well under its 4,500.
     */
    fun signInLength(text: String): Int = text.toByteArray(Charsets.UTF_8).sumOf { byte ->
        val c = byte.toInt() and 0xFF
        val plain = c in 'a'.code..'z'.code || c in 'A'.code..'Z'.code || c in '0'.code..'9'.code ||
            c == '-'.code || c == '_'.code || c == '.'.code || c == '~'.code
        if (plain) 1 else 5
    }

    /** The sign-in address's share of a finished [link] (already escaped once): a plain character stays one, every other is three. */
    fun signInLengthOfLink(link: String): Int = link.sumOf { c -> if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in "-_.~") 1 else 3 }

    /**
     * [report] cut as [fitted] cuts it, from [most] characters down, until escaped for a link it
     * takes [budget] characters at most, and escaped twice, as the sign-in page holds it, [signInBudget]
     * at most (see [signInLength]). GitHub answers a link to its form that is too long with
     * "Something went wrong", and a log of spaces, colons and brackets doubles once escaped.
     */
    fun fittedForLink(report: String, budget: Int, most: Int, signInBudget: Int = Int.MAX_VALUE): String {
        fun fits(cut: String) = linkLength(cut) <= budget && signInLength(cut) <= signInBudget
        var limit = minOf(report.length, most)
        var cut = fitted(report, limit)
        while (limit > 0 && !fits(cut)) {
            limit = limit * 4 / 5
            cut = fitted(report, limit)
        }
        return if (fits(cut)) cut else ""
    }

    /** The link to a form, escaped twice for the sign-in page, as [signInLength] counts it: "github.com/login?return_to=" is 35. */
    const val SIGN_IN_ADDRESS = 35

    /**
     * The start of [text] that takes [budget] characters at most once escaped for a link, cut at the
     * end of a line. For a crash, whose first lines (the error and where it was thrown) are the ones
     * that matter, where [fittedForLink] keeps the end of a log. A first line longer than the budget
     * is cut where the budget runs out.
     */
    fun startForLink(text: String, budget: Int, signInBudget: Int = Int.MAX_VALUE): String {
        if (budget <= 0 || signInBudget <= 0) return ""
        if (linkLength(text) <= budget && signInLength(text) <= signInBudget) return text
        val out = StringBuilder()
        var used = 0
        var used2 = 0
        for (line in text.lineSequence()) {
            val piece = if (out.isEmpty()) line else "\n$line"
            val cost = linkLength(piece)
            val cost2 = signInLength(piece)
            if (used + cost > budget || used2 + cost2 > signInBudget) break
            out.append(piece)
            used += cost
            used2 += cost2
        }
        if (out.isEmpty()) {
            var i = 0
            while (i < text.length) {
                val next = i + Character.charCount(text.codePointAt(i))
                val cost = linkLength(text.substring(i, next))
                val cost2 = signInLength(text.substring(i, next))
                if (used + cost > budget || used2 + cost2 > signInBudget) break
                out.append(text, i, next)
                used += cost
                used2 += cost2
                i = next
            }
        }
        return out.toString()
    }

    fun build(): String = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}, ${BuildConfig.FLAVOR} ${BuildConfig.BUILD_TYPE})"

    fun device(): String = "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"

    /**
     * This process's own lines, oldest first, the last [READ_AT_MOST] of them. Android hands an
     * app nobody else's, and needs no permission for its own. Empty when the log cannot be read.
     * Blocking: not for the main thread.
     *
     * The count is kept here and not asked of logcat: its "-t" counts the lines of every app on
     * the phone before it looks at whose they are, and of the last five thousand of those a
     * handful are this app's.
     */
    fun read(): List<String> = runCatching {
        val logcat = ProcessBuilder("logcat", "-d", "-v", "time", "--pid=${android.os.Process.myPid()}")
            .redirectErrorStream(true)
            .start()
        try {
            val last = ArrayDeque<String>()
            logcat.inputStream.bufferedReader().forEachLine { line ->
                last.addLast(line)
                if (last.size > READ_AT_MOST) last.removeFirst()
            }
            last.toList()
        } finally {
            logcat.destroy()
        }
    }.getOrDefault(emptyList())
}
