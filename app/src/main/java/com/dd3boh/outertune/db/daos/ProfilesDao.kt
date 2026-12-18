/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db.daos

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import com.dd3boh.outertune.db.ProfileSql
import com.dd3boh.outertune.db.entities.ProfileEntity
import kotlinx.coroutines.flow.Flow

/**
 * The people who listen on this phone (Unreleased.PROFILES): who they are, who is listening now, and which profile a
 * write belongs to. ProfileSqlTest runs these against the exported schema.
 */
@Dao
interface ProfilesDao {

    /** Every profile, the first made first. */
    @Query(ProfileSql.PROFILES)
    fun profiles(): Flow<List<ProfileEntity>>

    /** The profile listening now; null only before the database has made its first. */
    @Query(ProfileSql.ACTIVE_PROFILE)
    fun activeProfile(): Flow<ProfileEntity?>

    /** The active profile's id, read at once, for a write to name. */
    @Query(ProfileSql.ACTIVE_ID)
    fun activeProfileId(): Long

    @Query(ProfileSql.PROFILE_OF_LISTEN)
    fun profileOfListen(listenId: Long): Long?

    /**
     * The profile what a play leaves behind belongs to (its play count, its counted play, a rest after a skip): the
     * profile of the play's own listen, so a song that was playing when somebody switched stays with whoever started it.
     * The active profile when the play has no listen (none was written, or [listenId] is 0).
     */
    fun playProfile(listenId: Long): Long = (if (listenId > 0L) profileOfListen(listenId) else null) ?: activeProfileId()

    @Insert
    fun insertProfile(profile: ProfileEntity): Long

    @Query(ProfileSql.EDIT)
    fun editProfile(id: Long, name: String, colour: Int)

    /** Makes [id] the one listening: every read of a person's rows follows at once, and the music plays on. */
    @Query(ProfileSql.SWITCH)
    fun switchProfile(id: Long)

    @Query("SELECT COUNT(*) FROM profile")
    fun profileCount(): Int

    /** [id]'s counted plays, said in the question before it is deleted. */
    @Query(ProfileSql.PLAYS_OF)
    fun playsOf(id: Long): Int

    @Query(ProfileSql.DELETE_LISTENS)
    fun deleteListensOf(id: Long)

    @Query(ProfileSql.DELETE_EVENTS)
    fun deleteEventsOf(id: Long)

    @Query(ProfileSql.DELETE_PLAY_COUNTS)
    fun deletePlayCountsOf(id: Long)

    @Query(ProfileSql.DELETE_LISTEN_SIGNALS)
    fun deleteListenSignalsOf(id: Long)

    @Query(ProfileSql.DELETE_ROW_BUILDS)
    fun deleteRowBuildsOf(id: Long)

    @Query(ProfileSql.DELETE_ENGINE_WEIGHTS)
    fun deleteEngineWeightsOf(id: Long)

    @Query(ProfileSql.DELETE_EXCLUSIONS)
    fun deleteExclusionsOf(id: Long)

    @Query(ProfileSql.DELETE_SEARCH_HISTORY)
    fun deleteSearchHistoryOf(id: Long)

    @Query(ProfileSql.DELETE_LIBRARY_SEARCH_HISTORY)
    fun deleteLibrarySearchHistoryOf(id: Long)

    @Query(ProfileSql.DELETE_RECENT_ACTIVITY)
    fun deleteRecentActivityOf(id: Long)

    @Query(ProfileSql.DELETE_PROFILE)
    fun deleteProfileRow(id: Long)

    @Query(ProfileSql.ACTIVATE_FIRST_IF_NONE)
    fun activateFirstIfNone()

    /**
     * [id] and everything that was its own, in one transaction: its history, play counts, what Quick picks showed it and
     * what the engine learned, its bans and rests, its searches and recent activity. Likes, saves, playlists and downloads
     * are the phone's and stay. The last profile is never deleted: false then, and nothing changes. When [id] was the one
     * listening, the first profile left is from now on.
     */
    @Transaction
    fun deleteProfile(id: Long): Boolean {
        if (profileCount() <= 1) return false
        deleteListensOf(id)
        deleteEventsOf(id)
        deletePlayCountsOf(id)
        deleteListenSignalsOf(id)
        deleteRowBuildsOf(id)
        deleteEngineWeightsOf(id)
        deleteExclusionsOf(id)
        deleteSearchHistoryOf(id)
        deleteLibrarySearchHistoryOf(id)
        deleteRecentActivityOf(id)
        deleteProfileRow(id)
        activateFirstIfNone()
        return true
    }
}
