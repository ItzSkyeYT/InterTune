/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db

import com.dd3boh.outertune.constants.ArtistFilter
import com.dd3boh.outertune.constants.ArtistSortType

/**
 * Library queries kept as constants so the DAOs and LibrarySqlTest run the same text, the way
 * RecommendationSql is.
 */
object LibrarySql {

    /**
     * Liked songs by play count, least played first: the active profile's counts (my_play_count).
     *
     * liked is a non-null boolean, so the WHERE liked IS NOT NULL this had matched every row of
     * the song table: tens of thousands on a phone that has been used for a while, counted in the
     * header and all queued by a tap. The other liked queries all read WHERE liked.
     */
    const val LIKED_SONGS_BY_PLAY_COUNT = """
        SELECT song.*, (SELECT SUM(playCount.count)
            FROM my_play_count playCount
            WHERE playCount.song = song.id) AS pc
        FROM song
        WHERE liked
        ORDER BY pc ASC
    """

    /**
     * The local album with this exact title, the first one made. The scanner gives each song it
     * reads a new album id, so this is how a file's song finds the album the others went into.
     * Only local albums: a YouTube album with the same title is a different album.
     */
    /**
     * An album's songs in the album's order, as its page shows them. With no ORDER BY they came in
     * whatever order SQLite found the rows, and writing an album's page stores the songs new to
     * the database before the ones it already had, so the album menu's Play next, Add to queue and
     * Add to playlist, Android Auto and I'm feeling lucky could all start part way through.
     *
     * The songs of an album of files on the phone go disc by disc, then by track, with the songs
     * that have no track number last, by title, as the Folders tab sorts them (FolderSongOrder).
     * Their place in song_album_map is only the order the scan met the files in, which follows
     * the folder's listing, so a local album's page came out shuffled (issue #39). A YouTube
     * album's songs are not files and keep the order of its page.
     */
    const val ALBUM_SONGS = """
        SELECT song.* FROM song
            JOIN song_album_map ON song.id = song_album_map.songId
        WHERE song_album_map.albumId = :albumId
        ORDER BY
            CASE WHEN song.isLocal AND coalesce(song.trackNumber, 0) <= 0 THEN 1 ELSE 0 END,
            CASE WHEN song.isLocal AND song.trackNumber > 0 THEN max(coalesce(song.discNumber, 1), 1) ELSE 0 END,
            CASE WHEN song.isLocal AND song.trackNumber > 0 THEN song.trackNumber ELSE 0 END,
            CASE WHEN song.isLocal THEN lower(song.title) ELSE '' END,
            song_album_map.`index`
    """

    /** The ids of [ALBUM_SONGS] that are not files on the phone: what can be downloaded of the album. */
    const val ALBUM_SONGS_TO_DOWNLOAD = """
        SELECT song.id FROM song
            JOIN song_album_map ON song.id = song_album_map.songId
        WHERE song_album_map.albumId = :albumId AND NOT song.isLocal
    """

    /*
     * Search library, below: what Library shows under each chip, found by name. All three used to
     * ask for a song in the library as well, so a saved album or artist with none, a synced
     * playlist (its songs are stored outside the library), an empty playlist or one filled from
     * search could never be found, though Library listed them.
     *
     * Each puts first what is named exactly as typed, then what starts with it, then a name with a
     * word that starts with it, then the rest, A to Z (LibrarySearch.rank says the same once the
     * kinds are put together). With no order the rows came as stored, so the overview's first three
     * could leave out a song called just what was typed: "c" came ninth among the songs with a c
     * (Ti-Die, 18 Nov 2026).
     */

    /** Songs in the library or downloaded, by title. */
    const val SEARCH_SONGS = """
        SELECT * FROM song
        WHERE title LIKE '%' || :query || '%' AND (inLibrary IS NOT NULL OR dateDownload IS NOT NULL)
        ORDER BY
            CASE
                WHEN lower(title) = lower(:query) THEN 0
                WHEN title LIKE :query || '%' THEN 1
                WHEN title LIKE '% ' || :query || '%' THEN 2
                ELSE 3
            END,
            title COLLATE NOCASE
        LIMIT :previewSize
    """

    /** The playlists Library lists: saved ones and the app's own. */
    const val SEARCH_PLAYLISTS = """
        SELECT
            p.*,
            COUNT(psm.playlistId) AS songCount,
            SUM(CASE WHEN s.dateDownload IS NOT NULL THEN 1 ELSE 0 END) AS downloadCount
        FROM playlist p
            LEFT JOIN playlist_song_map psm ON p.id = psm.playlistId
            LEFT JOIN song s ON psm.songId = s.id
        WHERE p.name LIKE '%' || :query || '%'
            AND (p.bookmarkedAt IS NOT NULL OR p.isLocal = 1)
        GROUP BY p.id
        ORDER BY
            CASE
                WHEN lower(p.name) = lower(:query) THEN 0
                WHEN p.name LIKE :query || '%' THEN 1
                WHEN p.name LIKE '% ' || :query || '%' THEN 2
                ELSE 3
            END,
            p.name COLLATE NOCASE
        LIMIT :previewSize
    """

