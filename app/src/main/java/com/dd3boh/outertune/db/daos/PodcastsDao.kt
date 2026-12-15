/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db.daos

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.dd3boh.outertune.db.entities.EpisodeEntity
import com.dd3boh.outertune.db.entities.PodcastEntity
import kotlinx.coroutines.flow.Flow

/**
 * The podcasts added on this phone and the places of their episodes (Unreleased.PODCASTS). Two tables of their own:
 * nothing here touches a song, a listen or a playlist. PodcastsDaoSqlTest runs these against the exported schema.
 */
@Dao
interface PodcastsDao {

    @Query(PodcastSql.PODCAST)
    fun podcast(id: String): Flow<PodcastEntity?>

    /** Library's Podcasts by Date added, oldest first; the screen turns it for Descending, as it does playlists. */
    @Query(PodcastSql.BY_DATE)
    fun podcastsByDate(): Flow<List<PodcastEntity>>

    @Query(PodcastSql.BY_NAME)
    fun podcastsByName(): Flow<List<PodcastEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertPodcast(podcast: PodcastEntity)

    @Query(PodcastSql.REMOVE)
    fun deletePodcast(id: String)

    /** The places of [ids], a page's episodes: those with none have no row. At most 900 ids at a time (SQLite's limit). */
    @Query(PodcastSql.EPISODES)
    fun episodes(ids: List<String>): Flow<List<EpisodeEntity>>

    /** Every episode's place, read once as the service starts (podcasts/Episodes.kt). */
    @Query(PodcastSql.ALL_EPISODES)
    fun allEpisodes(): List<EpisodeEntity>

    /** A place written through from memory (podcasts/Episodes.kt): the whole row, whatever was there. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertEpisode(episode: EpisodeEntity)

    /** Every episode's place, gone with the rest of what was played (DatabaseDao.clearListenHistory). */
    @Query(PodcastSql.CLEAR_EPISODES)
    fun clearEpisodes()
}

/** The queries of [PodcastsDao], as text the JVM tests run on the exported schema too. */
object PodcastSql {
    const val PODCAST = "SELECT * FROM podcast WHERE id = :id"
    const val BY_DATE = "SELECT * FROM podcast ORDER BY savedAt, rowid"
    const val BY_NAME = "SELECT * FROM podcast ORDER BY title COLLATE NOCASE, savedAt"
    const val REMOVE = "DELETE FROM podcast WHERE id = :id"
    const val EPISODES = "SELECT * FROM episode WHERE id IN (:ids)"

    /**
     * Without the songs YouTube's lists called episodes (SongItem.isEpisode, before 14 Dec 2026), which were noted as they
     * played: no show, and an artist's or a channel's page on the song's own row.
     */
    const val ALL_EPISODES = "SELECT * FROM episode WHERE showId IS NOT NULL OR id NOT IN " +
        "(SELECT songId FROM song_artist_map WHERE artistId GLOB 'UC*')"
    const val CLEAR_EPISODES = "DELETE FROM episode"
}
