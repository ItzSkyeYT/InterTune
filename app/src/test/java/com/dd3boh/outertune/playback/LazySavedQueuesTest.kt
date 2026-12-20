/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import com.dd3boh.outertune.db.daos.QueueCount
import com.dd3boh.outertune.db.daos.QueueDao
import com.dd3boh.outertune.db.daos.READ_WHOLE_UP_TO
import com.dd3boh.outertune.db.daos.readWhole
import com.dd3boh.outertune.db.entities.QueueEntity
import com.dd3boh.outertune.db.entities.QueueSong
import com.dd3boh.outertune.db.entities.QueueSongMap
import com.dd3boh.outertune.db.entities.Song
import com.dd3boh.outertune.db.entities.SongEntity
import com.dd3boh.outertune.models.SavedSongs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The board no longer reads every saved queue's songs as the app starts (#493, #494, #495: 19 saved
 * queues of 2,000 songs were 12.4 MB of a 128 MB phone's heap at every start). QueueDao.readQueue
 * reads whole the queue playing, the one the board starts on, and the small ones; the others come
 * with their count and length, and their songs are read the first time they are needed (SavedSongs),
 * on the queue saves' lane. Everything else about the saved queues is as before: their order, which
 * one plays, the queues with no song left out, the songs and their shuffle once read.
 */
class LazySavedQueuesTest {

    /** The queue tables as Room keeps them, counting the reads of songs. */
    private class Tables : QueueDao {
        val rows = LinkedHashMap<Long, QueueEntity>()
        val songs = HashMap<Long, List<QueueSong>>()
        val wholeReads = ArrayList<Long>()
        val laterReads = ArrayList<Long>()
        override fun getAllQueues(): Flow<List<QueueEntity>> = flowOf(rows.values.sortedBy { it.index })
        override fun getQueueSongs(queueId: Long): Flow<List<QueueSong>> {
            wholeReads += queueId
            return flowOf(songs[queueId].orEmpty())
        }
        override suspend fun queueCounts(): List<QueueCount> =
            songs.filterValues { it.isNotEmpty() }.map { (id, list) -> QueueCount(id, list.size, list.sumOf { it.song.song.duration.toLong() }) }
        override fun queueSongsNow(queueId: Long): List<QueueSong> {
            laterReads += queueId
            return songs[queueId].orEmpty()
        }
        override fun insert(queue: QueueEntity) { rows[queue.id] = queue }
        override fun insert(queueSong: QueueSongMap) = error("not used here")
        override fun update(queue: QueueEntity) { if (queue.id in rows) rows[queue.id] = queue }
        override fun delete(mq: QueueEntity) { rows.remove(mq.id) }
        override fun deleteAllQueues() = rows.clear()
        override fun deleteAllQueueSongs(id: Long) { songs.remove(id) }
        override fun deleteQueue(id: Long) { rows.remove(id) }
        override fun nukeAliens(ids: List<Long>) { rows.keys.retainAll(ids.toSet()) }

        /** A queue of [n] songs at [index] in the list, shuffled with [order] (a shuffle number for each stored song). */
        fun saved(id: Long, n: Int, index: Int, shuffled: Boolean = false, pos: Int = 0, order: List<Int>? = null) {
            rows[id] = QueueEntity(id = id, title = "Q$id", shuffled = shuffled, queuePos = pos, index = index)
            songs[id] = List(n) { i ->
                QueueSong(Song(SongEntity(id = "q$id-s$i", title = "Q$id song $i", duration = 180, localPath = null), emptyList()), order?.get(i) ?: i)
            }
        }
    }

    /** 19 queues of 2,000 songs and the queue playing, a radio of 51, last in the list as it is after a play. */
    private fun heavy(): Tables = Tables().apply {
        for (q in 0 until 19) saved(id = 100L + q, n = 2000, index = q)
        saved(id = 7, n = 51, index = 19)
    }

    @Test
    fun `at start only the queue playing and the small ones are read`() = runBlocking {
        val tables = heavy()
        val queues = tables.readQueue(playingId = 7)
        assertEquals("every queue on the board, in the list's order", (0 until 19).map { 100L + it } + 7L, queues.map { it.id })
        assertEquals("only the queue playing read", listOf(7L), tables.wholeReads)
        assertTrue(tables.laterReads.isEmpty())
        val playing = queues.last()
        assertTrue(playing.songsRead)
        assertEquals(51, playing.getSize())
        for (q in queues.dropLast(1)) {
            assertFalse(q.title, q.songsRead)
            assertEquals("what the list of queues shows", 2000, q.shownSize())
            assertEquals(2000 * 180, q.shownDuration())
        }
        assertTrue("nothing above read a song", tables.laterReads.isEmpty())
    }

