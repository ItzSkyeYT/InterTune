/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

/**
 * The numbers beside the songs on an album's page under its big cover (Unreleased.COVER_PAGES, #289: "keep the
 * numbers"), and where a disc's heading goes.
 *
 * A YouTube Music album's songs are numbered by their place on it, which is YouTube's own order. An album of files
 * shows each file's own track number, so an album you have part of reads 3, 5, 9 and not 1, 2, 3; when its files name
 * more than one disc, each disc's songs come under a heading of their own ("Disc 2", as Apple Music heads them) and
 * their numbers start again, as they do on the discs. Files that have no track number at all are numbered by their
 * place; a file with none among numbered ones shows none rather than a number that isn't its own.
 *
 * The songs come in the album's order (LibrarySql.ALBUM_SONGS): a disc's numbered files together and in their order,
 * the files with no number last.
 */
object AlbumNumbers {
    /** What the numbering needs of a song: whether it is a file, and the track and disc numbers stored for it. */
    data class Track(val isLocal: Boolean, val track: Int?, val disc: Int?)

    /** A row of the album's list: a disc's heading, or the song at [index] in the album's order with its [number]. */
    sealed interface Row {
        data class Disc(val disc: Int) : Row
        data class Song(val index: Int, val number: Int?) : Row
    }

    /**
     * The rows for [tracks], in the album's order: every song once, with its number or none, and a disc's heading before
     * the first song of each disc when the files name more than one. Each disc is headed once at most, so a heading's
     * place in a list can be keyed by its disc.
     */
    fun rows(tracks: List<Track>): List<Row> {
        val numbered = tracks.filter { it.isLocal && own(it) != null }
        val headed = numbered.map { disc(it.disc) }.distinct().size > 1
        val rows = ArrayList<Row>(tracks.size + 2)
        val headings = HashSet<Int>()
        tracks.forEachIndexed { index, track ->
            val own = own(track)
            if (headed && track.isLocal && own != null) {
                val disc = disc(track.disc)
                if (headings.add(disc)) rows += Row.Disc(disc)
            }
            val number = when {
                !track.isLocal -> index + 1
                numbered.isNotEmpty() -> own
                else -> index + 1
            }
            rows += Row.Song(index, number)
        }
        return rows
    }

    /** A file's own track number, none for 0 or below, as the album's order takes it. */
    private fun own(track: Track): Int? = track.track?.takeIf { it > 0 }

    /** A file's disc as the album's order takes it: none, 0 and 1 are all the first. */
    private fun disc(disc: Int?): Int = (disc ?: 1).coerceAtLeast(1)
}
