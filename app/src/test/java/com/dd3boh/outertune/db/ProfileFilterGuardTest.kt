/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Listening profiles (Unreleased.PROFILES) keep each person's history, counts and recommendations apart in one database:
 * every row of a table that holds a person's own carries its profile (ProfileSql.TABLES), every read of them goes
 * through a view that keeps to the active profile (ProfileSql.VIEWS), and every write names its profile. A query that
 * forgets either mixes two people, and nothing on a screen would show it: one person's plays would only seed the other's
 * Quick picks. So this reads every string of the app's code, as OldSqliteWordsTest does, and holds each query to the
 * rules:
 * - a read names a view, never one of those tables, unless it is keyed by a profile it names or by a row's own id, or is
 *   one of the few that must see every profile ([EVERY_PROFILE], each with why);
 * - an insert in SQL names the profileId column;
 * - an update or a delete names a profile, keeps to a view, or is keyed by a row's own id (or its build's).
 * And beside them: each of those tables has its view, its entity a profileId with no default (so the compiler stops a
 * write that names none), and its rows go when their profile is deleted.
 */
class ProfileFilterGuardTest {

    private val sources = File("src/main/java/com/dd3boh/outertune")

    /** A string of the app's code: where it is, and what is between its quotes, templates as written. */
    private data class Literal(val file: String, val line: Int, val text: String)

    /** Every string literal of [text], comments left out: raw strings, plain ones, and the strings inside templates. */
    private fun literals(file: String, text: String): List<Literal> {
        val out = mutableListOf<Literal>()
        val newlines = text.indices.filter { text[it] == '\n' }
        fun lineAt(at: Int) = newlines.binarySearch(at).let { if (it < 0) -it - 1 else it } + 1

        /** The string opened at [at]; returns where it ends. Strings inside its templates are read too. */
        fun string(at: Int): Int {
            if (text.startsWith("\"\"\"", at)) {
                val end = text.indexOf("\"\"\"", at + 3).let { if (it < 0) text.length else it }
                out += Literal(file, lineAt(at), text.substring(at + 3, end))
                return end + 3
            }
            var i = at + 1
            val body = StringBuilder()
            while (i < text.length && text[i] != '"' && text[i] != '\n') {
                when {
                    text[i] == '\\' -> { body.append(text, i, minOf(i + 2, text.length)); i += 2 }
                    text.startsWith("\${", i) -> {
                        var depth = 0
                        var j = i + 1
                        while (j < text.length) {
                            when (text[j]) {
                                '"' -> { j = string(j); continue }
                                '{' -> depth++
                                '}' -> if (--depth == 0) break
                            }
                            j++
                        }
                        body.append(text, i, minOf(j + 1, text.length))
                        i = j + 1
                    }
                    else -> body.append(text[i++])
                }
            }
            out += Literal(file, lineAt(at), body.toString())
            return i + 1
        }

        var i = 0
        while (i < text.length) {
            when {
                text.startsWith("//", i) -> i = text.indexOf('\n', i).let { if (it < 0) text.length else it }
                text.startsWith("/*", i) -> i = text.indexOf("*/", i + 2).let { if (it < 0) text.length else it + 2 }
                text[i] == '\'' -> {
                    var j = i + 1
                    while (j < text.length && text[j] != '\'') j += if (text[j] == '\\') 2 else 1
                    i = j + 1
                }
                text[i] == '"' -> i = string(i)
                else -> i++
            }
        }
        return out
    }

    private val all: List<Literal> = sources.walkTopDown().filter { it.isFile && it.extension == "kt" }.sortedBy { it.path }
        .flatMap { literals(it.relativeTo(sources).path, it.readText()) }.toList()

    private val tables = ProfileSql.VIEWS.keys
    private val names = tables.joinToString("|") { Regex.escape(it) }

    private val read = Regex("""(?i)(?<!DELETE\s)(?<![\w.])(?:FROM|JOIN)\s+[`"]?($names)[`"]?(?!\w)""")
    private val insert = Regex("""(?i)\bINSERT\s+(?:OR\s+\w+\s+)?INTO\s+[`"]?($names)[`"]?(?!\w)""")
    private val change = Regex("""(?i)\b(?:UPDATE|DELETE\s+FROM)\s+[`"]?($names)[`"]?(?!\w)""")

    /** Keyed by a profile it names: a parameter, or the active profile's subquery. */
    private val namesProfile = Regex("""profileId\s*=\s*(?::\w+|[$]ACTIVE\b|[$]\{ProfileSql\.ACTIVE})""")

    /** Keyed by a row's own id, or a card by its build's. */
    private val byRow = Regex("""(?i)\bWHERE\s+(?:\w+\.)?(?:id\s*(?:=|IN\b)|buildId\s*=\s*:)""")

