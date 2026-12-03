/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.player

import androidx.compose.ui.unit.dp
import com.dd3boh.outertune.constants.PlayerHorizontalPadding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The player on a tablet on its side, spaced as the upright player is (Mel, 3 Dec 2026: "SPACING!!!! cant you see the
 * album cover is way too close to buttons??"). Measured on the emulator at 1536x960 dp before: the cover touched the top
 * of the screen and stood 5dp over the title's line, the queue's arrow sat in the middle of the screen 4dp under the
 * controls, the queue's title stood 6dp off its songs. Every change is a tablet's own: upright nothing moves. Read from
 * the source, as the other layout tests are: what Compose draws where cannot be looked at on the JVM.
 */
class TabletPlayerSpacingTest {
    private val folder = File("src/main/java/com/dd3boh/outertune")
    private val player = File(folder, "ui/player/Player.kt").readText()
    private val queue = File(folder, "ui/player/Queue.kt").readText()
    private val thumbnail = File(folder, "ui/player/Thumbnail.kt").readText()

    /** The stacked column, which is a tablet's left pane, from its comment to the queue's pane beside it. */
    private val stacked = player.substringAfter("Two panes on a tablet").substringBefore("// The right pane.")

    @Test
    fun `the cover has the swipe strip's room above and below it, 24dp, at every tablet height`() {
        for (height in listOf(600, 800, 960, 1200)) {
            val tablet = playerQueueLayout(windowHeight = height.dp, bottomInset = 0.dp, landscape = true, twoPane = true, queueAsButton = false, songLoaded = true)
            assertEquals("$height dp tall", 24.dp, tablet.artworkPadding)
        }
        val plain = stacked.substringAfter("} else if (!swipeToSkip) {").substringBefore("} else {")
        assertTrue(plain, ".then(if (tabletTwoPane) Modifier.padding(vertical = queueLayout.artworkPadding) else Modifier)" in plain)
        // The strip of covers that swipes to skip had it already, upright as well.
        assertTrue("modifier = Modifier.padding(vertical = queueLayout.artworkPadding)," in stacked)
    }

    @Test
    fun `the cover starts under the same edge as the queue beside it`() {
        assertTrue(stacked, "if (tabletTwoPane) Modifier.weight(1f).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))\n                            else Modifier.weight(1f)" in stacked)
        // The queue's pane: its title under the safe drawing area's top.
        assertTrue("songHeader(Modifier.windowInsetsPadding(InsetsSafeSTE))" in queue)
    }

    @Test
    fun `the cover keeps the gutter at its sides on a tablet, and a phone on its side its 8dp`() {
        assertTrue("padding(horizontal = if (isLandscape && !tabMode && maxSide.isUnspecified) 8.dp else PlayerHorizontalPadding)" in thumbnail)
        assertEquals(32.dp, PlayerHorizontalPadding)
    }

    @Test
    fun `the cast icon stands level with the cover's top, on the gutter`() {
        val at = stacked.indexOf("CastButton(")
        val call = stacked.substring(at, stacked.indexOf("\n                            )", at))
        assertTrue(call, ".padding(top = queueLayout.artworkPadding - IconButtonInset, end = PlayerHorizontalPadding - IconButtonInset)" in call)
        assertTrue("private val IconButtonInset = 12.dp" in player)
    }

    @Test
    fun `the queue's arrow stands under the controls, 36dp below them as upright`() {
        assertTrue("handleUnderPlayer = tabletTwoPane," in player)
        val handle = queue.substringAfter("collapsedContent = {").substringBefore("QueueContent(")
        assertTrue(handle, "verticalAlignment = if (handleUnderPlayer) Alignment.Bottom else Alignment.Top," in handle)
        assertTrue(handle, ".fillMaxWidth(if (handleUnderPlayer) 0.5f else 1f)" in handle)
        // It stands at the foot of the 48dp the pane keeps under the 24dp below the controls: its button's 12dp around the
        // arrow make the 36dp the upright player has between the controls and the arrow.
        assertTrue("private val TabletQueueHandleReserve = 48.dp" in player)
        assertTrue("bottom = if (tabletTwoPane) TabletQueueHandleReserve" in player)
        assertTrue(stacked, "if (!compactPlayer) Spacer(Modifier.height(24.dp))" in stacked)
        assertTrue("handleUnderPlayer: Boolean = false," in queue)
    }

    @Test
    fun `the queue's title lines up with its songs on a tablet, and stays as it was in the sheet`() {
        val header = queue.substringAfter("val songHeader:").substringBefore("Text(")
        assertTrue(header, "if (songsOnly) Modifier.padding(start = 14.dp, top = 20.dp, end = 24.dp, bottom = 8.dp)" in header)
        assertTrue(header, "else Modifier.padding(horizontal = 20.dp, vertical = 8.dp)" in header)
        // Only the tablet's pane asks for the songs alone.
        assertEquals(1, Regex("""songsOnly = true""").findAll(player).count())
        assertTrue(stacked, "if (tabletTwoPane) {" in stacked.substringAfter("val coverBox"))
    }
}
