package com.dd3boh.outertune.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteQuery
import com.dd3boh.outertune.db.daos.AlbumsDao
import com.dd3boh.outertune.db.daos.ArtistsDao
import com.dd3boh.outertune.db.daos.PlaylistsDao
import com.dd3boh.outertune.db.daos.ListenDao
import com.dd3boh.outertune.db.daos.LocalMatchDao
import com.dd3boh.outertune.db.daos.PodcastsDao
import com.dd3boh.outertune.db.daos.ProfilesDao
import com.dd3boh.outertune.db.daos.QueueDao
import com.dd3boh.outertune.db.daos.SongsDao
import com.dd3boh.outertune.db.entities.PlayHere
import com.dd3boh.outertune.db.entities.AlbumArtistMap
import com.dd3boh.outertune.db.entities.AlbumEntity
import com.dd3boh.outertune.db.entities.ArtistEntity
import com.dd3boh.outertune.db.entities.Event
import com.dd3boh.outertune.db.entities.FormatEntity
import com.dd3boh.outertune.db.entities.GenreEntity
import com.dd3boh.outertune.db.entities.LibrarySearchHistory
import com.dd3boh.outertune.db.entities.LyricsEntity
import com.dd3boh.outertune.db.entities.QueueEntity
import com.dd3boh.outertune.db.entities.QueueSongMap
import com.dd3boh.outertune.db.entities.RecentActivityEntity
import com.dd3boh.outertune.db.entities.RecentActivityType
import com.dd3boh.outertune.db.entities.RelatedSongMap
import com.dd3boh.outertune.db.entities.SearchHistory
import com.dd3boh.outertune.db.entities.Song
import com.dd3boh.outertune.db.entities.SongAlbumMap
import com.dd3boh.outertune.db.entities.SongArtistMap
import com.dd3boh.outertune.db.entities.SongEntity
import com.dd3boh.outertune.db.entities.SongGenreMap
import com.dd3boh.outertune.extensions.toSQLiteQuery
import com.dd3boh.outertune.models.ArtistCredit
import com.dd3boh.outertune.models.MediaMetadata
import com.dd3boh.outertune.models.MultiQueueObject
import com.dd3boh.outertune.models.toMediaMetadata
import com.zionhuang.innertube.models.AlbumItem
import com.zionhuang.innertube.models.ArtistItem
import com.zionhuang.innertube.models.PlaylistItem
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.models.YTItem
import com.zionhuang.innertube.pages.AlbumPage
import kotlinx.coroutines.flow.Flow
import java.time.LocalDateTime

@Dao
interface DatabaseDao : SongsDao, AlbumsDao, ArtistsDao, PlaylistsDao, QueueDao, ListenDao, PodcastsDao, LocalMatchDao, ProfilesDao {

    @Transaction
    @Query(RecommendationSql.QUICK_PICKS)
    fun quickPicks(now: Long = System.currentTimeMillis()): Flow<List<Song>>

    @Query("SELECT * FROM format WHERE id = :id")
    fun format(id: String?): Flow<FormatEntity?>

    /**
     * The same row as [format], read once and returned. For the player's loader and the
     * downloader, which want the row as it is now and nothing after: a Flow's first value costs
     * Room a look at its triggers before anything is read, and this does not.
     */
    @Query("SELECT * FROM format WHERE id = :id")
    fun formatRow(id: String?): FormatEntity?

    @Query("SELECT * FROM lyrics WHERE id = :id")
    fun lyrics(id: String?): Flow<LyricsEntity?>

    // The active profile's alone (Unreleased.PROFILES): one person clears their own, never another's.
    @Query("DELETE FROM event WHERE profileId = ${ProfileSql.ACTIVE}")
    fun clearEvents()

    @Query("DELETE FROM listen WHERE profileId = ${ProfileSql.ACTIVE}")
    fun clearListens()

    @Query("DELETE FROM listen_signal WHERE profileId = ${ProfileSql.ACTIVE}")
    fun clearListenSignals()

