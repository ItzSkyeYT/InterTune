/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.sql.Connection

/**
 * The library search's own history (LibrarySearchHistory): SearchHistorySql's queries, run against the exported schema as
 * on the device, and the DAO's two steps around them read from the source. Newest first; a search done again comes back
 * to the top once, whatever its case; Settings' Clear search history empties both searches' histories.
 */
class LibrarySearchHistorySqlTest {
    private lateinit var db: Connection

    @Before
    fun open() {
        db = SchemaDb.open()
    }

    @After
    fun close() = db.close()

    private fun exec(sql: String) = db.createStatement().use { it.execute(sql) }

    private fun words(sql: String): List<String> = db.createStatement().use { st ->
        st.executeQuery(sql).use { rs -> buildList { while (rs.next()) add(rs.getString("query")) } }
    }

    private val dao = File("src/main/java/com/dd3boh/outertune/db/DatabaseDao.kt").readText()

    /** A DAO function with a body, from its annotations to its closing brace. */
    private fun daoFunction(name: String): String {
        val start = dao.indexOf("fun $name(")
        assertTrue("DatabaseDao.$name", start >= 0)
        val from = dao.lastIndexOf("\n\n", start)
        return dao.substring(from, dao.indexOf("\n    }\n", start))
    }

    /** What the DAO's keepLibrarySearch does: the words in another case let go of, then Room's REPLACE insert. */
    private fun keep(words: String) {
        exec(SearchHistorySql.FORGET_LIBRARY_WORDS.replace(":query", "'$words'"))
        exec("INSERT OR REPLACE INTO library_search_history(`query`) VALUES ('$words')")
    }

    @Test
    fun `the library's history lists the newest search first`() {
        keep("abba")
        keep("daft punk")
        keep("queen")
        assertEquals(listOf("queen", "daft punk", "abba"), words(SearchHistorySql.LIBRARY_HISTORY))
    }

    @Test
    fun `a search done again goes back to the top, once, as it was last typed`() {
        keep("Daft Punk")
        keep("abba")
        keep("daft punk")
        assertEquals(listOf("daft punk", "abba"), words(SearchHistorySql.LIBRARY_HISTORY))
        keep("abba")
        assertEquals(listOf("abba", "daft punk"), words(SearchHistorySql.LIBRARY_HISTORY))
        // Other words that only start the same stay as they are.
        keep("abb")
        assertEquals(listOf("abb", "abba", "daft punk"), words(SearchHistorySql.LIBRARY_HISTORY))
    }

    @Test
    fun `the DAO keeps words in one transaction, the other case let go of first`() {
        val keep = daoFunction("keepLibrarySearch")
        assertTrue(keep, "@Transaction" in keep)
        val forget = keep.indexOf("forgetLibrarySearch(query)")
        assertTrue(keep, forget >= 0 && forget < keep.indexOf("insert(LibrarySearchHistory(query = query, profileId = activeProfileId()))"))
        assertTrue("@Query(SearchHistorySql.FORGET_LIBRARY_WORDS)\n    fun forgetLibrarySearch(query: String)" in dao)
        assertTrue("@Insert(onConflict = OnConflictStrategy.REPLACE)\n    fun insert(searchHistory: LibrarySearchHistory)" in dao)
        assertTrue("@Query(SearchHistorySql.LIBRARY_HISTORY)\n    fun librarySearchHistory(): Flow<List<LibrarySearchHistory>>" in dao)
    }

    @Test
    fun `the two searches keep their words apart`() {
        exec("INSERT INTO search_history(`query`) VALUES ('online only')")
        keep("library only")
        assertEquals(listOf("library only"), words(SearchHistorySql.LIBRARY_HISTORY))
        assertEquals(listOf("online only"), words("SELECT * FROM search_history WHERE `query` LIKE '' || '%' ORDER BY id DESC"))
        // YouTube Music's search reads its own table only, as it always has: the active profile's rows of it.
        assertTrue("@Query(\"SELECT * FROM my_search_history WHERE `query` LIKE :query || '%' ORDER BY id DESC\")" in dao)
    }

    @Test
    fun `Clear search history in Settings empties both histories`() {
        exec("INSERT INTO search_history(`query`) VALUES ('daft punk')")
        keep("abba")
        exec(SearchHistorySql.CLEAR_ONLINE_HISTORY)
        exec(SearchHistorySql.CLEAR_LIBRARY_HISTORY)
        assertEquals(emptyList<String>(), words("SELECT * FROM search_history"))
        assertEquals(emptyList<String>(), words(SearchHistorySql.LIBRARY_HISTORY))

        val clear = daoFunction("clearSearchHistory")
        assertTrue(clear, "@Transaction" in clear)
        assertTrue(clear, "clearOnlineSearchHistory()" in clear)
        assertTrue(clear, "clearLibrarySearchHistory()" in clear)
        assertTrue("@Query(SearchHistorySql.CLEAR_ONLINE_HISTORY)\n    fun clearOnlineSearchHistory()" in dao)
        assertTrue("@Query(SearchHistorySql.CLEAR_LIBRARY_HISTORY)\n    fun clearLibrarySearchHistory()" in dao)
        // Settings' Clear search history is the one that calls it.
        val settings = File("src/main/java/com/dd3boh/outertune/ui/screens/settings/fragments/LibraryFrag.kt").readText()
        assertTrue(settings.substringAfter("fun ColumnScope.SearchHistoryFrag()").contains("clearSearchHistory()"))
    }
}