    private val view = Regex("""\bmy_\w+""")

    private fun Literal.allowed(): String? =
        EVERY_PROFILE.entries.firstOrNull { (key, _) -> key.first == file && key.second in text }?.value

    @Test
    fun `the app's queries are read, so the rules have something to look at`() {
        assertTrue("too few strings read: ${all.size}", all.size > 1000)
        val sql = all.filter { view.containsMatchIn(it.text) }
        assertTrue("too few reads of the views found: ${sql.size}", sql.size > 80)
        // And the reading finds what is written: a read, a write and a template of the active profile.
        assertTrue(all.any { it.file == "db/StatsSql.kt" && "FROM my_listen l" in it.text })
        assertTrue(all.any { it.file == "db/RecommendationSql.kt" && "profileId = \${ProfileSql.ACTIVE}" in it.text })
    }

    @Test
    fun `every read of a person's rows goes through a view of the active profile`() {
        val found = all.flatMap { literal ->
            read.findAll(literal.text).mapNotNull { m ->
                if (namesProfile.containsMatchIn(literal.text) || byRow.containsMatchIn(literal.text) || literal.allowed() != null) null
                else "${literal.file}:${literal.line} reads ${m.groupValues[1]} itself: ${literal.text.trim().take(140)}"
            }.toList()
        }
        assertEquals("read it through its view (${ProfileSql.VIEWS.values.joinToString()})", emptyList<String>(), found)
    }

    @Test
    fun `every insert in SQL into a person's table names the profile`() {
        val found = all.filter { insert.containsMatchIn(it.text) && "profileId" !in it.text && it.allowed() == null }
            .map { "${it.file}:${it.line} ${it.text.trim().take(140)}" }
        assertEquals("give it a profileId: the active profile's, or the play's own", emptyList<String>(), found)
    }

    @Test
    fun `every update and delete of a person's rows keeps to a profile or to one row`() {
        val found = all.filter { literal ->
            change.containsMatchIn(literal.text) && "profileId" !in literal.text && !view.containsMatchIn(literal.text) &&
                !byRow.containsMatchIn(literal.text) && literal.allowed() == null
        }.map { "${it.file}:${it.line} ${it.text.trim().take(140)}" }
        assertEquals("keep it to the active profile's rows, or to rows by their id", emptyList<String>(), found)
    }

    @Test
    fun `the reads let through for every profile are still there, each for its reason`() {
        val gone = EVERY_PROFILE.keys.filter { (file, text) -> all.none { it.file == file && text in it.text } }
        assertEquals("the list says something true", emptyList<Pair<String, String>>(), gone)
        assertTrue(EVERY_PROFILE.values.all { it.isNotBlank() })
    }

