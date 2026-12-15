/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.component

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Update first (Unreleased.UPDATE_FIRST) is the debug app's alone, read where the two report pages and Home draw it,
 * its words in English only and held from translators, and only Report a problem asks intertune.app.
 */
class UpdateFirstWiringTest {
    private val sources = File("src/main/java/com/dd3boh/outertune")

    private fun code(text: String) = text
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.substringBefore("//") }

    private fun read(path: String) = code(File(sources, path).readText())

    @Test
    fun `the flag is the debug app's alone, and read on the two report pages and Home`() {
        assertTrue(
            Regex("""^\s*val UPDATE_FIRST = BuildConfig\.DEV_BUILD && BuildConfig\.BUILD_TYPE == "debug"\s*$""", RegexOption.MULTILINE)
                .containsMatchIn(read("constants/Unreleased.kt")),
        )
        val readers = sources.walkTopDown()
            .filter { it.extension == "kt" && it.name != "Unreleased.kt" && "Unreleased.UPDATE_FIRST" in code(it.readText()) }
            .map { it.name }.toSet()
        assertEquals(setOf("ProblemReportDialog.kt", "CrashReportDialog.kt", "HomeScreen.kt", "WaitingReportCard.kt"), readers)
    }

    @Test
    fun `only Report a problem asks intertune_app for the newest version, and the crash page reads what is stored`() {
        val askers = sources.walkTopDown()
            .filter { it.extension == "kt" && ".newestForReport()" in code(it.readText()) }
            .map { it.name }.toSet()
        assertEquals(setOf("ProblemReportDialog.kt"), askers)
        assertFalse(".newestForReport()" in read("ui/component/CrashReportDialog.kt"))
    }

    @Test
    fun `Update keeps the report first, on both pages, and Send anyway stays under the card`() {
        for (page in listOf("ui/component/ProblemReportDialog.kt", "ui/component/CrashReportDialog.kt")) {
            val text = read(page)
            val save = text.indexOf("WaitingReports.save(")
            assertTrue("$page keeps no report on Update", save >= 0)
            assertTrue("$page goes to the update before keeping the report", text.indexOf("openUpdate(context, fromFdroid)", save) > save)
            assertTrue("$page has no Send anyway", "R.string.update_first_send_anyway" in text)
        }
    }

    @Test
    fun `Android's refusals are noted on the kept report, whether blocked or failed`() {
        val installer = read("utils/UpdateInstaller.kt")
        assertTrue(installer.substringAfter("private fun blocked()").substringBefore("\n    }").contains("WaitingReports.noteRefused(context, UpdateFirst.Refusal.BLOCKED"))
        assertTrue(installer.contains("WaitingReports.noteRefused(context, UpdateFirst.refusalOf(status, msg), msg, BuildConfig.VERSION_CODE)"))
    }

    @Test
    fun `its words are English only, held from translators, two sentences at most`() {
        val res = File("src/main/res")
        val english = File(res, "values/strings-ot.xml").readText()
        val ours = Regex("""<string name="(update_first_[a-z_]+)"([^>]*)>(.*?)</string>""").findAll(english).toList()
        assertTrue(ours.size >= 10)
        for (m in ours) {
            assertTrue("${m.groupValues[1]} goes to translators", "translatable=\"false\"" in m.groupValues[2])
            assertTrue("${m.groupValues[1]} is too long", m.groupValues[3].count { it == '.' || it == '?' } <= 2)
            assertFalse("${m.groupValues[1]} has an em dash", "—" in m.groupValues[3])
        }
        res.listFiles { f -> f.isDirectory && f.name.startsWith("values-") }!!.forEach { dir ->
            dir.listFiles()!!.forEach { assertFalse("${dir.name}/${it.name} has update_first", "update_first_" in it.readText()) }
        }
    }

    @Test
    fun `while Show me's bar asks, Home's card steps aside`() {
        val card = java.io.File("src/main/java/com/dd3boh/outertune/ui/component/WaitingReportCard.kt").readText()
        val body = card.substring(card.indexOf("fun WaitingReportCardIfAny("), card.indexOf("NoteCard(", card.indexOf("fun WaitingReportCardIfAny(")))
        org.junit.Assert.assertTrue("the card must not repeat the bar's Yes and No", "if (check is CheckAgain.Asking) return" in body)
    }
}
