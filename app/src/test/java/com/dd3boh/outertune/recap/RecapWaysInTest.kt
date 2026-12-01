/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recap

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Where the Recap can be opened again after its pop-up: Settings and, in its season, Home
 * (RecapCalendar), and the Stats page, asked for in #general on 22 Nov 2026.
 */
class RecapWaysInTest {
    private val sources = File("src/main/java/com/dd3boh/outertune")

    @Test
    fun `the Stats page opens the Recap until the end of February, and Settings until then or two days after it was opened`() {
        // Asked for on 1 Dec 2026: both stayed until the next year's Recap.
        val stats = File(sources, "ui/screens/StatsScreen.kt").readText()
        assertTrue("val recapYear = rememberRecapInStats()" in stats)
        for (page in listOf("ui/screens/settings/SettingsScreen.kt", "ui/screens/settings/SettingsTwoPane.kt")) {
            assertTrue(page, "val recapYear = rememberRecapInSettings()" in File(sources, page).readText())
        }
        // Settings' is only ever there while the Stats page's is.
        val entry = File(sources, "ui/screens/recap/RecapEntry.kt").readText()
        val inSettings = entry.substringAfter("fun rememberRecapInSettings(): Int? {").substringBefore("\n}\n")
        assertTrue("val year = rememberRecapInStats()" in inSettings)
        assertTrue("RecapCalendar.inSettings(today, it," in inSettings)
        assertTrue("RecapCalendar.inStats(today," in entry.substringAfter("fun rememberRecapInStats(): Int? {").substringBefore("\n}\n"))
        // The day is written down as the story is opened ("Open Recap"), not as the pop-up comes up.
        val model = File(sources, "viewmodels/RecapViewModel.kt").readText()
        val opened = model.substringAfter("fun opened(year: Int) {").substringBefore("\n    }\n")
        assertTrue("RecapCalendar.openedOn(LocalDate.now(), year, known)?.let { day -> it[RecapOpenedOnKey] = day.toEpochDay() }" in opened)
        assertTrue("RecapOpenedOnKey] =" !in model.replace(opened, "") && "RecapOpenedOnKey] =" !in entry)
        // With the way to the notes written at the end of a Recap beside it (his ask of 22 Nov 2026).
        assertTrue("RecapBanner(year, Modifier.animateItem().padding(horizontal = 12.dp, vertical = 8.dp), onNotes = { notesOpen = true })" in stats)
        // First on the page, above the periods' chips.
        assertTrue(stats.indexOf("item(key = \"recap_banner\")") in 0 until stats.indexOf("ChipsRow("))
    }

    @Test
    fun `once watched as far as its year card, Home's banner goes, and Settings' and the Stats page's stay`() {
        // His ask of 22 Nov 2026.
        val story = File(sources, "ui/screens/recap/RecapScreen.kt").readText()
        assertTrue("if (slide.kind == SlideKind.CARD || slide.kind == SlideKind.THANKS) viewModel.watched(recap.year)" in story)
        val entry = File(sources, "ui/screens/recap/RecapEntry.kt").readText()
        val home = entry.substringAfter("fun rememberRecapOnHome(): Int? {").substringBefore("\n}\n")
        assertTrue("year.takeIf { inSeason && watched < (year ?: 0) }" in home)
        val shown = entry.substringAfter("fun rememberRecapOnShow(): Int? {").substringBefore("\n}\n")
        assertTrue("RecapWatchedKey" !in shown)
        val model = File(sources, "viewmodels/RecapViewModel.kt").readText()
        assertTrue("if ((it[RecapWatchedKey] ?: 0) < year) it[RecapWatchedKey] = year" in model)
        // Settings and the Stats page go by dates of their own.
        for (page in listOf("ui/screens/settings/SettingsScreen.kt", "ui/screens/StatsScreen.kt")) {
            assertTrue(page, "rememberRecapOnHome" !in File(sources, page).readText())
        }
    }
}
