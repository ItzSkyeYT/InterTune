/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Send to InterTune (his idea, mock and plan of 27 Oct 2026): what the app sends intertune.app and
 * how it reads the answer. The site's side has its own tests (tools/site/report.test.mjs).
 */
class ReportRelayTest {
    private val url = "https://github.com/ItzSkyeYT/InterTune/issues/58"

    private fun sent(body: String) = Json.parseToJsonElement(body).jsonObject

    @Test
    fun `the report goes as the page showed it, the way to reach them beside it and never inside`() {
        val report = "10-27 19:48:40 E/Search: could not load (HTTP 400)\n"
        val json = sent(ReportRelay.body("0.12.6 (98) core release", "Pixel 5, Android 14", report, "Search: could not load", " pale#1234 "))
        assertEquals(report, json["report"]!!.jsonPrimitive.content)
        assertEquals("pale#1234", json["contact"]!!.jsonPrimitive.content)
        assertEquals("0.12.6 (98) core release", json["build"]!!.jsonPrimitive.content)
        assertFalse(json["report"]!!.jsonPrimitive.content.contains("pale"))
    }

    @Test
    fun `nothing typed, nothing sent for it`() {
        val json = sent(ReportRelay.body("0.12.6 (98)", "Pixel 5", "a log line long enough", null, "   "))
        assertFalse("contact" in json)
        assertFalse("title" in json)
    }

    @Test
    fun `what the person wrote goes with the report, trimmed and cut to what the site takes`() {
        val json = sent(ReportRelay.body("0.12.6 (98)", "Pixel 5", "log", null, null, "  It stopped after a skip.  "))
        assertEquals("It stopped after a skip.", json["what"]!!.jsonPrimitive.content)
        assertEquals(2000, sent(ReportRelay.body("0.12.6 (98)", "Pixel 5", "log", null, null, "w".repeat(3000)))["what"]!!.jsonPrimitive.content.length)
        assertFalse("what" in sent(ReportRelay.body("0.12.6 (98)", "Pixel 5", "log", null, null, "   ")))
        assertFalse("what" in sent(ReportRelay.body("0.12.6 (98)", "Pixel 5", "log", null, null)))
    }

    @Test
    fun `a long title or contact is cut to what the site takes`() {
        val json = sent(ReportRelay.body("0.12.6 (98)", "Pixel 5", "log", "t".repeat(300), "c".repeat(300)))
        assertEquals(120, json["title"]!!.jsonPrimitive.content.length)
        assertEquals(200, json["contact"]!!.jsonPrimitive.content.length)
    }

    @Test
    fun `the site's answers`() {
        assertEquals(ReportRelay.Outcome.Sent(58, url), ReportRelay.outcome(201, """{"number":58,"url":"$url"}"""))
        assertEquals(ReportRelay.Outcome.Sent(0, url), ReportRelay.outcome(201, """{"number":0,"url":"$url","dry":true}"""))
        assertEquals(ReportRelay.Outcome.Held, ReportRelay.outcome(202, """{"held":true}"""))
        assertEquals(ReportRelay.Outcome.Failed("too many"), ReportRelay.outcome(429, """{"error":"too many"}"""))
        assertEquals(ReportRelay.Outcome.Failed("github"), ReportRelay.outcome(502, """{"error":"github"}"""))
        assertEquals(ReportRelay.Outcome.Failed("HTTP 500"), ReportRelay.outcome(500, "<html>"))
        assertEquals(ReportRelay.Outcome.Failed("unreadable answer"), ReportRelay.outcome(201, "{}"))
    }

    @Test
    fun `a crash the site knows, fixed in a version that is out, asks for the update instead`() {
        val known = """{"held":true,"known":{"issue":414,"fixedIn":"0.13.6"}}"""
        assertEquals(ReportRelay.Outcome.Known(414, "0.13.6"), ReportRelay.outcome(202, known, running = "0.13.5"))
        assertEquals(ReportRelay.Outcome.Known(414, "0.13.6"), ReportRelay.outcome(202, known, running = "0.12.9"))
        // A preview or debug name counts by its numbers.
        assertEquals(ReportRelay.Outcome.Known(414, "0.13.6"), ReportRelay.outcome(202, known, running = "0.13.5-preview.20261211.1300"))
        // A name with no numbers: the site's word stands.
        assertEquals(ReportRelay.Outcome.Known(414, "0.13.6"), ReportRelay.outcome(202, known, running = "dev"))
        // This version already has the fix: "0.13.6 is out, it may fix this" would be wrong here, so only held.
        assertEquals(ReportRelay.Outcome.Held, ReportRelay.outcome(202, known, running = "0.13.6"))
        assertEquals(ReportRelay.Outcome.Held, ReportRelay.outcome(202, known, running = "0.14"))
        assertEquals(ReportRelay.Outcome.Held, ReportRelay.outcome(202, known, running = "0.13.6.1"))
    }

