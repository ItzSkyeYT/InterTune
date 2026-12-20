/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import com.dd3boh.outertune.utils.TombstoneFixture.ART
import com.dd3boh.outertune.utils.TombstoneFixture.DEX
import com.dd3boh.outertune.utils.TombstoneFixture.F
import com.dd3boh.outertune.utils.TombstoneFixture.FINGERPRINT
import com.dd3boh.outertune.utils.TombstoneFixture.tombstone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import java.util.TimeZone

/**
 * A native crash's report (NativeCrash.report): trimmed to what helps and small, its first line naming it, each crash
 * offered once, and kept the way CrashLog keeps a crash.
 */
class NativeCrashTest {
    private val zone = TimeZone.getTimeZone("Europe/Paris")
    private val at = 1_797_796_000_000L

    private fun exit(
        timestamp: Long = at,
        reason: Int = NativeCrash.CRASH_NATIVE,
        status: Int = 11,
        summary: String? = "it1 0.14 (108, core debug)",
    ) = NativeCrash.Exit(timestamp, reason, pid = 27642, status = status, importance = 100, rssKb = 312_000, processName = "dev.skye.intertune.debug", summary = summary?.toByteArray())

    private fun parsed(bytes: ByteArray = tombstone()) = Tombstone.read(ByteArrayInputStream(bytes))

    private fun report(exit: NativeCrash.Exit = exit(), tombstone: Tombstone? = parsed(), sdk: Int = 37, installedAt: Long = at - 60_000) =
        NativeCrash.report(
            exit, tombstone, runningBuild = "0.14 (108, core debug)", installedAt = installedAt,
            device = "Android 17 (API 37), Google sdk_gphone16k_x86_64", installedFrom = "a file, installed by hand",
            abis = "x86_64, arm64-v8a", sdk = sdk, zone = zone,
        )

    @Test
    fun `the report has CrashLog's header, then the crash, its signal, the process and the frames`() {
        val lines = report().lines()
        assertEquals(
            listOf(
                "InterTune 0.14 (108, core debug)",
                "Android 17 (API 37), Google sdk_gphone16k_x86_64",
                "Installed from: a file, installed by hand",
                "ABIs: x86_64, arm64-v8a",
                "Time: 2026-12-20 20:46:40 +0100",
                "Thread: DefaultDispatch",
                "Build fingerprint: $FINGERPRINT",
                "",
                "Native crash: SIGSEGV in libart.so (art::interpreter::ExecuteSwitchImplCpp)",
                "signal 11 (SIGSEGV), code 2 (SEGV_ACCERR), fault addr 0x000070ca16994700",
                "Process: dev.skye.intertune.debug, up 12 s, in front, 305 MB in use",
                "backtrace, 81 frames, 21 shown: the first 8, then those outside libart.so:",
                "  #00 pc 00000000002365d9  $ART (void art::interpreter::ExecuteSwitchImplCpp<false>(art::interpreter::SwitchImplContext*)+21705)",
                "  #01 pc 0000000000210c55  $ART (ExecuteSwitchImplAsm+5)",
                "  #02 pc 00000000001361f8  [anon:dalvik-classes22.dex extrac...base.apk] (com.dd3boh.outertune.utils.YTPlayerUtils.resolveOnce-p3iPjrY+0)",
            ),
            lines.take(15),
        )
        // After the first 8, only the frames outside libart.so, with their own numbers: the gaps show what was left out.
        val numbers = lines.mapNotNull { Regex("""^ {2}#(\d\d) pc """).find(it)?.groupValues?.get(1)?.toInt() }
        assertEquals((0..7).toList() + (8..80 step 6).toList(), numbers)
        assertTrue(lines.last(), lines.last().startsWith("  #80 pc 0000000000130050  [anon:dalvik-classes22.dex extrac...base.apk] (com.dd3boh.outertune.Step80.invokeSuspend+0)"))
    }

    @Test
    fun `nothing of the memory, the files, the log or the other threads is in it`() {
        val text = report()
        for (never in listOf(
            "SECRET", "Secret", "Someone", "/storage", "rax", "3b7f", "[stack]", "a backtrace note", "untrusted_app", "10242",
            "__epoll_pwait", "c0ffee", "main", "FC3XlpTRVqHuuTmNZoFVeA", "70ca50", "70ca16985670", "1d4000", "16384",
        )) assertFalse("$never is in the report", never in text)
    }

