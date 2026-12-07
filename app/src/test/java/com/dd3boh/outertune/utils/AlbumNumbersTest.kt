/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import com.dd3boh.outertune.utils.AlbumNumbers.Row
import com.dd3boh.outertune.utils.AlbumNumbers.Track
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The numbers on an album's page under its big cover (#289, "keep the numbers"): a YouTube Music album's by place, an
 * album of files by the files' own numbers, under a heading for each disc when its files name more than one. The songs
 * are in the album's order, as LibrarySql.ALBUM_SONGS gives them.
 */
class AlbumNumbersTest {

    private fun youTube(count: Int) = List(count) { Track(isLocal = false, track = null, disc = null) }
    private fun file(track: Int?, disc: Int? = null) = Track(isLocal = true, track = track, disc = disc)

    /** The numbers alone, one per song, when no heading is expected. */
    private fun numbers(tracks: List<Track>): List<Int?> {
        val rows = AlbumNumbers.rows(tracks)
        assertEquals("no heading was expected: $rows", tracks.size, rows.size)
        return rows.map { (it as Row.Song).number }
    }

    @Test
    fun `a YouTube Music album's songs are numbered by their place`() {
        assertEquals(listOf(1, 2, 3, 4), numbers(youTube(4)))
        // Whatever a song says of itself: YouTube's songs carry no track number of the album's.
        assertEquals(listOf(1, 2), numbers(listOf(Track(false, 7, 2), Track(false, 3, null))))
    }

    @Test
    fun `files show their own numbers, so an album you have part of keeps them`() {
        assertEquals(listOf(3, 5, 9), numbers(listOf(file(3), file(5), file(9))))
        assertEquals(listOf(1, 2, 3), numbers(listOf(file(1, 1), file(2, 1), file(3, 1))))
    }

    @Test
    fun `files with no numbers at all are numbered by their place`() {
        assertEquals(listOf(1, 2, 3), numbers(listOf(file(null), file(0), file(-1))))
    }

    @Test
    fun `a file with no number among numbered ones shows none`() {
        // The album's order puts it last.
        assertEquals(listOf(2, 4, null), numbers(listOf(file(2), file(4), file(null))))
        assertEquals(listOf(1, null), numbers(listOf(file(1), file(0))))
    }

    @Test
    fun `two discs get a heading before each disc's first song, and their numbers start again`() {
        val rows = AlbumNumbers.rows(listOf(file(1, 1), file(2, 1), file(1, 2), file(2, 2), file(3, 2)))
        assertEquals(
            listOf(
                Row.Disc(1), Row.Song(0, 1), Row.Song(1, 2),
                Row.Disc(2), Row.Song(2, 1), Row.Song(3, 2), Row.Song(4, 3),
            ),
            rows,
        )
    }

    @Test
    fun `a disc tagged 0 or not at all is the first, as the album's order takes it`() {
        val rows = AlbumNumbers.rows(listOf(file(1, null), file(2, 0), file(1, 2)))
        assertEquals(listOf(Row.Disc(1), Row.Song(0, 1), Row.Song(1, 2), Row.Disc(2), Row.Song(2, 1)), rows)
    }

    @Test
    fun `one disc, tagged 1, 0 or not at all, gets no heading`() {
        assertEquals(listOf(1, 2, 3), numbers(listOf(file(1, 1), file(2, 0), file(3, null))))
        assertEquals(listOf(4, 6), numbers(listOf(file(4, 2), file(6, 2))))
    }

    @Test
    fun `a file with no number on an album of two discs comes after them, numberless and unheaded`() {
        val rows = AlbumNumbers.rows(listOf(file(1, 1), file(1, 2), file(null, 2)))
        assertEquals(listOf(Row.Disc(1), Row.Song(0, 1), Row.Disc(2), Row.Song(1, 1), Row.Song(2, null)), rows)
    }

    @Test
    fun `each disc is headed once, so its heading can be keyed by its disc`() {
        // Not an order the album gives, but a list with two items of one key closes the app.
        val rows = AlbumNumbers.rows(listOf(file(1, 1), file(1, 2), file(2, 1)))
        assertEquals(2, rows.count { it is Row.Disc })
        assertEquals(rows.filterIsInstance<Row.Disc>().distinct(), rows.filterIsInstance<Row.Disc>())
    }

    @Test
    fun `every song is listed once, in the album's order`() {
        val tracks = listOf(file(1, 1), file(2, 1), file(1, 2), file(null, 1), Track(false, null, null))
        assertEquals(tracks.indices.toList(), AlbumNumbers.rows(tracks).filterIsInstance<Row.Song>().map { it.index })
    }

    @Test
    fun `an empty album has no rows`() {
        assertEquals(emptyList<Row>(), AlbumNumbers.rows(emptyList()))
    }
}