    /** Albums with a song in the library or downloaded, and saved albums. */
    const val SEARCH_ALBUMS = """
        SELECT album.*, count(song.dateDownload) downloadCount
        FROM album
            LEFT JOIN song ON song.albumId = album.id
        WHERE album.title LIKE '%' || :query || '%'
            AND (song.inLibrary IS NOT NULL OR song.dateDownload IS NOT NULL OR album.bookmarkedAt IS NOT NULL)
        GROUP BY album.id
        ORDER BY
            CASE
                WHEN lower(album.title) = lower(:query) THEN 0
                WHEN album.title LIKE :query || '%' THEN 1
                WHEN album.title LIKE '% ' || :query || '%' THEN 2
                ELSE 3
            END,
            album.title COLLATE NOCASE
        LIMIT :previewSize
    """

    /**
     * Artists with a song in the library or downloaded, and saved artists. The count is of those
     * songs only, as before, which is why the condition sits in the join.
     */
    const val SEARCH_ARTISTS = """
        SELECT
            artist.*,
            COUNT(song.id) AS songCount,
            SUM(CASE WHEN song.dateDownload IS NOT NULL THEN 1 ELSE 0 END) AS downloadCount
        FROM artist
            LEFT JOIN song_artist_map sam ON artist.id = sam.artistId
            LEFT JOIN song ON sam.songId = song.id AND (song.inLibrary IS NOT NULL OR song.dateDownload IS NOT NULL)
        WHERE artist.name LIKE '%' || :query || '%'
        GROUP BY artist.id
        HAVING songCount > 0 OR artist.bookmarkedAt IS NOT NULL
        ORDER BY
            CASE
                WHEN lower(artist.name) = lower(:query) THEN 0
                WHEN artist.name LIKE :query || '%' THEN 1
                WHEN artist.name LIKE '% ' || :query || '%' THEN 2
                ELSE 3
            END,
            artist.bookmarkedAt ASC
        LIMIT :previewSize
    """

    /*
     * The same search under On this phone (Unreleased.LOCAL_FILES_SEARCH): the music files on the phone, and the albums,
     * artists and playlists that hold one. A file is a song the scan found (isLocal) that is still there (inLibrary, which
     * the scan takes away while the file is missing, and gives back when it returns). A download has a path on the phone
     * too, but it is YouTube's song, so it is left out. Each is put in the order of the search above.
     */

    /** The files on the phone, by title. */
    const val SEARCH_PHONE_SONGS = """
        SELECT * FROM song
        WHERE title LIKE '%' || :query || '%' AND isLocal = 1 AND inLibrary IS NOT NULL
        ORDER BY
            CASE
                WHEN lower(title) = lower(:query) THEN 0
                WHEN title LIKE :query || '%' THEN 1
                WHEN title LIKE '% ' || :query || '%' THEN 2
                ELSE 3
            END,
            title COLLATE NOCASE
        LIMIT :previewSize
    """

    /** The files on the phone by an artist of that name, as the library's search finds an artist's songs. */
    const val SEARCH_PHONE_ARTIST_SONGS = """
        SELECT song.*
        FROM song_artist_map JOIN song ON song_artist_map.songId = song.id
        WHERE song_artist_map.artistId IN (SELECT id FROM artist WHERE name LIKE '%' || :query || '%')
            AND song.isLocal = 1 AND song.inLibrary IS NOT NULL
        LIMIT :previewSize
    """

    /**
     * Albums with a file on the phone. Joined as the search above is, so the albums are gone through by their titles
     * first and each one's songs found by its index, not every song of the library first.
     */
    const val SEARCH_PHONE_ALBUMS = """
        SELECT album.*, count(song.dateDownload) downloadCount
        FROM album
            LEFT JOIN song ON song.albumId = album.id AND song.isLocal = 1 AND song.inLibrary IS NOT NULL
        WHERE album.title LIKE '%' || :query || '%'
        GROUP BY album.id
        HAVING count(song.id) > 0
        ORDER BY
            CASE
                WHEN lower(album.title) = lower(:query) THEN 0
                WHEN album.title LIKE :query || '%' THEN 1
                WHEN album.title LIKE '% ' || :query || '%' THEN 2
                ELSE 3
            END,
            album.title COLLATE NOCASE
        LIMIT :previewSize
    """

