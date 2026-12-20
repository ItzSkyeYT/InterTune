/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * A saved queue's songs are read the first time something asks for them (SavedSongs), and not as the
 * app starts: the board read every saved queue whole, and 19 queues of 2,000 songs were 12.4 MB of a
 * 128 MB phone (#493, #494, #495). What the list of queues shows needs no read; anything that needs
 * the songs reads them, once, and from then on the queue is the one it always was.
 */
class SavedSongsTest {

    private fun song(i: Int, shuffle: Int = i, duration: Int = 200) =
        MediaMetadata(id = "s$i", title = "Song $i", artists = emptyList(), duration = duration, genre = null).also { it.shuffleIndex = shuffle }

    private class Reads(private val songs: () -> List<MediaMetadata>) {
        val count = AtomicInteger()
        fun read(): List<MediaMetadata> {
            count.incrementAndGet()
            return songs()
        }
    }

    private fun saved(n: Int, reads: Reads = Reads { List(n) { song(it) } }) =
        SavedSongs(savedSize = n, savedDuration = n * 200, read = reads::read)

    private fun queue(songs: MutableList<MediaMetadata>, shuffled: Boolean = false, pos: Int = 0) =
        MultiQueueObject(id = 1, title = "Q", queue = songs, shuffled = shuffled, queuePos = pos, index = 0)

    @Test
    fun `what the list of queues shows is answered without a read`() {
        val reads = Reads { List(2000) { song(it) } }
        val q = queue(saved(2000, reads))
        assertEquals(2000, q.shownSize())
        assertEquals(400_000, q.shownDuration())
        assertFalse(q.songsRead)
        assertNull("no song is looked up in a queue the player never held", q.findSong("s3"))
        assertNull(q.songAtPlaceIfRead())
        // Renamed, as QueueBoard.renameQueue does it, and compared and printed as the list of queues is.
        val renamed = q.copy(title = "R")
        assertSame(q.queue, renamed.queue)
        assertNotEquals(q, renamed)
        q.hashCode()
        q.toString()
        assertEquals("nothing above read the songs", 0, reads.count.get())
    }

    @Test
    fun `anything that needs the songs reads them, once`() {
        val reads = Reads { List(5) { song(it) } }
        val q = queue(saved(5, reads), pos = 2)
        assertEquals("s2", q.getCurrentSong()?.id)
        assertEquals(5, q.getSize())
        assertEquals(listOf("s0", "s1", "s2", "s3", "s4"), q.queue.map { it.id })
        assertEquals("s3", q.findSong("s3")?.id)
        assertEquals("s2", q.songAtPlaceIfRead()?.id)
        assertTrue(q.songsRead)
        assertEquals(1, reads.count.get())
    }

    @Test
    fun `a count saved is not taken for the songs left`() {
        // Two of the five songs deleted from the library since the count, their queue rows with them.
        val reads = Reads { listOf(song(0), song(1), song(2)) }
        val q = queue(saved(5, reads))
        assertEquals("the list of queues may show the count saved", 5, q.shownSize())
        assertEquals("what decides reads the songs", 3, q.getSize())
        assertEquals("and the list shows them once read", 3, q.shownSize())
        assertEquals(600, q.shownDuration())
        val none = queue(saved(5, Reads { emptyList() }))
        assertTrue("empty is asked of the songs, not of the count", none.queue.isEmpty())
    }

    @Test
    fun `a queue read late is the queue it always was`() {
        // Shuffled, the play order in the shuffle numbers: the read gives them as QueueDao closes them up.
        val order = listOf(3, 0, 4, 1, 2)
        val q = queue(saved(5, Reads { List(5) { song(it, shuffle = order[it]) } }), shuffled = true, pos = 1)
        assertEquals(listOf("s1", "s3", "s4", "s0", "s2"), q.getCurrentQueueShuffled().map { it.id })
        assertEquals("the place in play order", 0, q.getQueuePosShuffled())
        // Play next and a removal, as on a list read at start.
        q.insertAtPlayIndex(q.playNextIndex(null), listOf(song(9)))
        assertEquals(listOf("s1", "s9", "s3", "s4", "s0", "s2"), q.getCurrentQueueShuffled().map { it.id })
        assertTrue(q.removeAtPlayIndex(2, currentPlayIndex = 0))
        assertEquals(listOf("s1", "s9", "s4", "s0", "s2"), q.getCurrentQueueShuffled().map { it.id })
        assertEquals("s1", q.getCurrentSong()?.id)
        assertEquals(5, q.getSize())
    }

    @Test
    fun `a list put in place of the songs reads nothing`() {
        // A start of the same title that replaces the queue (addQueue's refill), the car's lists, the Recap's song.
        val reads = Reads { List(2000) { song(it) } }
        val q = queue(saved(2000, reads))
        q.refill(listOf(song(100), song(101)), startIndex = 1, shuffled = false)
        assertEquals(listOf("s100", "s101"), q.queue.map { it.id })
        assertEquals("s101", q.getCurrentSong()?.id)
        assertTrue(q.songsRead)
        assertEquals(0, reads.count.get())
    }

    @Test
    fun `a read under way is not put back over a list replaced meanwhile`() {
        lateinit var songs: SavedSongs
        songs = SavedSongs(3, 600, read = {
            // The list is replaced whole while the read runs.
            songs.clear()
            songs.add(song(7))
            List(3) { song(it) }
        })
        assertEquals(listOf("s7"), songs.map { it.id })
    }

    @Test
    fun `two threads asking at once read the songs once`() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val reads = Reads {
            started.countDown()
            release.await(5, TimeUnit.SECONDS)
            List(3) { song(it) }
        }
        val songs = saved(3, reads)
        val first = thread { songs.size }
        assertTrue(started.await(5, TimeUnit.SECONDS))
        val second = thread { songs.size }
        Thread.sleep(50)
        release.countDown()
        first.join(5_000)
        second.join(5_000)
        assertEquals(3, songs.size)
        assertEquals(1, reads.count.get())
    }

    @Test
    fun `the read runs inside its lane, and a second ask in the lane finds it done`() {
        val lanes = AtomicInteger()
        val reads = Reads { List(4) { song(it) } }
        val songs = SavedSongs(4, 800, lane = { block -> lanes.incrementAndGet(); block() }, read = reads::read)
        songs.readNow()
        assertEquals(1, lanes.get())
        assertEquals(4, songs.size)
        assertEquals("once read, no lane is asked again", 1, lanes.get())
        assertEquals(1, reads.count.get())
    }

    @Test
    fun `queues on either side of a board built again are compared without a read`() {
        // The player's sheet and the queue sheet keep the list of queues as a key: after a board built
        // again (Max queues, a scan), the old list's queue, held as a plain list, meets the new one's.
        val reads = Reads { List(500) { song(it) } }
        val old = queue(MutableList(500) { song(it) })
        val new = queue(saved(500, reads))
        assertNotEquals(old, new)
        assertNotEquals(new, old)
        assertNotEquals(listOf(old), listOf(new))
        assertEquals(new, new)
        assertEquals(0, reads.count.get())
    }

    @Test
    fun `a queue's equals and hashCode still go by every field`() {
        val songs = MutableList(3) { song(it) }
        val base = MultiQueueObject(id = 1, title = "Q", queue = songs, shuffled = false, queuePos = 0, lastSongPos = 5, index = 0,
            playlistId = null, origin = 0, originSlot = -1, learn = true, runId = 0)
        val others = listOf(
            base.copy(id = 2), base.copy(title = "R"), base.copy(queue = songs.drop(1).toMutableList()), base.copy(shuffled = true),
            base.copy(queuePos = 1), base.copy(lastSongPos = 6), base.copy(index = 1), base.copy(playlistId = "p"),
            base.copy(origin = 1), base.copy(originSlot = 2), base.copy(learn = false), base.copy(runId = 9),
        )
        for (other in others) assertNotEquals(other.toString(), base, other)
        assertEquals("a field added to the class: in equals, hashCode and this list too",
            others.size, MultiQueueObject::class.java.methods.count { it.name.matches(Regex("component\\d+")) })
        // A copy of a list read is the same queue, as before.
        assertEquals(base, base.copy())
        assertEquals(base, base.copy(queue = ArrayList(songs)))
        assertEquals(base.hashCode(), base.copy(queue = ArrayList(songs)).hashCode())
    }

    @Test
    fun `an unread list is equal to itself alone, and a read one goes by its songs`() {
        val a = saved(3)
        val b = saved(3)
        assertEquals(a, a)
        assertNotEquals(a, b)
        assertNotEquals(a, List(3) { song(it) })
        assertFalse(a.isRead || b.isRead)
        assertEquals("SavedSongs(3 songs, not read)", a.toString())
        a.readNow()
        b.readNow()
        // The same three songs, each with its own uid: as any two reads of a queue, never equal.
        assertNotEquals(a, b)
        val same = a.toList()
        assertEquals(a, same)
        assertEquals(same, a)
        assertEquals(same.hashCode(), a.hashCode())
    }
}
