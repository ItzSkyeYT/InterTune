/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Native crashes, offered the way CrashLog offers a Java crash (Unreleased.NATIVE_CRASHES; the design is
 * experiments/features/native-crash/DESIGN.md).
 *
 * A crash in native code (a signal: SIGSEGV, SIGABRT, SIGTRAP) ends the process before any of the app's code can run, so
 * CrashLog keeps nothing and nobody can report it: the sign-in page's crash under Liquid glass was there from 0.11 to
 * 0.13.6 (his words of 14 Dec 2026). Android keeps its own record of how each process ended (ApplicationExitInfo, Android
 * 11 and up). At every start [check] reads it off the main thread, and the newest native crash not seen yet goes into
 * CrashLog's file, trimmed by [report] to what helps; the crash page offers it from there, as any crash. Nothing leaves
 * the phone without the person's tap: this reads Android's record and writes one file.
 */
object NativeCrash {
    private const val TAG = "NativeCrash"

    /** ApplicationExitInfo.REASON_CRASH_NATIVE. */
    const val CRASH_NATIVE = 5

    /** How the report's first line starts, after the header: the crash page reads it to tell a native crash. */
    const val TITLE_START = "Native crash"

    /** The frames shown as they are, from the top: where it died. */
    const val FIRST_FRAMES = 8

    /** The frames shown at most. */
    const val MOST_FRAMES = 32

    /** A frame's function name at most, and a frame's line. */
    private const val MOST_FUNCTION = 150
    private const val MOST_LINE = 300

    /** An abort message or a cause at most, and its lines. */
    private const val MOST_TEXT = 400
    private const val MOST_TEXT_LINES = 6

    /** The issue's title at most, as ReportRelay sends it. */
    private const val MOST_TITLE = 120

    /** How this app's line in Android's record starts ([summary]), and the record's room for it. */
    internal const val SUMMARY_START = "it1 "
    private const val SUMMARY_MOST = 128

    /** The newest time of a native crash seen, in noBackupFilesDir: this phone's own, no backup carries it. */
    private const val SEEN_FILE = "native-crash-seen.txt"

    /** What Android's record says of one process's end, as [pick] and [report] read it. */
    class Exit(
        val timestamp: Long,
        val reason: Int,
        val pid: Int,
        /** The signal's number, for a process a signal ended. */
        val status: Int,
        /** ActivityManager.RunningAppProcessInfo's importance at its end: in front, a foreground service, cached. */
        val importance: Int,
        val rssKb: Long,
        val processName: String?,
        /** The process's own line ([summary]), or null. */
        val summary: ByteArray?,
    )

    /** The exit to offer, or none, and the newest time seen once it is. */
    class Pick(val offer: Exit?, val seenUpTo: Long)

    /**
     * Which of [exits] to offer, once each, by its time: the newest native crash after [seenUpTo], the newest time seen
     * so far. The first start with this has none ([seenUpTo] null): it offers nothing and takes [now], so a crash from
     * before it (of the version before the update) is never dug up.
     */
    fun pick(exits: List<Exit>, seenUpTo: Long?, now: Long): Pick {
        if (seenUpTo == null) return Pick(null, now)
        val newest = exits.filter { it.reason == CRASH_NATIVE && it.timestamp > seenUpTo }.maxByOrNull { it.timestamp }
        return Pick(newest, newest?.timestamp ?: seenUpTo)
    }

    /** This process's line in Android's record: the build that runs, so a crash of it says which version crashed. */
    fun summary(build: String): ByteArray =
        (SUMMARY_START + build.filter { it in ' '..'~' }).take(SUMMARY_MOST).toByteArray(Charsets.US_ASCII)

    /** The build a process put in its line ([summary]), or null for none, or a line that is not one. */
    fun buildIn(summary: ByteArray?): String? = summary?.toString(Charsets.US_ASCII)
        ?.takeIf { it.startsWith(SUMMARY_START) }?.removePrefix(SUMMARY_START)?.trim()?.takeIf { it.isNotEmpty() }

    /** Whether [report], as CrashLog keeps it, is a native crash's: its first line after the header says so. */
    fun isReport(report: String?): Boolean =
        report != null && report.substringAfter("\n\n", "").startsWith("$TITLE_START:")

