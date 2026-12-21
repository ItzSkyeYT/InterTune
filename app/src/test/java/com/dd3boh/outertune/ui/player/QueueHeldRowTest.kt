/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.player

import com.dd3boh.outertune.ui.player.QueueHeld.Edge
import com.dd3boh.outertune.ui.player.QueueHeld.Laid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The song playing is held at the edge of a long queue once the list is scrolled away from it (#81,
 * his pick of 5 Nov 2026): at the top under the status bar, or at the bottom over the bar of
 * controls. Numbers from the Pixel 5: rows 176 px tall, 1,764 px of list in clear sight above the
 * glass panel.
 */
class QueueHeldRowTest {
    private val row = 176
    private val bottom = 1764

    /** [count] rows from the [first]th, the first of them starting at [offset]. */
    private fun laid(first: Int, offset: Int, count: Int = 12) = List(count) { Laid(first + it, offset + it * row, row) }

    /** The list with the [playing]th song's row starting at [at], twenty rows on either side of it. */
    private fun edgeWithRowAt(at: Int, playing: Int = 30, top: Int = 0, end: Int = bottom): Edge =
        QueueHeld.edge(laid(playing - 20, at - 20 * row, count = 41), playing, top, end)

    @Test
    fun `a row in full sight is not held`() {
        assertEquals(Edge.NONE, edgeWithRowAt(3 * row))
        assertEquals(Edge.NONE, edgeWithRowAt(500))
    }

    @Test
    fun `a row at rest right against an edge is in sight`() {
        assertEquals(Edge.NONE, edgeWithRowAt(0))
        assertEquals(Edge.NONE, edgeWithRowAt(bottom - row))
    }

    @Test
    fun `a row cut by the top is held there, by a pixel, by half or all but a pixel`() {
        assertEquals(Edge.TOP, edgeWithRowAt(-1))
        assertEquals(Edge.TOP, edgeWithRowAt(-row / 2))
        assertEquals(Edge.TOP, edgeWithRowAt(-row + 1))
    }

    @Test
    fun `a row gone up out of the list is held at the top`() {
        assertEquals(Edge.TOP, QueueHeld.edge(laid(20, -40), playing = 15, top = 0, bottom = bottom))
        assertEquals(Edge.TOP, QueueHeld.edge(laid(16, 0), playing = 15, top = 0, bottom = bottom))
    }

    @Test
    fun `a row going under the bar is held at the bottom, and one gone down out of the list too`() {
        assertEquals(Edge.BOTTOM, edgeWithRowAt(bottom - row + 1))
        assertEquals(Edge.BOTTOM, edgeWithRowAt(bottom - row / 2))
        // All of it under the glass, still laid out there.
        assertEquals(Edge.BOTTOM, edgeWithRowAt(bottom + 20))
        assertEquals(Edge.BOTTOM, QueueHeld.edge(laid(0, 0), playing = 40, top = 0, bottom = bottom))
    }

    @Test
    fun `nothing jumps as the row crosses an edge, and it is never shown twice`() {
        // Every place the row can be, a pixel at a time, from well above the list to well below it.
        val seen = mutableListOf<Edge>()
        for (at in -3 * row..bottom + 3 * row) {
            val edge = edgeWithRowAt(at)
            if (seen.lastOrNull() != edge) seen += edge
            val shownFrom = maxOf(at, 0)
            val shownTo = minOf(at + row, bottom)
            when (edge) {
                // What is left of the row in sight is all under the copy held at the top...
                Edge.TOP -> assertTrue("at $at", shownTo <= 0 + row)
                // ...or under the copy held at the bottom...
                Edge.BOTTOM -> assertTrue("at $at", shownFrom >= bottom - row)
                // ...and with no copy, the whole row is in sight.
                Edge.NONE -> assertTrue("at $at", at >= 0 && at + row <= bottom)
            }
        }
        // Held, then not, then held at the other edge: one change at each edge, no flicker between.
        assertEquals(listOf(Edge.TOP, Edge.NONE, Edge.BOTTOM), seen)
    }

    @Test
    fun `nothing is held in an empty list, before the rows are laid out, or with no song playing`() {
        assertEquals(Edge.NONE, QueueHeld.edge(emptyList(), playing = 15, top = 0, bottom = bottom))
        assertEquals(Edge.NONE, QueueHeld.edge(emptyList(), playing = -1, top = 0, bottom = 0))
        assertEquals(Edge.NONE, QueueHeld.edge(laid(0, -40), playing = -1, top = 0, bottom = bottom))
    }

