/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.settings

import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.linkOpensPage
import com.dd3boh.outertune.ui.screens.walkthrough.Tour
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * A link to each setting (Unreleased.SETTING_LINKS, his ask of 9 Dec 2026): every setting of the index has an id of its
 * own, a link opens its screen with the setting lit as a search result is, and an id the build doesn't have opens
 * Settings' top page. What Android does with a tapped link, and the long press on a phone, need a device.
 */
class SettingLinksTest {

    private val sources = File("src/main/java/com/dd3boh/outertune")

    /** Every string resource by its id, to name a setting in a failure. */
    private val nameOf: Map<Int, String> = R.string::class.java.fields.associate { it.getInt(null) to it.name }

    /** Where the share page is today, as the address book has it with no book in force. */
    private val today = listOf("https://intertune.app/s/")

    /** The text without its comments, so a sentence that names the flag is not taken for a read of it. */
    private fun code(text: String) = text
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.substringBefore("//") }

    @Test
    fun `every setting of the index has an id of its own, and every id a setting`() {
        val missing = SETTINGS_INDEX.filter { SettingLinks.IDS[it.title] == null }.map { nameOf[it.title] }
        assertTrue("no id for $missing", missing.isEmpty())
        val ids = SETTINGS_INDEX.map { SettingLinks.IDS.getValue(it.title) }
        assertEquals("given twice: ${ids.groupBy { it }.filterValues { it.size > 1 }.keys}", ids.size, ids.toSet().size)
        val titles = SETTINGS_INDEX.map { it.title }.toSet()
        val orphans = SettingLinks.IDS.filterKeys { it !in titles }.map { (title, id) -> "${nameOf[title]} ($id)" }
        assertTrue("an id with no setting in the index: $orphans", orphans.isEmpty())
        // The table goes by title: two entries of one title, on two screens, would share an id.
        assertEquals("a title in the index twice", SETTINGS_INDEX.size, titles.size)
    }

    @Test
    fun `an id is short and plain, small letters, digits and dashes`() {
        val form = Regex("[a-z0-9]+(-[a-z0-9]+)*")
        val bad = SettingLinks.IDS.values.filter { !form.matches(it) || it.length > 32 }
        assertTrue(bad.toString(), bad.isEmpty())
    }

    @Test
    fun `a link resolves to its screen and its setting, lit where a search result is`() {
        val target = SettingLinks.target("https://intertune.app/s/settings/arrange-filters", today)
        val entry = (target as SettingLinkTarget.Setting).entry
        assertEquals(Tour.ROUTE_LOOK_AND_FEEL, entry.route)
        assertEquals(R.string.filter_arrangement, entry.title)
        assertEquals(Jump(settingMark(R.string.filter_arrangement), Tour.ROUTE_LOOK_AND_FEEL), entry.jump())
        // The same setting however the link comes: with www., a slash, capitals, what a chat adds, the app's own form,
        // or shared with words around it.
        for (link in listOf(
            "https://www.intertune.app/s/settings/arrange-filters",
            "https://intertune.app/s/settings/arrange-filters/",
            "https://intertune.app/s/settings/Arrange-Filters?utm_source=discord#top",
            "intertune://settings/arrange-filters",
            "Here: https://intertune.app/s/settings/arrange-filters.",
        )) assertEquals(link, target, SettingLinks.target(link, today))
        // A setting in a fold opens the fold on the way, and one that hangs from a switch lights the switch while it is off.
        val proxyType = (SettingLinks.target("https://intertune.app/s/settings/proxy-type", today) as SettingLinkTarget.Setting).entry
        assertEquals(Tour.ROUTE_PRIVACY, proxyType.route)
        assertEquals(R.string.advanced, proxyType.jump().fold)
        assertEquals(settingMark(R.string.enable_proxy), proxyType.jump().instead)
    }

    @Test
    fun `an id this build doesn't have opens Settings' top page`() {
        assertEquals(SettingLinkTarget.TopPage, SettingLinks.target("https://intertune.app/s/settings/no-such-setting", today))
        assertEquals(SettingLinkTarget.TopPage, SettingLinks.target("https://intertune.app/s/settings/", today))
        assertEquals(SettingLinkTarget.TopPage, SettingLinks.target("intertune://settings", today))
        // A setting this build hides behind a flag has no row on its screen: the top page too.
        val hidden = SETTINGS_INDEX.map { if (it.title == R.string.filter_arrangement) it.copy(there = false) else it }
        assertEquals(SettingLinkTarget.TopPage, SettingLinks.target("https://intertune.app/s/settings/arrange-filters", today, hidden))
    }

    @Test
    fun `other links are no setting's and go where they went`() {
        for (link in listOf(
            "https://intertune.app/s/v/abcdefghijk",
            "https://intertune.app/s/#v=abcdefghijk",
            // The site's page of every setting, which stays the browser's.
            "https://intertune.app/settings/arrange-filters",
            "https://intertune.app/s/settingsx/arrange-filters",
            "https://example.com/s/settings/arrange-filters",
            "intertune://together/ABCDEFGHJKLM",
            "intertune://watch?v=abcdefghijk",
            "https://music.youtube.com/watch?v=abcdefghijk",
            "lush life",
            "",
        )) assertNull(link, SettingLinks.target(link, today))
    }

    @Test
    fun `the link is made on the share page's site, and follows it when the address book moves it`() {
        assertEquals("https://intertune.app/s/settings/arrange-filters", SettingLinks.link(R.string.filter_arrangement))
        val moved = SettingLinks.link(R.string.filter_arrangement, sharePage = "https://intertune.org/s/")!!
        assertEquals("https://intertune.org/s/settings/arrange-filters", moved)
        val pages = listOf("https://intertune.org/s/", "https://intertune.app/s/")
        assertEquals("arrange-filters", SettingLinks.idIn(moved, pages))
        // A link written before the move still opens.
        assertEquals("arrange-filters", SettingLinks.idIn("https://intertune.app/s/settings/arrange-filters", pages))
        // A row with no id has no link.
        assertNull(SettingLinks.link(R.string.copied))
    }

    @Test
    fun `the flag is the debug app's and his Preview's alone, read where links open and where rows copy them`() {
        val flags = code(File(sources, "constants/Unreleased.kt").readText()).lines().map { it.trim() }
        // His word, 10 Dec 2026: "Only on my preview. Never on any other public builds." Never "beta" (the Tester app).
        assertTrue("val SETTING_LINKS = BuildConfig.BUILD_TYPE == \"debug\" || BuildConfig.BUILD_TYPE == \"preview\"" in flags)
        val released = File("src/test/java/com/dd3boh/outertune/constants/ReleasedFlagsTest.kt").readText()
        assertFalse("SETTING_LINKS is among the flags of every build", "\"SETTING_LINKS\"" in released)
        val readers = sources.walkTopDown()
            .filter { it.extension == "kt" && it.name != "Unreleased.kt" }
            .filter { Regex("""Unreleased\.SETTING_LINKS\b""").containsMatchIn(code(it.readText())) }
            .map { it.relativeTo(sources).path }
            .toSet()
        assertEquals(setOf("MainActivity.kt", "ui/screens/settings/SettingsIndex.kt"), readers)
    }

    @Test
    fun `only the debug app takes the links from the web, verified with the share page's`() {
        val manifest = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/debug/AndroidManifest.xml"))
        val activities = manifest.getElementsByTagName("activity")
        val links = (0 until activities.length).map { activities.item(it) as Element }
            .single { it.getAttribute("android:name") == "com.dd3boh.outertune.OpenLinksActivity" }
        // Beside it, the link that asks to listen together has a filter of its own (ListenLinkPlaceTest).
        val filter = links.getElementsByTagName("intent-filter").let { list -> (0 until list.length).map { list.item(it) as Element } }
            .single { one -> one.getElementsByTagName("data").let { list -> (0 until list.length).any { "/s/" in (list.item(it) as Element).getAttribute("android:pathPrefix") } } }
        assertEquals("true", filter.getAttribute("android:autoVerify"))
        val data = filter.getElementsByTagName("data").let { list -> (0 until list.length).map { list.item(it) as Element } }
        fun all(attribute: String) = data.map { it.getAttribute("android:$attribute") }.filter { it.isNotEmpty() }.toSet()
        assertEquals(setOf("https"), all("scheme"))
        assertEquals(setOf("intertune.app"), all("host"))
        // The folder and below: /s/settings itself, and the rest of the site, stay the browser's.
        assertEquals(setOf("/s/settings/"), all("pathPrefix"))
        assertTrue(all("path").isEmpty() && all("pathPattern").isEmpty())
        // A release and the Preview leave the links to the browser, where the site says where the setting is.
        assertFalse("/s/settings" in File("src/main/AndroidManifest.xml").readText())
        val preview = File("src/preview/AndroidManifest.xml")
        assertFalse(preview.isFile && "/s/settings" in preview.readText())
    }

    @Test
    fun `a link puts the player away and opens its setting as a search result does, before any YouTube page`() {
        val main = File(sources, "MainActivity.kt").readText()
        val at = main.indexOf("LaunchedEffect(pendingLaunchLink, pendingLink.link, playerConnection, oobeStatus)")
        assertTrue("the links' effect", at >= 0)
        val effect = main.substring(at, main.indexOf("\n\n", at))
        assertTrue(effect, "val setting = if (Unreleased.SETTING_LINKS) SettingLinks.target(link) else null" in effect)
        val opened = effect.indexOf("SettingLinks.open(setting, navController)")
        assertTrue(effect, opened > effect.indexOf("if (linkOpensPage(link)) putAwayForPage()"))
        assertTrue(effect, opened < effect.indexOf("youtubeNavigator("))
        // The row lit as a search result lights it (SettingJump.show), not flashed as an explanation's link flashes it.
        val open = File(sources, "ui/screens/settings/SettingLinks.kt").readText().substringAfter("fun open(").substringBefore("\n    }")
        assertTrue(open, "SettingJump.show(entry.jump())" in open)
        assertFalse(open, "SettingJump.go(" in open)
        // Its screen opens in front of the player and the search, put away first.
        assertEquals(Unreleased.SETTING_LINKS, linkOpensPage("https://intertune.app/s/settings/arrange-filters"))
    }

    @Test
    fun `a long press on a row copies its link, behind the flag, and takes the rest of the touch from the row`() {
        val index = File(sources, "ui/screens/settings/SettingsIndex.kt").readText()
        val row = index.substringAfter("fun Modifier.settingRow(").substringBefore("\n}")
        assertTrue(row, ".then(if (Unreleased.SETTING_LINKS) Modifier.copiesSettingLink(title) else Modifier)" in row)
        val press = File(sources, "ui/screens/settings/SettingLinks.kt").readText().substringAfter("fun Modifier.copiesSettingLink(")
        // Seen before the row's own handling, and only past a long press is the touch taken, so the row's tap is cancelled.
        assertTrue(press, "awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)" in press)
        assertTrue(press, "withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis)" in press)
        assertTrue(press, "it.consume()" in press)
        assertTrue(press, "SettingLinks.link(title)" in press)
    }
}