    /**
     * The report of [exit], as the crash page shows it and sends it: the header CrashLog writes, the crash's first line
     * ([title]), the signal, the cause and the abort message, the process, and the crashing thread's frames ([frameLines]).
     * The version is the one its process wrote in its line, else [runningBuild] when the crash came after its install
     * ([installedAt]). Nothing else of the tombstone is in it: see [Tombstone].
     */
    fun report(
        exit: Exit,
        tombstone: Tombstone?,
        runningBuild: String,
        installedAt: Long,
        device: String,
        installedFrom: String,
        abis: String,
        sdk: Int,
        zone: TimeZone = TimeZone.getDefault(),
    ): String = buildString {
        val crashed = buildIn(exit.summary) ?: runningBuild.takeIf { exit.timestamp >= installedAt }
        appendLine("InterTune ${crashed ?: runningBuild}")
        if (crashed == null) appendLine("Crashed in: a version before this one, not recorded")
        appendLine(device)
        appendLine("Installed from: $installedFrom")
        appendLine("ABIs: $abis")
        appendLine("Time: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).apply { timeZone = zone }.format(Date(exit.timestamp))}")
        tombstone?.threadName?.let { appendLine("Thread: ${oneLine(it)}") }
        tombstone?.fingerprint?.let { appendLine("Build fingerprint: ${oneLine(it)}") }
        appendLine()
        appendLine(title(tombstone, exit.status))
        val signal = tombstone?.signal
        if (tombstone != null && signal != null) appendLine(signalLine(signal, tombstone.pointerBytes))
        else signalName(exit.status)?.let { appendLine("signal ${exit.status} ($it)") }
        tombstone?.cause?.let { appendLine("Cause: ${text(it)}") }
        tombstone?.abortMessage?.let { appendLine("Abort message: '${text(it)}'") }
        processLine(exit, tombstone)?.let { appendLine(it) }
        when {
            tombstone != null -> frameLines(tombstone).forEach { appendLine(it) }
            sdk < 31 -> appendLine("Android 11 keeps no tombstone of a native crash, only that it happened.")
            else -> appendLine("Android no longer had its tombstone, only that it happened.")
        }
    }.trimEnd()

    /**
     * The report's first line, which is the issue's title too: the signal and where it struck. The top frame's library and
     * function (Android's and the libraries' names, which R8 leaves alone), or for SIGABRT its abort message, else the
     * first frame outside libc, whose abort it always is.
     */
    internal fun title(tombstone: Tombstone?, status: Int): String {
        val signal = tombstone?.signal
        val name = signal?.name?.takeIf { it.isNotBlank() } ?: signalName(signal?.number ?: status)
        val start = "$TITLE_START: ${name ?: "unknown signal"}"
        val abort = tombstone?.abortMessage?.let(::text)?.lineSequence()?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        if (name == "SIGABRT" && abort != null) return "$start, $abort".take(MOST_TITLE)
        val frames = tombstone?.frames.orEmpty()
        val frame = (if (name == "SIGABRT") frames.firstOrNull { library(it.file) != "libc.so" } else null) ?: frames.firstOrNull()
        return (if (frame == null) start else "$start in ${place(frame)}").take(MOST_TITLE)
    }

    /** Where a frame is, for the title: a library and its function, else the Java method, else the file. */
    internal fun place(frame: Tombstone.Frame): String {
        val lib = library(frame.file)
        // A Java method by its class and its name, as a C++ function keeps its namespaces.
        val function = frame.function?.let(::shortFunction)
            ?.let { if ("::" in it || lib.endsWith(".so")) it else it.split('.').takeLast(2).joinToString(".") }
            ?.take(60)?.takeIf { it.isNotEmpty() }
        return when {
            lib.endsWith(".so") -> if (function != null) "$lib ($function)" else lib
            function != null -> function
            else -> lib.ifEmpty { frame.file }
        }
    }

    /** A file's own name, a library inside an APK's too: "base.apk!libtaglib.so" is libtaglib.so. */
    internal fun library(file: String): String = file.substringAfterLast('!').substringAfterLast('/').removeSuffix("]")

    /**
     * A C++ function as a title names it: without its return type, its template's arguments, its parameters and clang's
     * unique suffix. "void art::interpreter::ExecuteSwitchImplCpp<false>(art::interpreter::SwitchImplContext*)" is
     * art::interpreter::ExecuteSwitchImplCpp.
     */
    internal fun shortFunction(name: String): String {
        // "(anonymous namespace)" is part of the name, spaces and brackets and all: held aside meanwhile.
        var s = name.substringBefore(" (.__uniq").replace(ANONYMOUS, "\u0000")
        s = s.take(parametersAt(s))
        while (true) {
            val t = s.replace(TEMPLATE, "")
            if (t == s) break
            s = t
        }
        return s.trim().substringAfterLast(' ').replace("\u0000", ANONYMOUS)
    }

    private const val ANONYMOUS = "(anonymous namespace)"
    private val TEMPLATE = Regex("<[^<>]*>")

