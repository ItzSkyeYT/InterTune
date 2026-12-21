/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * What the layout for a phone on its side asks of the screens. It reads the source, because
 * none of it can be made to fail to compile.
 */
class LandscapeSourceTest {

    private val sources = File("src/main/java")

    private fun kotlinFiles() = sources.walkTopDown().filter { it.extension == "kt" }

    /**
     * A top bar's default insets leave room for the navigation rail. Five pages handed theirs the
     * system's own instead, and wherever the rail showed (a tablet, a phone on its side) their
     * back button was drawn under it. Only Dimensions.kt, which builds the default, names them.
     */
    @Test
    fun `no page hands a top bar the system's own insets`() {
        val found = kotlinFiles()
            .filter { it.name != "Dimensions.kt" && "TopAppBarDefaults.windowInsets" in it.readText() }
            .map { it.relativeTo(sources).path }
            .toList()
        assertEquals(
            "these would put the back button under the rail:\n" + found.joinToString("\n"),
            emptyList<String>(),
            found,
        )
    }

    /**
     * A header goes beside its list only where rememberHeaderBeside says the window has two
     * upright widths to give, and a list runs two abreast only by rememberListColumns. A screen
     * that decided either from Landscape.active alone would squeeze a small phone on its side
     * into halves of 265dp.
     */
    @Test
    fun `every screen takes its halves and its columns from the one place`() {
        val wrong = kotlinFiles().filter { it.name != "Landscape.kt" }.mapNotNull { file ->
            val text = file.readText()
            when {
                "HeaderBesideList(" in text && "rememberHeaderBeside()" !in text ->
                    "${file.name}: HeaderBesideList without rememberHeaderBeside"

                "itemsInColumns(" in text && "rememberListColumns()" !in text ->
                    "${file.name}: itemsInColumns without rememberListColumns"

                else -> null
            }
        }.toList()
        assertEquals(wrong.joinToString("\n"), emptyList<String>(), wrong)
    }

    /**
     * Beside its list the header never scrolls away, and it says the page's name. A page that
     * also put the name in the top bar once its list had moved said it twice, one above the
     * other: Liked, Downloaded and Favourite artists did, which are one screen.
     */
    @Test
    fun `a page with its header beside its list does not say its name in the top bar as well`() {
        val twice = kotlinFiles().filter { "HeaderBesideList(" in it.readText() }.flatMap { file ->
            file.readLines().filter { "if (showTopBarTitle" in it && "showTopBarTitle && !twoPanes" !in it }
                .map { "${file.name}: ${it.trim()}" }
        }.toList()
        assertEquals(twice.joinToString("\n"), emptyList<String>(), twice)
    }

    /**
     * On a tablet the storage banner a library screen draws above its chips ran half the page in the first half of the
     * line it shares with the sort row (3 Dec 2026): SideBySide keeps it out of that half there, and the screens that
     * hand their chips to it give it the banner to draw across the whole width above the line. A phone keeps it as it was.
     */
    @Test
    fun `on a tablet a library's storage banner stands above its line of chips and sort, across the width`() {
        val landscape = File(sources, "com/dd3boh/outertune/ui/utils/Landscape.kt").readText()
        assertTrue(landscape, "if (tablet) CompositionLocalProvider(LocalBannerInPlace provides false) { first() } else first()" in landscape)
        assertTrue(landscape, "if (tablet && banner != null) {" in landscape)
        for (name in listOf("LibraryScreen", "LibraryAlbumsScreen", "LibraryArtistsScreen", "LibraryPlaylistsScreen")) {
            val screen = File(sources, "com/dd3boh/outertune/ui/screens/library/$name.kt").readText()
            assertTrue(name, Regex("""if \(localLibEnable && showStoragePerm && LocalBannerInPlace\.current""").containsMatchIn(screen))
            assertEquals(name, 2, Regex("""SideBySide\(.*banner = \{ LibraryStorageBanner\(\) \}\)""").findAll(screen).count())
        }
    }