    @Test
    fun `a list too short to give up a row holds nothing`() {
        val short = row * QueueHeld.MIN_ROWS - 1
        assertEquals(Edge.NONE, edgeWithRowAt(-row / 2, end = short))
        assertEquals(Edge.NONE, QueueHeld.edge(laid(20, 0, count = 3), playing = 15, top = 0, bottom = short))
        assertEquals(Edge.TOP, edgeWithRowAt(-row / 2, end = short + 1))
    }

    @Test
    fun `nothing is held over a search, a selection or another queue, nor while the song playing is the row in hand`() {
        assertTrue(QueueHeld.holds(searching = false, selecting = false, detached = false, inHand = false, placed = true))
        assertFalse(QueueHeld.holds(searching = true, selecting = false, detached = false, inHand = false, placed = true))
        assertFalse(QueueHeld.holds(searching = false, selecting = true, detached = false, inHand = false, placed = true))
        assertFalse(QueueHeld.holds(searching = false, selecting = false, detached = true, inHand = false, placed = true))
        // Under the finger already: held as well, it would show twice.
        assertFalse(QueueHeld.holds(searching = false, selecting = false, detached = false, inHand = true, placed = true))
    }

    @Test
    fun `nothing is held while the queue opens, before it is put at the song playing`() {
        assertFalse(QueueHeld.holds(searching = false, selecting = false, detached = false, inHand = false, placed = false))
        // Put there for the queue playing, by the effect that marks it so once the scroll is done.
        assertTrue(songList.contains("else scrolledFor == \"playing \" + qb.getCurrentQueue()?.id"))
        assertTrue(queue.contains("val showing = \"playing \" + qb.getCurrentQueue()?.id"))
    }

    @Test
    fun `the saved queue shown before the first play holds its song too, at its saved place (#338)`() {
        // Ti-Die, #338: "song clamp not active when current song not playing". After a restart the list is the
        // queue the player will play (movesStoredQueue), shown detached because the player holds nothing yet.
        assertEquals(40, QueueHeld.place(detached = true, saved = 40, playing = -1))
        assertEquals(3, QueueHeld.place(detached = false, saved = 40, playing = 3))
        assertEquals(-1, QueueHeld.place(detached = true, saved = null, playing = 3))
        assertTrue(queue.contains("val playingPlace = QueueHeld.place(detachedHead, detachedPlace, currentWindowIndex)"))
        assertTrue("its own rows, named as the list's", queue.contains("val detachedSongs = remember(detachedQueue, unloadedQueueChanged) { QueueRows.of(detachedQueue?.getCurrentQueueShuffled().orEmpty()) }"))
        // Placed once the list was put at that song, by the effect's own mark for a detached list.
        assertTrue(songList.contains("val placed = if (movesStoredQueue) scrolledFor == \"detached \" + detachedQueue?.id"))
        assertTrue(queue.contains("val showing = \"detached \" + detachedQueue!!.id"))
        // A queue picked from the list to look at is still not held: only the stored one is let through.
        assertTrue(queue.contains("val movesStoredQueue = detachedHead && detachedQueue != null && detachedQueue === fallbackSeed && queueWindows.isEmpty()"))
        assertFalse(QueueHeld.holds(searching = false, selecting = false, detached = true, inHand = false, placed = true))
    }

    private val queue = File("src/main/java/com/dd3boh/outertune/ui/player/Queue.kt").readText()
    private val held = File("src/main/java/com/dd3boh/outertune/ui/player/QueueHeldRow.kt").readText()
    private val songList = queue.substringAfter("val songList: @Composable ColumnScope.(PaddingValues) -> Unit")
        .substringBefore("val searchBar: @Composable ColumnScope.() -> Unit")

    @Test
    fun `the song list holds the playing song over itself, from what is on show and where`() {
        assertTrue(songList.contains("QueueHeld.holds(isSearching, inSelectMode, detachedHead && !movesStoredQueue, playingInHand, placed)"))
        assertTrue(songList.contains("val heldSong = visibleSongs.getOrNull(playingAt)"))
        assertTrue(songList.contains("val heldAt = if (heldSong != null) playingAt else -1"))
        // In the rows' own offsets: the top of the list, and the top of what floats over its foot.
        assertTrue(songList.contains("top = 0,"))
        assertTrue(songList.contains("bottom = info.viewportEndOffset - heldRoomPx,"))
        assertTrue(songList.contains("val heldRoom = maxOf(contentPadding.calculateBottomPadding(), heldBottomRoom)"))
        // Drawn over the list, in the same box, and put where the edge says.
        val box = songList.substringAfter(".movesListFromHeldRow(lazySongsListState, wheel)")
        assertTrue(box.indexOf("LazyColumn(") < box.indexOf("QueueHeldRow("))
        assertTrue(box.contains("Modifier.align(Alignment.TopCenter)"))
        assertTrue(box.contains("Modifier.align(Alignment.BottomCenter).padding(bottom = heldRoom)"))
    }

