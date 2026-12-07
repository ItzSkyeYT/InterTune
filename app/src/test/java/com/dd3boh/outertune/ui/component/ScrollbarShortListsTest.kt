/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.component

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.max
import kotlin.math.min

/**
 * Long screenshots on his S25U, 6 Dec 2026: One UI's Scroll capture stitched Home, Settings and a long playlist, and
 * not an album. One UI never asks the app (LongScreenshots.kt answers Android's own "Capture more"): it drags the
 * list about 550 px, waits for it to settle, takes a screenshot and matches it to the one before row by row, and
 * stitches only where at least 372 px in a row are alike. The scrollbar's thumb is hidden in the first screenshot,
 * taken at rest, and shown in every one after a drag. On a short list it was most of the track, and the album had
 * 240 px alike. A list under four screens now has no thumb (ScrollbarGeometry.offersThumb), as Android's own fast
 * scroll has none; and every thumb is a tenth of the track (ScrollbarGeometry.THUMB), as a long list's always was: on
 * a list of four to ten screens it was its share, up to a quarter, and lost the pages where it stood in the middle of
 * what two screenshots share. The fakes are in ScrollbarFakes.kt: a Pixel 5's measures, 2340 px tall like his phone,
 * 1619 px of content between the bars.
 */
class ScrollbarShortListsTest {

    /** An album: the cover and its buttons, the sort line, then the songs. */
    private fun album(songs: Int) = FakeList(listOf(330f, 48f) + List(songs) { 64f })

    /** A playlist: its header, the sort line, then the songs. */
    private fun playlist(songs: Int) = FakeList(listOf(260f, 48f) + List(songs) { 64f })

    /** Library > Songs: the filter line and the sort line, then the songs. */
    private fun librarySongs(songs: Int) = FakeList(listOf(56f, 48f) + List(songs) { 64f })

    /** Library > Albums as a grid: the filter and sort lines, then lines of three albums. */
    private fun albumsGrid(lines: Int) = FakeGrid(columns = 3, headersDp = listOf(56f, 48f), items = lines * 3, lineDp = 230f)

    private val shortLists = mapOf<String, () -> FakeScrollable>(
        "album of 6" to { album(6) },
        "album of 13" to { album(13) },
        "album of 25" to { album(25) },
        "playlist of 10" to { playlist(10) },
        "playlist of 25" to { playlist(25) },
        "Library Songs of 30" to { librarySongs(30) },
        "Albums grid of 8 lines" to { albumsGrid(8) },
    )

    /** Four to ten screens: a thumb, as long as a long list's. */
    private val mediumLists = mapOf<String, () -> FakeScrollable>(
        "playlist of 45" to { playlist(45) },
        "playlist of 60" to { playlist(60) },
        "album of 60" to { album(60) },
        "Library Songs of 70" to { librarySongs(70) },
        "Albums grid of 15 lines" to { albumsGrid(15) },
    )

    private val longLists = mapOf<String, () -> FakeScrollable>(
        "playlist of 300" to { playlist(300) },
        "Library Songs of 400" to { librarySongs(400) },
        "Library Songs of 2000" to { librarySongs(2000) },
        "Albums grid of 40 lines" to { albumsGrid(40) },
    )

    /** How many screens of content the list has. */
    private fun screens(list: FakeScrollable) = (list.maxScroll + list.contentPx) / list.contentPx

    private fun geometry(list: FakeScrollable) = requireNotNull(ScrollbarGeometry.of(list.snapshot())) { "nothing to scroll" }

    /** The thumb as the scrollbar draws it, top and bottom as parts of the track; null for a list that has none. */
    private fun drawn(g: ScrollbarGeometry, s: ScrollbarSnapshot): ClosedFloatingPointRange<Float>? =
        if (g.offersThumb) g.thumbTop(s).let { it..(it + g.thumbFrac) } else null

    /** The thumb as it was before 7 Dec 2026: on every list that scrolls, as long as the list's share on screen. */
    private fun asItWas(g: ScrollbarGeometry, s: ScrollbarSnapshot): ClosedFloatingPointRange<Float> {
        val length = (g.visibleRows / (g.lastIndex + 1)).coerceIn(0.1f, 1f)
        val top = g.thumbTop(s) / g.maxThumbTop * (1f - length)
        return top..(top + length)
    }

