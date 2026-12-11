/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.sql.Connection

/**
 * The library's search under On this phone (Unreleased.LOCAL_FILES_SEARCH, Chauuyyy's ask): LibrarySql's SEARCH_PHONE_
 * queries, run against the exported schema as on the device. The music files on the phone, and the albums, artists and
 * playlists that hold one; never YouTube's songs saved to the library, never a download, though it has a path on the
 * phone too, never a file the scan no longer finds.
 */
class PhoneSearchSqlTest {
    private lateinit var db: Connection

    @Before
    fun open() {
        db = SchemaDb.open()
    }

    @After
    fun close() = db.close()

    private fun exec(sql: String) = db.createStatement().use { it.execute(sql) }

    /** Room's named parameters, filled in for JDBC. */
    private fun search(sql: String, query: String, previewSize: Int = 100) =
        sql.replace(":query", "'$query'").replace(":previewSize", "$previewSize")

    /** The first column of each row. */
    private fun ids(sql: String): List<String> = db.createStatement().use { st ->
        st.executeQuery(sql).use { rs -> buildList { while (rs.next()) add(rs.getString(1)) } }
    }

    /** Each row's first column and the named one, a count. */
    private fun counts(sql: String, column: String): List<Pair<String, Int>> = db.createStatement().use { st ->
        st.executeQuery(sql).use { rs -> buildList { while (rs.next()) add(rs.getString(1) to rs.getInt(column)) } }
    }

    /** A song of YouTube's, saved to the library. */
    private fun saved(id: String, title: String = id) =
        exec("INSERT INTO song(id, title, duration, liked, inLibrary) VALUES ('$id', '$title', 200, 0, 1)")

    /** A song of YouTube's downloaded, as the app keeps one: the date and its file's path, and no place in the library. */
    private fun downloaded(id: String, title: String = id) = exec(
        "INSERT INTO song(id, title, duration, liked, dateDownload, localPath) " +
            "VALUES ('$id', '$title', 200, 0, 5, '/storage/emulated/0/Music/InterTune/$id.opus')"
    )

    /**
     * A music file the scan found. [there] false: the scan no longer finds it, and takes it out of the library while it
     * is missing, its path kept for when it comes back.
     */
    private fun file(id: String, title: String = id, there: Boolean = true) = exec(
        "INSERT INTO song(id, title, duration, liked, isLocal, inLibrary, localPath) " +
            "VALUES ('$id', '$title', 200, 0, 1, ${if (there) 1 else "NULL"}, '/storage/emulated/0/Music/$id.mp3')"
    )

    private fun artist(id: String, name: String, saved: Boolean = false) = exec(
        "INSERT INTO artist(id, name, lastUpdateTime, bookmarkedAt) VALUES ('$id', '$name', 0, ${if (saved) 1 else "NULL"})"
    )

    private fun by(songId: String, artistId: String) =
        exec("INSERT INTO song_artist_map(songId, artistId, position) VALUES ('$songId', '$artistId', 0)")

    private fun album(id: String, title: String, local: Boolean, saved: Boolean = false) = exec(
        "INSERT INTO album(id, title, songCount, duration, lastUpdateTime, isLocal, bookmarkedAt) " +
            "VALUES ('$id', '$title', 1, 200, 0, ${if (local) 1 else 0}, ${if (saved) 1 else "NULL"})"
    )

    private fun inAlbum(songId: String, albumId: String) = exec("UPDATE song SET albumId = '$albumId' WHERE id = '$songId'")

    private fun playlist(id: String, name: String, saved: Boolean, local: Boolean) = exec(
        "INSERT INTO playlist(id, name, bookmarkedAt, isLocal) VALUES ('$id', '$name', ${if (saved) 1 else "NULL"}, ${if (local) 1 else 0})"
    )

    private fun inPlaylist(playlistId: String, songId: String, position: Int) =
        exec("INSERT INTO playlist_song_map(playlistId, songId, position) VALUES ('$playlistId', '$songId', $position)")

    private fun hasFiles(): Boolean = db.createStatement().use { st ->
        st.executeQuery(LibrarySql.HAS_PHONE_SONGS).use { rs -> rs.next() && rs.getInt(1) == 1 }
    }

