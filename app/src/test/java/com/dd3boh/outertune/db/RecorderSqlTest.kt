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
 * time on screen and an unlike's like.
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
}
