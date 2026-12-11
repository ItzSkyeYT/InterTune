package com.dd3boh.outertune.db.daos

import com.dd3boh.outertune.utils.PlaylistCovers
import android.util.Log
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Transaction
import androidx.room.Update
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import com.dd3boh.outertune.constants.PlaylistFilter
import com.dd3boh.outertune.constants.PlaylistSortType
import com.dd3boh.outertune.db.LibrarySql
import com.dd3boh.outertune.db.PlaylistAdd
import com.dd3boh.outertune.db.PlaylistSql
import com.dd3boh.outertune.db.entities.Playlist
import com.dd3boh.outertune.db.entities.PlaylistEntity
import com.dd3boh.outertune.db.entities.PlaylistSong
import com.dd3boh.outertune.db.entities.PlaylistSongMap
import com.dd3boh.outertune.extensions.reversed
import com.zionhuang.innertube.models.PlaylistItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import com.dd3boh.outertune.utils.LikedSync

private const val TAG = "PlaylistsDao"

/*
 * Logic related to playlists entities and their mapping
 */

@Dao
interface PlaylistsDao {

    // region Gets
    @Transaction
    @Query("""
        SELECT 
            p.*, 
            COUNT(psm.playlistId) AS songCount,
            SUM(CASE WHEN s.dateDownload IS NOT NULL THEN 1 ELSE 0 END) AS downloadCount
        FROM playlist p
            LEFT JOIN playlist_song_map psm ON p.id = psm.playlistId
            LEFT JOIN song s ON psm.songId = s.id
        WHERE p.id = :playlistId
        GROUP BY p.id
    """)
    fun playlist(playlistId: String): Flow<Playlist?>

    /**
     * The playlists a song sits in, for offering to take it back out again.
     *
     * Only ones the app can actually edit. A synced playlist that is read only would offer a
     * remove that then failed, and an auto playlist has no map rows to delete in the first place.
     */
    @Transaction
    @Query(PlaylistSql.CONTAINING_SONG)
    fun playlistsContaining(songId: String): Flow<List<Playlist>>

    /** The map row joining one song to one playlist, which is what a removal deletes. */
    @Transaction
    @Query("SELECT * FROM playlist_song_map WHERE playlistId = :playlistId AND songId = :songId LIMIT 1")
    fun playlistSongMap(playlistId: String, songId: String): Flow<PlaylistSongMap?>

    /**
     * One map row as it is now, by its id. A removal reads this inside its transaction, because the
     * position a row on screen was drawn with can be out of date by the time it is tapped.
     */
    @Query(PlaylistSql.MAP_BY_ID)
    fun playlistSongMapById(id: Int): PlaylistSongMap?

    @Transaction
    @Query("""
        SELECT 
            p.*, 
            COUNT(psm.playlistId) AS songCount,
            SUM(CASE WHEN s.dateDownload IS NOT NULL THEN 1 ELSE 0 END) AS downloadCount
        FROM playlist p
            LEFT JOIN playlist_song_map psm ON p.id = psm.playlistId
            LEFT JOIN song s ON psm.songId = s.id
        WHERE p.browseId = :browseId
        GROUP BY p.id
    """)
    fun playlistByBrowseId(browseId: String): Flow<Playlist?>

    @Transaction
    @Query(LibrarySql.SEARCH_PLAYLISTS)
    fun searchPlaylists(query: String, previewSize: Int = Int.MAX_VALUE): Flow<List<Playlist>>

    /** The library search under On this phone (Unreleased.LOCAL_FILES_SEARCH): playlists that hold a file on the phone. */
    @Transaction
    @Query(LibrarySql.SEARCH_PHONE_PLAYLISTS)
    fun searchPhonePlaylists(query: String, previewSize: Int = Int.MAX_VALUE): Flow<List<Playlist>>

    @Transaction
    @Query("SELECT * FROM playlist_song_map WHERE playlistId = :playlistId ORDER BY position")
    fun playlistSongs(playlistId: String): Flow<List<PlaylistSong>>

    @Query("SELECT songId from playlist_song_map WHERE playlistId = :playlistId AND songId IN (:songIds)")
    fun playlistDuplicates(playlistId: String, songIds: List<String>,): List<String>