    /** Where a function's parameters begin: the first bracket outside a template that is not operator()'s own. */
    private fun parametersAt(s: String): Int {
        var depth = 0
        var i = 0
        while (i < s.length) {
            when (s[i]) {
                '<' -> depth++
                '>' -> if (depth > 0) depth--
                '(' -> if (depth == 0) {
                    if (s.startsWith("()", i) && s.substring(0, i).endsWith("operator")) i++ else return i
                }
            }
            i++
        }
        return s.length
    }

    /** debuggerd's own line for the signal: "signal 11 (SIGSEGV), code 1 (SEGV_MAPERR), fault addr 0x0000000000000000". */
    internal fun signalLine(s: Tombstone.Signal, pointerBytes: Int): String {
        val sender = if (s.senderPid != null) " from pid ${s.senderPid}, uid ${s.senderUid}" else ""
        val fault = s.faultAddress?.let { "0x" + hex(it, pointerBytes) } ?: "--------"
        return "signal ${s.number} (${s.name}), code ${s.code} (${s.codeName}$sender), fault addr $fault"
    }

    /** The process, how long it ran, how much in front it was and how much memory it held. Null when nothing is known. */
    internal fun processLine(exit: Exit, tombstone: Tombstone?): String? {
        val parts = listOfNotNull(
            exit.processName?.takeIf { it.isNotBlank() }?.let(::oneLine),
            tombstone?.uptimeSeconds?.let { "up $it s" },
            importance(exit.importance),
            exit.rssKb.takeIf { it > 0 }?.let { "${(it + 512) / 1024} MB in use" },
        )
        return if (parts.isEmpty()) null else "Process: " + parts.joinToString(", ")
    }

    /** ActivityManager.RunningAppProcessInfo's importance in words. */
    internal fun importance(importance: Int): String? = when (importance) {
        0 -> null
        100 -> "in front"
        125 -> "a foreground service"
        200 -> "visible"
        230 -> "perceptible"
        300 -> "a service"
        325 -> "in front, screen off"
        350 -> "heavy"
        400 -> "cached"
        1000 -> "gone"
        else -> "importance $importance"
    }

    /** The signals a crash ends with, for Android 11's record, which has the number alone. */
    internal fun signalName(number: Int): String? = when (number) {
        4 -> "SIGILL"
        5 -> "SIGTRAP"
        6 -> "SIGABRT"
        7 -> "SIGBUS"
        8 -> "SIGFPE"
        11 -> "SIGSEGV"
        16 -> "SIGSTKFLT"
        31 -> "SIGSYS"
        else -> null
    }

    /**
     * The crashing thread's frames as debuggerd writes them, trimmed: the first [FIRST_FRAMES] as they are, then those
     * outside libart.so (whose frames between two Java ones are the interpreter's own steps), [MOST_FRAMES] at most. Each
     * keeps its number, so a gap shows where frames were left out.
     */
    internal fun frameLines(t: Tombstone): List<String> {
        val kept = t.frames.withIndex().filter { (i, f) -> i < FIRST_FRAMES || library(f.file) != "libart.so" }.take(MOST_FRAMES)
        val total = maxOf(t.frameCount, t.frames.size)
        val head = when {
            total == 0 -> return listOf("No frames.")
            kept.size == total -> "backtrace, $total frames:"
            else -> "backtrace, $total frames, ${kept.size} shown: the first $FIRST_FRAMES, then those outside libart.so:"
        }
        return listOf(head) + kept.map { (i, f) -> frameLine(i, f, t.pointerBytes) }
    }

    /**
     * A frame as debuggerd writes it, "#00 pc 000000000004f3a8  libc.so (abort+164)", its file without the install
     * folder's random names, and a BuildId only for the app's own libraries (what the build's unstripped copies are
     * matched by). Scrubbed as the log is.
     */
    internal fun frameLine(index: Int, f: Tombstone.Frame, pointerBytes: Int): String {
        val function = f.function?.let { name ->
            val cut = if (name.length > MOST_FUNCTION) name.take(MOST_FUNCTION - 1) + "…" else name
            " ($cut+${f.functionOffset})"
        }.orEmpty()
        val buildId = f.buildId?.takeIf { appLibrary(f.file) }?.let { " (BuildId: $it)" }.orEmpty()
        val line = ProblemLog.scrub("  #%02d pc %s  %s%s%s".format(Locale.ROOT, index, hex(f.relPc, pointerBytes), shortFile(f.file), function, buildId))
        return if (line.length > MOST_LINE) line.take(MOST_LINE - 1) + "…" else line
    }

