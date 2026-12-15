/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db

import com.dd3boh.outertune.db.daos.PodcastSql
import com.dd3boh.outertune.db.entities.EpisodeEntity
import com.dd3boh.outertune.podcasts.EpisodeProgress
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.sql.Connection

/** The podcasts' queries (PodcastsDao), on the schema Room exports for this version (Unreleased.PODCASTS). */
class PodcastsDaoSqlTest {
    private lateinit var db: Connection

    @Before
    fun open() {
        db = SchemaDb.open()
    }

    @After
    fun close() = db.close()

    private fun exec(sql: String) { db.createStatement().use { it.execute(sql) } }

    private fun rows(sql: String): List<List<String?>> = db.createStatement().use { st ->
        st.executeQuery(sql).use { rs ->
            val n = rs.metaData.columnCount
            buildList { while (rs.next()) add((1..n).map { rs.getString(it) }) }
        }
    }

    /** As Room's REPLACE writes a whole row. */
    private fun upsert(e: EpisodeEntity) = exec(
        "INSERT OR REPLACE INTO episode(id, showId, positionMs, durationMs, playedAt, heardAt) VALUES " +
            "('${e.id}', ${e.showId?.let { "'$it'" } ?: "NULL"}, ${e.positionMs}, ${e.durationMs}, ${e.playedAt ?: "NULL"}, ${e.heardAt ?: "NULL"})"
    )

    private fun podcast(id: String, title: String, savedAt: Long) =
        exec("INSERT OR REPLACE INTO podcast(id, title, author, savedAt) VALUES ('$id', '$title', 'Maker', $savedAt)")

    @Test
    fun `a page's places come back by its ids, and an episode never heard has none`() {
        upsert(EpisodeEntity("a", "PLshow", 60_000, 1_500_000, null, 10))
        upsert(EpisodeEntity("b", "PLshow", 0, 900_000, 20, 20))
        upsert(EpisodeEntity("other", "PLelse", 5_000, 100_000, null, 30))
        val got = rows(PodcastSql.EPISODES.replace(":ids", "'a', 'b', 'c'") + " ORDER BY id")
        assertEquals(listOf(listOf("a", "PLshow", "60000", "1500000", null, "10"), listOf("b", "PLshow", "0", "900000", "20", "20")), got)
        assertEquals(3, rows(PodcastSql.ALL_EPISODES).size)
    }

    @Test
    fun `a song once noted as an episode is not read back as one, by its artist's page`() {
        // What a radio's nightcore left behind as it played: no show, and its own song row says whose it is.
        exec("INSERT INTO song(id, title, duration, liked) VALUES ('9dQNoOWjLWk', 'Nightcore - Believer', 194, 0)")
        exec("INSERT INTO artist(id, name, lastUpdateTime) VALUES ('UC0aXrjVxG5pZr99v77wZdPQ', 'Imagine Dragons', 0)")
        exec("INSERT INTO song_artist_map(songId, artistId, position) VALUES ('9dQNoOWjLWk', 'UC0aXrjVxG5pZr99v77wZdPQ', 0)")
        upsert(EpisodeEntity("9dQNoOWjLWk", null, 11_000, 194_000, null, 10))
        // Episodes: one with its show, one marked as played with no show and no song row, one by its show's page.
        upsert(EpisodeEntity("a", "PLshow", 60_000, 1_500_000, null, 10))
        upsert(EpisodeEntity("b", null, 0, 900_000, 20, 20))
        exec("INSERT INTO song(id, title, duration, liked) VALUES ('c', 'Episode', 1500, 0)")
        exec("INSERT INTO artist(id, name, lastUpdateTime) VALUES ('MPSPPLshow', 'The Daily', 0)")
        exec("INSERT INTO song_artist_map(songId, artistId, position) VALUES ('c', 'MPSPPLshow', 0)")
        upsert(EpisodeEntity("c", null, 5_000, 1_500_000, null, 30))
        assertEquals(setOf("a", "b", "c"), rows(PodcastSql.ALL_EPISODES).map { it[0] }.toSet())
    }

    @Test
    fun `the library's podcasts by date added and by name, and one taken out is gone`() {
        podcast("PL2", "the Daily", 200)
        podcast("PL1", "Zebra talks", 100)
        podcast("PL3", "Apple stories", 300)
        assertEquals(listOf("PL1", "PL2", "PL3"), rows(PodcastSql.BY_DATE).map { it[0] })
        // Not by case: "the Daily" between Apple and Zebra.
        assertEquals(listOf("PL3", "PL2", "PL1"), rows(PodcastSql.BY_NAME).map { it[0] })
        assertEquals(listOf("the Daily"), rows(PodcastSql.PODCAST.replace(":id", "'PL2'")).map { it[1] })
        exec(PodcastSql.REMOVE.replace(":id", "'PL2'"))
        assertEquals(listOf("PL1", "PL3"), rows(PodcastSql.BY_DATE).map { it[0] })
        assertEquals(emptyList<List<String?>>(), rows(PodcastSql.PODCAST.replace(":id", "'PL2'")))
    }

    @Test
    fun `Mark as played and unplayed write the whole place, the show kept`() {
        val heard = EpisodeProgress.heard("ep", null, "PLshow", 600_000, 1_800_000, ended = false, now = 1)
        upsert(heard)
        upsert(EpisodeProgress.marked("ep", heard, null, played = true, now = 2))
        assertEquals(listOf(listOf("ep", "PLshow", "0", "1800000", "2", "2")), rows(PodcastSql.ALL_EPISODES))
        upsert(EpisodeProgress.marked("ep", EpisodeEntity("ep", "PLshow", 0, 1_800_000, 2, 2), null, played = false, now = 3))
        assertEquals(listOf(listOf("ep", "PLshow", "0", "1800000", null, "3")), rows(PodcastSql.ALL_EPISODES))
    }

    @Test
    fun `clear listen history takes every episode's place and keeps the library's podcasts`() {
        podcast("PLshow", "The Daily", 100)
        upsert(EpisodeEntity("a", "PLshow", 60_000, 1_500_000, null, 10))
        upsert(EpisodeEntity("b", "PLshow", 0, 900_000, 20, 20))
        exec(PodcastSql.CLEAR_EPISODES)
        assertEquals(emptyList<List<String?>>(), rows(PodcastSql.ALL_EPISODES))
        assertEquals(listOf("PLshow"), rows(PodcastSql.BY_DATE).map { it[0] })
        // DatabaseDao.clearListenHistory runs it with the rest of what was played.
        val dao = java.io.File("src/main/java/com/dd3boh/outertune/db/DatabaseDao.kt").readText()
        val clear = dao.substringAfter("fun clearListenHistory() {").substringBefore("}")
        assertTrue("clearEpisodes()" in clear)
    }

    @Test
    fun `no podcast table touches a song, a listen or a playlist`() {
        exec("INSERT INTO song(id, title, duration, liked) VALUES ('ep', 'Episode', 1500, 0)")
        upsert(EpisodeEntity("ep", "PLshow", 1, 2, null, 3))
        // No foreign key: a song's row can go, and the place stays.
        exec("DELETE FROM song WHERE id = 'ep'")
        assertEquals(1, rows(PodcastSql.ALL_EPISODES).size)
        assertEquals(listOf(listOf<String?>("0")), rows("SELECT COUNT(*) FROM listen"))
    }
}
