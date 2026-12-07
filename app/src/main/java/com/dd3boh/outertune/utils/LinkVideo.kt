/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import com.dd3boh.outertune.R
import com.zionhuang.innertube.models.Artist
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_UGC
import com.zionhuang.innertube.models.response.PlayerResponse

/**
 * A YouTube video YouTube Music doesn't carry (a lecture, most Shorts, a documentary), opened from a link as a song
 * (Unreleased.YOUTUBE_LINKS). YouTube Music's queue answers for one with no title, artist or length, and the app said it
 * couldn't play it; YouTube's own player answer has all three, and the app's stream code plays and downloads any video
 * by its id. Only YouTube's answer is read: no other site, no yt-dlp (his word of 15 Nov 2026, "keep it youtube only").
 */
object LinkVideo {

    /** Why a link's video isn't offered, each said in one line. */
    enum class Why {
        /** On air now: the app plays nothing live. */
        LIVE,

        /** A live or a premiere that hasn't started. */
        NOT_STARTED,

        /** YouTube's age check: signed out, only a sign-in gets past it. */
        AGE_CHECK,

        /** YouTube's bot check, or another refusal of this connection. */
        TURNED_AWAY,

        /** Gone, private, or not where the phone is: YouTube's own words. */
        GONE,

        /** Anything else: a link that didn't open, with Retry. Never called gone on a guess. */
        UNKNOWN,
    }

    sealed interface Answer {
        data class Song(val song: SongItem) : Answer
        data class Refused(val why: Why) : Answer
    }

    /** What a link's video that didn't open came to, for the log: YouTube's status and its words. */
    class NotOpened(status: PlayerResponse.PlayabilityStatus) : Exception("YouTube's player answered ${status.status}: ${status.reason}")

    /**
     * The video [answer] is about, as a song, or why not. [signedIn]: whether an account is signed in, which an age
     * check needs.
     *
     * The answer is VISIONOS's, asked signed out (YTPlayerUtils.playerResponseForMetadata), so an age-gated video comes
     * back refused with its details. Signed in it is offered all the same: the account may be old enough, and the player
     * says so if it isn't, as for any song.
     */
    fun from(answer: PlayerResponse, signedIn: Boolean): Answer {
        val status = answer.playabilityStatus
        val details = answer.videoDetails
        // On air now. A past live, a plain video since, keeps isLiveContent alone, and plays.
        if (details?.isLive == true) return Answer.Refused(Why.LIVE)
        // A live or a premiere still to come: its page counts down.
        if (status.status == "LIVE_STREAM_OFFLINE" || details?.isUpcoming == true) return Answer.Refused(Why.NOT_STARTED)
        val reason = status.reason
        if (details != null && details.title.isNotBlank()) {
            if (Throttle.looksLikeAgeGate(reason) && !signedIn) return Answer.Refused(Why.AGE_CHECK)
            // YouTube's say that it's gone, from a refusal only: never from an OK.
            if (status.status != "OK" && !Throttle.looksLikeAgeGate(reason) && StreamCheck.saysGone(reason)) {
                return Answer.Refused(Why.GONE)
            }
            return Answer.Song(song(details))
        }
        return Answer.Refused(
            when {
                Throttle.looksLikeAgeGate(reason) -> Why.AGE_CHECK
                Throttle.looksLikeBlock(reason) -> Why.TURNED_AWAY
                StreamCheck.saysGone(reason) -> Why.GONE
                else -> Why.UNKNOWN
            }
        )
    }

    /**
     * The song made from [details]: the video's title, its channel's name as the artist with no page of its own (View
     * artist searches for the name, as for any credit YouTube gives no page), no album, its length and its largest still.
     * An upload, as YouTube Music calls the videos it doesn't carry.
     */
    private fun song(details: PlayerResponse.VideoDetails) = SongItem(
        id = details.videoId,
        title = details.title,
        artists = listOfNotNull(details.author.takeIf { it.isNotBlank() }?.let { Artist(name = it, id = null) }),
        album = null,
        duration = details.lengthSeconds.toIntOrNull()?.takeIf { it > 0 },
        thumbnail = details.thumbnail.thumbnails.maxByOrNull { (it.width ?: 0) * (it.height ?: 0) }?.url.orEmpty(),
        musicVideoType = MUSIC_VIDEO_TYPE_UGC,
    )

    /**
     * The words for [why], the player's own where it has them, or null for [Why.UNKNOWN], which is said as a link that
     * didn't open, with Retry. [signedIn] as the player reads it: the account was asked already, so what's left is the
     * account's age or the network.
     */
    fun words(why: Why, signedIn: Boolean): Int? = when (why) {
        Why.LIVE -> R.string.link_live_video
        Why.NOT_STARTED -> R.string.link_not_started
        Why.AGE_CHECK -> if (signedIn) R.string.err_age_restricted else R.string.err_age_sign_in
        Why.TURNED_AWAY -> if (signedIn) R.string.err_youtube_busy else R.string.err_sign_in_wanted
        Why.GONE -> R.string.err_song_unavailable
        Why.UNKNOWN -> null
    }

    /**
     * Where a play from a link's time starts, in ms: [startSeconds] into a song [durationSeconds] long. 0, the start, when
     * the link has no time, or one at or past the song's end, where it would end as it started.
     */
    fun playFromMs(startSeconds: Int?, durationSeconds: Int?): Long {
        val start = startSeconds?.takeIf { it > 0 } ?: return 0L
        if (durationSeconds != null && durationSeconds > 0 && start >= durationSeconds) return 0L
        return start * 1000L
    }
}
