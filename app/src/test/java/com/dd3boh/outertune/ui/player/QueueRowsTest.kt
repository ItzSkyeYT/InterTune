/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.player

import com.dd3boh.outertune.extensions.move
import com.dd3boh.outertune.models.MediaMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The queue's rows keep their names when the queue changes round them, and the menu its state when the song does. */
class QueueRowsTest {
    private fun song(id: String, uid: Double) = MediaMetadata(
        id = id, title = "Song $id", artists = emptyList(), duration = 200, thumbnailUrl = null, genre = null,
        composeUidWorkaround = uid,
    )

    private val a = song("a", 0.11)
    private val b = song("b", 0.22)
    private val c = song("c", 0.33)
    private val d = song("d", 0.44)

    private fun keys(rows: List<MediaMetadata>) = rows.map { QueueRows.key(it) }

    @Test
    fun `a song keeps its row when one before it is removed`() {
        val before = QueueRows.of(listOf(a, b, c, d))
        val after = QueueRows.of(listOf(a, c, d))
        assertEquals(keys(before).filterIndexed { i, _ -> i != 1 }, keys(after))
    }

    @Test
    fun `a song keeps its row when it is moved, and so do the ones it passes`() {
        val before = QueueRows.of(listOf(a, b, c, d))
        val after = QueueRows.of(listOf(a, d, b, c))
        assertEquals(keys(before).toSet(), keys(after).toSet())
        assertEquals(keys(before)[3], keys(after)[1])
        assertEquals(keys(before)[1], keys(after)[2])
    }

    @Test
    fun `every row has a key of its own, also for one song queued twice as the same entry`() {
        val rows = QueueRows.of(listOf(a, b, a, c, a))
        assertEquals(5, keys(rows).toSet().size)
        assertEquals("the first of them is the song as it was", a, rows[0])
        // And the same list read again gives the same keys.
        assertEquals(keys(rows), keys(QueueRows.of(listOf(a, b, a, c, a))))
    }

    @Test
    fun `a row is still itself when its song is liked`() {
        val rows = QueueRows.of(listOf(a, b))
        assertEquals(QueueRows.key(rows[1]), QueueRows.key(rows[1].copy(liked = true)))
    }

    @Test
    fun `a list that comes back as it was is the same list, and one with a song less is not`() {
        val shown = QueueRows.of(listOf(a, b, c))
        assertTrue(QueueRows.same(QueueRows.of(listOf(a, b, c)), shown))
        assertFalse(QueueRows.same(QueueRows.of(listOf(a, c)), shown))
        assertFalse(QueueRows.same(QueueRows.of(listOf(a, c, b)), shown))
        assertTrue(QueueRows.same(emptyList(), emptyList()))
    }

    // No screen runs on the JVM, so these two read the source, as SolverPageIsShutTest does.

    private fun code(path: String) = File(path).readLines()
        .filterNot { it.trim().startsWith("//") || it.trim().startsWith("*") || it.trim().startsWith("/**") }.joinToString("\n")

    @Test
    fun `the menu's state is made once, not with every composition`() {
        val main = code("src/main/java/com/dd3boh/outertune/MainActivity.kt")
        assertFalse("made where it is handed down, so made again whenever that is composed again", Regex("""provides\s+MenuState\(""").containsMatchIn(main))
        assertTrue(Regex("""remember\(menuSheetState\)\s*\{\s*MenuState\(menuSheetState\)\s*\}""").containsMatchIn(main))
        assertTrue("LocalMenuState provides menuState" in main)
    }

    @Test
    fun `the queue's list is put at the playing song once for a queue, and its rows are not named by their place`() {
        val queue = code("src/main/java/com/dd3boh/outertune/ui/player/Queue.kt")
        assertFalse("a row named by its position is a new row whenever one before it goes", "composeUidWorkaround = index" in queue)
        // Told apart by QueueRows.key in the list, in the row a drag holds, and where a drag looks its rows up.
        assertTrue("key = { _, item -> QueueRows.key(item) }" in queue)
        assertTrue("key = QueueRows.key(window)" in queue)
        assertEquals(2, Regex("""mutableSongs\.indexOfFirst \{ QueueRows\.key\(it\) == (from|to)\.key \}""").findAll(queue).count())
        // In the effect that fills the list, both behind the check of what the list was last put there
        // for, and only once its rows are laid out (26 Oct: before then the scroll went to the top).
        assertEquals(2, Regex("""lazySongsListState\.scrollToWhenLaidOut\((currentWindowIndex|at)\)""").findAll(queue).count())
        // The saved queues' panel opening, which is somebody asking for it, scrolls at once.
        assertEquals(1, Regex("""lazySongsListState\.scrollToItem\(currentWindowIndex\)""").findAll(queue).count())
        assertEquals(2, Regex("""scrolledFor != showing""").findAll(queue).count())
        assertEquals(2, Regex("""scrolledFor = showing""").findAll(queue).count())
    }

