/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recs

/**
 * Where a candidate came from, the tag every song in the 0.14 engine's pool carries
 * (experiments/features/recs-engine-014/PLAN-1203.md). One song can come from several sources at once, so a song's
 * origins are bits of one Int.
 *
 * The first two bits are the impression log's own (Provenance in the app: 1 for YouTube's related list, 2 for Last.fm's
 * similar songs, and since 3 Dec 2026 8 for ListenBrainz's in Last.fm's place), and 4 is that log's CONTESTED flag,
 * which is not a source and is never given to one. So a card's origins go into the impression table's `sources` column
 * as they are, with its format and the meaning of the bits already in it unchanged: since the 0.14 engine's step 3 (his
 * yes of 3 Dec 2026) every card carries its origins, and its impression keeps them from 16 up (CardImpressions in the
 * app), beside the related lists' bits its build gave it.
 *
 * Bits are only ever added, never moved or given to another source, as with the lane and lean codes.
 */
enum class Origin(val bit: Int) {
    /** YouTube's related songs of a song (related_song_map, source 0). */
    YOUTUBE_RELATED(1),

    /**
     * Last.fm's similar songs of a song (related_song_map, source 1): the lists fetched for whoever turned them on before
     * 1 Dec 2026, from when Last.fm wants Pro for them.
     */
    LASTFM_SIMILAR(2),

    /**
     * ListenBrainz's similar songs, asked one song at a time with no account and nothing about the listener (related_song_map,
     * source 2): in Last.fm's place behind Unreleased.LB_SIMILAR (branch lb-similar-013), on the tester line and, since 3 Dec
     * 2026, on the 0.14 line, where their edges and cards carry this bit in the impression log too (Provenance.LISTENBRAINZ in
     * the app; the tester line's builds gave them Last.fm's 2). On the crowd they gained nothing on 20 Nov 2026
     * (experiments/features/recs-014/STEPS.md); in the pool they are one more source to judge.
     */
    LISTENBRAINZ_SIMILAR(8),

    /** A page of a YouTube radio started from a song: the queue's source. */
    YOUTUBE_RADIO(16),

    /** The listener's own: liked, saved to the library, downloaded, or a file on the phone. */
    LIBRARY(32),

    /** In the listen log: played before, for any length. */
    HEARD(64),

    /** Another song by an artist the listener plays, from the songs the phone already holds. */
    ARTIST_SONGS(128),

    /** A new release by an artist the listener plays. */
    NEW_RELEASE(256),

    /**
     * The songs people play right before or after a song, from ListenBrainz's public listening data (CC0), in a file on
     * the phone (recs/together, experiments/features/recs-model/DESIGN-APP.md): a related list of its own beside
     * YouTube's, behind Unreleased.PLAYED_TOGETHER, its edges carrying this bit as their list's (Provenance.TOGETHER in
     * the app), as ListenBrainz's similar songs carry 8.
     */
    PLAYED_TOGETHER(512);

    companion object {
        /** The impression log's CONTESTED flag (Provenance.CONTESTED): never an origin's bit. */
        const val CONTESTED_BIT = 4

        /** Every bit an origin has. */
        val ALL_BITS: Int = entries.fold(0) { bits, o -> bits or o.bit }

        /** The origins in [bits], in this enum's order; bits no origin has are left out. */
        fun of(bits: Int): List<Origin> = entries.filter { bits and it.bit != 0 }

        /** The bits of [origins]. */
        fun bitsOf(origins: Iterable<Origin>): Int = origins.fold(0) { bits, o -> bits or o.bit }
    }
}