    @Test
    fun `it is small, and stays small for a deep stack of long names`() {
        assertTrue(report().length.toString(), report().length < 4500)
        val deep = (0 until 256).map { F(it * 16L, "/system/lib64/libdeep${it % 3}.so", "deep::Recursion<" + "T".repeat(400) + ">::go(int)", it.toLong(), "ab".repeat(20)) }
        val text = report(tombstone = parsed(tombstone(frames = deep)))
        assertTrue(text.length.toString(), text.length < 12_000)
        assertTrue(text.lines().all { it.length <= 300 })
        assertEquals(NativeCrash.MOST_FRAMES, text.lines().count { it.startsWith("  #") })
        assertTrue("backtrace, 256 frames, 32 shown: the first 8, then those outside libart.so:" in text.lines())
        // A system library's BuildId is left out: the fingerprint says which Android it is.
        assertFalse("BuildId" in text)
    }

    @Test
    fun `the app's own libraries keep their BuildId and lose the install folder's random names`() {
        val apk = "/data/app/~~X8hbPD9QrStUvWxYz012==/dev.skye.intertune.debug-FC3XlpTRVqHuuTmNZoFVeA==/base.apk!libtaglib.so"
        val lib = "/data/app/~~X8hbPD9QrStUvWxYz012==/dev.skye.intertune-FC3XlpTRVqHuuTmNZoFVeA==/lib/arm64/libtaglib.so"
        assertEquals("base.apk!libtaglib.so", NativeCrash.shortFile(apk))
        assertEquals("lib/arm64/libtaglib.so", NativeCrash.shortFile(lib))
        assertEquals(ART, NativeCrash.shortFile(ART))
        assertEquals("…/code_cache/x.so", NativeCrash.shortFile("/data/user/10/dev.skye.intertune/code_cache/x.so"))
        assertTrue(NativeCrash.appLibrary(apk) && NativeCrash.appLibrary(lib))
        assertFalse(NativeCrash.appLibrary(ART) || NativeCrash.appLibrary(DEX))
        val line = NativeCrash.frameLine(3, Tombstone.Frame(0x1a2b4, "TagLib::FileRef::tag() const", 12, apk, "0123abcd"), 8)
        assertEquals("  #03 pc 000000000001a2b4  base.apk!libtaglib.so (TagLib::FileRef::tag() const+12) (BuildId: 0123abcd)", line)
        // 32-bit Android: an address is 8 digits.
        assertEquals("  #00 pc 0001a2b4  libc.so (abort+4)", NativeCrash.frameLine(0, Tombstone.Frame(0x1a2b4, "abort", 4, "libc.so", null), 4))
    }

    @Test
    fun `its first line names the signal and where it struck`() {
        fun title(frames: List<F>, abort: String? = null, signal: ProtoWriter.() -> Unit = { with(TombstoneFixture) { segv() } }) =
            NativeCrash.title(parsed(tombstone(frames = frames, abort = abort, signal = signal)), 0)
        val abrt: ProtoWriter.() -> Unit = { varint(1, 6); string(2, "SIGABRT"); varint(3, -6); string(4, "SI_TKILL") }
        val libc = "/apex/com.android.runtime/lib64/bionic/libc.so"
        val taglib = "/data/app/~~a==/dev.skye.intertune-b==/base.apk!libtaglib.so"
        // An abort says why in its message.
        assertEquals(
            "Native crash: SIGABRT, JNI DETECTED ERROR IN APPLICATION: java_object == null",
            title(listOf(F(1, libc, "abort", 164)), "JNI DETECTED ERROR IN APPLICATION: java_object == null\n    in call to GetObjectClass", abrt),
        )
        // Without one, the first frame outside libc, whose abort it always is.
        assertEquals(
            "Native crash: SIGABRT in libtaglib.so (TagLib::FileRef::tag)",
            title(listOf(F(1, libc, "abort", 164), F(2, libc, "__fortify_fatal(char const*, ...)", 8), F(3, taglib, "TagLib::FileRef::tag() const", 12)), signal = abrt),
        )
        // Code that is not a library's: its Java method.
        assertEquals(
            "Native crash: SIGSEGV in GainAudioProcessor.queueInput",
            title(listOf(F(1, "/memfd:jit-cache (deleted)", "androidx.media3.common.audio.GainAudioProcessor.queueInput", 120))),
        )
        assertEquals("Native crash: SIGSEGV in libhwui.so", title(listOf(F(1, "/system/lib64/libhwui.so"))))
        // A long message is cut for the issue's title.
        assertTrue(title(listOf(F(1, libc, "abort", 1)), "x".repeat(500), abrt).length <= 120)
        // No tombstone (Android 11): the signal from the record's status, or none.
        assertEquals("Native crash: SIGSEGV", NativeCrash.title(null, 11))
        assertEquals("Native crash: unknown signal", NativeCrash.title(null, 0))
    }

