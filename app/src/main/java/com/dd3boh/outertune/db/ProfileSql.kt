/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db

/**
 * Listening profiles (Unreleased.PROFILES) in SQL, kept as constants so the DAOs, the views and the tests run the same
 * text, the way [StatsSql] is.
 *
 * A person's own rows carry the id of the profile they belong to, in the tables of [TABLES], and are read through the
 * views beside them ([VIEWS], made from [MY_LISTEN] and the others in entities/MyRows.kt), which keep to the active
 * profile. Room watches the tables a view reads, the profile table among them, so a switch of profile refreshes every
 * screen that reads one, with nothing else to tell. Writes go to the tables and name the profile they belong to: the
 * active one, or for what a play leaves behind (its play count, its counted play, what was done during it) the profile
 * of the play's own listen, so a song that was playing when somebody switched stays with whoever started it.
 * ProfileFilterGuardTest reads every query of the app for both rules.
 */
object ProfileSql {
    /** The profile everything recorded before schema 31 belongs to, and the one a new database starts with. */
    const val FIRST = 1L

    /** Profile 1's colour, 0xFF3949AB (indigo), written as the signed number SQLite keeps an Int as. */
    const val FIRST_COLOUR = -13022805

    /** The active profile's id, as a subquery: what the views keep to, and what a write in SQL names. */
    const val ACTIVE = "(SELECT id FROM profile WHERE active = 1)"

    /**
     * The active profile's id for a write made in Kotlin, never nothing: the first profile there is if somehow none is
     * active, which [ENSURE] puts right at the next open.
     */
    const val ACTIVE_ID = "SELECT COALESCE((SELECT id FROM profile WHERE active = 1), (SELECT MIN(id) FROM profile), $FIRST)"

    // The active profile's rows of each table: what every read of them goes through.
    const val MY_LISTEN = "SELECT * FROM listen WHERE profileId = $ACTIVE"
    const val MY_EVENT = "SELECT * FROM event WHERE profileId = $ACTIVE"
    const val MY_PLAY_COUNT = "SELECT * FROM playCount WHERE profileId = $ACTIVE"
    const val MY_LISTEN_SIGNAL = "SELECT * FROM listen_signal WHERE profileId = $ACTIVE"
    const val MY_ROW_BUILD = "SELECT * FROM row_build WHERE profileId = $ACTIVE"

    /** A card shown in a row belongs to whoever the row was built for: the cards of the active profile's builds. */
    const val MY_IMPRESSION = "SELECT * FROM impression WHERE buildId IN (SELECT id FROM row_build WHERE profileId = $ACTIVE)"
    const val MY_ENGINE_WEIGHT = "SELECT * FROM engine_weight WHERE profileId = $ACTIVE"
    const val MY_RECOMMENDATION_EXCLUSION = "SELECT * FROM recommendation_exclusion WHERE profileId = $ACTIVE"
    const val MY_SEARCH_HISTORY = "SELECT * FROM search_history WHERE profileId = $ACTIVE"
    const val MY_LIBRARY_SEARCH_HISTORY = "SELECT * FROM library_search_history WHERE profileId = $ACTIVE"
    const val MY_RECENT_ACTIVITY = "SELECT * FROM recent_activity WHERE profileId = $ACTIVE"

    /**
     * Every table that holds a person's own rows, each with its profileId column, and the view its reads go through.
     * Impressions have no column of their own: a card is its build's, and goes with it (its foreign key).
     */
    val VIEWS: Map<String, String> = linkedMapOf(
        "listen" to "my_listen",
        "event" to "my_event",
        "playCount" to "my_play_count",
        "listen_signal" to "my_listen_signal",
        "row_build" to "my_row_build",
        "impression" to "my_impression",
        "engine_weight" to "my_engine_weight",
        "recommendation_exclusion" to "my_recommendation_exclusion",
        "search_history" to "my_search_history",
        "library_search_history" to "my_library_search_history",
        "recent_activity" to "my_recent_activity",
    )

    /** The tables of [VIEWS] that carry a profileId. */
    val TABLES: List<String> = VIEWS.keys.filter { it != "impression" }

    /** With no profile active, the first one there is: after its profile was deleted, or in a database left so. */
    const val ACTIVATE_FIRST_IF_NONE =
        "UPDATE profile SET active = 1 WHERE id = (SELECT MIN(id) FROM profile) AND NOT EXISTS (SELECT 1 FROM profile WHERE active = 1)"

    /**
     * One profile there, and exactly one of them active: run when the database is made, after the step to 31 (profile 1,
     * which everything already recorded belongs to), and every time it opens, so that a database left with none, or
     * with two, is put right before anything reads it. A database that is right is left as it is.
     */
    val ENSURE: List<String> = listOf(
        """INSERT INTO profile (id, name, colour, createdAt, active)
            SELECT $FIRST, '', $FIRST_COLOUR, CAST(strftime('%s', 'now') AS INTEGER) * 1000, 1
            WHERE NOT EXISTS (SELECT 1 FROM profile)""",
        "UPDATE profile SET active = 0 WHERE active = 1 AND id != (SELECT MIN(id) FROM profile WHERE active = 1)",
        ACTIVATE_FIRST_IF_NONE,
    )

    /** Every profile, the first made first: the order Settings > Profiles lists them in. */
    const val PROFILES = "SELECT * FROM profile ORDER BY id"

    const val ACTIVE_PROFILE = "SELECT * FROM profile WHERE active = 1 ORDER BY id LIMIT 1"

    /** Makes :id the active profile, in one statement so that there is never a moment with none; nothing if it is not there. */
    const val SWITCH = "UPDATE profile SET active = CASE WHEN id = :id THEN 1 ELSE 0 END WHERE EXISTS (SELECT 1 FROM profile WHERE id = :id)"

    const val EDIT = "UPDATE profile SET name = :name, colour = :colour WHERE id = :id"

    /** The profile a play's rows belong to: its listen's, by the listen's own id, whoever is active now. */
    const val PROFILE_OF_LISTEN = "SELECT profileId FROM listen WHERE id = :listenId"

    /** A profile's counted plays, for the question before it is deleted. */
    const val PLAYS_OF = "SELECT COUNT(*) FROM event WHERE profileId = :id"

    // A profile's own rows, every table of TABLES, for deleting it (ProfilesDao.deleteProfile). Its cards go with its
    // builds, by their foreign key.
    const val DELETE_LISTENS = "DELETE FROM listen WHERE profileId = :id"
    const val DELETE_EVENTS = "DELETE FROM event WHERE profileId = :id"
    const val DELETE_PLAY_COUNTS = "DELETE FROM playCount WHERE profileId = :id"
    const val DELETE_LISTEN_SIGNALS = "DELETE FROM listen_signal WHERE profileId = :id"
    const val DELETE_ROW_BUILDS = "DELETE FROM row_build WHERE profileId = :id"
    const val DELETE_ENGINE_WEIGHTS = "DELETE FROM engine_weight WHERE profileId = :id"
    const val DELETE_EXCLUSIONS = "DELETE FROM recommendation_exclusion WHERE profileId = :id"
    const val DELETE_SEARCH_HISTORY = "DELETE FROM search_history WHERE profileId = :id"
    const val DELETE_LIBRARY_SEARCH_HISTORY = "DELETE FROM library_search_history WHERE profileId = :id"
    const val DELETE_RECENT_ACTIVITY = "DELETE FROM recent_activity WHERE profileId = :id"
    const val DELETE_PROFILE = "DELETE FROM profile WHERE id = :id"
}