    @Test
    fun `a tap puts the list where the queue opens, and the menu is the row's own`() {
        assertTrue(songList.contains("lazySongsListState.scrollToWhenLaidOut(heldAt)"))
        assertTrue(songList.contains("showSongMenu(heldSong) }"))
        assertTrue(songList.contains("onClick = { showSongMenu(window) }"))
        assertEquals("one menu for a song's ⋮, wherever it is", 1, Regex("""PlayerMenu\(""").findAll(queue).count())
    }

    @Test
    fun `the held row is the playing row as a bar in its highlight's colour`() {
        val items = File("src/main/java/com/dd3boh/outertune/ui/component/items/Items.kt").readText()
        // The playing row's highlight, which the bar's colour has to match for the two to read as one.
        assertTrue(items.contains("else MaterialTheme.colorScheme.secondaryContainer"))
        assertTrue(held.contains(".background(MaterialTheme.colorScheme.secondaryContainer)"))
        assertTrue(held.contains("isActive = true,"))
        // And while it is held, the row in the list does not: under the bar at the foot it showed the song twice.
        assertTrue(songList.contains("val playingRow = heldEdge == QueueHeld.Edge.NONE && index == playingAt"))
        assertTrue(songList.contains("isActive = playingRow,"))
        assertTrue(held.contains("if (top) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore"))
        assertTrue(held.contains("onClickLabel = stringResource(R.string.queue_held_row_label)"))
    }

    @Test
    fun `in the list the playing row is the held row's bar too, edge to edge, so it keeps its shape as it is held`() {
        // Ti-Die, #testers 23 Nov 2026: "it'd look a little cleaner if the current song highlight box was *always* edge
        // to edge, like it is when clamped up or down, since right now it kind of instantly changes shape".
        // Across the whole row, square, in the held bar's colour, under the row's own rounded highlight (which melts into
        // it as it does into the held bar), and in the row, so it slides with a swipe and moves with a drag.
        assertTrue(songList.contains(".then(if (playingRow) Modifier.background(MaterialTheme.colorScheme.secondaryContainer) else Modifier)"))
        // Over the list's room at its sides too, which the held bar covers (a phone on its side): drawn around the row
        // while it is at rest, from the list's own padding, the row's height and not the Mix's line under it.
        assertTrue(held.contains("internal fun Modifier.playingRowSides("))
        assertTrue(songList.contains("Modifier.playingRowSides(\n                            on = playingRow,"))
        assertTrue(songList.contains("start = contentPadding.calculateStartPadding(listDirection),\n                            end = contentPadding.calculateEndPadding(listDirection),"))
        assertTrue(songList.contains("height = ListItemHeight,"))
        val sides = held.substringAfter("internal fun Modifier.playingRowSides(").substringBefore("\n\n")
        assertTrue(sides, "if (swiped()) return@drawBehind" in sides)
        assertTrue(sides, "layoutDirection == LayoutDirection.Ltr" in sides)
        // One colour for all of it: the held bar, the playing row and its sides, and the band over the songs.
        assertTrue(songList.contains("on = playingRow,\n                            color = MaterialTheme.colorScheme.secondaryContainer,"))
    }

    @Test
    fun `the status bar's room over the songs wears the song's colour, as the held row and the bar at the foot do`() {
        // Ti-Die, #testers 23 Nov 2026: "maybe make this header (which is great btw) have the same accent color as the
        // song/bottom" (his picture: the strip under the clock, over the song held at the top).
        assertTrue(held.contains("internal fun Modifier.queueHeaderBand(color: Color, height: Dp): Modifier"))
        val band = held.substringAfter("internal fun Modifier.queueHeaderBand(").substringBefore("\n\n")
        assertTrue(band, "if (height <= 0.dp) this" in band)
        // The list's top room, only where it is the top of the sheet: not under the search field, whose results keep the
        // room below it; nothing on a phone on its side or with the queues open, where the list has no top room.
        assertTrue(songList.contains("val headerBand = if (isSearching) Modifier else Modifier.queueHeaderBand(MaterialTheme.colorScheme.secondaryContainer, contentPadding.calculateTopPadding())"))
        // On whichever stands in the status bar's room: the room's line on a guest, else the box of the list.
        assertTrue(songList.contains("modifier = headerBand.padding("))
        assertTrue(songList.contains(".then(if (roomLine) Modifier else headerBand)\n                .padding(top = if (roomLine) 0.dp else contentPadding.calculateTopPadding())"))
    }

