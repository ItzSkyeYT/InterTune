/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db

import com.dd3boh.outertune.constants.SignalKind

/**
 * Reads of the listen log that decide what a play is, kept as constants so ListenDao and
 * ListenSqlTest run the same text, the way [StatsSql] is. Each reads the active profile's rows
 * (my_listen and its kind, ProfileSql): a play resumes, and a session goes on, only from the same
 * person's.
 */
object ListenSql {

    /**
     * The latest play of :songId that was cut off where it stood (stopped, or stopped on a playback
     * error) or is still open, for linking a resume to it. An open row is included so that a newer
     * play still waiting for its close is found before an older stop, and then turned down by
     * ListenProgress.continues, which links only to a stop or an error. Only the song's latest play
     * counts, and only if nothing carries it on yet: a stop that a later play already continued, or
     * one behind a play that finished, is not where a new play picks up.
     */
    const val LAST_RESUMABLE = """
        SELECT * FROM my_listen l
        WHERE l.id = (SELECT MAX(id) FROM my_listen WHERE songId = :songId)
            AND l.endReason IN (4, 5, 6)
            AND NOT EXISTS (SELECT 1 FROM my_listen c WHERE c.songId = l.songId AND c.continuesListenId = l.id)
    """

    /**
     * What the listener has just had, for the Tidy pass to keep out of Quick picks: heard at
     * engagement 0.5 or more (45% of a known length, or two minutes of an unknown one) in the last
     * day, or started at all in the given session. A play that failed (endReason 5) is neither: it
     * says nothing about the song, so the recommendations read it as if it had not happened.
     */
    const val JUST_PLAYED = """
        SELECT DISTINCT s.id AS id, s.title AS title,
        (SELECT a.name FROM song_artist_map m JOIN artist a ON a.id = m.artistId WHERE m.songId = s.id ORDER BY m.position LIMIT 1) AS artist
        FROM my_listen l JOIN song s ON s.id = l.songId
        WHERE l.endReason != 5
          AND ((l.startedAt >= :dayAgo AND l.playedMs >= 30000 AND ((l.durationMs > 0 AND l.playedMs * 20 >= l.durationMs * 9) OR (l.durationMs <= 0 AND l.playedMs >= 120000)))
            OR l.sessionId = :sessionId)
    """

    /**
     * Takes back the newest signal of :kind about :songId noted at :since or later: Undo of a song
     * taken out of the queue takes back the REMOVED_FROM_QUEUE noted for it. One row, the newest, so
     * a second removal of the same song that is not undone keeps its own. The active profile's, who
     * undid it.
     */
    const val DROP_LAST_SIGNAL = """
        DELETE FROM listen_signal WHERE id = (
            SELECT id FROM my_listen_signal WHERE songId = :songId AND kind = :kind AND at >= :since ORDER BY id DESC LIMIT 1
        )
    """

    // ---- 0.13.5's recorder: what the 0.14 engine will learn from, kept on the phone and read by nothing yet.

    /** A song's like as stored, for an unlike's row: whether it is liked, and its date as Converters stores it. */
    const val LIKE_OF = "SELECT liked, likedDate FROM song WHERE id = :songId"

    /**
     * Adds [ms] to the time on screen of the card in [slot] of build [buildId] (a build has one impression a slot). By
     * the build and the slot rather than the impression's id, so time measured before the insert that names it has run
     * still lands, on the same serial executor, after it. By the build, whoever's it is: it was on screen.
     */
    const val ADD_VISIBLE_MS = "UPDATE impression SET visibleMs = visibleMs + :ms WHERE buildId = :buildId AND slot = :slot AND :ms > 0"

    /**
     * The kinds of listen_signal that only the recorder writes, from 0.13.5 on: a card taken away, Play next, Add to
     * queue, an unlike. Its upkeep lets go of these and of nothing else of the log.
     */
    const val RECORDED_KINDS = "${SignalKind.CARD_DISMISSED}, ${SignalKind.PLAY_NEXT}, ${SignalKind.ADD_TO_QUEUE}, ${SignalKind.UNLIKE}"

    /**
     * How long the recorder keeps the rows of its own kinds: the newest 180 days (his word of 5 Dec 2026 on the plan's
     * "the newest 90 days, a few megabytes at most": "I think it should be 180 days instead"). What it adds to rows the
     * app always kept, a play's output, a card's time on screen, a playlist entry's date, lives as long as that row, as
     * the rest of the log does. And no card ever goes: How it's doing counts every card ever seen, and Rebuild, Forget
     * this session and Forget today replay every card the learning took in.
     */
    const val RECORDED_DAYS = 180

    /**
     * And at most this many of those rows, whatever their age, so a phone that puts whole playlists in the queue every
     * day (a row a song) stays at a few megabytes: about 74 bytes a row with its indices (RecorderSizeTest), some 3.7 MB
     * at the cap. One phone at the notes' rate writes about 2,000 in 180 days, some 150 KB.
     */
    const val RECORDED_CAP = 50_000

    /**
     * The recorder's rows noted before :before (the index on `at` finds them): the upkeep of the phone's storage, the
     * same days and cap for every profile's rows together.
     */
    const val TRIM_OLD_RECORDED = "DELETE FROM listen_signal WHERE kind IN ($RECORDED_KINDS) AND at < :before"

    /** The recorder's rows beyond the newest :cap of them, by id (ids only grow). With fewer, the inner select is empty. */
    const val TRIM_RECORDED_OVER_CAP = """
        DELETE FROM listen_signal
        WHERE kind IN ($RECORDED_KINDS)
          AND id <= (SELECT id FROM listen_signal WHERE kind IN ($RECORDED_KINDS) ORDER BY id DESC LIMIT 1 OFFSET :cap)
    """

    /** How many days a like stored at [likedDate] had stood at [nowStored], both as Converters stores them; -1 with no date. */
    fun daysLiked(likedDate: Long?, nowStored: Long): Float =
        if (likedDate == null) -1f else ((nowStored - likedDate).coerceAtLeast(0L) / 86_400_000.0).toFloat()
}
