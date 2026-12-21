/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.utils

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dd3boh.outertune.constants.MiniPlayerHeight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LandscapeTest {

    private fun window(width: Int, height: Int, enabled: Boolean = true) = Landscape(width.dp, height.dp, enabled)

    /** A large phone on its side, the one the layout was drawn on: 997 x 448dp. */
    private val large = window(997, 448)

    /** The same phone upright. */
    private val upright = window(448, 997)

    @Test
    fun `a phone on its side is on its side, whatever its size`() {
        assertTrue(large.active)
        assertTrue(window(891, 412).active)
        assertTrue(window(800, 360).active)
        assertTrue(window(640, 360).active)
    }

    @Test
    fun `nothing upright is on its side`() {
        for (width in 240..840 step 20) {
            for (height in 480..1400 step 40) {
                assertFalse("$width x $height", window(width, height).active)
            }
        }
    }

    @Test
    fun `a tablet keeps the layout it has, whichever way it is held`() {
        assertFalse(window(1280, 800).active)
        assertFalse(window(800, 1280).active)
        assertFalse(window(960, 600).active)
        // Unfolded, and at the smallest width that is called a tablet.
        assertFalse(window(841, 701).active)
        assertFalse(window(1024, 600).active)
    }

    /** The two tablets the tablet pass was drawn on, on their side, 1536 x 960dp and 960 x 600dp, and a 10-inch one. */
    private val tablets = listOf(window(1536, 960), window(960, 600), window(1280, 800))

    @Test
    fun `a tablet on its side is laid out wide, and keeps what only a short window needs as it was`() {
        for (tablet in tablets) {
            assertTrue("${tablet.windowWidth}", tablet.tablet)
            assertTrue("${tablet.windowWidth}", tablet.wide)
            // A slim handle, a dialog shrunk for the keyboard: only for a short window.
            assertFalse("${tablet.windowWidth}", tablet.active)
        }
        // Unfolded on its side, at the smallest width that is called a tablet.
        assertTrue(window(841, 701).tablet)
        // Upright, a tablet keeps the layout it has.
        assertFalse(window(960, 1536).wide)
        assertFalse(window(600, 960).wide)
        assertFalse(window(800, 1280).wide)
        assertFalse(window(1536, 960, enabled = false).wide)
    }

    @Test
    fun `no phone is a tablet, whichever way it is held, so on a phone wide is on its side and nothing more`() {
        for (width in 240..1100 step 7) {
            for (height in 240..1100 step 7) {
                val phone = window(width, height)
                // A phone's short side is under 600dp.
                if (minOf(width, height) >= 600) continue
                assertFalse("$width x $height", phone.tablet)
                assertEquals("$width x $height", phone.active, phone.wide)
            }
        }
        assertFalse(large.tablet)
        assertFalse(upright.tablet)
        assertTrue(large.wide)
        assertFalse(upright.wide)
    }

    @Test
    fun `on a tablet a list is two rows abreast, and a header stands beside its list`() {
        // 1536dp less the rail's 80, and 960dp less the rail: halves of 728 and of 440.
        assertEquals(2, window(1536, 960).listColumns(1456.dp))
        assertEquals(2, window(960, 600).listColumns(880.dp))
        // The cover in a header beside its list keeps its upright size where there is room for it.
        assertEquals(144.dp, window(1536, 960).headerCover(upright = 144.dp, room = 404.dp))
        // A settings page and a card keep the caps a tablet had.
        assertEquals(720.dp, window(1536, 960).readingWidth(720.dp))
        assertEquals(Dp.Infinity, window(1536, 960).cardWidth())
    }

    @Test
    fun `on a tablet the mini player and a menu keep their upright width, the mini player in the middle of the page`() {
        val big = window(1536, 960)
        assertEquals(440.dp, big.panelWidth(1456.dp))
        val (left, width) = big.panelSpan(left = 80.dp, right = 0.dp)
        assertEquals(440.dp, width)
        // In the middle of the page beside the rail, under the search pill, and no longer up against the far edge.
        assertEquals(588.dp, left)
        assertEquals(Pair(300.dp, 440.dp), window(960, 600).panelSpan(left = 80.dp, right = 0.dp))
        // Read from the right, the rail is on the right: the middle of the page still.
        assertEquals(Pair(508.dp, 440.dp), big.panelSpan(left = 0.dp, right = 80.dp, rtl = true))
    }

    @Test
    fun `on his Tab S4 the panel lines up with the search pill, in the middle of the page`() {
        // 2560x1600 px at 2.25 px a dp: 1137.8 x 711.1dp, the rail's 80dp on the left.
        val tab = Landscape((2560 / 2.25f).dp, (1600 / 2.25f).dp)
        assertTrue(tab.floatingMini)
        val (start, width) = tab.panelSpan(left = 80.dp, right = 0.dp)
        assertEquals(440.dp, width)
        assertEquals(388.9f, start.value, 0.05f)
        // Its middle is the page's middle: 220dp of it over the first half, as the docked bar was under both.
        assertEquals(80f + (tab.windowWidth.value - 80f) / 2, (start + width / 2).value, 0.01f)
    }

    @Test
    fun `a tablet's floating panel never leaves the page, on any tablet`() {
        for (windowWidth in 601..1800 step 37) {
            for (height in listOf(600, 711, 800, 960)) {
                if (windowWidth <= height) continue
                val tablet = window(windowWidth, height)
                assertTrue("$windowWidth x $height", tablet.floatingMini)
                for ((left, right) in listOf(80 to 0, 0 to 80, 133 to 0, 80 to 48)) {
                    val (start, width) = tablet.panelSpan(left.dp, right.dp)
                    val label = "$windowWidth x $height, $left, $right"
                    assertTrue(label, start >= left.dp - Dp.Hairline)
                    assertTrue(label, start + width <= (windowWidth - right).dp + Dp.Hairline)
                    assertTrue(label, width <= Landscape.PanelMaxWidth)
                    // As far from the rail as from the far edge.
                    assertEquals(label, start.value - left, windowWidth - right - (start + width).value, 0.01f)
                }
            }
        }
    }

    @Test
    fun `a tablet's mini player floats in the middle of the page unless docked, and a phone's on its side keeps its panel`() {
        // His pick of 20 Dec: B of three, the floating panel. The docked bar he picked on 19 Dec stays a switch away.
        assertFalse(Landscape.DOCKED_MINI_ON_TABLET)
        val tablet = window(1536, 960)
        assertTrue(tablet.floatingMini)
        assertTrue(tablet.panelMini)
        assertFalse(tablet.dockedMini)
        val docked = Landscape(1536.dp, 960.dp, dockedMiniOnTablet = true)
        assertTrue(docked.dockedMini)
        assertFalse(docked.panelMini)
        assertFalse(docked.floatingMini)
        // The switch is a tablet's alone: a phone on its side keeps its panel under the second half, upright nothing
        // floats, and a tablet upright neither.
        for (docks in listOf(true, false)) {
            val side = Landscape(997.dp, 448.dp, dockedMiniOnTablet = docks)
            assertTrue(side.panelMini)
            assertFalse(side.dockedMini)
            assertFalse(side.floatingMini)
            val up = Landscape(448.dp, 997.dp, dockedMiniOnTablet = docks)
            assertFalse(up.panelMini)
            assertFalse(up.dockedMini)
            assertFalse(up.floatingMini)
            assertFalse(Landscape(960.dp, 1536.dp, dockedMiniOnTablet = docks).floatingMini)
            assertFalse(Landscape(600.dp, 960.dp, dockedMiniOnTablet = docks).floatingMini)
        }
    }

    @Test
    fun `a tablet's floating panel stands 8dp over the foot, and the page ends 8dp above it`() {
        assertEquals(8.dp, Landscape.FloatingMiniLift)
        // The page's foot: the gap under the panel, the panel, the same gap above it.
        assertEquals(MiniPlayerHeight + 16.dp, window(1138, 711).miniPlayerRoom)
        assertEquals(80.dp, window(1536, 960).miniPlayerRoom)
        // Everywhere else the mini player's height, as before: a phone either way, a tablet upright, the docked bar.
        assertEquals(MiniPlayerHeight, large.miniPlayerRoom)
        assertEquals(MiniPlayerHeight, upright.miniPlayerRoom)
        assertEquals(MiniPlayerHeight, window(711, 1138).miniPlayerRoom)
        assertEquals(MiniPlayerHeight, Landscape(1138.dp, 711.dp, dockedMiniOnTablet = true).miniPlayerRoom)
        assertEquals(MiniPlayerHeight, Landscape.Upright.miniPlayerRoom)
    }

    @Test
    fun `a stacked header's cover is its column's width, smaller where what is under it would go out of sight`() {
        // 1536x960: the column is 400 wide and the room 820 under Play's 60: the cover is the whole column.
        assertEquals(400, stackedCoverSide(width = 400, room = 820, infoHeight = 156, gap = 16, upright = 144))
        // 960x600: 396 of room under Play: the cover gives way so Play stays in sight.
        assertEquals(224, stackedCoverSide(width = 400, room = 396, infoHeight = 156, gap = 16, upright = 144))
        // An album at 960x600, the mini player a panel (A): 428 of room, 60 of it under the title (Play), 122 the title's.
        assertEquals(230, stackedCoverSide(width = 400, room = 428 - 60, infoHeight = 122, gap = 16, upright = 144))
        // The same, the mini player docked (B): the page ends above the bar, 364 of room.
        assertEquals(166, stackedCoverSide(width = 400, room = 364 - 60, infoHeight = 122, gap = 16, upright = 144))
        // Floating (his B of 20 Dec): the page ends 8dp above the panel, which stands 8dp up: 348 of room.
        assertEquals(150, stackedCoverSide(width = 400, room = 348 - 60, infoHeight = 122, gap = 16, upright = 144))
    }

    @Test
    fun `a stacked header's cover goes back beside the title where above it would be smaller than there`() {
        // A local playlist at 960x600: Play and Mix's two-line row take 154 under the title (12 + 48 + 12 + 82). Above the
        // title the cover would have 136 (A) or 72 (B), less than its 144 beside it: beside it, then, and all in sight.
        assertNull(stackedCoverSide(width = 400, room = 428 - 154, infoHeight = 122, gap = 16, upright = 144))
        assertNull(stackedCoverSide(width = 400, room = 364 - 154, infoHeight = 122, gap = 16, upright = 144))
        // Its size beside the title is never more than the column's width.
        assertEquals(120, stackedCoverSide(width = 120, room = 400, infoHeight = 156, gap = 16, upright = 144))
        assertNull(stackedCoverSide(width = 120, room = 100, infoHeight = 156, gap = 16, upright = 144))
        // At 1536x960 the same playlist keeps the whole column's cover.
        assertEquals(400, stackedCoverSide(width = 400, room = 788 - 154, infoHeight = 122, gap = 16, upright = 144))
    }

    @Test
    fun `a stacked header's column is in the middle of its half, or lines up with the back button where it nearly would`() {
        // 1536x960: the half is 728 and the column 424 with its padding: 152 in, plainly the middle.
        assertEquals(152.dp, stackedColumnStart(half = 728.dp, column = 424.dp))
        // 960x600: the half is 440: in the middle the column would be 8 in, missing the back button's edge by 8. It
        // starts at the half's edge, its content 12 in, as the button's circle is.
        assertEquals(0.dp, stackedColumnStart(half = 440.dp, column = 424.dp))
        // A half barely wider still lines up; one plainly wider is the middle again.
        assertEquals(0.dp, stackedColumnStart(half = 470.dp, column = 424.dp))
        assertEquals(28.dp, stackedColumnStart(half = 480.dp, column = 424.dp))
        // A half narrower than the column's cap: the column is the half.
        assertEquals(0.dp, stackedColumnStart(half = 400.dp, column = 400.dp))
    }

    @Test
    fun `a small window is short without being wide`() {
        assertFalse(window(300, 250).active)
        assertFalse(window(448, 300).active)
        assertFalse(window(599, 479).active)
        assertTrue(window(600, 479).active)
        assertFalse(window(600, 480).active)
    }

    @Test
    fun `with the switch off nothing is on its side`() {
        val off = window(997, 448, enabled = false)
        assertFalse(off.active)
        assertEquals(1, off.listColumns(864.dp))
        assertEquals(864.dp, off.panelWidth(864.dp))
        assertEquals(Pair(133.dp, 864.dp), off.panelSpan(left = 133.dp, right = 0.dp))
        assertEquals(720.dp, off.readingWidth(720.dp))
    }

    @Test
    fun `upright every answer is the one there was before`() {
        var width = 240.dp
        while (width <= 840.dp) {
            assertEquals(1, upright.listColumns(width))
            assertEquals(width, upright.panelWidth(width))
            assertEquals(720.dp, upright.readingWidth(720.dp))
            width += 13.dp
        }
        assertEquals(Pair(0.dp, 448.dp), upright.panelSpan(left = 0.dp, right = 0.dp))
        assertFalse(Landscape.Upright.active)
        assertEquals(1, Landscape.Upright.listColumns(2000.dp))
    }

    @Test
    fun `a list is two rows abreast once each row has a small phone's width`() {
        assertEquals(1, large.listColumns(639.dp))
        assertEquals(2, large.listColumns(640.dp))
        // What is left of 997dp beside the rail and the cutout.
        assertEquals(2, large.listColumns(864.dp))
        // A 640dp phone on its side has 560dp beside the rail: one column, as upright.
        assertEquals(1, window(640, 360).listColumns(560.dp))
    }

    @Test
    fun `a list is never three abreast`() {
        var width = 640.dp
        while (width <= 2000.dp) {
            assertEquals(2, large.listColumns(width))
            width += 40.dp
        }
    }

    @Test
    fun `a floating panel is never wider than it is upright, nor than the room it has`() {
        assertEquals(440.dp, large.panelWidth(864.dp))
        assertEquals(440.dp, large.panelWidth(440.dp))
        assertEquals(300.dp, large.panelWidth(300.dp))
        assertEquals(0.dp, large.panelWidth(0.dp))
    }

    @Test
    fun `the mini player sits under the second half of the page`() {
        // The rail and the cutout take 133dp on the left: 864dp are left, and it has half of them.
        val (left, width) = large.panelSpan(left = 133.dp, right = 0.dp)
        assertEquals(432.dp, width)
        assertEquals(565.dp, left)
        // Up against the far edge.
        assertEquals(997.dp, left + width)
    }

    @Test
    fun `read from the right, the second half is the left one`() {
        // The rail is on the right then, and the page's first half beside it.
        val (left, width) = large.panelSpan(left = 0.dp, right = 133.dp, rtl = true)
        assertEquals(432.dp, width)
        assertEquals(0.dp, left)
    }

    @Test
    fun `the mini player keeps off the first half of the page on every phone`() {
        // A header stands in the first half (HeaderBesideList) with its buttons at the bottom,
        // where a panel in the middle of the page covered them on any phone under 430dp tall.
        for (windowWidth in 780..1000 step 11) {
            for (left in listOf(80, 120, 133)) {
                val (start, width) = window(windowWidth, 384).panelSpan(left.dp, 0.dp)
                val half = (windowWidth - left).dp / 2
                val label = "$windowWidth, $left"
                assertTrue(label, start >= left.dp + half - Dp.Hairline)
                assertTrue(label, width <= half + Dp.Hairline)
                assertTrue(label, width <= Landscape.PanelMaxWidth)
            }
        }
    }

    @Test
    fun `the mini player is over the list's half alone at the two sizes it was drawn on`() {
        // What the rail and the cutout take is 80dp and the cutout's 159 pixels: 133dp on the
        // large phone, 128dp at 897 x 403dp, about a Galaxy S25 Ultra, where a panel in the
        // middle lay over Shuffle and a corner of Play.
        for ((phone, rail) in listOf(large to 133f, window(897, 403) to 127.6f, window(855, 384) to 125.4f)) {
            val (start, width) = phone.panelSpan(left = rail.dp, right = 0.dp)
            val join = rail.dp + (phone.windowWidth - rail.dp) / 2
            assertEquals(join.value, start.value, 0.01f)
            assertEquals(phone.windowWidth.value, (start + width).value, 0.01f)
        }
    }

    @Test
    fun `a header's cover gives way to the column beside it, and only on its side`() {
        // Half of 897dp less the rail is 385dp: less the paddings and five buttons, 109dp.
        assertEquals(109.dp, window(897, 403).headerCover(upright = 144.dp, room = 109.dp))
        // Room to spare: the size it has upright, and never more.
        assertEquals(144.dp, large.headerCover(upright = 144.dp, room = 156.dp))
        // Down to two thirds of its size, and with less room than that it is not made smaller
        // still: it keeps its size and the column goes under it as before.
        assertEquals(96.dp, window(855, 384).headerCover(upright = 144.dp, room = 96.dp))
        assertEquals(144.dp, window(800, 360).headerCover(upright = 144.dp, room = 61.dp))
        // Upright, with the flag off, and where the header is above its list, nothing changes.
        assertEquals(144.dp, upright.headerCover(upright = 144.dp, room = 109.dp))
        assertEquals(144.dp, window(897, 403, enabled = false).headerCover(upright = 144.dp, room = 109.dp))
        assertEquals(144.dp, window(897, 403).headerCover(upright = 144.dp, room = Dp.Unspecified))
    }

    @Test
    fun `where the page is one column the mini player is in the middle of it`() {
        // A 640dp phone on its side has 560dp beside the rail: no halves, as for its lists.
        val (left, width) = window(640, 360).panelSpan(left = 80.dp, right = 0.dp)
        assertEquals(440.dp, width)
        assertEquals(140.dp, left)
    }

    @Test
    fun `the mini player never leaves the room it has`() {
        for (windowWidth in 600..1400 step 23) {
            for (left in listOf(0, 80, 133)) {
                for (right in listOf(0, 48)) {
                    val (start, width) = window(windowWidth, 400).panelSpan(left.dp, right.dp)
                    val label = "$windowWidth, $left, $right"
                    assertTrue(label, start >= left.dp)
                    assertTrue(label, start + width <= (windowWidth - right).dp + Dp.Hairline)
                    assertTrue(label, width <= Landscape.PanelMaxWidth)
                }
            }
        }
    }

    @Test
    fun `the window is as wide as what is laid out, where the system's number is wider`() {
        // A Pixel 5 on its side, Android 14: the system gives 2340 px for the window, and it is
        // laid out 2204 wide, clear of the camera on the left.
        assertEquals(2204, Landscape.laidOutWidth(container = 2340, laidOut = 2204))
        // Nothing laid out yet, or the same width: the system's number.
        assertEquals(2340, Landscape.laidOutWidth(container = 2340, laidOut = 0))
        assertEquals(2340, Landscape.laidOutWidth(container = 2340, laidOut = 2340))
        // A width wider than the window is one from before a turn, and is not believed.
        assertEquals(1080, Landscape.laidOutWidth(container = 1080, laidOut = 2204))
    }

    @Test
    fun `on a phone whose window stops short of the camera the mini player ends where the window does`() {
        // The Pixel 5: 801.5dp laid out, the rail's 80dp on its left, nothing on its right.
        val (start, width) = Landscape(801.5.dp, 393.dp).panelSpan(left = 80.dp, right = 0.dp)
        assertEquals(801.5f, (start + width).value, 0.01f)
        assertEquals(360.75f, width.value, 0.01f)
        // Measured against the 851dp the system gave, it ended 49.5dp past the edge of what was
        // laid out, and its Next button with it.
        val (wrongStart, wrongWidth) = Landscape(851.dp, 393.dp).panelSpan(left = 80.dp, right = 0.dp)
        assertEquals(851f, (wrongStart + wrongWidth).value, 0.01f)
    }

    @Test
    fun `insets wider than the window leave nothing, not less than nothing`() {
        val (_, width) = window(600, 400).panelSpan(left = 400.dp, right = 400.dp)
        assertEquals(0.dp, width)
    }

    @Test
    fun `a page of settings is narrower on its side, and never wider than its own cap`() {
        assertEquals(600.dp, large.readingWidth(720.dp))
        assertEquals(480.dp, large.readingWidth(480.dp))
    }

    @Test
    fun `a card alone on its line is a page of settings wide on its side, and uncapped anywhere else`() {
        assertEquals(600.dp, large.cardWidth())
        assertEquals(600.dp, window(897, 403).cardWidth())
        assertEquals(Dp.Infinity, upright.cardWidth())
        assertEquals(Dp.Infinity, window(1280, 800).cardWidth())
        assertEquals(Dp.Infinity, window(997, 448, enabled = false).cardWidth())
    }
}