    @Test
    fun `a drag on the held row moves the list without joining the scrolls handed up to the sheet`() {
        val drag = held.substringAfter("internal fun Modifier.movesListFromHeldRow(list: LazyListState, wheel: QueueWheel? = null): Modifier")
        assertTrue(drag.contains("draggable("))
        assertFalse("a scrollable would take part in the sheet's nested scroll", drag.contains(".scrollable("))
        // The sheet's link stays on the list itself, with the queue wheel's inside it, which only listens: it takes none
        // of a scroll, so the sheet is handed each one as before (QueueWheel).
        assertTrue(songList.contains("modifier = (if (songsScroll != null) Modifier.nestedScroll(songsScroll) else Modifier).nestedScroll(wheel.connection)"))
        val wheel = File("src/main/java/com/dd3boh/outertune/ui/player/QueueWheel.kt").readText()
            .substringAfter("val connection = object : NestedScrollConnection {").substringBefore("\n    }\n")
        assertTrue(wheel, "return Offset.Zero" in wheel)
        assertFalse(wheel, "onPostScroll" in wheel || "onPreFling" in wheel || "onPostFling" in wheel)
    }

    // His report of 21 Dec 2026: "when moving a song around, the 'pinned' song just above the player disappears, and i
    // dont know where i was in the queue". It was let go of while a row was dragged, as the copy sits where a drag scrolls
    // the list and hid the dragged row. It stays now, and the row in hand stops beside it.

    private val h = row.toFloat()

    /** Where the row in hand is drawn, its top at [at] under the finger, with a song held at [top] or [foot]. */
    private fun drawn(at: Float, top: Float = 0f, foot: Float = 0f) =
        at + QueueHeld.beside(at, h, row = h, top = 0f, bottom = bottom.toFloat(), overTop = top, overBottom = foot)

    @Test
    fun `the row in hand is never under the held row, wherever the finger goes, and the held row is never under it`() {
        for (at in -3 * row..bottom + 3 * row) {
            assertTrue("held at the top, the finger at $at", drawn(at.toFloat(), top = 1f) >= h)
            assertTrue("held at the bottom, the finger at $at", drawn(at.toFloat(), foot = 1f) + h <= bottom - h)
        }
    }

    @Test
    fun `the row in hand is under the finger until it reaches the held row, and stops right against it`() {
        for (at in row..bottom - 2 * row) {
            assertEquals(at.toFloat(), drawn(at.toFloat(), top = 1f), 0f)
            assertEquals(at.toFloat(), drawn(at.toFloat(), foot = 1f), 0f)
        }
        assertEquals("against the one at the top", h, drawn(-40f, top = 1f), 0f)
        assertEquals("against the one at the bottom", bottom - 2 * h, drawn(bottom + 40f, foot = 1f), 0f)
        // Nothing held: under the finger everywhere, as it always was.
        for (at in listOf(-300f, 0f, 700f, bottom + 300f)) assertEquals(at, drawn(at), 0f)
    }

    @Test
    fun `as the held row goes, the row in hand glides back under the finger, with no jump`() {
        // The finger over the held row at the bottom, which then comes back in the list: from beside it to the finger.
        val finger = bottom - 0.5f * h
        val steps = (0..20).map { drawn(finger, foot = 1f - it / 20f) }
        assertEquals(bottom - 2 * h, steps.first(), 0.01f)
        assertEquals(finger, steps.last(), 0.01f)
        assertTrue(steps.zipWithNext().all { (a, b) -> b - a in 0f..h * 1.5f / 20 + 0.01f })
        // Let go there instead: the library's own glide from the finger to the row's place and this one add up to one
        // straight way there, from where the row was seen.
        val place = 1200f
        val glide = (0..20).map { 1f - it / 20f }.map { left ->
            val library = (finger - place) * left
            place + library + QueueHeld.beside(finger, h, h, 0f, bottom.toFloat(), 0f, 1f) * left
        }
        assertEquals(bottom - 2 * h, glide.first(), 0.01f)
        assertEquals(place, glide.last(), 0.01f)
        assertTrue("never under the held row on the way", glide.all { it + h <= bottom - h + 0.01f })
    }