    @Query("DELETE FROM impression WHERE buildId IN (SELECT id FROM my_row_build)")
    fun clearImpressions()

    @Query("DELETE FROM row_build WHERE profileId = ${ProfileSql.ACTIVE}")
    fun clearRowBuilds()

    @Query("DELETE FROM engine_weight WHERE profileId = ${ProfileSql.ACTIVE}")
    fun clearEngineWeights()

    @Query("DELETE FROM playCount WHERE profileId = ${ProfileSql.ACTIVE}")
    fun clearPlayCounts()

    /**
     * Everything the app has recorded about what was played, in one transaction: the legacy play
     * log, the listen log and its signals, what Quick picks showed, what the engine learned from
     * it (its weights go back to their priors the next time it runs), and the play counts Keep
     * listening and every play-count sort read. Without them, Keep listening would go on picking
     * artists from plays this erased. And the podcast episodes' places, how far each was heard
     * and when it was played (Unreleased.PODCASTS; the podcasts added to the library stay).
     * The active profile's (Unreleased.PROFILES), but for the episodes' places, which are the
     * phone's for now.
     */
    @Transaction
    fun clearListenHistory() {
        clearEvents()
        clearListenSignals()
        clearListens()
        clearImpressions()
        clearRowBuilds()
        clearEngineWeights()
        clearPlayCounts()
        clearEpisodes()
    }

    @Query("SELECT * FROM my_search_history WHERE `query` LIKE :query || '%' ORDER BY id DESC")
    fun searchHistory(query: String = ""): Flow<List<SearchHistory>>

    @Query(SearchHistorySql.CLEAR_ONLINE_HISTORY)
    fun clearOnlineSearchHistory()

    /** The library search's own history, the newest search first: see LibrarySearchHistory. */
    @Query(SearchHistorySql.LIBRARY_HISTORY)
    fun librarySearchHistory(): Flow<List<LibrarySearchHistory>>

    @Query(SearchHistorySql.FORGET_LIBRARY_WORDS)
    fun forgetLibrarySearch(query: String)

    /** A library search's words at the top of its history, once whatever their case: see SearchHistorySql. The active profile's. */
    @Transaction
    fun keepLibrarySearch(query: String) {
        forgetLibrarySearch(query)
        insert(LibrarySearchHistory(query = query, profileId = activeProfileId()))
    }

    /** YouTube Music's search of [query] at the top of its history: the active profile's. */
    @Transaction
    fun keepOnlineSearch(query: String) {
        insert(SearchHistory(query = query, profileId = activeProfileId()))
    }

    @Query(SearchHistorySql.CLEAR_LIBRARY_HISTORY)
    fun clearLibrarySearchHistory()

    /** Clear search history, in Settings: both searches' histories, YouTube Music's and the library's. */
    @Transaction
    fun clearSearchHistory() {
        clearOnlineSearchHistory()
        clearLibrarySearchHistory()
    }

    @Query(RelatedSql.HAS_YOUTUBE_RELATED)
    fun hasRelatedSongs(songId: String): Boolean

    @Transaction
    @Query(
        """
        SELECT song.*
        FROM (SELECT *
              FROM related_song_map
              GROUP BY relatedSongId) map
                 JOIN
             song
             ON song.id = map.relatedSongId
        WHERE songId = :songId
        """
    )
    fun relatedSongs(songId: String): List<Song>

    /** See [RelatedSql.YOUTUBE_RELATED_SONGS]. */
    @Transaction
    @Query(RelatedSql.YOUTUBE_RELATED_SONGS)
    fun youtubeRelatedSongs(songId: String): List<Song>

    // ---- A radio made on the phone when YouTube gives none (LocalRadio). See [RadioSql].
    @Transaction
    @Query(RadioSql.LISTED_FOR)
    fun radioListedFor(songId: String, source: Int, limit: Int): List<Song>

