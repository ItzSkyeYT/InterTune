/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db

import com.dd3boh.outertune.engine.EngineSql
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.sql.Connection

/**
 * Two people on one phone (Unreleased.PROFILES), on the schema Room exported, with the app's own SQL: each one's history,
 * counts, searches and recommendations are read through the views of the active profile, a switch is one statement that
 * changes every read at once, a play's rows stay with the profile of its listen, and deleting a profile takes its rows
 * and nobody else's. ProfileFilterGuardTest holds every query of the app to the same rules by reading them.
 */
class ProfileSqlTest {

    private lateinit var db: Connection

    @Before
    fun open() {
        db = SchemaDb.open()
        for (id in listOf("s1", "s2", "s3", "s4")) exec("INSERT INTO song(id, title, duration, liked) VALUES ('$id', '$id', 200, 0)")
        exec("INSERT INTO profile(id, name, colour, createdAt, active) VALUES (2, 'Sam', 0, 0, 0)")
    }

    @After
    fun close() = db.close()

    private fun exec(sql: String) = db.createStatement().use { it.execute(sql) }

    /** [sql] with its parameters, :named ones by the order they first come in, as SQLite numbers them. */
    private fun run(sql: String, vararg args: Any?) = db.prepareStatement(sql).use { st ->
        args.forEachIndexed { i, a -> st.setObject(i + 1, a) }
        st.executeUpdate()
    }

    private fun strings(sql: String, vararg args: Any?): List<String?> = db.prepareStatement(sql).use { st ->
        args.forEachIndexed { i, a -> st.setObject(i + 1, a) }
        st.executeQuery().use { rs -> buildList { while (rs.next()) add(rs.getString(1)) } }
    }

    private fun long(sql: String, vararg args: Any?): Long = strings(sql, *args).single()!!.toLong()

    /** The words of a search history read by [sql]: its `query` column. */
    private fun words(sql: String): List<String> = db.createStatement().use { st ->
        st.executeQuery(sql).use { rs -> buildList { while (rs.next()) add(rs.getString("query")) } }
    }

    private fun switchTo(id: Long) = run(ProfileSql.SWITCH, id)

    /** A closed listen of [song] for [profile], and its counted play when [counted]; the listen's id. */
    private fun play(song: String, profile: Long, startedAt: Long, counted: Boolean = true, session: Long = startedAt): Long {
        val event = if (counted) {
            exec("INSERT INTO event(songId, timestamp, playTime, profileId) VALUES ('$song', ${startedAt + 180_000}, 180000, $profile)")
            long("SELECT last_insert_rowid()")
        } else null
        exec(
            """INSERT INTO listen(songId, startedAt, endedAt, tzOffsetMin, playedMs, durationMs, ratio, endReason, origin,
                originSlot, queueId, autoplayDepth, sessionId, counted, sourceEventId, endPositionMs, profileId)
            VALUES ('$song', $startedAt, ${startedAt + 180_000}, 60, 180000, 200000, 0.9, 1, 2, -1, 0, 0, $session,
                ${if (counted) 1 else 0}, ${event ?: "NULL"}, 180000, $profile)"""
        )
        return long("SELECT last_insert_rowid()")
    }

    @Test
    fun `everything there is before a second profile is the first's, and the first is the one listening`() {
        assertEquals(listOf("1"), strings("SELECT id FROM profile WHERE active = 1"))
        assertEquals(1L, long(ProfileSql.ACTIVE_ID))
        exec("INSERT INTO event(songId, timestamp, playTime) VALUES ('s1', 1, 1)")
        assertEquals(listOf("1"), strings("SELECT profileId FROM event"))
        assertEquals(1L, long("SELECT COUNT(*) FROM my_event"))
    }