    // His note of 30 Oct 2026: "When locking and unlocking phone while intertune is foreground,
    // queue flashes future results". The far end of a radio changes while the phone is locked, and
    // the first frame back put the new fold over the songs the sheet held from before the lock.

    private val e = song("e", 0.55)

    @Test
    fun `the frame the player's list changes in shows the player's songs, not the ones kept from before`() {
        val kept = QueueRows.of(listOf(a, b, c, d))
        val player = QueueRows.of(listOf(a, b, c, e))
        assertEquals(player, QueueRows.onShow(kept, player, caughtUp = false, preview = false))
    }

    @Test
    fun `once filled from the player's list the sheet shows its own copy, a drag or a swipe ahead of the player`() {
        val player = QueueRows.of(listOf(a, b, c, d))
        val dragged = QueueRows.of(listOf(a, c, b, d))
        assertEquals(dragged, QueueRows.onShow(dragged, player, caughtUp = true, preview = false))
        val swiped = QueueRows.of(listOf(a, c, d))
        assertEquals(swiped, QueueRows.onShow(swiped, player, caughtUp = true, preview = false))
    }

    @Test
    fun `a preview of a queue the player does not hold is the sheet's own`() {
        val preview = QueueRows.of(listOf(a, b))
        assertEquals(preview, QueueRows.onShow(preview, emptyList(), caughtUp = false, preview = true))
    }

    @Test
    fun `the fold is laid over the songs the list shows, and the list says which of the player's lists it holds`() {
        val queue = code("src/main/java/com/dd3boh/outertune/ui/player/Queue.kt")
        assertTrue("val songs = QueueRows.onShow(mutableSongs, playerSongs, caughtUp = songsFrom === queueWindows" in queue)
        assertTrue("songs.take(" in queue)
        assertTrue("val hiddenTailCount = if (isSearching) 0 else songs.size - visibleSongs.size" in queue)
        assertFalse("the fold over the sheet's own copy is the flash", "mutableSongs.take(" in queue)
        // Filled and marked in one go, in the effect that fills the list from the player's.
        val effect = queue.substringAfter("val shown = playerSongs").substringBefore("val showing = \"playing \"")
        assertTrue(effect, "songsFrom = queueWindows" in effect)
    }

    // His bug of 12 Dec 2026: an automatic pick tapped in the queue went from under his finger and
    // another song took its row. A row was played by the place it was drawn at, and when the queue
    // had changed round it by then, the place held another song: the tap played that one.

    private val pick = song("p", 0.66)

    @Test
    fun `a tapped song is played where it stands now, after a song before it went or came`() {
        val drawn = QueueRows.of(listOf(a, b, pick, c))
        val tapped = drawn[2]
        assertEquals("where it was drawn", 2, QueueRows.placeOf(tapped, listOf(a, b, pick, c), 2))
        assertEquals("one before it taken out", 1, QueueRows.placeOf(tapped, listOf(a, pick, c), 2))
        assertEquals("two put in before it", 4, QueueRows.placeOf(tapped, listOf(a, b, d, e, pick, c), 2))
    }

    @Test
    fun `a tapped song that has left the queue plays nothing, not the song now in its place`() {
        val tapped = QueueRows.of(listOf(a, b, pick, c))[2]
        // Taken out: the song after it moved up into its place.
        assertNull(QueueRows.placeOf(tapped, listOf(a, b, c), 2))
        // Swapped for another song in its own place.
        assertNull(QueueRows.placeOf(tapped, listOf(a, b, e, c), 2))
        // The same song, but another entry of it: put in again by the radio or by hand, it is not the row tapped.
        assertNull(QueueRows.placeOf(tapped, listOf(a, b, pick.copy(composeUidWorkaround = 0.77), c), 2))
    }

