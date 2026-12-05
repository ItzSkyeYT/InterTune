/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens

import androidx.datastore.preferences.core.mutablePreferencesOf
import com.dd3boh.outertune.constants.SettingsCountEnabledKey
import com.dd3boh.outertune.constants.UsageCountEnabledKey
import com.dd3boh.outertune.ui.screens.SetupQuestion.COUNT
import com.dd3boh.outertune.ui.screens.SetupQuestion.LASTFM
import com.dd3boh.outertune.ui.screens.SetupQuestion.SETTINGS
import com.dd3boh.outertune.ui.screens.SetupQuestion.UPDATES
import com.dd3boh.outertune.ui.screens.SetupQuestion.WORD
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The weekly settings count's question in setup (Unreleased.SETTINGS_COUNT): right after "Count this
 * install?", off unless it is answered yes, never put by the catch-up screen, and with See what's sent
 * in its card. And the wiring around it: the switch, the page, the looks.
 */
class SettingsCountQuestionTest {

    private val page = SetupQuestions.from(mutablePreferencesOf(), lastFmAskable = true, settingsAskable = true)

    @Test
    fun `setup puts it right after the daily count's question, and only where it is asked for`() {
        assertEquals(listOf(UPDATES, WORD, COUNT, SETTINGS, LASTFM), page.asked)
        assertEquals(listOf(UPDATES, WORD, COUNT, LASTFM), SetupQuestions.from(mutablePreferencesOf(), lastFmAskable = true).asked)
        assertEquals(listOf(UPDATES, WORD, COUNT, SETTINGS), SetupQuestions.from(mutablePreferencesOf(), false, settingsAskable = true).asked)
    }

    @Test
    fun `a yes is on, and a no or no answer is off`() {
        var yes = page
        for (question in page.asked) yes = yes.answer(question, question == SETTINGS)
        assertEquals(true, yes.choices().settingsCount)
        var no = page
        for (question in page.asked) no = no.answer(question, question != SETTINGS)
        assertEquals(false, no.choices().settingsCount)
        // Passed over, the tick stores a no, as for the daily count.
        assertEquals(false, page.choices().settingsCount)
        // Not put, it stores nothing: never asked stays never asked, which is off.
        assertNull(SetupQuestions.from(mutablePreferencesOf(), lastFmAskable = true).choices().settingsCount)
    }

    @Test
    fun `the tick writes the answer only where the question was put`() {
        val written = mutablePreferencesOf()
        page.answer(SETTINGS, true).choices().store(written)
        assertEquals(true, written[SettingsCountEnabledKey])
        val none = mutablePreferencesOf()
        SetupQuestions.from(mutablePreferencesOf(), lastFmAskable = true).choices().store(none)
        assertNull(none[SettingsCountEnabledKey])
        assertEquals(false, none[UsageCountEnabledKey])
    }

    @Test
    fun `an answer given before is its row when setup is opened again, and kept across a rotation`() {
        val stored = mutablePreferencesOf(SettingsCountEnabledKey to true)
        val again = SetupQuestions.from(stored, lastFmAskable = true, settingsAskable = true)
        assertEquals(true, again.answers[SETTINGS])
        val turned = page.answer(UPDATES, true).answer(WORD, false).answer(COUNT, false)
        assertEquals(SETTINGS, turned.open)
        assertEquals(turned, SetupQuestions.ofSaved(turned.saved(), lastFmAskable = true, settingsAskable = true))
        // A page saved by a build that does not put it is not taken for one that does.
        assertNull(SetupQuestions.ofSaved(turned.saved(), lastFmAskable = true))
    }

    @Test
    fun `the catch-up screen never puts it, nor opens for it, nor changes it`() {
        val never = mutablePreferencesOf()
        assertFalse(SETTINGS in catchUpQuestions(never, lastFmAskable = true).asked)
        val stored = mutablePreferencesOf(SettingsCountEnabledKey to true)
        val catchUp = catchUpQuestions(stored, lastFmAskable = true)
        assertFalse(SETTINGS in catchUp.asked)
        var answered = catchUp
        for (question in catchUp.asked) answered = answered.answer(question, false)
        val written = mutablePreferencesOf(SettingsCountEnabledKey to true)
        catchUpChoices(answered, stored)!!.store(written)
        assertEquals(true, written[SettingsCountEnabledKey])
        // Owed or not is the other questions' business: catchUpOwed has no say for it.
        val owed = File("src/main/java/com/dd3boh/outertune/ui/screens/OptInCatchUp.kt").readText()
            .substringAfter("internal fun catchUpOwed(").substringBefore("\n\n")
        assertFalse("SettingsCount" in owed || "settings" in owed)
    }

    // ---- the wiring ----

    private val sources = File("src/main/java/com/dd3boh/outertune")
    private fun source(path: String) = File(sources, path).readText()