    @Test
    fun `the queue playing is read whole wherever it stands, and the last one when none is noted`() = runBlocking {
        val tables = heavy()
        // Dragged up the list (QueueBoard.move): still the one the board starts on, found by its id.
        assertEquals(listOf(105L), tables.readQueue(playingId = 105).filter { it.songsRead && it.getSize() == 2000 }.map { it.id })
        assertEquals(listOf(105L, 7L), tables.wholeReads)
        // None noted, or one that is gone: the last, as the board takes it (playingQueueAt).
        tables.wholeReads.clear()
        tables.readQueue(playingId = null)
        tables.readQueue(playingId = 99)
        assertEquals(listOf(7L, 7L), tables.wholeReads)
    }

    @Test
    fun `small queues are read whole, the queue of one among them`() {
        val rows = listOf(QueueEntity(id = 1, title = "A", index = 0), QueueEntity(id = 2, title = "Radio⁠temp", index = 1), QueueEntity(id = 3, title = "C", index = 2))
        val counts = mapOf(1L to READ_WHOLE_UP_TO + 1, 2L to 1, 3L to READ_WHOLE_UP_TO + 1)
        assertEquals(setOf(2L, 3L), readWhole(rows, counts, playingId = null))
        assertEquals(setOf(1L, 2L), readWhole(rows, counts, playingId = 1))
        assertEquals(setOf(1L, 2L, 3L), readWhole(rows, mapOf(1L to READ_WHOLE_UP_TO, 2L to 1, 3L to READ_WHOLE_UP_TO), playingId = 1))
        assertTrue(readWhole(emptyList(), emptyMap(), playingId = 1).isEmpty())
    }

    @Test
    fun `a queue with no song is left out, as it always was`() = runBlocking {
        val tables = heavy()
        tables.rows[50] = QueueEntity(id = 50, title = "Empty", index = 5)
        val queues = tables.readQueue(playingId = 7)
        assertFalse(queues.any { it.id == 50L })
        assertEquals(20, queues.size)
    }

    @Test
    fun `a queue read when needed is the queue a read at start gave`() = runBlocking {
        // Shuffled, a song deleted from the library since (its shuffle number 2 gone), its place on the song shuffled 4th.
        val order = listOf(3, 0, 5, 1, 4, 6, 7) + (8..2000).toList()
        val tables = Tables().apply {
            saved(id = 1, n = 2000, index = 0, shuffled = true, pos = 4, order = order)
            saved(id = 2, n = 10, index = 1)
        }
        val lazy = tables.readQueue(playingId = 2).first { it.id == 1L }
        val whole = tables.readQueue(playingId = 1).first { it.id == 1L }
        assertFalse(lazy.songsRead)
        assertTrue(whole.songsRead)
        assertEquals(whole.getCurrentQueueShuffled().map { it.id }, lazy.getCurrentQueueShuffled().map { it.id })
        assertEquals("the shuffle numbers closed up as at start", (0 until 2000).toList(), lazy.getCurrentQueueShuffled().map { it.shuffleIndex })
        assertEquals(whole.getQueuePosShuffled(), lazy.getQueuePosShuffled())
        assertEquals(whole.getCurrentSong()?.id, lazy.getCurrentSong()?.id)
        assertTrue(lazy.shuffled)
        assertEquals(listOf(1L), tables.laterReads)
    }

    @Test
    fun `a queue's songs are read in its lane, once`() = runBlocking {
        val tables = heavy()
        var lanes = 0
        val queues = tables.readQueue(playingId = 7, lane = { read -> lanes++; read() })
        val q = queues.first()
        assertTrue(q.queue is SavedSongs)
        assertEquals(2000, q.getSize())
        q.getCurrentSong()
        q.getCurrentQueueShuffled()
        assertEquals(1, lanes)
        assertEquals(listOf(100L), tables.laterReads)
    }

    // ---- the wiring, read from the source ----

    private val sources = File("src/main/java/com/dd3boh/outertune")

    private fun code(path: String) = File(sources, path).readText()

    /** The body of the function [name] in [text], braces matched. */
    private fun body(text: String, name: String): String {
        val start = text.indexOf(name)
        assertTrue("$name is there", start >= 0)
        val open = text.indexOf('{', start)
        var depth = 0
        for (i in open until text.length) {
            when (text[i]) {
                '{' -> depth++
                '}' -> if (--depth == 0) return text.substring(start, i + 1)
            }
        }
        error("$name has no end")
    }