    /**
     * On a tablet an album's and a playlist's header fill their half as the music apps do (3 Dec 2026): the cover large
     * above the title and the buttons (HeaderTop), in a column in the middle of the half (HeaderBesideList's stacked). An
     * artist's picture fills its half already and is not stacked. Upright and on a phone on its side HeaderTop is the row
     * it always was, what goes under it 12dp below.
     */
    @Test
    fun `an album's and a playlist's header stack on a tablet, local ones too, and an artist's does not`() {
        val screens = File(sources, "com/dd3boh/outertune/ui/screens")
        for (path in listOf("AlbumScreen.kt", "playlist/OnlinePlaylistScreen.kt", "playlist/AutoPlaylistScreen.kt", "playlist/LocalPlaylistScreen.kt")) {
            val text = File(screens, path).readText()
            assertTrue(path, "stacked = true" in text)
            assertTrue(path, "HeaderTop(" in text)
        }
        assertFalse("stacked = true" in File(screens, "artist/ArtistScreen.kt").readText())
        val landscape = File(sources, "com/dd3boh/outertune/ui/utils/Landscape.kt").readText()
        assertTrue(landscape, "if (stacked && LocalLandscape.current.tablet) {" in landscape)
        assertTrue(landscape, "val HeaderMaxWidth = 400.dp" in landscape)
        // Its upright row: the cover, then the rest beside it, a gap apart, in the middle of the row's height.
        assertTrue(landscape, "horizontalArrangement = Arrangement.spacedBy(gap),\n                verticalAlignment = Alignment.CenterVertically," in landscape)
    }

    /**
     * Everything a stacked header holds under its title is measured with it, not guessed (3 Dec 2026): a guess of Play's
     * row alone left a local playlist's Mix row under the gesture bar at 960x600. Each page hands HeaderTop what it puts
     * under the title, and no page passes a height of its own any more.
     */
    @Test
    fun `a stacked header measures everything under its title, a local playlist's Mix row and the favourites' switch too`() {
        val screens = File(sources, "com/dd3boh/outertune/ui/screens")
        for (path in listOf("AlbumScreen.kt", "playlist/OnlinePlaylistScreen.kt", "playlist/AutoPlaylistScreen.kt", "playlist/LocalPlaylistScreen.kt")) {
            val text = File(screens, path).readText()
            assertFalse(path, "HeaderButtonsBelow" in text)
            assertTrue(path, "below = {" in text || "below = below)" in text)
        }
        val local = File(screens, "playlist/LocalPlaylistScreen.kt").readText()
        val below = local.substringAfter("val below: @Composable ColumnScope.() -> Unit = {").substringBefore("if (LocalHeaderRoom.current != null) {")
        assertTrue(below, "MixRow(playlistId = playlist.id, songCount = songs.size)" in below)
        assertTrue(local, "HeaderTop(upright = coverSize, gap = 12.dp, cover = coverAt, info = info, below = below)" in local)
        // Upright the same rows follow the cover and the title, as before.
        assertTrue(local, "            }\n            below()\n        }" in local)
        // The favourites' switch is measured as it is laid out, in one go: no height kept from the last drawing. Its row
        // is favouritesSwitch, which the small header draws in its below and the big one above Play (COVER_PAGES).
        val auto = File(screens, "playlist/AutoPlaylistScreen.kt").readText()
        assertFalse(auto, "strictHeight" in auto)
        val switch = auto.substringAfter("val favouritesSwitch = @Composable {").substringBefore("val listButtons")
        assertTrue(switch, "role = Role.Switch," in switch)
        assertTrue(auto, "favouritesSwitch()" in auto.substringAfter("below = {"))
        val landscape = File(sources, "com/dd3boh/outertune/ui/utils/Landscape.kt").readText()
        val top = landscape.substringAfter("fun HeaderTop(").substringBefore("/** Between a stacked header's cover and its title. */")
        assertTrue(top, "val belowPlaced = subcompose(\"below\")" in top)
        assertTrue(top, "room.height.roundToPx() - belowGap - belowHeight" in top)
        // Smaller than the column, the cover keeps to the column's edge, where the title starts (not in its middle).
        assertTrue(top, "coverPlaced.forEach { it.placeRelative(0, 0) }" in top)
        assertFalse(top, "(width - it.width) / 2" in top)
        // Where above the title it would be smaller than beside it, it stands beside the title again.
        assertTrue(top, "subcompose(\"info beside\")" in top)
        // The column lines up with the back button where its middle nearly would.
        assertTrue(landscape, "val start = stackedColumnStart(half = maxWidth, column = column)" in landscape)
        assertTrue(landscape, "Box(Modifier.padding(start = start).width(column)) {" in landscape)
    }
}
