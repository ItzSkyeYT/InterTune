/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.listenbrainz.models

/**
 * A playlist ListenBrainz made for one of its users, as its list of them gives it: no songs yet
 * (ListenBrainzRecommendations.playlist has those).
 */
data class MadeForYou(
    /** Its MusicBrainz id, the last part of its address on listenbrainz.org. */
    val mbid: String,
    /** ListenBrainz's own title: "Daily Jams for someone, 2026-11-23 Mon". */
    val title: String,
    /**
     * What made it, in ListenBrainz's words (its "source_patch"): "daily-jams", "weekly-jams",
     * "weekly-exploration", "top-discoveries-of-2025", "top-missed-recordings-of-2025". Null when
     * the playlist does not say.
     */
    val kind: String?,
    /** When it was made, in milliseconds since the epoch. */
    val createdAt: Long?,
    /** When ListenBrainz lets it go, in milliseconds since the epoch; null for one that stays (the yearly ones). */
    val expiresAt: Long?,
)

/** One song of such a playlist, as ListenBrainz names it from MusicBrainz. */
data class PlaylistTrack(
    /** The recording's MusicBrainz id. */
    val mbid: String?,
    val title: String,
    /** Each artist of the credit by name, in order; the credit alone when the playlist does not list them. */
    val artists: List<String>,
    val album: String?,
    val durationMs: Long?,
)

/**
 * The recordings ListenBrainz's recommender picked for a user (collaborative filtering), best
 * first, as /1/cf/recommendation gives them.
 */
data class Recommended(
    /** When ListenBrainz made them, in seconds since the epoch: a new number is a new list. */
    val madeAt: Long,
    /** How many it has for the user in all, of which [recordings] is the start. */
    val total: Int,
    val recordings: List<RecommendedRecording>,
)

data class RecommendedRecording(
    val mbid: String,
    val score: Double,
    /**
     * When the user last listened to it, as ListenBrainz writes it; null for a recording they never
     * listened to, which is what its "Weekly Exploration" is made of.
     */
    val lastListened: String?,
)

/** A recording's names, from /1/metadata/recording. */
data class RecordingName(
    val mbid: String,
    val title: String,
    /** Each artist of the credit by name, in order; the credit alone when the answer does not list them. */
    val artists: List<String>,
    val durationMs: Long?,
)