    @Test
    fun `each profile reads its own rows, and a switch changes every read at once`() {
        play("s1", profile = 1, startedAt = 1_000_000)
        play("s2", profile = 2, startedAt = 2_000_000)
        exec("INSERT INTO playCount(song, year, month, count, profileId) VALUES ('s1', 2026, 12, 4, 1), ('s1', 2026, 12, 1, 2)")
        exec("INSERT INTO search_history(`query`, profileId) VALUES ('daft punk', 1), ('abba', 2)")
        exec("INSERT INTO library_search_history(`query`, profileId) VALUES ('discovery', 1), ('arrival', 2)")
        exec("INSERT INTO recommendation_exclusion(kind, targetId, label, reason, createdAt, profileId) VALUES (1, 's3', 's3', 1, 0, 2)")
        exec("INSERT INTO engine_weight(name, value, prior, lo, hi, updates, profileId) VALUES ('x_like', 0.9, 0.5, 0.0, 2.0, 3, 1)")

        assertEquals(listOf("s1"), strings("SELECT songId FROM my_listen"))
        assertEquals(listOf("s1"), strings("SELECT songId FROM my_event"))
        assertEquals(listOf("4"), strings("SELECT count FROM my_play_count WHERE song = 's1'"))
        assertEquals(listOf("daft punk"), strings("SELECT `query` FROM my_search_history"))
        assertEquals(listOf("discovery"), words(SearchHistorySql.LIBRARY_HISTORY))
        assertEquals(emptyList<String>(), strings("SELECT targetId FROM my_recommendation_exclusion"))
        assertEquals(listOf("x_like"), strings("SELECT name FROM my_engine_weight"))

        switchTo(2)
        assertEquals(2L, long(ProfileSql.ACTIVE_ID))
        assertEquals(listOf("s2"), strings("SELECT songId FROM my_listen"))
        assertEquals(listOf("s2"), strings("SELECT songId FROM my_event"))
        assertEquals(listOf("1"), strings("SELECT count FROM my_play_count WHERE song = 's1'"))
        assertEquals(listOf("abba"), strings("SELECT `query` FROM my_search_history"))
        assertEquals(listOf("arrival"), words(SearchHistorySql.LIBRARY_HISTORY))
        assertEquals(listOf("s3"), strings("SELECT targetId FROM my_recommendation_exclusion"))
        assertEquals("a profile new to learning starts from the priors", emptyList<String>(), strings("SELECT name FROM my_engine_weight"))
        // And nothing was moved or lost by the switch: every row is still in its table.
        assertEquals(2L, long("SELECT COUNT(*) FROM listen"))
    }

    @Test
    fun `a switch to a profile that is not there changes nothing, and there is always one listening`() {
        switchTo(99)
        assertEquals(listOf("1"), strings("SELECT id FROM profile WHERE active = 1"))
        switchTo(2)
        assertEquals(listOf("2"), strings("SELECT id FROM profile WHERE active = 1"))
        // A database left with none active, or two, is put right as it opens (OneProfileActive).
        exec("UPDATE profile SET active = 0")
        assertEquals("a write still names a profile", 1L, long(ProfileSql.ACTIVE_ID))
        ProfileSql.ENSURE.forEach { exec(it) }
        assertEquals(listOf("1"), strings("SELECT id FROM profile WHERE active = 1"))
        exec("UPDATE profile SET active = 1")
        ProfileSql.ENSURE.forEach { exec(it) }
        assertEquals(listOf("1"), strings("SELECT id FROM profile WHERE active = 1"))
    }

    @Test
    fun `History, Stats and the Recap are the active profile's`() {
        play("s1", profile = 1, startedAt = 1_000_000)
        play("s2", profile = 2, startedAt = 2_000_000)
        play("s3", profile = 2, startedAt = 3_000_000, counted = false)
        val history = JdbcHistory(db)
        assertEquals(listOf("s1"), history.plays().map { it.songId })
        assertEquals(listOf("1"), strings(StatsSql.TOTALS, 0L, Long.MAX_VALUE))
        assertEquals(listOf("1"), strings(RecapSql.AMOUNT, 0L, Long.MAX_VALUE))
        switchTo(2)
        assertEquals(listOf("s3", "s2"), history.plays().map { it.songId })
        assertEquals(listOf("2"), strings(StatsSql.TOTALS, 0L, Long.MAX_VALUE))
        assertEquals("one counted, the other a glance", listOf("1"), strings(RecapSql.AMOUNT, 0L, Long.MAX_VALUE))
    }

    @Test
    fun `Quick picks are made from the listener's own plays alone`() {
        exec("INSERT INTO related_song_map(songId, relatedSongId) VALUES ('s1', 's3'), ('s2', 's4')")
        play("s1", profile = 1, startedAt = 1_000_000)
        play("s2", profile = 2, startedAt = 2_000_000)
        val now = 3_000_000L
        assertEquals(listOf("s3"), strings(RecommendationSql.QUICK_PICKS, now))
        switchTo(2)
        assertEquals(listOf("s4"), strings(RecommendationSql.QUICK_PICKS, now))
    }