    @Test
    fun `the files on the phone are found by title, named as typed first, and nothing else`() {
        saved("yt", "Road song")
        downloaded("dl", "Road download")
        file("gone", "Road gone", there = false)
        file("LSlong", "Long road home")
        file("LSdirt", "Dirt road")
        file("LSside", "Roadside")
        file("LSroad", "Road")
        assertEquals(listOf("LSroad", "LSside", "LSdirt", "LSlong"), ids(search(LibrarySql.SEARCH_PHONE_SONGS, "road")))
        // The overview's three, in any case, as the library's search has them (LibrarySqlTest).
        assertEquals(listOf("LSroad", "LSside", "LSdirt"), ids(search(LibrarySql.SEARCH_PHONE_SONGS, "ROAD", previewSize = 3)))
    }

    @Test
    fun `an artist's name finds the artist's files only`() {
        // A YouTube artist of the same name takes a file's songs at the scan (LocalMediaScanner): its own songs stay out.
        artist("UCband", "The Band")
        artist("LAsomeone", "Someone")
        saved("yt")
        downloaded("dl")
        file("gone", there = false)
        file("LS1")
        file("LS2")
        for (song in listOf("yt", "dl", "gone", "LS1")) by(song, "UCband")
        by("LS2", "LAsomeone")
        assertEquals(listOf("LS1"), ids(search(LibrarySql.SEARCH_PHONE_ARTIST_SONGS, "band")))
    }

    @Test
    fun `the albums and artists that hold a file, each artist counting its files only`() {
        saved("yt")
        downloaded("dl")
        file("gone", there = false)
        file("LS1")
        file("LS2")
        file("LS3")
        album("MPREb_hits", "Hits saved", local = false, saved = true)
        inAlbum("yt", "MPREb_hits")
        inAlbum("dl", "MPREb_hits")
        album("LBhits", "Hits of files", local = true)
        inAlbum("LS1", "LBhits")
        inAlbum("LS2", "LBhits")
        album("LBgone", "Hits gone", local = true)
        inAlbum("gone", "LBgone")
        assertEquals(listOf("LBhits"), ids(search(LibrarySql.SEARCH_PHONE_ALBUMS, "hits")))

        artist("UCband", "The Band", saved = true)
        artist("LAband", "Band of files")
        artist("UCelsewhere", "Band elsewhere", saved = true)
        for (song in listOf("yt", "dl", "gone", "LS1")) by(song, "UCband")
        by("LS2", "LAband")
        by("LS3", "LAband")
        by("yt", "UCelsewhere")
        // A saved artist with no file is left out; a name that starts with the words comes first, as in the library's search.
        assertEquals(listOf("LAband" to 2, "UCband" to 1), counts(search(LibrarySql.SEARCH_PHONE_ARTISTS, "band"), "songCount"))
    }

    @Test
    fun `the playlists Library lists that hold a file, each counting all its songs`() {
        saved("yt")
        downloaded("dl")
        file("gone", there = false)
        file("LS1")
        playlist("LPmix", "Trip mix", saved = false, local = true)
        inPlaylist("LPmix", "yt", 0)
        inPlaylist("LPmix", "LS1", 1)
        inPlaylist("LPmix", "dl", 2)
        playlist("LPyoutube", "Trip youtube", saved = false, local = true)
        inPlaylist("LPyoutube", "yt", 0)
        inPlaylist("LPyoutube", "dl", 1)
        playlist("LPgone", "Trip gone", saved = false, local = true)
        inPlaylist("LPgone", "gone", 0)
        // Seen on YouTube and stored, never saved: Library doesn't list it, so neither does its search.
        playlist("VLseen", "Trip seen", saved = false, local = false)
        inPlaylist("VLseen", "LS1", 0)
        playlist("LPempty", "Trip empty", saved = false, local = true)
        assertEquals(listOf("LPmix" to 3), counts(search(LibrarySql.SEARCH_PHONE_PLAYLISTS, "trip"), "songCount"))
    }

    @Test
    fun `On this phone is offered once the library holds a file, and not for a download or a file that is gone`() {
        assertFalse(hasFiles())
        saved("yt")
        downloaded("dl")
        assertFalse(hasFiles())
        file("gone", there = false)
        assertFalse(hasFiles())
        file("LS1")
        assertTrue(hasFiles())
        exec("UPDATE song SET inLibrary = NULL WHERE id = 'LS1'")
        assertFalse(hasFiles())
    }
}