    /** The text without its comments, so a sentence that names something is not taken for a use of it. */
    private fun code(text: String) = text
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.substringBefore("//") }

    @Test
    fun `setup asks it in a build that has it, with See what's sent in its card, and a yes plans the week`() {
        val setup = source("ui/screens/ShortSetup.kt")
        assertTrue("SetupQuestions.from(stored, lastFmQuestionAskable(), settingsCountAskable())" in setup)
        assertTrue("SetupQuestions.ofSaved(saved, lastFmQuestionAskable(), settingsCountAskable())" in setup)
        assertTrue("onSeeWhatsSent = { if (live) navController.navigate(WHATS_SENT_ROUTE) }" in setup)
        assertTrue("answers.settingsCount?.let { SettingsCountSender.apply(context, on = it) }" in setup)
        val card = setup.substringAfter("private fun SetupQuestionCard(").substringBefore("\n}\n")
        assertTrue(card, "if (texts.whatsSent && onSeeWhatsSent != null) {" in card)
        // The catch-up screen opens nothing over itself: no See what's sent there.
        assertFalse("onSeeWhatsSent" in source("ui/screens/OptInCatchUp.kt"))
        assertTrue("fun settingsCountAskable(): Boolean = SettingsCountSender.inThisBuild" in source("utils/SettingsCountSender.kt"))
    }

    @Test
    fun `it is in every build from 0_13_5, and read where its doc comment says`() {
        // His "good" on its texts for 0.13.5 (5 Dec 2026): on for everyone, still off on each phone until it is turned on.
        assertTrue("val SETTINGS_COUNT = true" in source("constants/Unreleased.kt"))
        val readers = sources.walkTopDown()
            .filter { it.extension == "kt" && it.name != "Unreleased.kt" && "Unreleased.SETTINGS_COUNT" in code(it.readText()) }
            .map { it.relativeTo(sources).path }.toSet()
        assertEquals(
            setOf(
                "MainActivity.kt", "ui/navigation/AppNavGraph.kt", "ui/screens/settings/PrivacySettings.kt",
                "ui/screens/settings/SettingsTwoPane.kt", "ui/screens/settings/SettingsIndex.kt",
                "utils/ActiveCount.kt", "utils/SettingsCountSender.kt",
                // 0.13.5's card on the welcome back page, for whoever updates and so never sees setup's question.
                "ui/screens/walkthrough/Walkthrough.kt",
            ),
            readers,
        )
        assertTrue("val inThisBuild: Boolean get() = Unreleased.SETTINGS_COUNT && Polls.isConfigured" in source("utils/SettingsCountSender.kt"))
    }

    @Test
    fun `a report goes from its own look only, never as the app opens, and carries nothing but its text`() {
        val sender = source("utils/SettingsCountSender.kt")
        // One request, to its own address, its body the report's text and nothing else.
        assertEquals(1, Regex("""\.newCall\(""").findAll(sender).count())
        assertTrue("""url("${'$'}{Polls.COUNT_URL}/api/settings")""" in sender)
        assertTrue(".post(text.toRequestBody(JSON))" in sender)
        // Never the daily count's name, nor anything else of it but when it went.
        for (never in listOf("UsageCountIdKey", "UsageCountPeriodKey", "ActiveCount", "UUID", "ANDROID_ID", "installSource")) {
            assertFalse(never, never in code(sender))
        }
        // The switch is read again right before the request.
        val post = sender.substringAfter("private fun post(context: Context, text: String): SettingsCountPosted {").substringBefore("\n    }\n")
        assertTrue(
            post,
            post.trim().startsWith("// Read again here") &&
                "if (context.dataStore[SettingsCountEnabledKey] != true || !inThisBuild) return SettingsCountPosted.FAILED" in post,
        )
        // And once more before the next look is planned: off plans nothing.
        assertTrue("if (next == null || context.dataStore[SettingsCountEnabledKey] != true) WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)" in sender)
        // The app opening only puts the looks in step, and the daily count goes there: no report from MainActivity.
        val main = source("MainActivity.kt")
        assertTrue("if (Unreleased.SETTINGS_COUNT) SettingsCountSender.apply(this@MainActivity)" in main)
        assertFalse("SettingsCountSender.look" in main)
        assertFalse("SettingsCountSender.look" in source("utils/ActiveCount.kt"))
    }

    @Test
    fun `the page shows the text as it is, under Privacy and history beside the switch`() {
        val page = source("ui/screens/settings/WhatsSentScreen.kt")
        assertTrue("text = shown.text," in page)
        assertEquals(1, Regex("""shown\.text""").findAll(page).count())
        assertTrue("SettingsCountSender.shown(" in page)
        val sender = source("utils/SettingsCountSender.kt")
        assertTrue("SettingsCount.shown(prefs[SettingsCountSentTextKey], prefs[SettingsCountSentAtKey]) { reportNow(prefs) }" in sender)
        assertTrue("it[SettingsCountSentTextKey] = sent" in sender)
        val privacy = source("ui/screens/settings/PrivacySettings.kt")
        assertTrue("if (Unreleased.SETTINGS_COUNT) SettingsCountFrag(navController)" in privacy)
        assertTrue(privacy.indexOf("UsageCountFrag()") < privacy.indexOf("SettingsCountFrag(navController)"))
    }

    @Test
    fun `its texts are open to translators now that it ships, in English and French`() {
        val english = File("src/main/res/values/strings-ot.xml").readText()
        val french = File("src/main/res/values-fr/strings-ot.xml").readText()
        val names = Regex("""<string name="(settings_count_[a-z_]+)"""").findAll(english).map { it.groupValues[1] }.toSet()
        assertTrue(names.toString(), names.size >= 12)
        // Found in Settings' search by the daily count's own words, which translators have: no held words of its own.
        assertFalse("search_words_settings_count" in english)
        for (name in names) {
            assertTrue("$name is held from translators", "<string name=\"$name\">" in english)
            assertTrue("$name has no French", "<string name=\"$name\">" in french)
        }
        assertFalse("a text of the count is still held", Regex("""<string name="settings_count_[a-z_]+" translatable""").containsMatchIn(english + french))
        for (text in listOf(english, french)) {
            val ours = Regex("""<string name="settings_count_[a-z_]+"[^>]*>(.*?)</string>""").findAll(text).map { it.groupValues[1] }
            for (line in ours) assertFalse(line, '—' in line || '–' in line)
        }
    }
}
