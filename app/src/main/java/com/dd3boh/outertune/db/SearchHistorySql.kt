/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db

/**
 * The two searches' histories, kept apart: YouTube Music's (SearchHistory) and the library's (LibrarySearchHistory).
 * Here so LibrarySearchHistorySqlTest runs them as the phone does. Each profile's own (Unreleased.PROFILES): these read
 * and clear the active profile's.
 */
object SearchHistorySql {

    /** The library search's history, the newest search first. */
    const val LIBRARY_HISTORY = "SELECT * FROM my_library_search_history ORDER BY id DESC"

    /**
     * The words already in the library's history in any case, let go of before they are kept again: a search done again
     * comes back once, at the top, as it was last typed. The table's unique index alone only knows the same case.
     */
    const val FORGET_LIBRARY_WORDS = "DELETE FROM library_search_history WHERE `query` = :query COLLATE NOCASE AND profileId = ${ProfileSql.ACTIVE}"

    const val CLEAR_LIBRARY_HISTORY = "DELETE FROM library_search_history WHERE profileId = ${ProfileSql.ACTIVE}"

    const val CLEAR_ONLINE_HISTORY = "DELETE FROM search_history WHERE profileId = ${ProfileSql.ACTIVE}"
}