    @Test
    fun `each of those tables has its view, and each view keeps to the active profile`() {
        assertEquals(ProfileSql.TABLES.toSet() + "impression", tables)
        val rows = File(sources, "db/entities/MyRows.kt").readText()
        val profileSql = File(sources, "db/ProfileSql.kt").readText()
        val database = File(sources, "db/MusicDatabase.kt").readText()
        for ((table, viewName) in ProfileSql.VIEWS) {
            val made = Regex("""@DatabaseView\(viewName = "$viewName", value = ProfileSql\.(\w+)\)\s*data class (\w+)""").find(rows)
            assertTrue("$viewName has no view in MyRows.kt", made != null)
            val (constant, name) = made!!.destructured
            val sql = Regex("""const val $constant = "([^"]*)"""").find(profileSql)!!.groupValues[1]
            if (table == "impression") assertEquals("SELECT * FROM impression WHERE buildId IN (SELECT id FROM row_build WHERE profileId = \$ACTIVE)", sql)
            else assertEquals("SELECT * FROM $table WHERE profileId = \$ACTIVE", sql)
            assertTrue("$viewName is not one of the database's views", "        $name::class," in database)
        }
        assertEquals("(SELECT id FROM profile WHERE active = 1)", ProfileSql.ACTIVE)
        // A song's play counts, read with every song, are the active profile's too.
        assertTrue("entity = MyPlayCount::class," in File(sources, "db/entities/Song.kt").readText())
    }

    @Test
    fun `each of those tables' entities has a profileId every write must give`() {
        val entities = File(sources, "db/entities").listFiles()!!.filter { it.extension == "kt" }.map { it.readText() }
        for (table in ProfileSql.TABLES) {
            val entity = entities.singleOrNull { Regex("""tableName = "$table"""").containsMatchIn(it) }
            assertTrue("no entity of $table", entity != null)
            assertTrue("$table's entity has no profileId", Regex("""@ColumnInfo\(defaultValue = "1"\) val profileId: Long,""").containsMatchIn(entity!!))
            assertFalse("$table's profileId has a default in Kotlin: a write that forgets it would be profile 1's", Regex("""val profileId: Long\s*=""").containsMatchIn(entity))
        }
        // And nothing else has one: a table with a profileId and no view would be read whole.
        val withProfile = entities.mapNotNull { Regex("""tableName = "(\w+)"""").find(it)?.takeIf { _ -> "val profileId: Long" in it }?.groupValues?.get(1) }
        assertEquals(ProfileSql.TABLES.sorted(), withProfile.sorted())
    }

    @Test
    fun `deleting a profile deletes its rows of every one of those tables`() {
        val profileSql = File(sources, "db/ProfileSql.kt").readText()
        val dao = File(sources, "db/daos/ProfilesDao.kt").readText()
        val delete = dao.substringAfter("fun deleteProfile(id: Long): Boolean {").substringBefore("\n    }")
        for (table in ProfileSql.TABLES) {
            val constant = Regex("""const val (\w+) = "DELETE FROM $table WHERE profileId = :id"""").find(profileSql)?.groupValues?.get(1)
            assertTrue("no delete of $table's rows", constant != null)
            val function = Regex("""@Query\(ProfileSql\.$constant\)\s+fun (\w+)\(id: Long\)""").find(dao)?.groupValues?.get(1)
            assertTrue("no DAO function for $constant", function != null)
            assertTrue("deleteProfile does not call $function", "$function(id)" in delete)
        }
        // A card goes with its build: its foreign key deletes it.
        val schema = File("schemas/com.dd3boh.outertune.db.InternalDatabase/${MusicDatabase.MUSIC_DATABASE_VERSION}.json").readText()
        assertTrue(Regex(""""table": "row_build",\s*"onDelete": "CASCADE"""").containsMatchIn(schema))
    }

    private companion object {
        /** The queries that read or change those tables for every profile at once, by a piece of their text, and why. */
        val EVERY_PROFILE = mapOf(
            ("db/daos/ListenDao.kt" to "SELECT * FROM listen WHERE endReason = 6 ORDER BY startedAt DESC") to
                "openListensOfEveryProfile: the rows a death left open are closed at the next start, whoever's play it was.",
            ("db/daos/ListenDao.kt" to "FROM event e JOIN song s ON s.id = e.songId") to
                "pendingLegacyEvents: the backfill turns every profile's legacy events into listens, each with its event's profile.",
            ("db/daos/ListenDao.kt" to "SELECT * FROM listen WHERE sourceEventId IS NOT NULL ORDER BY sourceEventId DESC LIMIT 1") to
                "lastBackfilledListen: where the backfill over every profile's events goes on from.",
            ("db/daos/ListenDao.kt" to "UPDATE related_song_map SET fetchedAt = (SELECT MIN(l.startedAt) FROM listen l") to
                "dateLegacyRelatedEdges: the related lists are the phone's, dated by the first play of their song by anyone.",
            ("db/ListenSql.kt" to "DELETE FROM listen_signal WHERE kind IN (\$RECORDED_KINDS) AND at < :before") to
                "TRIM_OLD_RECORDED: the recorder's rows are kept to 180 days for the phone's storage, every profile's alike.",
            ("db/ListenSql.kt" to "AND id <= (SELECT id FROM listen_signal WHERE kind IN (\$RECORDED_KINDS)") to
                "TRIM_RECORDED_OVER_CAP: and to one cap for the phone, every profile's together.",
            ("migration/MetrolistImport.kt" to "SELECT COUNT(*) FROM event") to
                "Metrolist's own database, read in the summary before an import: it has no profiles.",
            ("migration/MetrolistImport.kt" to "SELECT songId, timestamp, playTime FROM event") to "Metrolist's plays, read from its database.",
            ("migration/MetrolistImport.kt" to "SELECT song, year, month, count FROM playCount") to "Metrolist's counts, read from its database.",
            ("migration/MetrolistImport.kt" to "SELECT query FROM search_history ORDER BY id") to "Metrolist's searches, read from its database.",
            ("db/MusicDatabase.kt" to "SELECT * FROM event") to "Migration12To13, on a schema of before profiles.",
            ("db/MusicDatabase.kt" to "SELECT * FROM playCount WHERE song = ? AND year = ? AND month = ?") to "Migration12To13, on a schema of before profiles.",
            ("db/MusicDatabase.kt" to "UPDATE playCount SET count = count + 1 WHERE song = ? AND year = ? AND month = ?") to "Migration12To13, on a schema of before profiles.",
            ("db/MusicDatabase.kt" to "INSERT INTO playCount (song, year, month, count) VALUES (?, ?, ?, ?)") to "Migration12To13, on a schema of before profiles.",
        )
    }
}