    @Test
    fun `a C++ function is named without its return type, templates, parameters or clang's suffix`() {
        fun short(name: String) = NativeCrash.shortFunction(name)
        assertEquals("art::interpreter::ExecuteSwitchImplCpp", short("void art::interpreter::ExecuteSwitchImplCpp<false>(art::interpreter::SwitchImplContext*)"))
        assertEquals("art::interpreter::Execute", short("art::interpreter::Execute(art::Thread*, art::JValue, bool) (.__uniq.112435418011751916792819755956732575238)"))
        assertEquals("std::__1::basic_string::append", short("std::__1::basic_string<char, std::__1::char_traits<char>, std::__1::allocator<char> >::append(char const*)"))
        assertEquals("(anonymous namespace)::Renderer::draw", short("(anonymous namespace)::Renderer::draw(int)"))
        assertEquals("\$_0::operator()", short("\$_0::operator()() const"))
        assertEquals("abort", short("abort"))
    }

    @Test
    fun `the abort message and the cause are cleaned as the log is, and kept short`() {
        val text = report(tombstone = parsed(tombstone(
            abort = "connect to 203.0.113.57 failed for /storage/emulated/0/Music/Mine/song.mp3\n\n\n" + "y".repeat(900),
            cause = "null pointer dereference",
            signal = { varint(1, 6); string(2, "SIGABRT"); varint(3, -6); string(4, "SI_TKILL"); varint(5, 1); varint(6, 10242); varint(7, 27642) },
        )))
        assertTrue("signal 6 (SIGABRT), code -6 (SI_TKILL from pid 27642, uid 10242), fault addr --------" in text.lines())
        assertTrue("Cause: null pointer dereference" in text.lines())
        val abort = text.lines().first { it.startsWith("Abort message: ") }
        assertTrue(abort, abort.startsWith("Abort message: 'connect to IPv4 failed for …/song.mp3"))
        assertFalse("203.0.113.57" in text || "Mine" in text)
        // No empty line inside the crash's block: the report's blocks are told apart by them.
        assertEquals(1, Regex("\n\n").findAll(text).count())
        assertTrue(text.length < 6000)
    }

    @Test
    fun `Android 11 has no tombstone, and the report says what it has`() {
        val text = report(tombstone = null, sdk = 30)
        val crash = text.substringAfter("\n\n").lines()
        assertEquals(
            listOf(
                "Native crash: SIGSEGV",
                "signal 11 (SIGSEGV)",
                "Process: dev.skye.intertune.debug, in front, 305 MB in use",
                "Android 11 keeps no tombstone of a native crash, only that it happened.",
            ),
            crash,
        )
        assertTrue("Android no longer had its tombstone, only that it happened." in report(tombstone = null, sdk = 33))
    }

    @Test
    fun `the version is the one that crashed`() {
        // Its process said so.
        assertEquals("InterTune 0.13.9 (107, core debug)", report(exit(summary = "it1 0.13.9 (107, core debug)")).lines().first())
        // It did not, and crashed after this version was installed: this one.
        val now = report(exit(summary = null)).lines()
        assertEquals("InterTune 0.14 (108, core debug)", now[0])
        assertFalse(now[1].startsWith("Crashed in"))
        // It did not, and crashed before: a version before this one.
        val before = report(exit(summary = null), installedAt = at + 1).lines()
        assertEquals(listOf("InterTune 0.14 (108, core debug)", "Crashed in: a version before this one, not recorded"), before.take(2))
    }