    /** The folder an app is installed in: "/data/app/~~(random)==/(package)-(random)==/", on adopted storage too. */
    private val INSTALL_DIR = Regex("""(?:/data|/mnt/expand/[^/\s]+)/app/(?:~~[^/\s]+/)?[^/\s]+/""")

    /** The same folder's name as an anonymous mapping cut short names it: "...intertune.debug-(random)==/base.apk". */
    private val INSTALL_NAME = Regex("""[A-Za-z]\w*(?:\.[A-Za-z]\w*)*-[A-Za-z0-9_-]{22}==/""")

    /** The app's data folder, any user's. */
    private val DATA_DIR = Regex("""/data/(?:user(?:_de)?/\d+|data)/[\w.]+/""")

    /** [file] without the install folder's random names, and the data folder's user and package. */
    internal fun shortFile(file: String): String =
        file.replace(INSTALL_DIR, "").replace(INSTALL_NAME, "").replace(DATA_DIR, "…/")

    /** Whether [file] is one of the app's own native libraries, in its install folder. */
    internal fun appLibrary(file: String): Boolean = INSTALL_DIR.containsMatchIn(file) && library(file).endsWith(".so")

    private fun hex(value: Long, bytes: Int): String = java.lang.Long.toHexString(value).padStart(bytes * 2, '0')

    private fun oneLine(s: String): String = s.replace(Regex("""\s+"""), " ").trim().take(200)

    /** An abort message or a cause, scrubbed as the log is, its first lines and [MOST_TEXT] characters, no empty line. */
    private fun text(s: String): String {
        val lines = ProblemLog.scrub(s).lines().map { it.trimEnd() }.filter { it.isNotBlank() }.take(MOST_TEXT_LINES)
        val joined = lines.joinToString("\n  ")
        return if (joined.length > MOST_TEXT) joined.take(MOST_TEXT - 1) + "…" else joined
    }

    private val keptNow = MutableStateFlow(0)

    /** How many native crashes this process has kept for the crash page, which reads CrashLog's file again when it moves. */
    val kept: StateFlow<Int> = keptNow.asStateFlow()

    /** This process's build in its line of Android's record ([summary]): a crash of it is reported as this version's. */
    fun markRun(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        runCatching { context.getSystemService(ActivityManager::class.java)?.setProcessStateSummary(summary(ProblemLog.build())) }
            .onFailure { Log.w(TAG, "No line in Android's record for this run", it) }
    }

    /**
     * Reads Android's record of how the app's processes ended, and keeps the newest native crash not seen yet ([pick])
     * in CrashLog's file, its time as the newest seen. Blocking, for a background thread; never throws. Nothing before
     * Android 11, which keeps no such record.
     */
    @Synchronized
    fun check(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        runCatching { checkNow(context.applicationContext) }.onFailure { Log.w(TAG, "Android's record of the last runs was not read", it) }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun checkNow(context: Context) {
        val manager = context.getSystemService(ActivityManager::class.java) ?: return
        val records = manager.getHistoricalProcessExitReasons(context.packageName, 0, 0)
        val seenFile = File(context.noBackupFilesDir, SEEN_FILE)
        val seen = runCatching { seenFile.readText().trim().toLong() }.getOrNull()
        val exits = records.map(::exitOf)
        val pick = pick(exits, seen, System.currentTimeMillis())
        pick.offer?.let { offer ->
            val record = records[exits.indexOf(offer)]
            // From Android 12 the tombstone, in protobuf; Android 11 has none, and an old one may be gone.
            val tombstone = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching { record.traceInputStream?.use(Tombstone::read) }.getOrNull()
            } else null
            val text = report(
                offer, tombstone, ProblemLog.build(), installedAt(context),
                device = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}",
                installedFrom = context.installedFrom(),
                abis = Build.SUPPORTED_ABIS.joinToString(),
                sdk = Build.VERSION.SDK_INT,
            )
            // Written before the time is: a death in between offers it again, never loses it.
            if (CrashLog.keepNative(context, text, offer.timestamp)) {
                Log.i(TAG, "A native crash of ${Date(offer.timestamp)} kept for the crash page")
                keptNow.value++
            }
        }
        if (pick.seenUpTo != seen) runCatching { seenFile.writeText(pick.seenUpTo.toString()) }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun exitOf(info: ApplicationExitInfo) = Exit(
        timestamp = info.timestamp,
        reason = info.reason,
        pid = info.pid,
        status = info.status,
        importance = info.importance,
        rssKb = info.rss,
        processName = info.processName,
        summary = info.processStateSummary,
    )

    /** When the version that runs was installed: a crash after it is this version's, when its process left no line. */
    private fun installedAt(context: Context): Long = runCatching {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
    }.getOrDefault(0L)
}