    @Query("SELECT * FROM playlist_song_map WHERE songId = :songId")
    fun songMapsToPlaylist(songId: String): List<PlaylistSongMap>

    @Query("SELECT * FROM playlist_song_map WHERE playlistId = :playlistId AND position >= :from ORDER BY position")
    fun songMapsToPlaylist(playlistId: String, from: Int): List<PlaylistSongMap>

    @Query(PlaylistSql.EXISTS)
    fun playlistExists(playlistId: String): Boolean

    @Query("""
        SELECT DISTINCT playlistId
        FROM playlist_song_map
        WHERE songId IN (:songs)
    """)
    fun playlistIdBySongs(songs: List<String>): Flow<List<String>>

    @Transaction
    @RawQuery(observedEntities = [PlaylistEntity::class])
    fun _getPlaylists(query: SupportSQLiteQuery): Flow<List<Playlist>>

    // TODO: do i even want an enum for this
    /**
     * Variant
     *
     * 0 -> Use this one (WHERE p.bookmarkedAt IS NOT NULL OR p.isLocal = 1)
     * 1 -> local playlists (WHERE p.isLocal AND p.bookmarkedAt IS NOT NULL)
     * 2 -> editable playlists (WHERE p.isEditable AND p.bookmarkedAt IS NOT NULL)
     */
    fun playlists(filter: PlaylistFilter, sortType: PlaylistSortType, descending: Boolean, variant: Int = 0): Flow<List<Playlist>> {
        val orderBy = when (sortType) {
            PlaylistSortType.CREATE_DATE -> "p.rowId ASC"
            PlaylistSortType.NAME -> "p.name COLLATE NOCASE ASC"
            PlaylistSortType.SONG_COUNT -> "songCount ASC"
            // The order of your own is put on the list afterwards (PlaylistOrder), from this one.
            PlaylistSortType.CUSTOM -> "p.rowId ASC"
        }

        val having = when (filter) {
            PlaylistFilter.DOWNLOADED -> "HAVING SUM(CASE WHEN s.dateDownload IS NOT NULL THEN 1 ELSE 0 END) > 0"
            else -> ""
        }

        val where = when (variant) {
            1 -> "WHERE p.isLocal AND p.bookmarkedAt IS NOT NULL"
            2 -> "WHERE p.isEditable AND p.bookmarkedAt IS NOT NULL"
            else -> "WHERE p.bookmarkedAt IS NOT NULL OR p.isLocal = 1"
        }

        val query = SimpleSQLiteQuery("""
            SELECT 
                p.*, 
                COUNT(psm.playlistId) AS songCount,
                SUM(CASE WHEN s.dateDownload IS NOT NULL THEN 1 ELSE 0 END) AS downloadCount
            FROM playlist p
                LEFT JOIN playlist_song_map psm ON p.id = psm.playlistId
                LEFT JOIN song s ON psm.songId = s.id
            $where
            GROUP BY p.id
            $having
            ORDER BY $orderBy
        """)

        return _getPlaylists(query).map{ it.reversed(descending) }
    }

    fun playlistInLibraryAsc() = playlists(PlaylistFilter.LIBRARY, PlaylistSortType.CREATE_DATE, false)
    // endregion

