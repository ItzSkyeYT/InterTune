/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.player

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The player on a tablet on its side as one column, as the leading apps lay it out (Mel, 3 Dec 2026: "SPACING!!!! cant you
 * see the album cover is way too close to buttons??"). Measured on the emulator before: the cover touched the top of the
 * screen and stood 5dp over the title's line, the title and the seek bar ran 32dp from the pane's sides past a cover 40dp
 * in, the queue's arrow sat in the middle of the screen 4dp under the controls. Now the cover is as big as the height
 * allows, the title's line, the seek bar and the controls share its edges, and the column stands in the middle of its half
 * with 16dp at the least above and below it and 24dp at its sides. 19 Dec 2026 (his "THE ALBUM SIZE AND BUTTON PROPORTIONS
 * IS FUCKING TERRIBLE ON THE LEFT COLUMN", then B of two pictures): the controls a tenth smaller, the gaps tighter and the
 * queue's arrow under the queue, so the cover is half again as big. Every change is a tablet's own: upright nothing moves.
 * Partly read from the source, as the other layout tests are: what Compose draws where cannot be looked at on the JVM.
 */
class TabletPlayerSpacingTest {
    private val folder = File("src/main/java/com/dd3boh/outertune")
    private val player = File(folder, "ui/player/Player.kt").readText()
    private val queue = File(folder, "ui/player/Queue.kt").readText()
    private val thumbnail = File(folder, "ui/player/Thumbnail.kt").readText()

    /** The tablet's column, from its condition to the phone's column after it. */
    private val tablet = player.substringAfter("                    if (tabletTwoPane) {\n                        /**").substringBefore("} else Column(")

    private val sizes = playerControlSizes(landscapePlayer = false, compact = false, tablet = true)
    private val classic = tabletControlsEstimate(connected = false, sizes = sizes)
    private val connected = tabletControlsEstimate(connected = true, sizes = sizes)

    /** Under the cover: the gap and the controls. The queue's arrow is under the queue's pane. */
    private fun under(controls: androidx.compose.ui.unit.Dp) = TabletCoverGap + controls

    @Test
    fun `the controls are counted as the emulator measured them`() {
        // 52 the title's line, 48 the seek bar, 16 its times, 4 the gap, 64 the play button; Connected's row 12 + 36 more.
        assertEquals(184.dp, classic)
        assertEquals(232.dp, connected)
        assertEquals(24.dp, TabletColumnGap)
        assertEquals(16.dp, TabletColumnRoom)
        assertEquals(20.dp, TabletCoverGap)
        assertEquals(0.9f, TabletSegmentScale)
    }

    @Test
    fun `on a Tab S4 on its side the cover is half again as big as the merged branch had it, in Connected`() {
        // 2560x1600 at 360dpi: 1138x711dp, a half of 569, the status bar and the gesture bar about 48dp of the height. With
        // Connected the 3 Dec column was 243dp on the emulator; B, his pick of 19 Dec 2026, drew it at 368dp.
        val k = tabletColumn(paneWidth = 569.dp, paneHeight = 663.dp, under = under(connected), controlsMin = transportMinWidth(sizes.playButton, 4))
        assertEquals(379.dp, k.cover)
        assertEquals(k.cover, k.width)
        assertEquals(16.dp, k.room)
    }

    @Test
    fun `at 1536x960 the column is as wide as its cover, with 16dp at the least above and below`() {
        val c = tabletColumn(paneWidth = 768.dp, paneHeight = 960.dp, under = under(classic), controlsMin = transportMinWidth(sizes.playButton, 4))
        assertEquals("as wide as the pane allows", 720.dp, c.cover)
        assertEquals(c.cover, c.width)
        assertEquals(18.dp, c.room)
        val k = tabletColumn(paneWidth = 768.dp, paneHeight = 960.dp, under = under(connected), controlsMin = transportMinWidth(sizes.playButton, 4))
        assertEquals(676.dp, k.cover)
        assertEquals(k.cover, k.width)
        assertEquals(16.dp, k.room)
    }

    @Test
    fun `at 960x600 the cover is now as wide as the controls need, in both styles`() {
        val min = transportMinWidth(sizes.playButton, 4)
        assertEquals("four slots of 56dp, the play button and its gaps", 304.dp, min)
        assertEquals("with the seek buttons", 416.dp, transportMinWidth(sizes.playButton, 6))
        val c = tabletColumn(paneWidth = 480.dp, paneHeight = 600.dp, under = under(classic), controlsMin = min)
        assertEquals(364.dp, c.cover)
        assertEquals(c.cover, c.width)
        val k = tabletColumn(paneWidth = 480.dp, paneHeight = 600.dp, under = under(connected), controlsMin = min)
        assertEquals(316.dp, k.cover)
        assertEquals(k.cover, k.width)
        assertEquals(16.dp, k.room)
        // With the seek buttons the controls still need more, and the cover stands in their middle.
        val s = tabletColumn(paneWidth = 480.dp, paneHeight = 600.dp, under = under(connected), controlsMin = transportMinWidth(sizes.playButton, 6))
        assertEquals(416.dp, s.width)
        assertEquals(316.dp, s.cover)
    }

    @Test
    fun `the room is the same above and below, never under 16dp, and the column never wider than the pane allows`() {
        for (w in listOf(480, 600, 768, 900, 1280)) for (h in listOf(600, 720, 800, 960, 1200)) for (controls in listOf(classic, connected)) {
            val c = tabletColumn(paneWidth = w.dp, paneHeight = h.dp, under = under(controls), controlsMin = transportMinWidth(sizes.playButton, 4))
            assertTrue("$w x $h", c.room >= 16.dp)
            assertTrue("$w x $h", c.width <= (w - 48).dp)
            assertTrue("$w x $h", c.width >= c.cover)
            // Above and below are the same: what the cover and the rest leave, halved.
            assertEquals("$w x $h", h.toFloat(), (c.cover + under(controls) + c.room * 2).value, 0.01f)
        }
    }

    @Test
    fun `the tablet lays the column out from it, every part of it as wide as the column`() {
        assertTrue(tablet, "val column = tabletColumn(" in tablet)
        assertTrue(tablet, ".width(column.width)" in tablet)
        // The cover a square in the middle of a box the column's width, where the lyrics have that width.
        assertTrue(tablet, "coverBox(Modifier.size(width = column.width, height = column.cover))" in tablet)
        assertTrue(tablet, ".onSizeChanged { controlsHeight = with(density) { it.height.toDp() } }" in tablet)
        assertTrue(tablet, "controlsContent(controlsFor)" in tablet)
        // Connected's buttons a tenth smaller there, as the transport is.
        assertTrue(tablet, "CompositionLocalProvider(LocalPlayerSegmentScale provides TabletSegmentScale) {" in tablet)
        assertTrue(tablet, "Spacer(Modifier.height(TabletCoverGap))" in tablet)
        assertTrue(tablet, "under = TabletCoverGap + controlsHeight," in tablet)
        assertTrue("val controlSizes = playerControlSizes(landscapePlayer = landscapePlayer, compact = compactPlayer, tablet = tabletTwoPane)" in player)
        assertTrue(tablet, ".windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical))" in tablet)
        assertTrue(tablet, ".shrinkToFitHeight()" in tablet)
        // Nothing under the cover has a gutter of its own there: the title's line, the seek bar and the controls keep the
        // cover's edges. The cover fills the box it is given.
        assertTrue("tabletTwoPane -> 0.dp" in player)
        assertTrue(Regex("""tabMode -> 0\.dp\s+isLandscape && maxSide\.isUnspecified -> 8\.dp""").containsMatchIn(thumbnail))
    }

    @Test
    fun `the queue's arrow stands under the queue's pane, the list ending above it, and the sheet has no strip on a tablet`() {
        // Not in the player's column any more: the cover has that height (19 Dec 2026).
        assertFalse(tablet, "Icons.Rounded.ExpandLess" in tablet)
        val pane = player.substringAfter("// The right pane.").substringBefore("QueueSheet(")
        assertTrue(pane, "queueSheetState.expandSoft()" in pane)
        assertTrue(pane, "imageVector = Icons.Rounded.ExpandLess," in pane)
        assertTrue(pane, ".align(Alignment.BottomCenter)" in pane)
        assertTrue(pane, ".padding(bottom = TabletQueueArrowRoom)" in pane)
        assertTrue(pane, "val queueArrow = queueLayout.showHandle" in pane)
        assertTrue("showHandle = queueLayout.showHandle && !tabletTwoPane," in player)
        assertTrue("dismissedBound = if (tabletTwoPane) 0.dp else queueLayout.sheetDismissed," in player)
        assertTrue("collapsedBound = if (tabletTwoPane) 0.dp else queueLayout.sheetCollapsed," in player)
    }

    @Test
    fun `lyrics in a tablet's small cover box keep their fades to a quarter of its height`() {
        // At 960x600 dp in Connected the box is 183dp tall: 64dp of fade at each end left one line in sight.
        assertEquals(2, Regex("""smallWindow = compactPlayer \|\| tabletTwoPane,""").findAll(player).count())
        assertEquals(45.75f, com.dd3boh.outertune.ui.component.lyricsFadeLength(183.dp, smallWindow = true).value, 0.01f)
        assertEquals(64.dp, com.dd3boh.outertune.ui.component.lyricsFadeLength(589.dp, smallWindow = true))
    }

    @Test
    fun `a tablet keeps its status bar and taskbar with the player open, and the screen still stays on while it plays`() {
        // His answer of 3 Dec 2026: the bars stay on a tablet; a phone on its side hides them as before.
        assertTrue("val hideBars = immersiveLandscape && !LocalLandscape.current.tablet" in player)
        // 0.14's choice to hide only the status bar comes after it: a tablet's bars stay either way.
        assertTrue("DisposableEffect(hideBars, statusBarHidden) {" in player)
        assertTrue("        when {\n            hideBars -> {" in player)
        assertTrue("val statusBarHidden = Unreleased.PLAYER_HIDE_STATUS_BAR && hideStatusBar && openFully && !immersiveLandscape" in player)
        assertFalse("DisposableEffect(immersiveLandscape)" in player)
        // Lean-back itself, and the screen kept on by it, are as they were.
        assertTrue("            !isLandscape -> false\n            state.isExpanded -> true" in player)
        assertTrue("val landscapeKeepAwake = immersiveLandscape && isPlaying" in player)
        // The rule the layout goes by: 600dp or more on the short side, on its side.
        assertTrue(com.dd3boh.outertune.ui.utils.Landscape(1536.dp, 960.dp).tablet)
        assertTrue(com.dd3boh.outertune.ui.utils.Landscape(960.dp, 600.dp).tablet)
        assertFalse(com.dd3boh.outertune.ui.utils.Landscape(997.dp, 448.dp).tablet)
        // With the bars there the column still stands in the middle of what they leave (safe drawing, above and below).
        assertTrue(tablet, ".windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical))" in tablet)
    }

    /**
     * His B of 20 Dec 2026 (refresh-1219/tab-1220/mock-bar-sheet.jpg), after the docked bar on his Tab S4: "i dont like the
     * wide player bar... it looks badly optimised". The mini player floats in the middle of the page at a phone's width, a
     * little above the foot, the page going on around it; the docked bar stays one switch away (DOCKED_MINI_ON_TABLET).
     */
    @Test
    fun `a tablet's mini player floats in the middle of the page, and the docked bar stays a switch away`() {
        assertTrue("val miniPlayerSpan = if (landscapeWindow.panelMini) {" in player)
        assertTrue("collapsedSolid = landscapeWindow.dockedMini," in player)
        // Floating, the sheet paints nothing under the panel or beside it: the page shows, with no strip and no fade.
        assertTrue("collapsedBackgroundColor = if ((liquidGlass && LocalAppBackdrop.current != null) || LocalPlainDock.current || landscapeWindow.floatingMini) Color.Transparent" in player)
        // And the player grows out of it: out of the pane the mini player draws, the glass's or the plain one's as on a
        // phone, or the tablet's own panel.
        assertTrue("floatingPane = if (landscapeWindow.floatingMini) miniPane() else null," in player)
        val mini0 = File(folder, "ui/player/MiniPlayer.kt").readText()
        assertTrue("if (LocalAppBackdrop.current != null || LocalPlainDock.current) FloatingPane(insetX = 8.dp, insetY = 2.dp, radius = 24.dp)" in mini0)
        assertTrue("else FloatingPane(insetX = 0.dp, insetY = 0.dp, radius = TabletPanelCorner)" in mini0)
        assertEquals(2, Regex(Regex.escape(".padding(horizontal = 8.dp, vertical = 2.dp)")).findAll(mini0).count())
        assertTrue("val glassShape = RoundedCornerShape(24.dp)" in mini0)
        assertTrue("val glassOn = glass != null" in mini0 && "val glass = rememberGlassSpec()" in mini0)
        val mini = File(folder, "ui/player/MiniPlayer.kt").readText()
        assertTrue("val placedBySheet = LocalLandscape.current.panelMini" in mini)
        assertTrue(".then(if (docked) Modifier.wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = Landscape.PanelMaxWidth) else Modifier)" in mini)
        // Without glass or the plain pane, the panel of its own: the bar's colour, a hairline round it, 16dp corners.
        assertTrue("val tabletPanel = LocalLandscape.current.floatingMini && !floats" in mini)
        assertTrue("internal val TabletPanelCorner = 16.dp" in mini)
        assertTrue("internal val TabletPanelShape = RoundedCornerShape(TabletPanelCorner)" in mini)
        assertTrue(".background(MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp), TabletPanelShape)" in mini)
        assertTrue(".border(1.dp, MaterialTheme.colorScheme.outlineVariant, TabletPanelShape)" in mini)
        val main = File(folder, "MainActivity.kt").readText()
        assertTrue("dockedMiniOnTablet = Landscape.DOCKED_MINI_ON_TABLET)" in main)
        assertFalse("the trial switch for the pictures is gone with his pick", "tabletMiniTrial" in main)
        // Floating, the panel stands a little above the gesture bar, and the page's foot leaves room for it and a gap above.
        assertTrue("else if (landscape.floatingMini) Landscape.FloatingMiniLift" in main)
        assertTrue("if (!playerBottomSheetState.isDismissed) bottom += miniPlayerRoom" in main)
        assertTrue("val miniPlayerRoom = landscape.miniPlayerRoom" in main)
        val keys = main.substringAfter("val playerAwareWindowInsets =").substringBefore(") {")
        assertTrue(keys, "miniPlayerRoom" in keys)
        // Docked, the bar's corners are square where it meets the window's edges, rounding only as it is drawn up.
        val sheet = File(folder, "ui/component/BottomSheet.kt").readText()
        assertTrue("if (collapsedSolid) Modifier.graphicsLayer {" in sheet)
        assertTrue("val radius = if (state.isExpanded) 0.dp else 16.dp * (state.progress * 8f).coerceIn(0f, 1f)" in sheet)
        // Docked, the page ends where the bar starts: no gap under it to run on into.
        assertTrue("else if (landscape.dockedMini) 0.dp" in main)
        // Docked or floating, the mini player stands over a header's half too, and that half ends above it.
        val landscape = File(folder, "ui/utils/Landscape.kt").readText()
        assertTrue("val bottom = if (LocalLandscape.current.tablet) LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom)" in landscape)
    }

    /**
     * Docked (B of 19 Dec), the bar has no edge of its own for the line to end at, and across its whole 440dp the line stuck
     * out 12dp past the cover and 17.5dp past the Next arrow (3 Dec 2026). It runs under the song and its buttons only now:
     * the cover's edge is 6dp + 6dp in, the arrow's 12dp (its button round the icon) + 5.5dp (the arrow in its icon). The
     * tablet's floating panel has the same line, 2dp above its foot, clear of its hairline and its rounded corners.
     */
    @Test
    fun `docked, the mini player's line runs under its song and its buttons only`() {
        val mini = File(folder, "ui/player/MiniPlayer.kt").readText()
        assertTrue("internal val DockedLineStart = 12.dp" in mini)
        assertTrue("internal val DockedLineEnd = 17.5.dp" in mini)
        assertTrue("docked || tabletPanel -> if (coverOnRight) Modifier.absolutePadding(left = DockedLineEnd, right = DockedLineStart)" in mini)
        assertTrue("else Modifier.absolutePadding(left = DockedLineStart, right = DockedLineEnd)" in mini)
        assertTrue(".then(if (tabletPanel) Modifier.padding(bottom = TabletPanelLineLift) else Modifier)" in mini)
        assertTrue("internal val TabletPanelLineLift = 2.dp" in mini)
        // What the two numbers are measured from: the cover's paddings, and the arrow's place in its 24dp icon.
        assertTrue("modifier = Modifier.padding(horizontal = 6.dp)" in mini)
        assertTrue(".padding(6.dp)\n                .size(48.dp)" in mini)
        val next = File("src/main/res/drawable/skip_next.xml").readText()
        assertTrue(next, "android:viewportWidth=\"960\"" in next && "L740,240" in next && "M220,720" in next)
        // The panel (A) keeps its line as it was: across the panel, inset only on glass.
        assertTrue("floats -> Modifier.padding(horizontal = 20.dp)" in mini)
    }

    @Test
    fun `upright nothing moved`() {
        val phone = player.substringAfter("} else Column(").substringBefore("// The right pane.")
        assertTrue(phone, ".padding(bottom = queueReserve - queueLayout.outputRoom)" in phone)
        assertTrue(phone, "coverBox(Modifier.weight(1f))" in phone)
        assertTrue(phone, "if (!compactPlayer) Spacer(Modifier.height(24.dp))" in phone)
        // The strip of covers that swipes to skip keeps its room upright.
        assertTrue("modifier = Modifier.padding(vertical = if (tabletTwoPane) 0.dp else queueLayout.artworkPadding)," in player)
    }

    @Test
    fun `the queue's title lines up with its songs on a tablet, and stays as it was in the sheet`() {
        val header = queue.substringAfter("val songHeader:").substringBefore("Text(")
        assertTrue(header, "if (songsOnly) Modifier.padding(start = 14.dp, top = 20.dp, end = 24.dp, bottom = 8.dp)" in header)
        assertTrue(header, "else Modifier.padding(horizontal = 20.dp, vertical = 8.dp)" in header)
        // Only the tablet's pane asks for the songs alone.
        assertEquals(1, Regex("""songsOnly = true""").findAll(player).count())
    }
}
