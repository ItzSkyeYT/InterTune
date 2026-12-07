/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.navigation

import com.dd3boh.outertune.ui.screens.Screens
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Home kept built while another tab shows (KeptHome.kt, Unreleased.HOME_KEPT). The decisions are tested as functions;
 * what Compose does with them is read from the source, as ReleasedFlagsTest and the screens' tests read it, because
 * these unit tests have no Compose to run (seen on the Pixel 5: speed-1203/BASELINE.md).
 */
class KeptHomeTest {

    private val sources = File("src/main/java/com/dd3boh/outertune")

    /** The text without its comments, so a sentence that names a call is not taken for one. */
    private fun code(path: String) = File(sources, path).readText()
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.substringBefore("//") }

    @Test
    fun `Home is kept built only with the flag, and only while it is the tab the app opens on`() {
        assertTrue(homeKeptFor(true, Screens.Home.route))
        assertFalse(homeKeptFor(false, Screens.Home.route))
        // Another tab to open on: Home is then a destination like the others, popped when another tab shows, and
        // built in the nav host as it always was.
        assertFalse(homeKeptFor(true, Screens.Songs.route))
        assertFalse(homeKeptFor(true, Screens.Library.route))
        assertFalse(homeKeptFor(true, null))
    }

    @Test
    fun `Home is shown while its destination is among those the nav host shows, in a transition too`() {
        assertTrue(homeShown(listOf(Screens.Home.route)))
        assertTrue(homeShown(listOf(Screens.Home.route, Screens.Songs.route)))
        assertTrue(homeShown(listOf(Screens.Songs.route, Screens.Home.route)))
        assertFalse(homeShown(listOf(Screens.Songs.route)))
        assertFalse(homeShown(listOf("album/MPREb_x", null)))
        assertFalse(homeShown(emptyList()))
    }

    @Test
    fun `out of sight Home is not measured, placed, drawn or read by TalkBack, and its playing bars hold still`() {
        val layer = code("ui/navigation/KeptHome.kt").substringAfter("fun KeptHomeLayer").substringBefore("fun KeptHomeSlot")
        val outOfSight = layer.substringAfter("if (!shownNow) {").substringBefore("} else {")
        assertTrue("out of sight the layer lays out nothing", "layout(constraints.minWidth, constraints.minHeight) {}" in outOfSight)
        assertFalse("out of sight nothing of Home is measured", "measure(" in outOfSight)
        assertTrue("TalkBack reads nothing of Home out of sight", "if (shown) Modifier else Modifier.clearAndSetSemantics { }" in layer)
        assertTrue("Home's drawing is only recorded while it is shown", "if (shownNow) drawing.record" in layer)
        assertTrue("the playing bars hold still out of sight", "{ !shownNow || playerHides() }" in layer)
        assertTrue("and that lambda is one for good: a new one would compose all of Home again", "remember(playerHides)" in layer)
        // Under the nav host, so that the pages over it take the touches first.
        assertTrue(".zIndex(-1f)" in layer)
    }

    @Test
    fun `Home's Backs, collectors and what it records as seen follow Home's own entry, as in the nav host`() {
        val layer = code("ui/navigation/KeptHome.kt").substringAfter("fun KeptHomeLayer").substringBefore("fun KeptHomeSlot")
        // The entry as lifecycle, view model store and saved state, as the nav host gives a destination: started only
        // while Home can be seen, so BackHandler's callbacks, collectWhileShown and repeatOnLifecycle wait out of sight.
        assertTrue("entry.LocalOwnersProvider(holder)" in layer)
        assertTrue("Home's entry is the start destination's, never popped", "navController.getBackStackEntry(Screens.Home.route)" in layer)
        // Public API only: NavController.currentBackStack is the navigation library's own (lint's RestrictedApi).
        assertFalse("navController.currentBackStack." in layer)
        assertTrue("shown is the nav host's own view of what it shows", "navController.visibleEntries.collectAsState()" in layer)
    }

    @Test
    fun `every collector on Home and on its cards waits while Home is out of sight`() {
        // A plain collectAsState keeps collecting under the other tabs: a collector on Home, or on a card Home shows,
        // goes through collectWhileShown, which follows the screen's lifecycle with the flag.
        val home = code("ui/screens/HomeScreen.kt")
        assertFalse("collectAsState left on Home", "collectAsState(" in home)
        assertTrue(".collectWhileShown()" in home)
        val cards = mapOf(
            "ui/component/items/Items.kt" to listOf("YouTubeListItem", "YouTubeGridItem"),
            "ui/component/items/SongItems.kt" to listOf("SongListItem", "SongGridItem"),
            "ui/component/items/AlbumItems.kt" to listOf("AlbumGridItem"),
            "ui/component/items/ArtistItems.kt" to listOf("ArtistGridItem"),
        )
        for ((path, names) in cards) {
            val text = code(path)
            for (name in names) {
                assertTrue("$name is no longer in $path", "fun $name(" in text)
                // The card's own body: up to the next top-level function of the file.
                val body = text.substringAfter("fun $name(").substringBefore("\nfun ").substringBefore("\n@Composable\nfun ")
                assertFalse("$name in $path collects with collectAsState", "collectAsState(" in body)
                assertTrue("Home no longer shows $name: take it off this list", Regex("""\b$name\(""").containsMatchIn(home))
            }
        }
        val helper = code("ui/utils/CollectWhileShown.kt")
        assertTrue("if (Unreleased.HOME_KEPT) collectAsStateWithLifecycle() else collectAsState()" in helper)
        assertTrue("if (Unreleased.HOME_KEPT) collectAsStateWithLifecycle(initialValue = initial) else collectAsState(initial = initial)" in helper)
    }

    @Test
    fun `a tab tapped again scrolls the screen of that tab, not Home out of sight under it`() {
        val manager = code("ui/component/ScrollToTopManager.kt")
        assertTrue("val own = if (Unreleased.HOME_KEPT) LocalLifecycleOwner.current as? NavBackStackEntry else null" in manager)
        assertTrue("val backStackEntry = own ?: current" in manager)
    }

    @Test
    fun `the nav host's Home destination shows Home's drawing, and the layer comes after the nav host`() {
        val graph = code("ui/navigation/AppNavGraph.kt")
        assertTrue("screen(Screens.Home.route, floating = keptHome == null) {" in graph)
        assertTrue("KeptHomeSlot(keptHome)" in graph)
        val main = code("MainActivity.kt")
        val navHost = main.indexOf("navHost()")
        val layer = main.indexOf("KeptHomeLayer(")
        assertTrue("the layer is composed after the nav host, which sets the graph Home's entry comes from", navHost in 0 until layer)
        assertTrue("startDestination = startRoute," in main)
        assertTrue("val keptHome = rememberKeptHome(startRoute)" in main)
    }

    @Test
    fun `the tabs' rules and Back are the nav host's, untouched by the flag`() {
        // navigateToNavTab (#135, #143, upstream #959 and #1168), closeTabPages, leaveSettings and PagesBack do not
        // know Home is kept: what they pop, save and restore is the same back stack with the same Home entry.
        for (path in listOf("ui/navigation/PageBack.kt", "ui/utils/NavControllerUtils.kt")) {
            assertFalse(path, Regex("""HOME_KEPT|KeptHome|keptHome""").containsMatchIn(code(path)))
        }
        val tabs = code("MainActivity.kt").substringAfter("private fun navigateToNavTab(").substringBefore("\n}\n")
        assertFalse(Regex("""HOME_KEPT|KeptHome|keptHome""").containsMatchIn(tabs))
        val lines = tabs.lines().map { it.trim() }
        for (rule in listOf(
            "popUpTo(navController.graph.startDestinationId) { saveState = true }",
            "launchSingleTop = true",
            "restoreState = true",
        )) assertTrue("navigateToNavTab no longer has `$rule`", rule in lines)
    }
}
