/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db

import com.dd3boh.outertune.db.daos.QUEUE_COUNTS_SQL
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.sql.Connection

/**
 * What a saved queue whose songs are not read yet shows in the list of queues, its count and length
 * (QueueDao.queueCounts, SavedSongs), comes from the join its read makes (getQueueSongs): a song
 * deleted from the library takes its queue rows with it, and is counted for nothing. Run against the
 * exported schema with foreign keys on, as on the device.
 */
class QueueCountSqlTest {
    private lateinit var db: Connection

    @Before
    fun open() {
        db = SchemaDb.open()
    }

    @After
    fun close() = db.close()

    private fun exec(sql: String) = db.createStatement().use { it.execute(sql) }

    private fun counts(): Map<Long, Pair<Int, Long>> = db.createStatement().use { st ->
        st.executeQuery(QUEUE_COUNTS_SQL).use { rs -> buildMap { while (rs.next()) put(rs.getLong("queueId"), rs.getInt("songs") to rs.getLong("seconds")) } }
    }

    /** The songs the queue's read finds (getQueueSongs' join), in its order. */
    private fun read(queueId: Long): List<String> = db.createStatement().use { st ->
        st.executeQuery("SELECT song.id FROM queue_song_map JOIN song ON queue_song_map.songId = song.id WHERE queueId = $queueId ORDER BY `index`")
            .use { rs -> buildList { while (rs.next()) add(rs.getString(1)) } }
    }

    @Test
    fun `a saved queue is counted as its read finds it`() {
        listOf("a" to 200, "b" to 180, "c" to -1).forEach { (id, d) -> exec("INSERT INTO song(id, title, duration, liked) VALUES ('$id', '$id', $d, 0)") }
        listOf("One", "Two", "Empty").forEachIndexed { i, t -> exec("INSERT INTO queue(id, title, shuffled, queuePos, `index`) VALUES (${i + 1}, '$t', 0, 0, $i)") }
        // One: a, b, a again (a song can be in a queue twice), and c, whose length is not known; Two: b alone.
        listOf("a", "b", "a", "c").forEachIndexed { i, s -> exec("INSERT INTO queue_song_map(queueId, songId, `index`, shuffledIndex) VALUES (1, '$s', $i, ${3 - i})") }
        exec("INSERT INTO queue_song_map(queueId, songId, `index`, shuffledIndex) VALUES (2, 'b', 0, 0)")
        assertEquals("a queue with no song is not listed", mapOf(1L to (4 to 579L), 2L to (1 to 180L)), counts())

        exec("DELETE FROM song WHERE id = 'b'")
        assertEquals(listOf("a", "a", "c"), read(1))
        assertEquals("counted as the read finds it, the queue left with none not listed", mapOf(1L to (3 to 399L)), counts())
    }
}