    @Test
    fun `the process's line holds its build in 128 bytes and is read back`() {
        assertEquals("0.14 (108, core debug)", NativeCrash.buildIn(NativeCrash.summary("0.14 (108, core debug)")))
        val long = NativeCrash.summary("0.14-preview.20261220.1700+" + "x".repeat(300) + " (108, core preview)")
        assertTrue(long.size <= 128)
        assertNull(NativeCrash.buildIn(null))
        assertNull(NativeCrash.buildIn("something another library wrote".toByteArray()))
        assertNull(NativeCrash.buildIn("it1 ".toByteArray()))
    }

    @Test
    fun `each native crash is offered once, by its time, and none from before the first start`() {
        val now = at + 3_600_000
        fun e(t: Long, reason: Int = NativeCrash.CRASH_NATIVE) = exit(timestamp = t, reason = reason)
        // The first start with it: nothing, and the time is now.
        val first = NativeCrash.pick(listOf(e(at)), null, now)
        assertNull(first.offer)
        assertEquals(now, first.seenUpTo)
        // A native crash after it is offered, and its time kept: asked again, nothing.
        val crash = e(now + 10)
        val second = NativeCrash.pick(listOf(crash, e(at)), first.seenUpTo, now + 20)
        assertEquals(crash, second.offer)
        assertEquals(now + 10, second.seenUpTo)
        val third = NativeCrash.pick(listOf(crash, e(at)), second.seenUpTo, now + 30)
        assertNull(third.offer)
        assertEquals(now + 10, third.seenUpTo)
        // Of two new ones, the newest; the older is never offered.
        val older = e(now + 40)
        val newer = e(now + 50)
        val fourth = NativeCrash.pick(listOf(newer, older, crash), third.seenUpTo, now + 60)
        assertEquals(newer, fourth.offer)
        assertNull(NativeCrash.pick(listOf(older), fourth.seenUpTo, now + 70).offer)
        // Other ends are not native crashes: a Java crash (CrashLog's), an ANR, the low-memory killer, a swipe.
        for (reason in listOf(4, 6, 3, 10)) assertNull(NativeCrash.pick(listOf(e(now + 100, reason)), fourth.seenUpTo, now + 200).offer)
    }

    @Test
    fun `the record's reason is Android's own`() {
        assertEquals(android.app.ApplicationExitInfo.REASON_CRASH_NATIVE, NativeCrash.CRASH_NATIVE)
    }

    @Test
    fun `it is kept as a crash is, unless a newer crash waits already`() {
        val dir = Files.createTempDirectory("native-crash").toFile()
        try {
            val file = File(dir, "last_crash.txt")
            assertTrue(CrashLog.keep(file, "native", at))
            assertEquals("native", file.readText())
            // A Java crash kept after the native one stays.
            file.writeText("java")
            file.setLastModified(at + 5_000)
            assertFalse(CrashLog.keep(file, "native again", at))
            assertEquals("java", file.readText())
            // An older one gives way, as a newer crash always does.
            assertTrue(CrashLog.keep(file, "newer native", at + 10_000))
            assertEquals("newer native", file.readText())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `the crash page knows it, and shows exactly what was built`() {
        val text = report()
        assertTrue(NativeCrash.isReport(text))
        assertEquals(text, CrashLog.withoutAddresses(text))
        assertFalse(NativeCrash.isReport("InterTune 0.14 (108, core debug)\nAndroid 17\n\njava.lang.IllegalStateException: boom\n\tat a.b(c.kt:1)"))
        assertFalse(NativeCrash.isReport(null))
        assertTrue(NativeCrash.isReport(report(tombstone = null, sdk = 30)))
    }

    @Test
    fun `update first knows the same crash again, whatever its addresses`() {
        val one = report()
        val again = report(tombstone = parsed(tombstone(frames = artCrashMoved())))
        val other = report(tombstone = parsed(tombstone(frames = listOf(F(1, "/system/lib64/libhwui.so", "android::uirenderer::RenderThread::threadLoop()", 4)))))
        assertEquals(UpdateFirst.signature(UpdateFirst.Kind.CRASH, one), UpdateFirst.signature(UpdateFirst.Kind.CRASH, again))
        assertFalse(UpdateFirst.signature(UpdateFirst.Kind.CRASH, one) == UpdateFirst.signature(UpdateFirst.Kind.CRASH, other))
    }

    /** The same crash in another run: every pc and offset moved. */
    private fun artCrashMoved() = TombstoneFixture.artCrash.map { F(it.relPc + 0x40, it.file, it.function, it.offset + 3, it.buildId) }
}