    @Transaction
    @Query(RadioSql.LISTING)
    fun radioListing(songId: String, limit: Int): List<Song>

    @Transaction
    @Query(RadioSql.NEIGHBOURS_LIST)
    fun radioNeighboursList(songId: String, limit: Int): List<Song>

    @Transaction
    @Query(RadioSql.HEARD_WITH)
    fun radioHeardWith(songId: String, limit: Int): List<Song>

    @Transaction
    @Query(RadioSql.BY_ITS_ARTISTS)
    fun radioByItsArtists(songId: String, limit: Int): List<Song>

    @Query(RadioSql.EXCLUSIONS_IN_FORCE)
    fun exclusionsInForce(now: Long): List<com.dd3boh.outertune.engine.EngineExclusionRow>

    @Query("""
        SELECT * FROM genre
        WHERE genre.isLocal = 1
        ORDER BY genre.title ASC
    LIMIT :previewSize""")
    fun allLocalGenresByName(previewSize: Int = Int.MAX_VALUE): List<GenreEntity>

    @Query("SELECT * FROM genre WHERE id = :id")
    fun genreById(id: String): GenreEntity?

    @Query("SELECT * FROM genre WHERE title = :name")
    fun genreByName(name: String): GenreEntity?

    @Query("SELECT * FROM genre WHERE title LIKE '%' || :query || '%' LIMIT :previewSize")
    fun genreByNameFuzzy(query: String, previewSize: Int = Int.MAX_VALUE): List<GenreEntity>

    @Transaction
    @Query("UPDATE song_genre_map SET genreId = :newId WHERE genreId = :oldId")
    fun updateSongGenreMap(oldId: String, newId: String)