    // region Inserts
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(playlist: PlaylistEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(map: PlaylistSongMap)
    // endregion

    // region Updates
    @Update
    fun update(playlist: PlaylistEntity)

    @Update
    fun update(map: PlaylistSongMap)

    @Update
    fun update(playlistEntity: PlaylistEntity, playlistItem: PlaylistItem) {
        update(playlistEntity.copy(
            name = playlistItem.title,
            browseId = playlistItem.id,
            isEditable = playlistItem.isEditable,
            // A cover chosen in the app stays; Automatic (nothing) takes YouTube's.
            thumbnailUrl = PlaylistCovers.keepOrRemote(playlistEntity.thumbnailUrl, playlistItem.thumbnail),
            remoteSongCount = LikedSync.parseSongCount(playlistItem.songCountText),
            playEndpointParams = playlistItem.playEndpoint?.params,
            shuffleEndpointParams = playlistItem.shuffleEndpoint?.params,
            radioEndpointParams = playlistItem.radioEndpoint?.params
        ))
    }

    /**
     * Puts [songIds] at the end of [playlist], in the order given, and returns the ids that went in.
     *
     * Only ones that are rows in the song table, and only if the playlist is a row: the map's
     * foreign keys refuse anything else, OR IGNORE does not cover them, and the exception ended the
     * app (#62). It is looked at in this transaction, so nothing can delete a song or the playlist
     * between the look and the write. A caller finds out what was left out by comparing sizes, and
     * the log gets the number, never the ids. See [PlaylistAdd].
     */
    @Transaction
    fun addSongToPlaylist(playlist: Playlist, songIds: List<String>, addedAt: Long? = System.currentTimeMillis()): List<String> {
        if (songIds.isEmpty()) return emptyList()
        val exists = playlistExists(playlist.id)
        val inTable = if (exists) chunkSongIds(songIds.distinct()).flatMapTo(HashSet<String>()) { songIdsInTable(it) } else emptySet()
        // From the table, inside the transaction, not from the Playlist handed in: that is a
        // snapshot, and anything written since (a recognised song going into a followed playlist
        // while the duplicates prompt was open) would share a position with these.
        val plan = PlaylistAdd.plan(songIds, exists, inTable, if (exists) nextPlaylistPosition(playlist.id) else 0)
        plan.rows.forEach { row ->
            insert(
                PlaylistSongMap(
                    songId = row.songId,
                    playlistId = playlist.id,
                    position = row.position,
                    // When it went in, for the 0.14 engine (0.13.5): now, unless the caller says it can't be known.
                    addedAt = addedAt,
                )
            )
        }
        if (plan.skipped > 0) {
            Log.w(
                TAG,
                "Left ${plan.skipped} of ${songIds.size} songs out of a playlist: " +
                        if (exists) "they are not in the song table" else "the playlist is gone"
            )
        }
        return plan.rows.map { it.songId }
    }

    /** Of [songIds], the ones that are rows in the song table now. At most 900 at a time, see [chunkSongIds]. */
    @Query(PlaylistSql.PRESENT_SONGS)
    fun songIdsInTable(songIds: List<String>): List<String>

    /**
     * Where the next song goes, read from the table rather than from a caller's idea of the count.
     *
     * [addSongToPlaylist] takes the count off the Playlist object it is handed, which is right for
     * a caller holding a freshly collected one and wrong for a caller holding a snapshot. Continuous
     * recognition holds a snapshot for the length of a run, so every song it added over an evening
     * was written at the same position. They then came back in an unspecified order, and removing
     * one ran a move that matches on position, so deleting a single recognised song sent every
     * other one to the bottom of the playlist.
     *
     * COALESCE because MAX over no rows is null, and an empty playlist has to start at 0.
     */
    @Query(PlaylistSql.NEXT_POSITION)
    fun nextPlaylistPosition(playlistId: String): Int

    @Transaction
    @Query("UPDATE playlist SET isLocal = 1 WHERE id = :playlistId")
    fun playlistDesync(playlistId: String)

    /**
     * Gives a playlist the picture at [cover] as its own, if it has none: one it has, a followed
     * playlist's from YouTube or a cover somebody gave it, is never replaced. The column was always
     * there (a local playlist's is empty, and the app shows its first song's).
     */
    @Query("UPDATE playlist SET thumbnailUrl = :cover WHERE id = :playlistId AND thumbnailUrl IS NULL")
    fun setCoverIfNone(playlistId: String, cover: String)

    /**
     * Sets the cover of a playlist of one's own, or clears it with null (see [PlaylistSql.SET_COVER]).
     * Returns how many rows it wrote: 0 when the playlist is gone or has a YouTube playlist behind it.
     */
    @Query(PlaylistSql.SET_COVER)
    fun setPlaylistCover(playlistId: String, thumbnailUrl: String?): Int

    /** Renames a playlist and writes nothing else, the cover above all (see [PlaylistSql.SET_NAME]). */
    @Query(PlaylistSql.SET_NAME)
    fun setPlaylistName(playlistId: String, name: String): Int

    @Transaction
    @Query(PlaylistSql.MOVE)
    fun move(playlistId: String, fromPosition: Int, toPosition: Int)
    // endregion

    // region Deletes
    @Delete
    fun delete(playlist: PlaylistEntity)

    @Query("DELETE FROM playlist WHERE browseId = :browseId")
    fun deletePlaylistById(browseId: String)

    @Query("DELETE FROM playlist_song_map WHERE playlistId = :playlistId")
    fun clearPlaylist(playlistId: String)

    /**
     * Takes one song out of one playlist. For recognition, which only calls it on rows it wrote
     * itself, when a song it added turns out to have been a piece of a mashup.
     *
     * Moved to the end first and then deleted, as the playlist screen removes songs, so the
     * positions after it close up. A plain delete left a gap, and a later drag, which moves by
     * position, then moved the wrong song.
     */
    @Transaction
    fun removeSongFromPlaylist(playlistId: String, songId: String) {
        songMapsToPlaylist(playlistId, 0)
            .filter { it.songId == songId }
            .sortedByDescending { it.position }
            .forEach { map ->
                move(playlistId, map.position, Int.MAX_VALUE)
                // @Delete matches on the generated id, so the position it held no longer matters.
                delete(map)
            }
    }

    /**
     * Takes one row out of its playlist, found by its id where it is now rather than at the
     * position it was drawn with: moved to the end, so the positions after it close up, and then
     * deleted. The row as it was, or null when it has gone already, and then nothing moves. Remove
     * from playlist in the song menu goes through here, and so does Saved twice.
     */
    @Transaction
    fun removeFromPlaylist(mapId: Int): PlaylistSongMap? {
        val map = playlistSongMapById(mapId) ?: return null
        move(map.playlistId, map.position, Int.MAX_VALUE)
        delete(map.copy(position = Int.MAX_VALUE))
        return map
    }

    @Delete
    fun delete(playlistSongMap: PlaylistSongMap)
    // endregion
}

/** Ids in groups of at most [chunkSize], so a query below never binds more than that many. */
fun chunkSongIds(songIds: List<String>, chunkSize: Int = 900): List<List<String>> = songIds.chunked(chunkSize)

/**
 * Runs [query] once per chunk of [ids] and unions the results, deduplicated. For a query whose
 * result should be a set no matter which chunk a row's id happened to fall in, such as which
 * playlists a big list of songs sits in.
 */
suspend fun <T> chunkedUnion(ids: List<String>, chunkSize: Int = 900, query: suspend (List<String>) -> List<T>): Set<T> =
    chunkSongIds(ids, chunkSize).flatMap { chunk -> query(chunk) }.toSet()

/**
 * Runs [query] once per chunk of [ids] and concatenates the results in order. Chunks are cut by
 * position, so this matches one query over all of [ids] only when [ids] has no repeats: an id in
 * two chunks brings its rows back twice.
 */
suspend fun <T> chunkedConcat(ids: List<String>, chunkSize: Int = 900, query: suspend (List<String>) -> List<T>): List<T> =
    chunkSongIds(ids, chunkSize).flatMap { chunk -> query(chunk) }

/**
 * [PlaylistsDao.playlistIdBySongs], for any number of songs. SQLite before Android 12 caps bound
 * query arguments at 999 (SongsDao.songEntitiesByIds has the same note), which the add to playlist
 * dialog could ask for at once from a big queue, folder, playlist or M3U import, crashing the
 * dialog as soon as it opened.
 */
suspend fun PlaylistsDao.playlistIdBySongsChunked(songIds: List<String>, chunkSize: Int = 900): Set<String> =
    chunkedUnion(songIds, chunkSize) { chunk -> playlistIdBySongs(chunk).first() }

/**
 * [PlaylistsDao.playlistDuplicates], for any number of songs, chunked the same way as
 * [playlistIdBySongsChunked]. The ids go in distinct, so a song listed twice in what is being
 * added is not counted twice when its copies land in different chunks. A song the playlist
 * already holds twice still counts twice, as it does in one query.
 */
suspend fun PlaylistsDao.playlistDuplicatesChunked(playlistId: String, songIds: List<String>, chunkSize: Int = 900): List<String> =
    chunkedConcat(songIds.distinct(), chunkSize) { chunk -> playlistDuplicates(playlistId, chunk) }