    @Test
    fun `the row in hand is known by its key, with the finger's own way down the list`() {
        val hand = QueueHand()
        assertEquals(null, hand.row)
        hand.takes(key = 7, at = 900)
        hand.moves(-120f)
        hand.moves(20f)
        assertEquals(7, hand.row)
        assertEquals(800f, hand.top, 0f)
        // The next one starts from its own place.
        hand.takes(key = 9, at = 350)
        assertEquals(9, hand.row)
        assertEquals(350f, hand.top, 0f)
    }

    @Test
    fun `a drag keeps the song held, by its own row, and only its own row in hand lets go of it`() {
        assertTrue(songList.contains("val playingInHand = dragging && hand.row == visibleSongs.getOrNull(playingAt)?.let(QueueRows::key)"))
        assertFalse("a drag alone lets go of it", songList.contains("!movesStoredQueue, reorderableState.isAnyItemDragging"))
        // The row on screen by its own name, not the player's place for it, which a drag past it leaves behind.
        assertTrue(queue.contains("val playingAt = QueueRows.placeIn(songs, (if (detachedHead) detachedSongs else playerSongs).getOrNull(playingPlace), near = playingPlace)"))
        // The finger's place, from the handle: where the row was as it was taken, then the library's drag, told on.
        assertTrue(songList.contains("?.let { hand.takes(rowKey, it.offset) }"))
        assertTrue(songList.contains("dragGestureDetector = hand.drag,"))
        val drag = File("src/main/java/com/dd3boh/outertune/ui/player/QueueHand.kt").readText().substringAfter("override suspend fun PointerInputScope.detect(")
        assertTrue(drag, Regex("""with\(DragGestureDetector\.Press\) \{\s+this@detect\.detect\(onDragStart, onDragEnd, onDragCancel\) \{ change, by ->\s+onDrag\(change, by\)\s+moves\(by\.y\)""").containsMatchIn(drag))
    }

    @Test
    fun `the row in hand alone is moved, as it is drawn, and a tap on the held row waits until it is let go`() {
        assertTrue(songList.contains("modifier = if (inHand) besideHeld else Modifier,"))
        assertTrue(songList.contains("val inHand by remember(rowKey) { derivedStateOf { hand.row == rowKey } }"))
        val beside = songList.substringAfter("val besideHeld = remember(heldRoomPx, rowPx) {").substringBefore("\n        }\n")
        assertTrue(beside, "Modifier.graphicsLayer {" in beside)
        assertTrue(beside, "translationY =" in beside && "QueueHeld.beside(" in beside && "hand.top" in beside)
        // Each edge on its own, and let go with the drag, at the pace of the library's own drop.
        assertTrue(songList.contains("animateFloatAsState(if (dragging && heldEdge == QueueHeld.Edge.TOP) 1f else 0f, HandGlide"))
        assertTrue(songList.contains("animateFloatAsState(if (dragging && heldEdge == QueueHeld.Edge.BOTTOM) 1f else 0f, HandGlide"))
        assertTrue(queue.contains("private val HandGlide = spring<Float>(stiffness = Spring.StiffnessMediumLow)"))
        // A second finger on the held row does not take the list away from under the first.
        val bar = songList.substringAfter("            QueueHeldRow(").substringBefore("\n            )\n")
        assertTrue(bar, "onShowPlaying = {\n                    if (!dragging) {" in bar)
        assertTrue(bar, "onMenu = { if (!dragging) showSongMenu(heldSong) }," in bar)
    }

    @Test
    fun `under Liquid glass a drag scrolls the list from above the bar, where the song is held, not from under it`() {
        // The list runs on under the glass there: the scroll began with the finger over the bar, past the held row, and
        // a row let go then lay under the glass. Upright only: on its side the bar stands beside the songs.
        val reorder = queue.substringAfter("val reorderableState = rememberReorderableLazyListState(").substringBefore(") { from, to ->")
        assertTrue(reorder, ".union(WindowInsets(bottom = if (listUnderBar && !landscape) barHeight else 0.dp))" in reorder)
        // A row's height at each edge, the held row's: what a drag drops there lands clear of it.
        assertTrue(reorder, "WindowInsets(top = ListItemHeight, bottom = ListItemHeight)" in reorder)
        assertTrue(queue.indexOf("var barHeight by remember") < queue.indexOf("val reorderableState = rememberReorderableLazyListState("))
    }
}
