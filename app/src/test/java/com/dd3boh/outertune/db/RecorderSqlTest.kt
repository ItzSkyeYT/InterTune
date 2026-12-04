/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.sql.Connection

/**
 * 0.13.5's recorder's SQL (ListenSql), the same text the DAO runs, over the schema Room exported for this version:
 * time on screen, a card's signals, an unlike's like, and the impression log kept to 90 days and its cap.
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

    private fun impression(id: Long, build: Long, song: String, slot: Int, visibleAt: Long?, signals: String? = null) =
        exec("INSERT INTO impression(id, buildId, songId, slot, visibleAt, signals) VALUES ($id, $build, '$song', $slot, ${visibleAt ?: "NULL"}, " +
            "${signals?.let { "'$it'" } ?: "NULL"})")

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
    fun `a card's signals land once, on the card of that build, never over ones already there`() {
        impression(1, 1, "a", 0, now)
        impression(2, 2, "a", 0, now)
        run(ListenSql.SET_SIGNALS, "signals" to "1||0.5000", "buildId" to 1, "songId" to "a")
        run(ListenSql.SET_SIGNALS, "signals" to "1||0.9999", "buildId" to 1, "songId" to "a")
        assertEquals(listOf(listOf("1", "1||0.5000"), listOf("2", null)), rows("SELECT id, signals FROM impression ORDER BY id"))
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
    fun `a card keeps its signals for the newest 90 days, and the card itself for ever`() {
        impression(1, 1, "a", 0, now - 120 * day, "1||0.1000")
        impression(2, 1, "b", 1, now - 91 * day, "1||0.2000")
        impression(3, 1, "c", 2, now - 89 * day, "1||0.3000")
        impression(4, 2, "a", 0, now, "1||0.4000")
        impression(5, 2, "b", 1, null, "1||0.5000")
        exec("UPDATE impression SET visibleMs = 2500, gradedAt = 1, outcome = 1, appliedAt = 2, u = 1 WHERE id = 1")
        run(ListenSql.TRIM_OLD_SIGNALS, "before" to now - ListenSql.IMPRESSION_DAYS * day)
        assertEquals(listOf(listOf("1", null), listOf("2", null), listOf("3", "1||0.3000"), listOf("4", "1||0.4000"), listOf("5", "1||0.5000")),
            rows("SELECT id, signals FROM impression ORDER BY id"))
        // The old card is as How it's doing and Rebuild knew it: graded, applied, its time on screen.
        assertEquals(listOf(listOf("2500", "1", "1", "2")), rows("SELECT visibleMs, gradedAt, outcome, appliedAt FROM impression WHERE id = 1"))
    }

    @Test
    fun `and at most the cap of the newest cards keep them`() {
        for (i in 1..12) impression(i.toLong(), 1, "a", i, now, "1||0.${i}000")
        run(ListenSql.TRIM_SIGNALS_OVER_CAP, "cap" to 5)
        assertEquals((1..12).map { listOf("$it", if (it >= 8) "1||0.${it}000" else null) }, rows("SELECT id, signals FROM impression ORDER BY id"))
        // Under the cap, nothing changes; and every card is still there.
        run(ListenSql.TRIM_SIGNALS_OVER_CAP, "cap" to 50)
        assertEquals(5, rows("SELECT id FROM impression WHERE signals IS NOT NULL").size)
        assertEquals(12, rows("SELECT id FROM impression").size)
    }

    @Test
    fun `the cap holds the signals to a few megabytes`() {
        // About 110 bytes of signals a card (RecorderSizeTest): some 2.2 MB at the cap.
        assertEquals(20_000, ListenSql.IMPRESSION_CAP)
        assertEquals(90, ListenSql.IMPRESSION_DAYS)
    }
}