    @Test
    fun `the board is built on the saved queues read for the queue playing, their later reads on the save lane`() {
        val initQueue = body(code("playback/MusicService.kt"), "suspend fun initQueue(")
        assertTrue(initQueue, "database.readQueue(playingId, lane = { read -> QueueBoard.readOnLane(read) })" in initQueue)
        val board = code("playback/QueueBoard.kt")
        val lane = body(board, "fun readOnLane(")
        assertTrue("asked on the lane, at once", "if (onLane.get() == true) return read()" in lane)
        assertTrue("else on the save lane, after the saves asked for", "runBlocking(saveDispatcher + onLane.asContextElement(true)) { read() }" in lane)
        assertTrue("the saves are on the lane, marked", "CoroutineScope(saveDispatcher + saveFailed + onLane.asContextElement(true))" in board)
        val ahead = body(board, "suspend fun songsReady(q: MultiQueueObject?)")
        assertTrue(ahead, "withContext(saveDispatcher + onLane.asContextElement(true)) { songs.readNow() }" in ahead)
    }

    @Test
    fun `a delete reads nothing ahead`() {
        // A new queue on a full board deletes the first one, which can be the one playing (kept at the top of the list
        // after a restart): the queue then current was read for nothing, 2,000 songs, while another was being loaded.
        val delete = body(code("playback/QueueBoard.kt"), "fun deleteQueue(")
        assertFalse(delete, "readNow" in delete || "songsReady" in delete)
    }

    @Test
    fun `a queue whose songs were never read is never written back`() {
        val save = body(code("playback/QueueBoard.kt"), "private fun saveQueueSongs(")
        val skip = save.indexOf("if (!mq.songsRead) return saveQueue(mq)")
        assertTrue(save, skip >= 0)
        assertTrue("before the songs are copied for the save", skip < save.indexOf("mq.songsSnapshot()"))
    }

    @Test
    fun `the songs are read ahead where they come next`() {
        // A queue tapped in the list of queues, before it is loaded.
        val sheet = code("ui/player/Queue.kt")
        val tap = sheet.substringAfter("qb.songsReady(mq)").substringBefore("prepare()")
        assertTrue(tap, "qb.setCurrQueue(mq, origin = PlayOrigin.QUEUE)" in tap)
        // The list's Delete of the queue playing: the one that takes its place read before the delete.
        val delete = sheet.substringAfter("if (wasPlaying) qb.songsReady(qb.queueAfterDeleting(mq))")
        assertTrue(delete.indexOf("qb.deleteQueue(mq)") in 0 until delete.indexOf("qb.setCurrQueue()"))
        // A queue emptied by hand: the next one once read.
        assertTrue("qb.setCurrQueueWhenRead(playerConnection.scope)" in sheet.substringAfter("val dropIfEmptied").substringBefore("\n    }\n"))
        // Add to queue's choice, for every menu: before onAdd.
        val dialog = code("ui/dialog/QueueDialogs.kt")
        val pick = dialog.substringAfter("board.songsReady(queue.title)")
        assertTrue(pick.indexOf("onAdd(queue.title)") in 0 until pick.indexOf("onDismiss()"))
        // A start of a title the board holds, before both of its addQueue calls, checked again after the wait.
        val start = code("playback/QueueStart.kt").substringAfter("suspend fun run(").substringBefore("\n    }\n")
        val reads = Regex("""service\.songsReady\(""").findAll(start).map { it.range.first }.toList()
        val adds = Regex("""service\.addQueue\(""").findAll(start).map { it.range.first }.toList()
        assertEquals(2, reads.size)
        assertEquals(2, adds.size)
        for ((read, add) in reads.zip(adds)) {
            assertTrue(read < add)
            assertTrue(start.substring(read, add), "if (service.destroyed || number != lastStart) return false" in start.substring(read, add))
        }
        // The queue menu: as one of its two dialogs opens, not as the menu opens.
        val menu = code("ui/menu/QueueMenu.kt")
        assertFalse("val songs = mq.getCurrentQueueShuffled()" in menu)
        assertTrue("playerConnection.service.queueBoard.songsReady(mq)" in menu)
    }

    @Test
    fun `the list of queues and the picker show the count without a read`() {
        val item = code("ui/component/items/Items.kt").substringAfter("fun QueueListItem(").substringBefore("\n)\n")
        assertTrue(item, "queue.shownSize()" in item)
        assertTrue(item, "queue.shownDuration()" in item)
        assertFalse(item, "getCurrentQueueShuffled()" in item)
    }
}