    @Test
    fun `a known answer said badly is only held`() {
        for (known in listOf(
            """{"issue":0,"fixedIn":"0.13.6"}""",
            """{"fixedIn":"0.13.6"}""",
            """{"issue":414}""",
            """{"issue":414,"fixedIn":"soon"}""",
            """{"issue":414,"fixedIn":"0.13.6 or later"}""",
            """{"issue":"414","fixedIn":"0.13.6"}""",
            "\"0.13.6\"",
            "null",
        )) {
            assertEquals(known, ReportRelay.Outcome.Held, ReportRelay.outcome(202, """{"held":true,"known":$known}""", running = "0.13.5"))
        }
        // Not held at all: no word on a known crash makes it one.
        assertEquals(
            ReportRelay.Outcome.Failed("HTTP 202"),
            ReportRelay.outcome(202, """{"known":{"issue":414,"fixedIn":"0.13.6"}}""", running = "0.13.5"),
        )
    }

    @Test
    fun `versions compare by their numbers`() {
        assertEquals(true, ReportRelay.older("0.12.9", "0.12.10"))
        assertEquals(true, ReportRelay.older("0.12.10", "0.13"))
        assertEquals(true, ReportRelay.older("0.13", "0.13.1"))
        assertEquals(true, ReportRelay.older("0.13.5", "0.13.6"))
        assertEquals(false, ReportRelay.older("0.13.6", "0.13.6"))
        assertEquals(false, ReportRelay.older("0.13.6", "0.13.6.0"))
        assertEquals(false, ReportRelay.older("0.14", "0.13.6"))
        assertEquals(false, ReportRelay.older("1.0", "0.99.99"))
        assertNull(ReportRelay.older("dev", "0.13.6"))
        assertNull(ReportRelay.older("0.13.5", "soon"))
    }

    @Test
    fun `the issue's title is the fault's own words, without its time`() {
        val lines = listOf(
            ProblemLog.Line("19:48:35.108", 'I', "MusicService", "PLAYING: song id = OKCKR_pbHHk"),
            ProblemLog.Line("19:48:40.000", 'E', "Search ", "could not load (HTTP 400)"),
        )
        assertEquals("Search: could not load (HTTP 400)", ReportRelay.title(ProblemLog.Excerpt(lines, 1)))
        assertNull(ReportRelay.title(ProblemLog.Excerpt(lines, null)))
        assertNull(ReportRelay.title(null))
    }

    /** The title a fault of [tag] saying [message] gives its issue. */
    private fun titled(message: String, tag: String = "ExoPlayerImplInternal") =
        ReportRelay.title(ProblemLog.Excerpt(listOf(ProblemLog.Line("19:48:40.000", 'E', tag, message)), 0))!!

    @Test
    fun `the title says no more than the report's own lines do`() {
        val folder = "content://com.android.externalstorage.documents/tree/"
        val said = mapOf(
            "failed to connect to music.youtube.com/203.0.113.57 (port 443) from /192.0.2.44 (port 51234)" to
                "failed to connect to music.youtube.com/IPv4 from /IPv4",
            "Failed to connect to music.youtube.com/[2001:db8::57]:443" to "Failed to connect to music.youtube.com/IPv6",
            "Unable to resolve host \"rr4---sn-2oaig5-5n.googlevideo.com\"" to "Unable to resolve host \"a stream host\"",
            "/storage/emulated/0/Music/Jane Doe/song.mp3: open failed: ENOENT" to "…/song.mp3: open failed: ENOENT",
            "Could not save into ${folder}primary%3AJane%20Doe" to "Could not save into $folder…",
            "Header value 'SID=one; SAPISID=two' contains illegal character" to "Header value '…' contains illegal character",
            "cookie: SID=one; SAPISID=two" to "cookie: SID=…; SAPISID=…",
            "Authorization: SAPISIDHASH 1791931449_0123456789abcdef" to "Authorization: SAPISIDHASH …",
            "https://ws.audioscrobbler.com/2.0/?sk=0123456789abcdef&format=json" to "https://ws.audioscrobbler.com/2.0/?sk=…&format=json",
            "no answer for jane.doe@example.com" to "no answer for an email address",
            "Living room (Jane) hung up" to "a receiver hung up",
        )
        try {
            ProblemLog.leaveOut(listOf("Living room (Jane)"))
            for ((message, clean) in said) assertEquals("ExoPlayerImplInternal: $clean", titled(message))
            // Who wrote the line is cleaned with it, and is no more in the title than in the report.
            assertEquals("a receiver: hung up", titled("hung up", tag = "Living room (Jane)"))
            for (message in said.keys) {
                val excerpt = ProblemLog.Excerpt(listOf(ProblemLog.Line("19:48:40.000", 'E', "ExoPlayerImplInternal", message)), 0)
                val report = ProblemLog.report(excerpt, build = "b", device = "d", installedFrom = "F-Droid")
                assertTrue(report, ReportRelay.title(excerpt)!! in report)
            }
        } finally {
            ProblemLog.leaveOut(emptyList())
        }
    }

