/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import com.dd3boh.outertune.db.daos.closeShuffleGaps
import com.dd3boh.outertune.models.MediaMetadata
import com.dd3boh.outertune.models.MultiQueueObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Faults found by reading the playback code before 0.13 (experiments/codebase-scan/
 * 2026-11-04-playback.md), each held here by reading the source, as NoWaitingInTransactionsTest
 * does, because each one only shows on a phone in a particular state.
 *
 * - A write that fails on Room's threads, or a settings write on a scope with no handler, had
 *   nowhere to go and ended the app: on a phone with full storage every like, counted play and
 *   queue save does fail (SQLiteFullException, or an IOException from DataStore).
 * - Play next and Add to queue dropped the songs, while their snackbar said they went in, when the
 *   queue board was up with no queue on it: a fresh install before anything played, every restart
 *   with Persistent queue off, every queue deleted.
 * - Shuffle with nothing loaded (the widget's, or a controller's over the media session) stored the
 *   empty player's index 0 as the queue's place, so the queue came back on its first song.
 * - A shuffled queue that lost a song in the database (the local scan's duplicate sweep) came back
 *   with a gap in its shuffle numbers, so it resumed on the wrong song or threw at every load.
 */
class PlaybackFaultsTest {

    private val sources = File("src/main/java/com/dd3boh/outertune")

    private fun code(path: String) = File(sources, path).readText()

    /** The body of the function [name] in [text], up to the next function at the same depth. */
    private fun body(text: String, name: String): String {
        val start = text.indexOf("fun $name(")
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
    fun `a job on the database's own threads that fails is logged, not left to end the app`() {
        val db = code("db/MusicDatabase.kt")
        for (name in listOf("query", "transaction")) {
            val fn = body(db, name)
            assertTrue("$name catches what its block throws", "catch (e: Exception)" in fn)
            assertTrue("$name says so in the log, where Report a problem finds it", "Log.e(" in fn)
        }
        // The transaction's catch sits outside runInTransaction, so a failed transaction still rolls back.
        val transaction = body(db, "transaction")
        assertTrue(transaction.indexOf("try {") in 0 until transaction.indexOf("runInTransaction {"))
    }

    @Test
    fun `the queue's saves run on a scope that logs a failure`() {
        val board = code("playback/QueueBoard.kt")
        // On the save lane and marked as it (QueueBoard.readOnLane), with the handler that logs.
        assertTrue("val coroutineScope = CoroutineScope(saveDispatcher + saveFailed + onLane.asContextElement(true))" in board)
        assertTrue("CoroutineExceptionHandler" in board)
    }

    /**
     * #236 (0.12.9, a Samsung on Android 17): the save loop walked its list of saves on IO with
     * last() while the player's thread added the next one (a shuffle saves the songs), the plain
     * PriorityQueue threw ConcurrentModificationException, and the loop's scope had no handler, so
     * the app closed and the shuffle was never saved.
     */
    @Test
    fun `a save asked for while the save loop walks its list neither throws nor ends the app`() {
        val board = code("playback/QueueBoard.kt")
        for (name in listOf("queueEntity", "queueSongMap")) {
            assertTrue("$name takes adds from one thread and a walk from another", "val $name = PriorityBlockingQueue<PriorityJob>()" in board)
        }
        assertFalse("no plain PriorityQueue is left for the saves", "PriorityQueue<PriorityJob>()" in board.replace("PriorityBlockingQueue<PriorityJob>()", ""))
        val launches = Regex("""(CoroutineScope\([^)]*\))\.launch \{\s*databaseDispatcher\(\)""").findAll(board).map { it.groupValues[1] }.toList()
        assertEquals("the three saves start the loop", 3, launches.size)
        for (scope in launches) assertTrue("the loop runs on a scope that logs a failure: $scope", "saveFailed" in scope)

        // What the loop relies on, step by step as it happened: an add during the walk. The old list
        // throws at the next step; the new one walks a copy and takes the add.
        val old = java.util.PriorityQueue(listOf(1, 2, 3))
        var thrown: Throwable? = null
        try {
            old.forEach { old.add(9) }
        } catch (e: ConcurrentModificationException) {
            thrown = e
        }
        assertTrue("the old list threw, as on the phone", thrown is ConcurrentModificationException)
        val saves = java.util.concurrent.PriorityBlockingQueue(listOf(1, 2, 3))
        saves.forEach { saves.add(9) }
        assertEquals(6, saves.size)
        assertEquals(9, saves.last())
    }

    @Test
    fun `the service's settings writes on scopes with no handler are caught`() {
        val service = code("playback/MusicService.kt")
        for (key in listOf("PlayerVolumeKey", "SleepScheduleLastNightKey", "RelatedRefreshDayKey", "RepeatModeKey")) {
            val at = service.indexOf("settings[$key]").takeIf { it >= 0 }
                ?: service.indexOf("it[$key]").takeIf { it >= 0 }
                ?: service.indexOf("prefs[$key]")
            assertTrue("$key is written", at >= 0)
            val before = service.substring(maxOf(0, at - 260), at)
            assertTrue("the write of $key is inside a runCatching", "runCatching {" in before)
        }
    }

    @Test
    fun `Play next and Add to queue play the songs as a new queue when there is no queue`() {
        val service = code("playback/MusicService.kt")
        for (name in listOf("enqueueNext", "enqueueEnd")) {
            val fn = body(service, name)
            assertTrue(
                "$name takes a board with no queue for a board that is down",
                "if (!qbInit.value || queueBoard.getCurrentQueue() == null)" in fn,
            )
        }
    }

    @Test
    fun `shuffle with nothing loaded leaves the queue's place as it is`() {
        val fn = body(code("playback/MusicService.kt"), "triggerShuffle")
        val guard = "if (activePlayer.currentMediaItem != null) queueBoard.setCurrQueuePosIndex(oldIndex)"
        assertTrue(guard in fn)
        assertEquals("the place is stored nowhere else", 1, Regex("setCurrQueuePosIndex").findAll(fn).count())
    }

    private fun song(id: String, shuffle: Int) =
        MediaMetadata(id = id, title = id, artists = emptyList(), duration = 180, genre = null).also { it.shuffleIndex = shuffle }

    @Test
    fun `a shuffled queue that lost a song is numbered 0 to n-1 again, in the same order`() {
        val songs = mutableListOf(song("a", 3), song("b", 0), song("c", 4), song("d", 1)) // 2 was deleted
        closeShuffleGaps(songs)
        assertEquals(listOf(2, 0, 3, 1), songs.map { it.shuffleIndex })
        assertEquals(listOf("b", "d", "a", "c"), songs.sortedBy { it.shuffleIndex }.map { it.id })
        // Every read of a saved queue's songs goes through queueSongs, which renumbers: the queue read at
        // start, a queue read when first needed (SavedSongs), and the queue a resume plays.
        val dao = code("db/daos/QueueDao.kt")
        assertTrue("closeShuffleGaps(rows.mapTo(" in dao.substringAfter("internal fun queueSongs(").substringBefore("\n\n"))
        assertEquals("every read of a saved queue renumbers", 3, Regex("""queueSongs\((getQueueSongs|queueSongsNow|shuffledSongs)""").findAll(dao).count())
    }

    @Test
    fun `looking a song up leaves the queue as it is, even with its place out of range`() {
        val songs = mutableListOf(song("a", 1), song("b", 0), song("c", 2))
        val q = MultiQueueObject(id = 1, title = "q", queue = songs, shuffled = true, queuePos = 7, index = 0)
        assertSame(songs[1], q.findSong("b"))
        assertEquals(null, q.findSong("z"))
        assertTrue("the shuffle is still on", q.shuffled)
        assertEquals("the place is untouched", 7, q.queuePos)
        assertFalse("no repair renumbered the shuffle", songs.map { it.shuffleIndex } == listOf(0, 1, 2))
    }
}
