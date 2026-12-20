/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.player

import androidx.compose.ui.unit.dp
import com.dd3boh.outertune.constants.PlayerButtonsStyle
import com.dd3boh.outertune.constants.PlayerButtonsStyle.CLASSIC
import com.dd3boh.outertune.constants.PlayerButtonsStyle.CONNECTED
import com.dd3boh.outertune.ui.player.TitleButtonsPlace.ABOVE_TITLE
import com.dd3boh.outertune.ui.player.TitleButtonsPlace.BESIDE_COVER
import com.dd3boh.outertune.ui.player.TitleButtonsPlace.BESIDE_TITLE
import com.dd3boh.outertune.ui.player.TitleButtonsPlace.TOP_OF_COLUMN
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The buttons by the title, like, the pins and Classic's three-dots button, have a place in every layout of the player.
 * A tablet on its side had them nowhere unless Classic's queue circle needed them: no like button, and in Classic, the
 * default, no way to the menu from the player (a Galaxy Tab S9 FE, on Discord, 3 Dec 2026). Partly read from the source,
 * as the other layout tests are: what Compose draws where cannot be looked at on the JVM.
 */
class TitleButtonsTest {
    private val player = File("src/main/java/com/dd3boh/outertune/ui/player/Player.kt").readText()

    private fun place(landscape: Boolean, tablet: Boolean = false, wide: Boolean, small: Boolean = false, style: PlayerButtonsStyle) =
        titleButtonsPlace(landscape = landscape, tablet = tablet, wide = wide, small = small, style = style)

    @Test
    fun `a tablet on its side has them beside the title in both styles, as upright`() {
        for (style in PlayerButtonsStyle.entries) {
            assertEquals("$style on a tablet", BESIDE_TITLE, place(landscape = true, tablet = true, wide = true, style = style))
            // The tablet layout put on a phone on its side by the setting, whatever its width.
            assertEquals("$style, the tablet layout on a phone", BESIDE_TITLE, place(landscape = true, tablet = true, wide = false, style = style))
            assertEquals("$style upright", place(landscape = false, wide = true, style = style), place(landscape = true, tablet = true, wide = true, style = style))
        }
    }

    @Test
    fun `every other layout keeps the place it had`() {
        for (style in PlayerButtonsStyle.entries) {
            assertEquals("$style upright", BESIDE_TITLE, place(landscape = false, wide = false, style = style))
            assertEquals("$style on a tablet upright", BESIDE_TITLE, place(landscape = false, wide = true, style = style))
            assertEquals("$style on a phone on its side too narrow for two panes", ABOVE_TITLE, place(landscape = true, wide = false, style = style))
        }
        assertEquals("Classic in a small window", BESIDE_COVER, place(landscape = false, wide = false, small = true, style = CLASSIC))
        assertEquals("Connected in a small window", BESIDE_TITLE, place(landscape = false, wide = false, small = true, style = CONNECTED))
        assertEquals("Classic on a phone's two panes", TOP_OF_COLUMN, place(landscape = true, wide = true, style = CLASSIC))
        assertEquals("Connected on a phone's two panes", BESIDE_TITLE, place(landscape = true, wide = true, style = CONNECTED))
    }

    @Test
    fun `the player asks where, and draws them in every place it can be told`() {
        assertTrue(Regex("""val titleButtons = titleButtonsPlace\(\s+landscape = isLandscape,\s+tablet = tabletTwoPane,\s+wide = wideScreen,\s+small = compactPlayer,\s+style = buttonsStyle,\s+\)""").containsMatchIn(player))
        assertTrue("val buttonsBesideTitle = titleButtons == TitleButtonsPlace.BESIDE_TITLE" in player)
        assertTrue("val buttonsAboveTitle = titleButtons == TitleButtonsPlace.ABOVE_TITLE" in player)
        assertTrue("val classicBesideCover = titleButtons == TitleButtonsPlace.BESIDE_COVER" in player)
        for (each in TitleButtonsPlace.entries) {
            assertTrue("$each is drawn", "TitleButtonsPlace.$each" in player.substringBefore("internal enum class TitleButtonsPlace"))
        }

        // The title's line, which every layout draws: above it and beside it.
        val controls = player.substringAfter("val controlsContent: @Composable ColumnScope.(MediaMetadata) -> Unit = {").substringBefore("PlaybackOrder {")
        assertTrue(controls, Regex("""if \(buttonsAboveTitle\) \{\s+Row\([^{]+\{\s+actionButtons\(\)""").containsMatchIn(controls))
        assertTrue(controls, Regex("""if \(buttonsBesideTitle\) \{\s+actionButtons\(\)""").containsMatchIn(controls))

        // A phone's two panes: Classic's at the top of the controls' column.
        val sideways = player.substringAfter("orientation == Configuration.ORIENTATION_LANDSCAPE && !tabMode && wideScreen) {").substringBefore("Two panes on a tablet")
        assertTrue(sideways, Regex("""if \(titleButtons == TitleButtonsPlace\.TOP_OF_COLUMN\) \{\s+Row\([^{]+\{\s+actionButtons\(\)""").containsMatchIn(sideways))

        // The stacked column, which is a tablet's left pane: the title's line under the cover, Classic's circles
        // on each side of a small window's cover.
        val stacked = player.substringAfter("Two panes on a tablet").substringBefore("// The right pane.")
        assertTrue(stacked, "controlsContent(controlsFor)" in stacked)
        assertTrue(stacked, "if (classicBesideCover) {" in stacked && "classicSideColumn(true)" in stacked)
    }

    @Test
    fun `like, the three-dots button and the cast button are among them, a tablet's too`() {
        assertTrue(LIKE_BY_DEFAULT, PlayerPin.LIKE in PinPlace.CLASSIC.defaults)
        assertTrue(LIKE_BY_DEFAULT, PlayerPin.LIKE in PinPlace.CONNECTED_TITLE.defaults)
        assertTrue("PlayerPin.LIKE -> likeCircle()" in player)
        assertTrue("PlayerPin.LIKE -> PlayerActionSegment(" in player.substringAfter("val titleSegment:").substringBefore("val connectedButtons"))
        assertTrue("titlePins = pins[PinPlace.CONNECTED_TITLE]" in player.substringAfter("val connectedButtons").substringBefore("val actionButtons"))

        // Classic's three-dots button is at the end of its circles until moved...
        assertEquals(MenuPlace.TOP, MenuPlaces.defaultFor(CLASSIC))
        assertTrue("if (menuAtTop) menuCircle()" in player.substringAfter("val classicButtons: @Composable RowScope.() -> Unit = {").substringBefore("val titleButtons ="))
        // ...and moved to the bottom it stands under the controls on a tablet's two panes, which have no queue strip
        // to lay it over.
        val tablet = playerQueueLayout(windowHeight = 960.dp, bottomInset = 0.dp, landscape = true, twoPane = true, queueAsButton = false, songLoaded = true, outputRow = true)
        assertEquals(0.dp, tablet.outputRoom)
        assertTrue("else if (menuAtBottom && queueLayout.outputRoom == 0.dp) {" in player)

        // The cast button is one of them on a tablet too, as on a phone: its one column has no corner for the button it
        // had at the top right (TabletPlayerSpacingTest), and there is never a second one.
        assertTrue("val castShown = castLook != null\n" in player)
        assertTrue("cast = castLook.takeIf { castShown })" in player)
        assertEquals(0, Regex("""\bCastButton\(""").findAll(player).count())
    }

    private companion object {
        const val LIKE_BY_DEFAULT = "like is by the title until somebody chooses"
    }
}
