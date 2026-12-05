/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db

import com.dd3boh.outertune.constants.SignalKind
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.sql.Connection

/**
 * 0.13.5's recorder's SQL (ListenSql), the same text the DAO runs, over the schema Room exported for this version:
 * time on screen, an unlike's like, and what the recorder notes kept to the newest 180 days and its cap.
 */
class RecorderSqlTest {
    private lateinit var db: Connection
    private val day = 86_400_000L
    private val now = 1_800_000_000_000L

    @Before
    fun open() {
        db = SchemaDb.open()
        exec("INSERT INTO song(id, title, duration, liked, likedDate) VALUES ('a', 'A', 200, 1, ${now - 10 * day}), ('b', 'B', 200, 0, NULL), ('c', 'C', 200, 1, NULL)")
        exec("INSERT INTO row_build(id, builtAt, rowKey, sessionId, bucket, contextChip, dial, engineVersion, seeds, weights) VALUES (1, 0, 1, 0, 0, 0, 50, 0, '[]', '{}'), (2, 0, 1, 0, 0, 0, 50, 0, '[]', '{}')")
    }

    @After
    fun close() = db.close()

    private fun exec(sql: String) = db.createStatement().use { it.execute(sql) }

    /** [sql] with each :name replaced by its value, as Room binds them. */
    private fun run(sql: String, vararg args: Pair<String, Any?>) {
        var text = sql
        for ((name, value) in args.sortedByDescending { it.first.length }) text = text.replace(":$name", if (value is String) "'$value'" else value.toString())
        exec(text)
    }

    private fun rows(sql: String): List<List<String?>> = db.createStatement().use { st ->
        st.executeQuery(sql).use { rs -> buildList { while (rs.next()) add((1..rs.metaData.columnCount).map { rs.getString(it) }) } }
    }

    private fun impression(id: Long, build: Long, song: String, slot: Int, visibleAt: Long?) =
        exec("INSERT INTO impression(id, buildId, songId, slot, visibleAt) VALUES ($id, $build, '$song', $slot, ${visibleAt ?: "NULL"})")

    private fun signal(id: Long, kind: Int, at: Long, song: String = "a") =
        exec("INSERT INTO listen_signal(id, listenId, songId, kind, positionMs, value, at) VALUES ($id, NULL, '$song', $kind, -1, 1, $at)")

    private fun signalIds() = rows("SELECT id FROM listen_signal ORDER BY id").map { it[0]!!.toLong() }

    @Test
    fun `time on screen adds up on the card of that build and slot, and nothing else`() {
        impression(1, 1, "a", 0, now)
        impression(2, 1, "b", 1, now)
        impression(3, 2, "a", 0, now)
        run(ListenSql.ADD_VISIBLE_MS, "ms" to 1500, "buildId" to 1, "slot" to 0)
        run(ListenSql.ADD_VISIBLE_MS, "ms" to 2500, "buildId" to 1, "slot" to 0)
        run(ListenSql.ADD_VISIBLE_MS, "ms" to 0, "buildId" to 1, "slot" to 1)
        run(ListenSql.ADD_VISIBLE_MS, "ms" to 700, "buildId" to 9, "slot" to 0)
        assertEquals(listOf(listOf("1", "4000"), listOf("2", "0"), listOf("3", "0")), rows("SELECT id, visibleMs FROM impression ORDER BY id"))
    }

    @Test
    fun `an unlike's row knows whether the song is liked and since when`() {
        assertEquals(listOf(listOf("1", "${now - 10 * day}")), rows(ListenSql.LIKE_OF.replace(":songId", "'a'")))
        assertEquals(listOf(listOf("0", null)), rows(ListenSql.LIKE_OF.replace(":songId", "'b'")))
        assertEquals(emptyList<List<String?>>(), rows(ListenSql.LIKE_OF.replace(":songId", "'gone'")))
        assertEquals(10f, ListenSql.daysLiked(now - 10 * day, now), 1e-4f)
        assertEquals(0.5f, ListenSql.daysLiked(now - day / 2, now), 1e-4f)
        assertEquals(-1f, ListenSql.daysLiked(null, now), 0f)
        // A like dated after now (a clock moved back) stood for no time, never for less.
        assertEquals(0f, ListenSql.daysLiked(now + day, now), 0f)
    }