    @Test
    fun `forgetting and clearing are the listener's own`() {
        // The same session id in both, as two plays at the very same moment would have.
        play("s1", profile = 1, startedAt = 1_000_000, session = 7)
        play("s2", profile = 2, startedAt = 1_000_000, session = 7)
        assertEquals(1, run(EngineSql.FORGET_SESSION, 7L))
        assertEquals(listOf("2"), strings("SELECT profileId FROM listen WHERE learn = 1"))
        exec("INSERT INTO library_search_history(`query`, profileId) VALUES ('discovery', 1), ('arrival', 2)")
        exec(SearchHistorySql.CLEAR_LIBRARY_HISTORY)
        assertEquals(listOf("arrival"), strings("SELECT `query` FROM library_search_history"))
    }

    @Test
    fun `what a play leaves behind is its own listen's profile's, whoever listens by then`() {
        val listen = play("s1", profile = 1, startedAt = 1_000_000)
        switchTo(2)
        assertEquals(listOf("1"), strings(ProfileSql.PROFILE_OF_LISTEN, listen))
        // Removed from History: the mark is the piece's profile's.
        run(HistorySql.MARK_REMOVED, listen, "s1", 5L)
        assertEquals(listOf("1"), strings("SELECT profileId FROM listen_signal WHERE listenId = $listen"))
    }

    @Test
    fun `deleting a profile takes its rows and nobody else's, and the first left is listening`() {
        play("s1", profile = 1, startedAt = 1_000_000)
        val theirs = play("s2", profile = 2, startedAt = 2_000_000)
        exec("INSERT INTO listen_signal(listenId, songId, kind, positionMs, value, at, profileId) VALUES ($theirs, 's2', 1, 0, 0, 0, 2)")
        exec("INSERT INTO playCount(song, year, month, count, profileId) VALUES ('s1', 2026, 12, 4, 1), ('s2', 2026, 12, 1, 2)")
        exec("INSERT INTO row_build(id, builtAt, rowKey, sessionId, bucket, contextChip, dial, engineVersion, seeds, weights, profileId) VALUES (8, 1, 1, 1, 0, 0, 15, 0, '[]', '{}', 2)")
        exec("INSERT INTO impression(buildId, songId, slot) VALUES (8, 's2', 0)")
        exec("INSERT INTO engine_weight(name, value, prior, lo, hi, updates, profileId) VALUES ('x_like', 0.9, 0.5, 0.0, 2.0, 3, 2)")
        exec("INSERT INTO recommendation_exclusion(kind, targetId, label, reason, createdAt, profileId) VALUES (1, 's3', 's3', 1, 0, 2)")
        exec("INSERT INTO search_history(`query`, profileId) VALUES ('abba', 2)")
        exec("INSERT INTO library_search_history(`query`, profileId) VALUES ('arrival', 2)")
        exec("""INSERT INTO recent_activity(id, title, thumbnail, explicit, shareLink, type, playlistId, radioPlaylistId, shufflePlaylistId, date, profileId)
            VALUES ('MPREb_1', 'Discovery', NULL, 0, '', 'ALBUM', NULL, NULL, NULL, 1, 2)""")
        switchTo(2)
        assertEquals("what the question before deleting says", 1L, long(ProfileSql.PLAYS_OF, 2L))

        // ProfilesDao.deleteProfile's statements, in its order, in one transaction.
        db.autoCommit = false
        for (sql in listOf(
            ProfileSql.DELETE_LISTENS, ProfileSql.DELETE_EVENTS, ProfileSql.DELETE_PLAY_COUNTS, ProfileSql.DELETE_LISTEN_SIGNALS,
            ProfileSql.DELETE_ROW_BUILDS, ProfileSql.DELETE_ENGINE_WEIGHTS, ProfileSql.DELETE_EXCLUSIONS, ProfileSql.DELETE_SEARCH_HISTORY,
            ProfileSql.DELETE_LIBRARY_SEARCH_HISTORY, ProfileSql.DELETE_RECENT_ACTIVITY, ProfileSql.DELETE_PROFILE,
        )) run(sql, 2L)
        exec(ProfileSql.ACTIVATE_FIRST_IF_NONE)
        db.commit()
        db.autoCommit = true

        for (table in ProfileSql.TABLES) {
            assertTrue("$table keeps rows of a profile that is gone", strings("SELECT DISTINCT profileId FROM `$table`").all { it == "1" })
        }
        assertEquals("its cards went with its builds", 0L, long("SELECT COUNT(*) FROM impression"))
        assertEquals(listOf("s1"), strings("SELECT songId FROM listen"))
        assertEquals(listOf("4"), strings("SELECT count FROM playCount"))
        assertEquals("the songs are the phone's", 4L, long("SELECT COUNT(*) FROM song"))
        assertEquals(listOf("1"), strings("SELECT id FROM profile WHERE active = 1"))
        assertEquals(listOf("s1"), strings("SELECT songId FROM my_listen"))
    }
}
