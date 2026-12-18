/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.settings

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsTwoPaneTest {

    @Test
    fun `the list has the four groups of the upright cards, sixteen screens in all`() {
        // Widgets (Unreleased.WIDGETS_PAGE, 4 Nov 2026) is the second group's fifth, under Look and feel.
        // Listen together, only where rooms are offered, and Profiles, held back, are the next tests'.
        val groups = settingsGroups(engine = true, together = false, battery = true, widgets = true, profiles = false)
        assertEquals(listOf(3, 5, 4, 4), groups.map { it.size })
        assertEquals("settings/account_sync", groups.first().first().route)
        assertEquals("settings/about", groups.last().last().route)
    }

    @Test
    fun `where rooms are offered, Listen together comes last in its group and nothing moves`() {
        val without = settingsGroups(engine = true, together = false)
        val with = settingsGroups(engine = true, together = true)
        assertEquals("settings/together", with[1].last().route)
        assertEquals(without[1], with[1].dropLast(1))
        assertEquals(without.flatten().map { it.route }, with.flatten().map { it.route } - "settings/together")
    }

    @Test
    fun `with Profiles, its screen comes right after Account and sync, and without it nothing else goes`() {
        val with = settingsGroups(engine = true, profiles = true)
        val without = settingsGroups(engine = true, profiles = false)
        assertEquals(listOf("settings/account_sync", "settings/profiles", "settings/library"), with.first().map { it.route }.take(3))
        assertEquals(with.flatten().map { it.route } - "settings/profiles", without.flatten().map { it.route })
    }

    @Test
    fun `no screen is in the list twice`() {
        val routes = settingsGroups(engine = true).flatten().map { it.route }
        assertEquals(routes.size, routes.toSet().size)
        assertTrue(routes.all { it.startsWith("settings/") })
    }

    @Test
    fun `without Battery use its screen is not offered, and nothing else goes`() {
        val with = settingsGroups(engine = true, battery = true).flatten().map { it.route }
        val without = settingsGroups(engine = true, battery = false).flatten().map { it.route }
        assertEquals("settings/battery", with[with.indexOf("settings/storage") + 1])
        assertEquals(with - "settings/battery", without)
    }

    @Test
    fun `without the Widgets page its screen is not offered, and nothing else goes`() {
        val with = settingsGroups(engine = true, widgets = true).flatten().map { it.route }
        val without = settingsGroups(engine = true, widgets = false).flatten().map { it.route }
        assertEquals("settings/widgets", with[with.indexOf("settings/appearance") + 1])
        assertEquals(with - "settings/widgets", without)
    }

    @Test
    fun `without the engine its screen is not offered, and nothing else goes`() {
        val with = settingsGroups(engine = true).flatten().map { it.route }
        val without = settingsGroups(engine = false).flatten().map { it.route }
        assertFalse("settings/recommendations" in without)
        assertEquals(with - "settings/recommendations", without)
    }

    @Test
    fun `the list takes a good third of the window, within what a name needs and a list is worth`() {
        assertEquals(264.dp, settingsListWidth(700.dp))
        assertEquals(289.dp.value, settingsListWidth(850.dp).value, 0.5f)
        assertEquals(340.dp, settingsListWidth(1280.dp))
        var last = 0.dp
        for (width in 600..1600 step 20) {
            val list = settingsListWidth(width.dp)
            assertTrue(list >= last && list in 264.dp..340.dp)
            last = list
        }
    }

    @Test
    fun `the other pane is always the wider one`() {
        for (width in 700..1600 step 50) assertTrue(width.dp - settingsListWidth(width.dp) > settingsListWidth(width.dp))
    }

    @Test
    fun `a phone held upright is too narrow for two panes, one on its side is not`() {
        assertTrue(448.dp < SettingsTwoPaneMinWidth)
        assertTrue(412.dp < SettingsTwoPaneMinWidth)
        assertTrue(851.dp >= SettingsTwoPaneMinWidth)
        assertTrue(800.dp >= SettingsTwoPaneMinWidth)
    }

    // What is open on the right.

    private val listed = settingsGroups(engine = true).flatten().map { it.route }
    private val further = settingsFurtherIn(import = true, engine = true)

    private fun asked(open: List<String>, route: String, over: Boolean = false) = settingsOpened(open, route, listed, further, over)

    @Test
    fun `every screen further in belongs to an entry of the list, and none is in the list itself`() {
        for (route in further) {
            assertFalse(route, route in listed)
            assertTrue(route, listed.any { route.startsWith("$it/") })
        }
        assertEquals(further.size, further.toSet().size)
        assertEquals(listOf("settings/about/attribution", "settings/about/oss_licenses"), settingsFurtherIn(import = false, engine = false, settingsCount = false))
    }

    @Test
    fun `an entry of the list replaces whatever was open`() {
        assertEquals(listOf("settings/player"), asked(listOf("settings/about", "settings/about/oss_licenses"), "settings/player"))
        assertEquals(listOf("settings/about"), asked(listOf("settings/about", "settings/about/oss_licenses"), "settings/about"))
        // Lyrics is an entry of its own although its route sits under Library's.
        assertEquals(listOf("settings/library/lyrics"), asked(listOf("settings/library"), "settings/library/lyrics"))
    }

    @Test
    fun `a screen further in goes on top of the one that led to it`() {
        assertEquals(listOf("settings/about", "settings/about/oss_licenses"), asked(listOf("settings/about"), "settings/about/oss_licenses"))
        assertEquals(
            listOf("settings/recommendations", "settings/recommendations/doing", "settings/recommendations/developer"),
            asked(listOf("settings/recommendations", "settings/recommendations/doing"), "settings/recommendations/developer"),
        )
    }

    @Test
    fun `asked for from somewhere else, it starts from the entry it belongs to`() {
        assertEquals(listOf("settings/recommendations", "settings/recommendations/exclusions"), asked(listOf("settings/player"), "settings/recommendations/exclusions"))
    }

    @Test
    fun `asking for what is already open goes back to it and opens nothing twice`() {
        val open = listOf("settings/recommendations", "settings/recommendations/doing", "settings/recommendations/developer")
        assertEquals(open, asked(open, "settings/recommendations/developer"))
        assertEquals(open.take(2), asked(open, "settings/recommendations/doing"))
        assertEquals(open.take(2), asked(open, "settings/recommendations/doing", over = true))
    }

    @Test
    fun `a link opens its screen over the one it was on, to come back to`() {
        assertEquals(listOf("settings/player", "settings/appearance"), asked(listOf("settings/player"), "settings/appearance", over = true))
        assertEquals(listOf("settings/player"), asked(listOf("settings/player"), "settings/player", over = true))
        assertEquals(
            listOf("settings/about", "settings/about/oss_licenses", "settings/recommendations/exclusions"),
            asked(listOf("settings/about", "settings/about/oss_licenses"), "settings/recommendations/exclusions", over = true),
        )
    }

    @Test
    fun `what is not a screen of settings is not the pane's to open`() {
        assertEquals(null, asked(listOf("settings/account_sync"), "login"))
        assertEquals(null, asked(listOf("settings/about"), "walkthrough", over = true))
        assertEquals(null, asked(listOf("settings/about"), "settings"))
        // Nor one that this build does not have.
        assertEquals(null, settingsOpened(listOf("settings/backup"), "settings/backup/import", listed, settingsFurtherIn(import = false, engine = true)))
    }

    @Test
    fun `the entry shown as open is the one the screen in sight belongs to`() {
        assertEquals("settings/about", settingsChosen(listOf("settings/about", "settings/about/oss_licenses"), listed))
        assertEquals("settings/appearance", settingsChosen(listOf("settings/player", "settings/appearance"), listed))
        assertEquals("settings/player", settingsChosen(listOf("settings/player"), listed))
        assertEquals("settings/recommendations", settingsChosen(listOf("settings/player", "settings/recommendations", "settings/recommendations/data"), listed))
    }

    @Test
    fun `what the pane holds can be put away and brought back`() {
        // It is kept across a rotation, which takes something that can be written out. A view
        // onto another list cannot, and going back to a screen underneath used to hand one over.
        val open = listOf("settings/recommendations", "settings/recommendations/doing", "settings/recommendations/developer")
        for (kept in listOf(asked(open, "settings/recommendations/doing"), asked(open, "settings/recommendations/doing", over = true), asked(open, "settings/recommendations"))) {
            assertTrue(kept is java.io.Serializable)
            val out = java.io.ByteArrayOutputStream()
            java.io.ObjectOutputStream(out).use { it.writeObject(kept) }
            assertTrue(out.size() > 0)
        }
    }
    /**
     * 7 Nov 2026: a screen of settings opened upright stayed a page of its own when the phone turned,
     * where the list turned the same way shows the two panes. It goes into the panes now, and what was
     * chosen in the panes opens as a page of its own when the phone turns back upright.
     */
    @Test
    fun `a screen turned on its side goes into the panes, and back upright it is a page again`() {
        assertEquals(listOf("settings/player"), settingsChainFor("settings/player"))
        assertEquals(listOf("settings/about", "settings/about/oss_licenses"), settingsChainFor("settings/about/oss_licenses"))
        assertEquals(null, settingsChainFor("settings"))
        assertEquals(null, settingsChainFor("library"))
        val main = java.io.File("src/main/java/com/dd3boh/outertune/MainActivity.kt").readText()
        assertTrue("SettingsFollowTheTurn(navController, tourState.running)" in main)
        val turn = java.io.File("src/main/java/com/dd3boh/outertune/ui/screens/settings/SettingsTurn.kt").readText()
        // Only a screen opened upright moves: one opened on its side from a link stays as it was opened.
        assertTrue("if (handle.get<Boolean>(OPENED_UPRIGHT) != true || tourRunning) return@LaunchedEffect" in turn)
        assertTrue("navController.popBackStack(Tour.ROUTE_SETTINGS, inclusive = false)" in turn)
        val screen = java.io.File("src/main/java/com/dd3boh/outertune/ui/screens/settings/SettingsScreen.kt").readText()
        assertTrue("initialOpen = pending," in screen)
        assertTrue("if (!tourRunning) chain.forEach { navController.navigate(it) }" in screen)
        val panes = java.io.File("src/main/java/com/dd3boh/outertune/ui/screens/settings/SettingsTwoPane.kt").readText()
        assertTrue("LaunchedEffect(initialOpen) { initialOpen?.takeIf { it.isNotEmpty() }?.let { show(it) } }" in panes)
    }
}