    @Test
    fun `what the recorder notes is kept for the newest 180 days, and nothing else of the log goes`() {
        // The kinds only the recorder writes: Play next, Add to queue, an unlike, a card taken away.
        signal(1, SignalKind.PLAY_NEXT, now - 400 * day)
        signal(2, SignalKind.ADD_TO_QUEUE, now - 181 * day)
        signal(3, SignalKind.UNLIKE, now - 180 * day - 1)
        signal(4, SignalKind.CARD_DISMISSED, now - 180 * day)
        signal(5, SignalKind.ADD_TO_QUEUE, now - 179 * day)
        signal(6, SignalKind.PLAY_NEXT, now)
        // What the log kept before 0.13.5 stays as long as it always has, however old: a seek back, a song taken out
        // of the queue, a play taken out of History (which keeps it out of History), a playlist add.
        signal(7, SignalKind.SEEK_BACK, now - 400 * day)
        signal(8, SignalKind.REMOVED_FROM_QUEUE, now - 200 * day)
        signal(9, SignalKind.REMOVED_FROM_HISTORY, now - 300 * day)
        signal(10, SignalKind.ADD_TO_PLAYLIST, now - 1_000 * day)
        impression(1, 1, "a", 0, now - 400 * day)
        exec("UPDATE impression SET visibleMs = 2500, gradedAt = 1, outcome = 1, appliedAt = 2, u = 1 WHERE id = 1")
        run(ListenSql.TRIM_OLD_RECORDED, "before" to now - ListenSql.RECORDED_DAYS * day)
        assertEquals(listOf(4L, 5L, 6L, 7L, 8L, 9L, 10L), signalIds())
        // And never a card, however old: How it's doing counts every card ever seen, Rebuild and the two Forgets
        // replay every card learned from. It keeps its time on screen too.
        assertEquals(listOf(listOf("1", "2500", "1", "1", "2")), rows("SELECT id, visibleMs, gradedAt, outcome, appliedAt FROM impression"))
    }

    @Test
    fun `and at most the cap of the newest of them, whatever their age, and still nothing else`() {
        // Twenty rows in the order they came: every fourth one a seek back, the rest the recorder's.
        val kinds = listOf(SignalKind.PLAY_NEXT, SignalKind.ADD_TO_QUEUE, SignalKind.UNLIKE, SignalKind.SEEK_BACK)
        for (i in 1..20) signal(i.toLong(), kinds[(i - 1) % 4], now - (20 - i) * day)
        run(ListenSql.TRIM_RECORDED_OVER_CAP, "cap" to 5)
        // The recorder's five newest (14, 15, 17, 18, 19) and every seek back.
        assertEquals(listOf(4L, 8L, 12L, 14L, 15L, 16L, 17L, 18L, 19L, 20L), signalIds())
        // At or under the cap, nothing changes.
        run(ListenSql.TRIM_RECORDED_OVER_CAP, "cap" to 5)
        run(ListenSql.TRIM_RECORDED_OVER_CAP, "cap" to 50)
        assertEquals(10, signalIds().size)
    }

    @Test
    fun `the recorder's own kinds are the four it writes, and the window is 180 days`() {
        assertEquals("13, 15, 16, 17", ListenSql.RECORDED_KINDS)
        assertEquals(listOf(13, 15, 16, 17), listOf(SignalKind.CARD_DISMISSED, SignalKind.PLAY_NEXT, SignalKind.ADD_TO_QUEUE, SignalKind.UNLIKE))
        // His word of 5 Dec 2026 on the plan's "the newest 90 days": "I think it should be 180 days instead".
        assertEquals(180, ListenSql.RECORDED_DAYS)
        // About 74 bytes a row with its indices (RecorderSizeTest): some 3.7 MB at the cap.
        assertEquals(50_000, ListenSql.RECORDED_CAP)
    }
}