    /**
     * One UI's Scroll capture of [list] from its top to its end, a drag of [dragPx] a page. The first screenshot has no
     * thumb, and every later one the [thumb] the list shows there. Two screenshots share the content area less the
     * drag, the bars over the list being left out; a row with the thumb in either one is not alike. Returns the fewest
     * rows alike in a row on any page, what One UI's log calls maxMatchedHeight.
     */
    private fun worstPage(
        list: FakeScrollable,
        dragPx: Float = DRAG_PX,
        thumb: (ScrollbarGeometry, ScrollbarSnapshot) -> ClosedFloatingPointRange<Float>? = this::drawn,
    ): Int {
        val track = list.contentPx.toFloat()
        var before: ClosedFloatingPointRange<Float>? = null
        var worst = Int.MAX_VALUE
        while (list.pos < list.maxScroll) {
            val from = list.pos
            list.scrollBy(dragPx)
            val moved = (list.pos - from).toInt()
            val s = list.snapshot()
            val now = thumb(requireNotNull(ScrollbarGeometry.of(s)), s)?.let { (it.start * track)..(it.endInclusive * track) }
            var run = 0
            var best = 0
            for (y in 0 until list.contentPx - moved) {
                val alike = now?.contains(y.toFloat()) != true && before?.contains((y + moved).toFloat()) != true
                run = if (alike) run + 1 else 0
                best = max(best, run)
            }
            worst = min(worst, best)
            before = now
        }
        return worst
    }

    @Test
    fun `a list under four screens has no thumb wherever it is, and a longer one keeps it`() {
        for ((what, make) in shortLists) {
            val list = make()
            assertTrue("$what is ${"%.1f".format(screens(list))} screens", screens(list) in 1.1..4.0)
            for (at in listOf(0.0, 0.3, 0.6, 1.0)) {
                list.scrollBy((at * list.maxScroll - list.pos).toFloat())
                assertFalse("$what, ${(at * 100).toInt()}% down, has a thumb", geometry(list).offersThumb)
            }
        }
        for ((what, make) in mediumLists + longLists) {
            val list = make()
            assertTrue("$what is ${"%.1f".format(screens(list))} screens", screens(list) > 4.5)
            for (at in listOf(0.0, 0.3, 0.6, 1.0)) {
                list.scrollBy((at * list.maxScroll - list.pos).toFloat())
                assertTrue("$what, ${(at * 100).toInt()}% down, has no thumb", geometry(list).offersThumb)
            }
        }
    }

    @Test
    fun `One UI finds enough alike on every page of a list of any length`() {
        for ((what, make) in shortLists + mediumLists + longLists) {
            val worst = worstPage(make())
            assertTrue("$what: $worst px alike on its worst page, One UI needs $NEED", worst >= NEED)
        }
        // A drag that glides on further after the finger leaves: the pages share less.
        for ((what, make) in shortLists + mediumLists) {
            val worst = worstPage(make(), dragPx = 700f)
            assertTrue("$what, 700 px a page: $worst px alike on its worst page, One UI needs $NEED", worst >= NEED)
        }
    }

    @Test
    fun `the thumb as it was spoils the short lists, and the longer ones once a drag glides on`() {
        // The arithmetic above against the thumb before this change: it must find what his S25U found, or it proves nothing.
        for ((what, make) in shortLists) {
            val worst = worstPage(make(), thumb = this::asItWas)
            assertTrue("$what with the thumb as it was: $worst px alike on its worst page, not under $NEED", worst < NEED)
        }
        // A list of four to ten screens lost a page of its capture once the drag glided on to 700 px (a quarter of the
        // track for a playlist of 45 lost one at 550 already).
        assertTrue(worstPage(playlist(45), thumb = this::asItWas) < NEED)
        for ((what, make) in mediumLists.filterKeys { it != "Library Songs of 70" }) {
            val worst = worstPage(make(), dragPx = 700f, thumb = this::asItWas)
            assertTrue("$what with the thumb as it was, 700 px a page: $worst px alike on its worst page, not under $NEED", worst < NEED)
        }
    }

    @Test
    fun `no scroll shows the thumb of a list too short for one`() {
        val code = File("src/main/java/com/dd3boh/outertune/ui/component/ScrollBar.kt").readText()
            .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("""//[^\n]*"""), "")
        assertTrue(
            "the thumb is not offered by the list's own measure",
            Regex("""val offered by remember\(list\)\s*\{\s*derivedStateOf\s*\{\s*atRest\?\.offersThumb == true\s*}\s*}""").containsMatchIn(code),
        )
        assertTrue(
            "a scroll shows the thumb of any list",
            Regex("""val shown = held != null \|\| \(list\.isScrolling && offered\)""").containsMatchIn(code),
        )
        assertTrue(
            "a list too short for a thumb still lays one out",
            Regex("""if \(held == null && letGo == null && \(atRest == null \|\| \(!offered && !touchable\)\)\) return""").containsMatchIn(code),
        )
    }

    private companion object {
        /** One UI's drag for a page of a long screenshot, from his S25U's log: "dragDistance(~550)". */
        const val DRAG_PX = 550f

        /** The least it stitches: "minOverlappedAreaHeight = 372". */
        const val NEED = 372
    }
}