    @Test
    fun `of one song queued twice as the same entry, the copy tapped is the one played`() {
        val drawn = QueueRows.of(listOf(a, pick, b, pick))
        assertEquals(1, QueueRows.placeOf(drawn[1], listOf(a, pick, b, pick), 1))
        assertEquals(3, QueueRows.placeOf(drawn[3], listOf(a, pick, b, pick), 3))
        // One song put in before both: each copy is still found, one place on.
        assertEquals(4, QueueRows.placeOf(drawn[3], listOf(e, a, pick, b, pick), 3))
    }

    @Test
    fun `an entry with no song keeps its place in the count`() {
        val tapped = QueueRows.of(listOf(a, pick))[1]
        assertEquals("the place is the player's own, a song it holds with no details counted", 2, QueueRows.placeOf(tapped, listOf(a, null, pick), 1))
    }

    @Test
    fun `the queue's rows play the song tapped where it stands, never the place it was drawn at`() {
        val queue = code("src/main/java/com/dd3boh/outertune/ui/player/Queue.kt")
        assertFalse("seekToDefaultPosition(index)" in queue)
        assertFalse("detachedQueue?.setCurrentQueuePos(index)" in queue)
        val tap = queue.substringAfter("val at = QueueRows.placeOf(").substringBefore("exitDetachHead()")
        assertTrue(tap, "player.seekToDefaultPosition(at)" in tap)
        assertTrue(tap, "detachedQueue?.setCurrentQueuePos(at)" in tap)
        assertTrue("its own song plays or pauses where it stands", "at == player.currentMediaItemIndex && !detachedHead" in tap)
        assertTrue("player.mediaItems.map { it.metadata }" in tap)
    }

    // His report of 21 Dec 2026: the song playing was let go of while a row was dragged. Held through a drag, its place
    // has to be the list's on screen: a drag moves the rows there at once, and the player hears of it as the row is let go.

    /** Forty songs, the [playing]th playing, the row at [from] dragged to [to] one row at a time: at each step, what stands where. */
    private fun dragged(playing: Int, from: Int, to: Int): List<Pair<String?, String?>> {
        val player = QueueRows.of(List(40) { song("s$it", it / 100.0) })
        val screen = player.toMutableList()
        val seen = mutableListOf<Pair<String?, String?>>()
        var at = from
        while (true) {
            val byName = QueueRows.placeIn(screen, player.getOrNull(playing), near = playing)
            // The song at the row found by its own name, and at the player's own number for it.
            seen += screen.getOrNull(byName)?.id to screen.getOrNull(playing)?.id
            if (at == to) return seen
            val next = if (to > at) at + 1 else at - 1
            screen.move(at, next)
            at = next
        }
    }

    @Test
    fun `the song playing keeps its row while another is dragged past it, up or down`() {
        for ((from, to) in listOf(5 to 30, 30 to 5, 19 to 21, 21 to 19, 0 to 39, 39 to 0, 25 to 35, 3 to 10)) {
            assertTrue("from $from to $to", dragged(playing = 20, from = from, to = to).all { it.first == "s20" })
        }
        // By the player's number for it, the row beside it was the one lit, from the moment the dragged row had passed.
        assertEquals("s21", dragged(playing = 20, from = 5, to = 30).last().second)
        assertEquals("s19", dragged(playing = 20, from = 30, to = 5).last().second)
    }

    @Test
    fun `the song playing dragged itself is found where the finger has it`() {
        assertTrue(dragged(playing = 20, from = 20, to = 3).all { it.first == "s20" })
        assertTrue(dragged(playing = 20, from = 20, to = 38).all { it.first == "s20" })
    }

    @Test
    fun `a row is found by its name wherever it stands, and nowhere once it has gone or with no song playing`() {
        val rows = QueueRows.of(listOf(a, b, a, c, d))
        assertEquals("the second copy of a song queued twice, not the first", 2, QueueRows.placeIn(rows, rows[2], near = 2))
        assertEquals(2, QueueRows.placeIn(rows, rows[2], near = 0))
        assertEquals(4, QueueRows.placeIn(rows, rows[4], near = 0))
        assertEquals(-1, QueueRows.placeIn(QueueRows.of(listOf(a, b)), c, near = 1))
        assertEquals(-1, QueueRows.placeIn(rows, null, near = -1))
        assertEquals(-1, QueueRows.placeIn(emptyList(), a, near = 0))
    }
}
