/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db.entities

import androidx.room.DatabaseView
import androidx.room.Embedded
import com.dd3boh.outertune.db.ProfileSql

/*
 * The active profile's rows of each table that holds a person's own (ProfileSql.VIEWS), as views of the database
 * (Unreleased.PROFILES). Every read of a person's history, counts and recommendations goes through one of these and
 * never through the table, so no screen and no build of a row can see another person's: ProfileFilterGuardTest reads
 * every query for it. Room watches the tables a view reads, the profile table among them, so switching profile
 * refreshes whatever reads one. Writes go to the tables themselves (a view cannot be written to), each naming its
 * profile.
 *
 * In every build from schema 31: with one profile, the only one there is, they hold every row.
 */

@DatabaseView(viewName = "my_listen", value = ProfileSql.MY_LISTEN)
data class MyListen(@Embedded val row: Listen)

@DatabaseView(viewName = "my_event", value = ProfileSql.MY_EVENT)
data class MyEvent(@Embedded val row: Event)

/** Written out rather than embedded: a song's play counts are read through it as a relation (Song.playCount). */
@DatabaseView(viewName = "my_play_count", value = ProfileSql.MY_PLAY_COUNT)
data class MyPlayCount(
    val song: String,
    val year: Int,
    val month: Int,
    val count: Int,
    val profileId: Long,
)

@DatabaseView(viewName = "my_listen_signal", value = ProfileSql.MY_LISTEN_SIGNAL)
data class MyListenSignal(@Embedded val row: ListenSignal)

@DatabaseView(viewName = "my_row_build", value = ProfileSql.MY_ROW_BUILD)
data class MyRowBuild(@Embedded val row: RowBuild)

@DatabaseView(viewName = "my_impression", value = ProfileSql.MY_IMPRESSION)
data class MyImpression(@Embedded val row: Impression)

@DatabaseView(viewName = "my_engine_weight", value = ProfileSql.MY_ENGINE_WEIGHT)
data class MyEngineWeight(@Embedded val row: EngineWeight)

@DatabaseView(viewName = "my_recommendation_exclusion", value = ProfileSql.MY_RECOMMENDATION_EXCLUSION)
data class MyRecommendationExclusion(@Embedded val row: RecommendationExclusion)

@DatabaseView(viewName = "my_search_history", value = ProfileSql.MY_SEARCH_HISTORY)
data class MySearchHistory(@Embedded val row: SearchHistory)

@DatabaseView(viewName = "my_library_search_history", value = ProfileSql.MY_LIBRARY_SEARCH_HISTORY)
data class MyLibrarySearchHistory(@Embedded val row: LibrarySearchHistory)

@DatabaseView(viewName = "my_recent_activity", value = ProfileSql.MY_RECENT_ACTIVITY)
data class MyRecentActivity(@Embedded val row: RecentActivityEntity)
