/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Native crashes reportable (Unreleased.NATIVE_CRASHES) is the debug app's and his Preview's, read at the start off the main thread,
 * offered by the crash page with its own words and title, sends nothing by itself, and its words are held from translators.
 */
class NativeCrashWiringTest {
    private val sources = File("src/main/java/com/dd3boh/outertune")

    private fun code(text: String) = text
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.substringBefore("//") }

    private fun read(path: String) = code(File(sources, path).readText())

    @Test
    fun `the flag is the debug app's and his Preview's, read where the app starts`() {
        assertTrue(
            Regex("""^\s*val NATIVE_CRASHES = BuildConfig\.BUILD_TYPE == "debug" \|\| BuildConfig\.BUILD_TYPE == "preview"\s*$""", RegexOption.MULTILINE)
                .containsMatchIn(read("constants/Unreleased.kt")),
        )
        val readers = sources.walkTopDown()
            .filter { it.extension == "kt" && it.name != "Unreleased.kt" && "Unreleased.NATIVE_CRASHES" in code(it.readText()) }
            .map { it.name }.toSet()
        assertEquals(setOf("App.kt"), readers)
    }

    @Test
    fun `the start reads Android's record off the main thread, after CrashLog is in place`() {
        val app = read("App.kt")
        val install = app.indexOf("CrashLog.install(this)")
        val gate = app.indexOf("if (Unreleased.NATIVE_CRASHES) GlobalScope.launch(Dispatchers.IO) {")
        assertTrue(install >= 0 && gate > install)
        val block = app.substring(gate).substringBefore("\n        }")
        assertTrue(block, "NativeCrash.markRun(this@App)" in block && "NativeCrash.check(this@App)" in block)
        // Nowhere else: the record is read and the line set once a start.
        val callers = sources.walkTopDown()
            .filter { it.extension == "kt" && it.name != "NativeCrash.kt" && Regex("""NativeCrash\.(check|markRun)\(""").containsMatchIn(code(it.readText())) }
            .map { it.name }.toSet()
        assertEquals(setOf("App.kt"), callers)
    }

    @Test
    fun `the crash page looks again once one is kept, with its own words and title both ways`() {
        val page = read("ui/component/CrashReportDialog.kt")
        assertTrue("NativeCrash.kept.collectAsState()" in page)
        assertTrue("LaunchedEffect(nativeKept) { if (nativeKept > 0 && report == null) report = CrashLog.read(context) }" in page)
        assertTrue("if (native) R.string.native_crash_text else R.string.crash_report_text" in page)
        assertTrue("val issueTitle = if (native) cause else \"Crash: \$cause\"" in page)
        // The site and the GitHub form both get it: no title written another way is left.
        assertTrue(".appendQueryParameter(\"title\", issueTitle)" in page)
        assertTrue("title = issueTitle," in page)
        assertFalse("\"Crash: \$cause\"," in page)
    }

    @Test
    fun `nothing leaves the phone from the record's reading, and the time seen stays on this phone`() {
        for (file in listOf("utils/NativeCrash.kt", "utils/Tombstone.kt")) {
            val text = read(file)
            for (never in listOf("ReportRelay", "OkHttp", "Request.Builder", "URL(", "HttpURLConnection", "startActivity", "Intent(")) {
                assertFalse("$file has $never", never in text)
            }
        }
        val native = read("utils/NativeCrash.kt")
        assertTrue("File(context.noBackupFilesDir, SEEN_FILE)" in native)
        // The report is written before the time seen moves: a death in between offers it again.
        assertTrue(native.indexOf("CrashLog.keepNative(context, text, offer.timestamp)") < native.indexOf("seenFile.writeText(pick.seenUpTo.toString())"))
    }

    @Test
    fun `its words are held from translators, French beside them, three sentences at most and no em dash`() {
        val res = File("src/main/res")
        val pattern = Regex("""<string name="native_crash_text"([^>]*)>(.*?)</string>""")
        for (dir in listOf("values", "values-fr")) {
            val m = pattern.find(File(res, "$dir/strings-ot.xml").readText())
            assertTrue("$dir has no native_crash_text", m != null)
            assertTrue("$dir/native_crash_text goes to translators", "translatable=\"false\"" in m!!.groupValues[1])
            assertTrue("$dir/native_crash_text is too long", m.groupValues[2].count { it == '.' || it == '?' } <= 3)
            assertFalse("$dir/native_crash_text has an em dash", "—" in m.groupValues[2])
        }
        res.listFiles { f -> f.isDirectory && f.name.startsWith("values-") && f.name != "values-fr" }!!.forEach { dir ->
            dir.listFiles()!!.forEach { assertFalse("${dir.name}/${it.name} has native_crash_text", "native_crash_text" in it.readText()) }
        }
    }
}
