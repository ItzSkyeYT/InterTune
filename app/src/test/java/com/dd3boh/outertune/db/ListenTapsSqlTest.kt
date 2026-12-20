/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db

import com.dd3boh.outertune.engine.EngineSql
import com.dd3boh.outertune.engine.ListenTap
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.sql.Connection

/** The listens a tap on a card opened, with the tap's moment (EngineSql.LISTEN_TAPS), on the exported schema: what the visits to Home are settled against. */
class ListenTapsSqlTest {
    private lateinit var db: Connection

    @Before
    fun open() {
        db = SchemaDb.open()
        exec("INSERT INTO song(id, title, duration, liked) VALUES ('a', 'Africa', 200, 0), ('b', 'Rosanna', 200, 0)")
    }

    @After
    fun close() = db.close()

    private fun exec(sql: String) = db.createStatement().use { it.execute(sql) }

    private fun listen(id: Long, song: String, startedAt: Long, tappedAt: Long?, depth: Int = 0) = exec(
        """INSERT INTO listen(id, songId, startedAt, endedAt, tzOffsetMin, playedMs, durationMs, ratio, endReason, origin, originSlot,
            queueId, autoplayDepth, sessionId, counted, learn, runId, endPositionMs, contextChip, output, tappedAt)
            VALUES ($id, '$song', $startedAt, ${startedAt + 1000}, 60, 1000, 200000, 0.005, 1, 2, 0, 7, $depth, $startedAt, 0, 1, 9, 1000, 0, 0, ${tappedAt ?: "NULL"})""",
    )

    private fun taps(since: Long): List<ListenTap> = db.createStatement().use { st ->
        st.executeQuery(EngineSql.LISTEN_TAPS.replace(":since", since.toString())).use { rs ->
            buildList { while (rs.next()) add(ListenTap(rs.getLong("id"), rs.getLong("tappedAt"))) }
        }
    }

    @Test
    fun `every listen a tap opened since the moment, with the tap's moment, and nothing else`() {
        listen(1, "a", 5_000, tappedAt = 4_900)
        listen(2, "b", 6_000, tappedAt = null, depth = 1)      // autoplayed after it: no tap
        listen(3, "a", 9_000, tappedAt = 8_800)
        listen(4, "b", 100, tappedAt = 50)                     // before the moment
        assertEquals(listOf(ListenTap(1, 4_900), ListenTap(3, 8_800)), taps(since = 1_000).sortedBy { it.id })
    }
}