    @Query(
        """
        DELETE FROM genre
        WHERE NOT EXISTS (
            SELECT 1
            FROM song_genre_map
            WHERE song_genre_map.genreId = :genreId
        )
        AND id = :genreId
    """
    )
    fun safeDeleteGenre(genreId: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(genre: GenreEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(map: SongGenreMap)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(searchHistory: SearchHistory)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(searchHistory: LibrarySearchHistory)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(event: Event): Long

    /**
     * The plays since [from] with their song's title and first artist, which a history brought in leaves out (HistorySync):
     * the active profile's, which it is brought into.
     */
    @Query(
        """SELECT e.songId AS songId, e.timestamp AS timestamp, e.playTime AS playTime, s.title AS title,
           (SELECT a.name FROM song_artist_map m JOIN artist a ON a.id = m.artistId WHERE m.songId = e.songId ORDER BY m.position LIMIT 1) AS artist
           FROM my_event e JOIN song s ON s.id = e.songId WHERE e.timestamp >= :from"""
    )
    fun playsSince(from: LocalDateTime): List<PlayHere>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(map: RelatedSongMap)

    /** A length for a song whose row has none, never over one it has: see insert(mediaMetadata). */
    @Query("UPDATE song SET duration = :duration WHERE id = :id AND duration <= 0")
    fun fillSongDuration(id: String, duration: Int)

    @Transaction
    fun insert(mediaMetadata: MediaMetadata, block: (SongEntity) -> SongEntity = { it }) {
        if (insert(mediaMetadata.toSongEntity().let(block)) == -1L) {
            // The row was there already and is kept: the song table holds every song the app has
            // seen, many first met in a radio or a search without a length. A length this one knows
            // fills that gap, so a queue restored after a restart still has it (5 Nov 2026).
            if (mediaMetadata.duration > 0) fillSongDuration(mediaMetadata.id, mediaMetadata.duration)
            // And a credit YouTube once sent as one name takes the artists it names now: see
            // splitStoredCredit. Nothing else of a song already stored is written again.
            if (!mediaMetadata.isLocal) splitStoredCredit(mediaMetadata.id, mediaMetadata.artists)
            return
        }
        linkArtists(mediaMetadata.id, mediaMetadata.artists)
        mediaMetadata.genre?.forEachIndexed { index, genre ->
            val genreId = genreByName(genre.title)?.id ?: GenreEntity.generateGenreId()
            insert( // TODO: use upsert???
                GenreEntity(
                    id = genreId,
                    title = genre.title,
                    isLocal = genre.isLocal
                )
            )
            insert(
                SongGenreMap(
                    songId = mediaMetadata.id,
                    genreId = genreId,
                    index = index
                )
            )
        }

        mediaMetadata.album?.let {
            // By id, and by title only for a local album: see AlbumRows.storedAlbumFor. A new one
            // takes the album's own id. It took a random genre id, copied from the block above,
            // which left the album unopenable and made every later song fall back to the title.
            val album = AlbumRows.storedAlbumFor(it, albumById(it.id), ::localAlbumByTitle)
            val albumId = album?.id ?: it.id.ifBlank { AlbumEntity.generateAlbumId() }
            // Built from the existing row rather than from scratch, because upsert replaces the
            // whole row and this only ever carried three fields across. Everything else on an
            // album it had already seen was thrown away on the next song that named it:
            // bookmarkedAt above all, so saving an album and later adding any song with the same
            // album title quietly unsaved it, but also year, themeColor, playlistId and
            // lastUpdateTime. Nothing reports it and the album simply stops being in your library.
            //
            // songCount was hardcoded to 1, so it did not count. index below reads it to place the
            // song in the album, which is why tracks landed on top of each other.
            upsert(
                album?.copy(
                    thumbnailUrl = album.thumbnailUrl ?: mediaMetadata.thumbnailUrl,
                    songCount = album.songCount + 1,
                    duration = album.duration + mediaMetadata.duration,
                    isLocal = it.isLocal,
                ) ?: AlbumEntity(
                    id = albumId,
                    title = it.title,
                    thumbnailUrl = mediaMetadata.thumbnailUrl,
                    songCount = 1,
                    duration = mediaMetadata.duration,
                    isLocal = it.isLocal
                )
            )
            insert(
                SongAlbumMap(
                    songId = mediaMetadata.id,
                    albumId = albumId,
                    index = album?.songCount ?: 0
                )
            )
        }
    }

    /**
     * [artists] as the song's, in their order: each by its YouTube id, or else by an artist row of the same
     * name, or else under an id made up here (ArtistEntity.generateArtistId).
     */
    fun linkArtists(songId: String, artists: List<MediaMetadata.Artist>) {
        artists.forEachIndexed { index, artist ->
            val artistId = artist.id ?: artistByName(artist.name)?.id ?: ArtistEntity.generateArtistId()
            insert( // TODO: use upsert???
                ArtistEntity(
                    id = artistId,
                    name = artist.name,
                    isLocal = artist.isLocal
                )
            )
            insert(
                SongArtistMap(
                    songId = songId,
                    artistId = artistId,
                    position = index
                )
            )
        }
    }

    /** See CreditSql.ARTISTS_OF_SONG. */
    @Query(CreditSql.ARTISTS_OF_SONG)
    fun artistsOfSong(songId: String): List<ArtistEntity>

    /** See CreditSql.CREDITS_TO_ASK and ArtistCreditRepair. */
    @Query(CreditSql.CREDITS_TO_ASK)
    fun creditsToAsk(afterId: String, limit: Int): List<StoredCredit>

    /** See CreditSql.DELETE_IF_UNUSED. */
    @Query(CreditSql.DELETE_IF_UNUSED)
    fun deleteArtistIfUnused(artistId: String)

    /**
     * A song from YouTube stored with its whole credit as one artist ("Hoax, So What, & Dynamite MC", under an
     * id made up here) takes [artists] in its place, when they are that one name split (ArtistCredit.spells):
     * linked as a new song's are (linkArtists), and the old artist row goes once nothing names it. Anything else
     * is left as it is: a song with two artists or more, a file's artist, one with YouTube's id, or names that do
     * not spell it. The song's own row, with its like, its plays, its download and its place in the library, is
     * never touched. True when the artists were replaced.
     */
    @Transaction
    fun splitStoredCredit(songId: String, artists: List<MediaMetadata.Artist>): Boolean {
        if (artists.size < 2) return false
        val stored = artistsOfSong(songId).singleOrNull() ?: return false
        if (!ArtistCredit.splits(stored.id, stored.name, stored.isLocal, artists.map { it.name })) return false
        unlinkSongArtists(songId)
        linkArtists(songId, artists)
        deleteArtistIfUnused(stored.id)
        return true
    }

    @Transaction
    fun insert(albumPage: AlbumPage) {
        val entity = AlbumEntity(
            id = albumPage.album.browseId,
            playlistId = albumPage.album.playlistId,
            title = albumPage.album.title,
            year = albumPage.album.year,
            thumbnailUrl = albumPage.album.thumbnail,
            songCount = albumPage.songs.size,
            duration = albumPage.songs.sumOf { it.duration ?: 0 }
        )
        if (insert(entity) == -1L) return
        albumPage.songs.map(SongItem::toMediaMetadata)
            .onEach(::insert)
            .mapIndexed { index, song ->
                SongAlbumMap(
                    songId = song.id,
                    albumId = albumPage.album.browseId,
                    index = index
                )
            }
            .forEach(::upsert)
        // Written again after the songs: inserting each new song adds one to the album it names,
        // which is this one, so a freshly opened album read twice its real count and length.
        albumById(entity.id)?.let { update(it.copy(songCount = entity.songCount, duration = entity.duration)) }
        albumPage.album.artists
            ?.map { artist ->
                ArtistEntity(
                    id = artist.id ?: artistByName(artist.name)?.id ?: ArtistEntity.generateArtistId(),
                    name = artist.name
                )
            }
            ?.onEach(::insert)
            ?.mapIndexed { index, artist ->
                AlbumArtistMap(
                    albumId = albumPage.album.browseId,
                    artistId = artist.id,
                    order = index
                )
            }
            ?.forEach(::insert)
    }

    @Transaction
    fun update(album: AlbumEntity, albumPage: AlbumPage) {
        val (songCount, duration) = AlbumRows.countAfterPage(album, albumPage.songs.map { it.duration })
        val updated = album.copy(
            id = albumPage.album.browseId,
            playlistId = albumPage.album.playlistId,
            title = albumPage.album.title,
            year = albumPage.album.year,
            thumbnailUrl = albumPage.album.thumbnail,
            songCount = songCount,
            duration = duration
        )
        update(updated)
        albumPage.songs.map(SongItem::toMediaMetadata)
            .onEach(::insert)
            .mapIndexed { index, song ->
                SongAlbumMap(
                    songId = song.id,
                    albumId = albumPage.album.browseId,
                    index = index
                )
            }
            .forEach(::upsert)
        // As in insert(albumPage): the new songs each added one to this album on the way in.
        albumById(updated.id)?.let { update(it.copy(songCount = updated.songCount, duration = updated.duration)) }
        albumPage.album.artists
            ?.map { artist ->
                ArtistEntity(
                    id = artist.id ?: artistByName(artist.name)?.id ?: ArtistEntity.generateArtistId(),
                    name = artist.name
                )
            }
            ?.onEach(::insert)
            ?.mapIndexed { index, artist ->
                AlbumArtistMap(
                    albumId = albumPage.album.browseId,
                    artistId = artist.id,
                    order = index
                )
            }
            ?.forEach(::insert)
    }

    @Upsert
    fun upsert(lyrics: LyricsEntity)

    /**
     * Writes the whole row, nulls included. Prefer [upsertFormatKeepingLoudness].
     *
     * Room's @Upsert compiles to a full-row UPDATE binding every column, so a FormatEntity carrying
     * a null loudnessDb overwrites a good stored value with null. Not theoretical: a bulk download
     * on 23 Aug 2026 nulled 305 of 307 rows exactly this way. Because normalisation only ever
     * attenuates, null reads as "do not attenuate", and those tracks then played up to 16 dB louder
     * than everything around them.
     */
    @Upsert
    fun upsertFormatAllColumns(format: FormatEntity)

    @Query("SELECT loudnessDb FROM format WHERE id = :id")
    fun formatLoudnessDb(id: String): Double?

    /**
     * Upserts a format row without ever downgrading a known loudness back to unknown.
     *
     * Every other column is refreshed as usual, because itag, bitrate and friends describe the
     * stream just resolved and the newest answer is the correct one. Loudness is the exception: it
     * is a property of the recording rather than of this particular stream, it does not change
     * between fetches, and losing it is audible.
     */
    @Transaction
    fun upsertFormatKeepingLoudness(format: FormatEntity) {
        val existing = formatLoudnessDb(format.id)
        upsertFormatAllColumns(
            if (format.loudnessDb == null && existing != null) {
                format.copy(loudnessDb = existing)
            } else {
                format
            }
        )
    }

    /**
     * Ids of format rows that have no usable loudness, for the repair scan.
     *
     * Joined against song on purpose. Dangling format rows exist (that is why
     * nukeDanglingFormatEntities exists), and a row with no song is not something the user can
     * play, so repairing it would be work that never shows up. Local songs are excluded because
     * YouTube has nothing to say about a file on disk.
     *
     * Note this deliberately does NOT include songs with no format row at all. Those are not
     * broken: a format row is written the first time a song is played, with loudness. On this
     * library that distinction is 355 rows against 28940, so getting it wrong would mean tens of
     * thousands of pointless network requests.
     */
    @Query(
        """
        SELECT f.id FROM format f
        JOIN song s ON s.id = f.id
        WHERE f.loudnessDb IS NULL AND s.isLocal = 0
        ORDER BY s.dateDownload IS NULL, s.liked DESC, s.inLibrary IS NULL
        """
    )
    fun formatIdsMissingLoudness(): List<String>

    /** Live count of the same set, for the settings screen. */
    @Query(
        """
        SELECT COUNT(*) FROM format f
        JOIN song s ON s.id = f.id
        WHERE f.loudnessDb IS NULL AND s.isLocal = 0
        """
    )
    fun countFormatsMissingLoudness(): Flow<Int>

    /**
     * Writes loudness and nothing else.
     *
     * A targeted UPDATE rather than an entity write, so the repair physically cannot disturb itag,
     * bitrate, contentLength or any other column. The `IS NULL` guard makes it idempotent and means
     * a scan can never overwrite a value that arrived while it was running.
     */
    @Query("UPDATE format SET loudnessDb = :loudnessDb WHERE id = :id AND loudnessDb IS NULL")
    fun fillMissingLoudness(id: String, loudnessDb: Double): Int

    @Delete
    fun delete(lyrics: LyricsEntity)

    @Query("DELETE FROM lyrics where id = :id")
    fun deleteLyricById(id: String)

    @Delete
    fun delete(searchHistory: SearchHistory)

    @Delete
    fun delete(searchHistory: LibrarySearchHistory)

    @Delete
    fun delete(event: Event)


    /**
     * WARNING: This removes all queue song data and re-adds the queue. Did you mean to use updateQueue()?
     */
    @Transaction
    fun saveQueue(mq: MultiQueueObject) {
        if (mq.queue.isEmpty()) {
            return
        }

        insert(
            QueueEntity(
                id = mq.id,
                title = mq.title,
                shuffled = mq.shuffled,
                queuePos = mq.queuePos,
                origin = mq.origin,
                originSlot = mq.originSlot,
                learn = mq.learn,
                runId = mq.runId,
                lastSongPos = mq.lastSongPos,
                index = mq.index,
                playlistId = mq.playlistId
            )
        )

        deleteAllQueueSongs(mq.id)
        // insert songs

        // why does kotlin not have for i loop???
        var i = 0
        while (i < mq.getSize()) {
            insert(mq.queue[i]) // make sure song exists
            insert(
                QueueSongMap(
                    queueId = mq.id,
                    songId = mq.queue[i].id,
                    index = i.toLong(),
                    shuffledIndex = mq.queue[i].shuffleIndex.toLong()
                )
            )
            i ++
        }
    }

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(item: RecentActivityEntity)

    @Delete
    fun delete(item: RecentActivityEntity)

    @Query("DELETE FROM recent_activity WHERE profileId = ${ProfileSql.ACTIVE}")
    fun clearRecentActivity()

    /** [item] at the top of the active profile's recent activity. */
    @Transaction
    fun insertRecentActivityItem(item: YTItem) {
        val profileId = activeProfileId()
        when (item) {
            is AlbumItem -> {
                insert(
                    RecentActivityEntity(
                        id = item.browseId,
                        title = item.title,
                        thumbnail = item.thumbnail,
                        explicit = item.explicit,
                        shareLink = item.shareLink,
                        type = RecentActivityType.ALBUM,
                        playlistId = item.playlistId,
                        radioPlaylistId = null,
                        shufflePlaylistId = null,
                        profileId = profileId,
                    )
                )
            }

            is PlaylistItem -> {
                insert(
                    RecentActivityEntity(
                        id = item.id,
                        title = item.title,
                        thumbnail = item.thumbnail,
                        explicit = item.explicit,
                        shareLink = item.shareLink,
                        type = RecentActivityType.PLAYLIST,
                        playlistId = item.id,
                        radioPlaylistId = item.radioEndpoint?.playlistId,
                        shufflePlaylistId = item.shuffleEndpoint?.playlistId,
                        profileId = profileId,
                    )
                )
            }

            is ArtistItem -> {
                insert(
                    RecentActivityEntity(
                        id = item.id,
                        title = item.title,
                        thumbnail = item.thumbnail,
                        explicit = item.explicit,
                        shareLink = item.shareLink,
                        type = RecentActivityType.ARTIST,
                        playlistId = item.playEndpoint?.playlistId,
                        radioPlaylistId = item.radioEndpoint?.playlistId,
                        shufflePlaylistId = item.shuffleEndpoint?.playlistId,
                        profileId = profileId,
                    )
                )
            }

            else -> {
                // do nothing
            }
        }
    }

    @Query("SELECT * FROM my_recent_activity ORDER BY date DESC")
    fun recentActivity(): Flow<List<RecentActivityEntity>>

    /**
     * Nukes
     */

    @Transaction
    @Query("DELETE FROM genre WHERE isLocal = 1")
    fun nukeLocalGenre()

    @Transaction
    @Query("""
DELETE FROM format 
WHERE format.id IS NOT NULL 
AND NOT EXISTS (
    SELECT 1 FROM song WHERE song.id = format.id
);
    """)
    fun nukeDanglingFormatEntities()

    @Transaction
    @Query("DELETE FROM lyrics WHERE lyrics.id IN (SELECT song.id FROM song WHERE song.isLocal)")
    fun nukeLocalLyrics()

    @Transaction
    @Query("DELETE FROM lyrics WHERE lyrics.id NOT IN (SELECT song.id FROM song)")
    fun nukeDanglingLyrics()

    @Transaction
    @Query("DELETE FROM playlist WHERE isLocal = 0")
    fun nukeRemotePlaylists()

    @Transaction
    fun nukeLocalData() {
        nukeLocalSongs()
        nukeLocalArtists()
        nukeLocalAlbums()
        nukeLocalGenre()
    }

    @RawQuery
    fun raw(supportSQLiteQuery: SupportSQLiteQuery): Int

    fun checkpoint() {
        raw("PRAGMA wal_checkpoint(FULL)".toSQLiteQuery())
    }
}