    @Test
    fun `a long title is cut once it is clean, never through an address`() {
        // The address would lie across the cut: its first half is not one any more.
        val message = "w".repeat(120 - "Tag: ".length - 8) + " 192.0.2.44 and more"
        val title = titled(message, tag = "Tag")
        assertEquals("Tag: " + "w".repeat(107) + " IPv4 an", title)
        assertEquals(120, title.length)
    }

    @Test
    fun `the page shows the title above the report, the one that is sent`() {
        val page = File("src/main/java/com/dd3boh/outertune/ui/component/ProblemReportDialog.kt").readText()
        val shown = page.indexOf("if (relay && !withGitHub && title != null) Text(title, ")
        assertTrue("shown at $shown", shown in 0 until page.indexOf("text = text,"))
        assertTrue("title = title ?: words.what.lineSequence().firstOrNull()?.trim()," in page.substringAfter("ReportRelay.send("))
    }

    @Test
    fun `only InterTune's own builds send, and only with the flag`() {
        val relay = File("src/main/java/com/dd3boh/outertune/utils/ReportRelay.kt").readText()
        assertTrue(relay.contains("if (!BuiltInKeys.official) return@withContext Outcome.Failed("))
        val dialog = File("src/main/java/com/dd3boh/outertune/ui/component/ProblemReportDialog.kt").readText()
        assertTrue(dialog.contains("val relay = Unreleased.REPORT_RELAY && BuiltInKeys.official"))
        // Without the flag the page is as it was: the form, Copy and Close.
        assertTrue(dialog.contains("if (!relay) TextButton(onClick = onDismiss) { Text(stringResource(R.string.problem_report_close)) }"))
        // The crash page sends the same way, under the same guard, and keeps its own buttons without it.
        val crash = File("src/main/java/com/dd3boh/outertune/ui/component/CrashReportDialog.kt").readText()
        assertTrue(crash.contains("val relay = Unreleased.REPORT_RELAY && BuiltInKeys.official"))
        assertTrue(crash.contains("if (!relay) TextButton(onClick = forget) { Text(stringResource(R.string.crash_report_dismiss)) }"))
        assertTrue(crash.contains("else if (BuiltInKeys.official) TextButton(onClick = openGitHub)"))
    }

    @Test
    fun `its words are there in English and in French`() {
        val names = listOf(
            "problem_report_send", "problem_report_contact", "problem_report_contact_hint", "problem_report_contact_note",
            "problem_report_sent", "problem_report_sent_body", "problem_report_open_issue", "problem_report_copy_link",
            "problem_report_held", "problem_report_send_failed", "problem_report_what", "problem_report_failed_build",
            "problem_report_failed_network", "problem_report_failed_busy", "problem_report_failed_long", "problem_report_failed_site",
        )
        for (folder in listOf("values", "values-fr")) {
            val texts = File("src/main/res/$folder/strings-ot.xml").readText()
            for (name in names) assertTrue("$folder: $name", texts.contains("name=\"$name\""))
        }
    }

    @Test
    fun `a failed send says why, each reason with its own words`() {
        assertEquals(ReportRelay.Reason.BUILD, ReportRelay.reason("build"))
        assertEquals(ReportRelay.Reason.BUSY, ReportRelay.reason("too many"))
        assertEquals(ReportRelay.Reason.TOO_LONG, ReportRelay.reason("too long"))
        assertEquals(ReportRelay.Reason.SITE, ReportRelay.reason("github"))
        assertEquals(ReportRelay.Reason.SITE, ReportRelay.reason("HTTP 500"))
        assertEquals(ReportRelay.Reason.NETWORK, ReportRelay.reason("UnknownHostException"))
        assertEquals(ReportRelay.Reason.NETWORK, ReportRelay.reason("SocketTimeoutException"))
        assertEquals(ReportRelay.Reason.OTHER, ReportRelay.reason("unreadable answer"))
    }

    @Test
    fun `a failure is shown at the top of both dialogs and not under the contact box`() {
        val files = listOf("ProblemReportDialog.kt", "CrashReportDialog.kt").map { File("src/main/java/com/dd3boh/outertune/ui/component/$it").readText() }
        for (src in files) {
            assertTrue(src.contains("SendFailedNote(it)"))
            assertTrue(src.contains("scroll.animateScrollTo(0)"))
        }
        assertFalse(files[0].contains("isError = failed"))
    }
}
