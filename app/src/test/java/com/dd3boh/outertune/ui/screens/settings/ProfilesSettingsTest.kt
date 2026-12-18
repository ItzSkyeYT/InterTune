/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.settings

import com.dd3boh.outertune.db.ProfileSql
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.pow

/**
 * Settings > Profiles (Unreleased.PROFILES): a profile's letter on its colour, the page only with the flag, a switch
 * that stops nothing, Home built again for whoever listens next, and a delete that asks first, saying what goes. Its
 * SQL is ProfileSqlTest's, its rows in the index SettingsIndexTest's.
 */
class ProfilesSettingsTest {

    private val sources = File("src/main/java/com/dd3boh/outertune")
    private fun code(path: String) = File(sources, path).readText()

    @Test
    fun `a profile's letter is the first of its name, one character, an emoji too`() {
        assertEquals("A", profileLetter("anna"))
        assertEquals("Z", profileLetter("  zoé "))
        assertEquals("É", profileLetter("éric"))
        assertEquals("🎧", profileLetter("🎧 Sam"))
        assertEquals("?", profileLetter(" "))
    }

    /** WCAG's contrast of white on [argb]. */
    private fun contrastWithWhite(argb: Int): Double {
        fun channel(shift: Int): Double {
            val v = ((argb shr shift) and 0xFF) / 255.0
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        val luminance = 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
        return 1.05 / (luminance + 0.05)
    }

    @Test
    fun `every colour is opaque, its own, and dark enough for a white letter, profile 1's first`() {
        assertEquals(ProfileSql.FIRST_COLOUR, ProfileColours.first())
        assertEquals(0xFF3949AB.toInt(), ProfileSql.FIRST_COLOUR)
        assertEquals(8, ProfileColours.size)
        assertEquals(ProfileColours.size, ProfileColours.toSet().size)
        for (colour in ProfileColours) {
            assertEquals(Integer.toHexString(colour), 0xFF, (colour ushr 24))
            assertTrue(Integer.toHexString(colour), contrastWithWhite(colour) >= 4.4)
        }
    }

    @Test
    fun `the page and its place in the list are there only with the flag, right after Account and sync`() {
        val nav = code("ui/navigation/AppNavGraph.kt")
        assertTrue(Regex("""if \(Unreleased\.PROFILES\) \{\s*screen\("settings/profiles"\) \{\s*ProfilesSettings\(navController, scrollBehavior\)""").containsMatchIn(nav))
        val list = code("ui/screens/settings/SettingsScreen.kt")
        val row = list.indexOf("navController.navigate(\"settings/profiles\")")
        assertTrue(row > list.indexOf("navController.navigate(\"settings/account_sync\")") && row < list.indexOf("navController.navigate(\"settings/library\")"))
        assertTrue(list.lastIndexOf("if (Unreleased.PROFILES) {", row) > list.indexOf("navController.navigate(\"settings/account_sync\")"))
        assertTrue("the pane draws the page", "Tour.ROUTE_PROFILES -> ProfilesSettings(navController, scrollBehavior)" in code("ui/screens/settings/SettingsTwoPane.kt"))
    }

    @Test
    fun `a switch is the database's alone, and the music plays on`() {
        val page = code("ui/screens/settings/ProfilesSettings.kt")
        val model = code("viewmodels/ProfilesViewModel.kt")
        for (text in listOf(page, model)) {
            for (word in listOf("playerConnection", "MusicService", "PlayerConnection", ".pause(", ".stop(")) assertFalse(word, word in text)
        }
        assertTrue("fun switchTo(id: Long) = database.transaction { switchProfile(id) }" in model)
        // The one listening is not switched to again; any other is at a tap.
        assertTrue("onClick = { if (!profile.active) viewModel.switchTo(profile.id) }" in page)
    }

    @Test
    fun `Home is built again for whoever listens next, and nothing kept of the last one's Home is shown`() {
        val home = code("viewmodels/HomeViewModel.kt")
        val watch = home.substringAfter("if (Unreleased.PROFILES) viewModelScope.launch {").substringBefore("\n        }\n")
        assertTrue(watch, "database.activeProfile().map { it?.id }.distinctUntilChanged().drop(1).collect {" in watch)
        for (step in listOf("KeptQuickPicks.clear(context.filesDir)", "KeptQuickPicks.clearChips(context.filesDir)", "engineInputCache = null",
            "lastEngineBuildAt = 0L", "lastDiscoverBuildAt = 0L", "if (Unreleased.HOME_PIPELINE) restartHome() else refresh(force = true)")) {
            assertTrue(step, step in watch)
        }
    }

    @Test
    fun `deleting asks first, saying how many plays go and what stays, and the last profile is never deleted`() {
        val page = code("ui/screens/settings/ProfilesSettings.kt")
        assertTrue("onDelete = if (profiles.orEmpty().size > 1) {" in page)
        assertTrue("scope.launch { deleting = profile to viewModel.playsOf(profile.id) }" in page)
        assertTrue("pluralStringResource(R.plurals.stats_plays, plays, NumberFormat.getIntegerInstance().format(plays))" in page)
        assertTrue("viewModel.delete(profile.id)" in page)
        val dao = code("db/daos/ProfilesDao.kt")
        assertTrue("if (profileCount() <= 1) return false" in dao.substringAfter("fun deleteProfile(id: Long): Boolean {"))
        val english = File("src/main/res/values/strings-ot.xml").readText()
        assertTrue("Likes, playlists and downloads stay." in english)
    }

    @Test
    fun `its texts are short and plain, held from translators with French beside them, its search words open to them`() {
        val english = File("src/main/res/values/strings-ot.xml").readLines()
        val french = File("src/main/res/values-fr/strings-ot.xml").readLines()
        val names = listOf(
            "profiles", "profiles_intro", "profile_listening_now", "profile_add", "profile_add_description", "profile_edit",
            "profile_name", "profile_colour", "profile_me", "profile_delete", "profile_delete_title", "profile_delete_body",
        )
        for (name in names + "search_words_profiles") {
            val en = english.singleOrNull { "<string name=\"$name\"" in it }
            val fr = french.singleOrNull { "<string name=\"$name\"" in it }
            assertTrue("$name has no English", en != null)
            assertTrue("$name has no French", fr != null)
            for (line in listOf(en!!, fr!!)) {
                assertFalse("$name has a long dash", '—' in line)
                assertTrue("$name is long", line.substringAfter('>').substringBefore("</string>").length <= 200)
            }
            assertEquals(name, name != "search_words_profiles", "translatable=\"false\"" in en)
        }
    }
}
