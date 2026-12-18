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
import androidx.room.Transaction
import com.dd3boh.outertune.db.entities.LocalMatch

/**
 * Files on the phone and the YouTube Music songs they are (the 0.14 engine's local part, Unreleased.NEW_ENGINE:
 * engine/LocalMatcher, LocalMatchWork). Its own table, local_match; nothing here touches a listen or a playlist.
 * LocalMatchSqlTest runs these against the exported schema.
 */
@Dao
interface LocalMatchDao {

    @Query(LocalMatchSql.FILES)
    fun localFiles(): List<LocalFileRow>

    @Query(LocalMatchSql.FILE_ARTISTS)
    fun localFileArtists(): List<LocalFileArtistRow>

    @Query(LocalMatchSql.ALL)
    fun localMatches(): List<LocalMatch>

    @Query(LocalMatchSql.ONE)
    fun localMatch(songId: String): LocalMatch?

    /** The files matched to a song, for the engine's input (EngineLoader, LocalTwins). */
    @Query(LocalMatchSql.TWINS)
    fun localTwins(): List<LocalTwinRow>

    /** A file's answer, whatever was there. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertLocalMatch(row: LocalMatch)

    @Query(LocalMatchSql.SET_LIST_AT)
    fun setLocalListAt(songId: String, at: Long)

    @Query(LocalMatchSql.ASKS_SINCE)
    fun localAsksSince(since: Long): Int

    @Query(LocalMatchSql.DROP_FILE_VERSIONS)
    fun dropFileVersions(songId: String)

    @Query(LocalMatchSql.DROP_FILE_LISTS)
    fun dropFileLists()

    @Query(LocalMatchSql.UNLIST_ALL)
    fun unlistAllFiles()

    /** Similar songs for your files turned off: every file's list goes, and is asked again only once it is on. */
    @Transaction
    fun forgetFileLists() {
        dropFileLists()
        unlistAllFiles()
    }
}

/** A file the matcher may look for, as [LocalMatchSql.FILES] reads it. */
data class LocalFileRow(
    val id: String,
    val title: String,
    /** Seconds; 0 or less when the scan found none. */
    val duration: Int,
    val localPath: String?,
    val album: String?,
    val liked: Boolean,
    /** song.inLibrary as stored. */
    val addedAt: Long?,
    /** When it was last heard for half a minute or more; null never. */
    val heardAt: Long?,
)

/** One of a file's artists, in the order of [LocalMatchSql.FILE_ARTISTS]. */
data class LocalFileArtistRow(val songId: String, val name: String)

/** A file and the YouTube Music song it is. */
data class LocalTwinRow(val songId: String, val youtubeId: String)

/** The queries of [LocalMatchDao], as text the JVM tests run on the exported schema too. */
object LocalMatchSql {
    /**
     * Every file the matcher may look for: a local song kept in the library, with a file, its tags, whether it is liked,
     * when it came in, and when it was last heard for half a minute or more, by whoever is listening (my_listen). The
     * listen.songId index serves the last.
     */
    const val FILES = """
        SELECT s.id AS id, s.title AS title, s.duration AS duration, s.localPath AS localPath, s.albumName AS album,
            s.liked AS liked, s.inLibrary AS addedAt,
            (SELECT MAX(l.startedAt) FROM my_listen l WHERE l.songId = s.id AND l.playedMs >= 30000) AS heardAt
        FROM song s
        WHERE s.isLocal = 1 AND s.inLibrary IS NOT NULL AND s.localPath IS NOT NULL
    """

    /** The artists of those files, each file's in the order its tags give them. */
    const val FILE_ARTISTS = """
        SELECT m.songId AS songId, a.name AS name FROM song_artist_map m
        JOIN artist a ON a.id = m.artistId
        JOIN song s ON s.id = m.songId
        WHERE s.isLocal = 1 AND s.inLibrary IS NOT NULL AND s.localPath IS NOT NULL
        ORDER BY m.songId, m.position
    """

    const val ALL = "SELECT * FROM local_match"

    const val ONE = "SELECT * FROM local_match WHERE songId = :songId"

    /** The files found on YouTube Music, by their id or by their tags (LocalMatcher.BY_TAGS 1, BY_ID 2). */
    const val TWINS = "SELECT songId, youtubeId FROM local_match WHERE youtubeId IS NOT NULL AND how IN (1, 2)"

    const val SET_LIST_AT = "UPDATE local_match SET listAt = :at WHERE songId = :songId"

    /**
     * About how many requests the matcher made since :since: a look for each file looked for, none for a file with no tags
     * (LocalMatcher.NO_TAGS 3), which asks nothing, and two for each list (a song's page, then its related songs).
     */
    const val ASKS_SINCE = """
        SELECT (SELECT COUNT(*) FROM local_match WHERE matchedAt >= :since AND how != 3)
            + 2 * (SELECT COUNT(*) FROM local_match WHERE listAt >= :since)
    """

    /**
     * A file's links to the versions of its song, which only the matcher writes for a file: MusicService looks nothing up
     * for one. For a file whose match changed. Never a streamed song's, whatever id it is handed.
     */
    const val DROP_FILE_VERSIONS =
        "DELETE FROM song_version_map WHERE songId = :songId AND songId IN (SELECT id FROM song WHERE isLocal = 1)"

    /** The similar songs of files, YouTube's (source 0), which only the matcher writes for a file. */
    const val DROP_FILE_LISTS =
        "DELETE FROM related_song_map WHERE source = 0 AND songId IN (SELECT id FROM song WHERE isLocal = 1)"

    const val UNLIST_ALL = "UPDATE local_match SET listAt = 0 WHERE listAt != 0"
}