    /** Artists with a file on the phone, each counting its files. Joined as the search above is, artists first. */
    const val SEARCH_PHONE_ARTISTS = """
        SELECT
            artist.*,
            COUNT(song.id) AS songCount,
            SUM(CASE WHEN song.dateDownload IS NOT NULL THEN 1 ELSE 0 END) AS downloadCount
        FROM artist
            LEFT JOIN song_artist_map sam ON artist.id = sam.artistId
            LEFT JOIN song ON sam.songId = song.id AND song.isLocal = 1 AND song.inLibrary IS NOT NULL
        WHERE artist.name LIKE '%' || :query || '%'
        GROUP BY artist.id
        HAVING songCount > 0
        ORDER BY
            CASE
                WHEN lower(artist.name) = lower(:query) THEN 0
                WHEN artist.name LIKE :query || '%' THEN 1
                WHEN artist.name LIKE '% ' || :query || '%' THEN 2
                ELSE 3
            END,
            artist.name COLLATE NOCASE
        LIMIT :previewSize
    """

    /** The playlists Library lists that hold a file on the phone, each counting all its songs, as Library does. */
    const val SEARCH_PHONE_PLAYLISTS = """
        SELECT
            p.*,
            COUNT(psm.playlistId) AS songCount,
            SUM(CASE WHEN s.dateDownload IS NOT NULL THEN 1 ELSE 0 END) AS downloadCount
        FROM playlist p
            LEFT JOIN playlist_song_map psm ON p.id = psm.playlistId
            LEFT JOIN song s ON psm.songId = s.id
        WHERE p.name LIKE '%' || :query || '%'
            AND (p.bookmarkedAt IS NOT NULL OR p.isLocal = 1)
        GROUP BY p.id
        HAVING SUM(CASE WHEN s.isLocal = 1 AND s.inLibrary IS NOT NULL THEN 1 ELSE 0 END) > 0
        ORDER BY
            CASE
                WHEN lower(p.name) = lower(:query) THEN 0
                WHEN p.name LIKE :query || '%' THEN 1
                WHEN p.name LIKE '% ' || :query || '%' THEN 2
                ELSE 3
            END,
            p.name COLLATE NOCASE
        LIMIT :previewSize
    """

    /** Whether the library holds a file on the phone at all: On this phone is offered only then. */
    const val HAS_PHONE_SONGS = "SELECT EXISTS(SELECT 1 FROM song WHERE isLocal = 1 AND inLibrary IS NOT NULL)"

    /**
     * Library > Artists under [filter].
     *
     * Each artist's count is of the songs the filter is about: the library's, or the downloaded
     * ones. Under Liked it counted every song stored by the artist, related songs never played
     * among them, so a liked artist could read 80 songs with three in the library.
     */
    fun artists(filter: ArtistFilter, sortType: ArtistSortType, localOnly: Boolean? = null): String {
        val orderBy = when (sortType) {
            ArtistSortType.CREATE_DATE -> "artist.rowId ASC"
            ArtistSortType.NAME -> "artist.name COLLATE NOCASE ASC"
            ArtistSortType.SONG_COUNT -> "songCount ASC"
            // An order of your own: oldest first here, then the library's one order (LibraryArtistsViewModel).
            ArtistSortType.CUSTOM -> "artist.rowId ASC"
        }

        val where = when (filter) {
            ArtistFilter.DOWNLOADED -> "song.dateDownload IS NOT NULL"
            ArtistFilter.LIBRARY -> "song.inLibrary IS NOT NULL"
            ArtistFilter.LIKED -> "artist.bookmarkedAt IS NOT NULL"
        } + when (localOnly) {
            null -> ""
            // The AND was missing, a syntax error. Only artistsLocalBookmarkedAsc asks, unused.
            true -> " AND artist.isLocal = 1"
            false -> " AND artist.isLocal = 0"
        }

        // Under Liked every stored song of the artist is joined, so count the library's only.
        val songCount = when (filter) {
            ArtistFilter.LIKED -> "COUNT(CASE WHEN song.inLibrary IS NOT NULL THEN 1 END)"
            else -> "COUNT(song.id)"
        }

        val having = when (filter) {
            ArtistFilter.DOWNLOADED -> "AND downloadCount > 0"
            else -> ""
        }

        return """
            SELECT
                artist.*,
                $songCount AS songCount,
                SUM(CASE WHEN song.dateDownload IS NOT NULL THEN 1 ELSE 0 END) AS downloadCount
            FROM artist
                LEFT JOIN song_artist_map sam ON artist.id = sam.artistId
                LEFT JOIN song ON sam.songId = song.id
            WHERE $where
            GROUP BY artist.id
            HAVING songCount >= 0 $having
            ORDER BY $orderBy
        """
    }

    const val LOCAL_ALBUM_BY_TITLE = "SELECT * FROM album WHERE isLocal = 1 AND title = :title ORDER BY rowid LIMIT 1"
}
