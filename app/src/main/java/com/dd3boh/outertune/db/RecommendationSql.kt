/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db

/**
 * The recommendation queries, kept as constants so the DAO and RecommendationSqlTest run the same
 * text. Both were inherited broken, and both failures were invisible in use because a
 * recommendation row that is subtly wrong still looks like a recommendation row.
 *
 * What was played, banned or rested is read through the active profile's views (my_event and the
 * others, ProfileSql): each profile's rows are made from its own. The aliases keep the tables'
 * names, so the text reads as it did.
 */
object RecommendationSql {
    /**
     * A counted play (an event) to learn from: not someone else's song in a listening room (together/WhoAdded), nor one
     * from a queue told "Don't learn from this" or from a session forgotten. Every row that is made from what was played
     * asks it (29 Nov 2026: only Quick picks did, so a room's songs came back in the others). A play from before listens
     * were kept has no listen and counts. Stats, History and the Recap do not ask: they are what was heard.
     */
    const val LEARNED_FROM = "NOT EXISTS (SELECT 1 FROM my_listen listen WHERE listen.sourceEventId = event.id AND listen.learn = 0)"


    /**
     * The songs the listener chose not to play, each with its title and first artist as the library has them, so that
     * its other uploads are known by them (DontPlay): Don't play this song (reason 5) and Don't play set over Not this
     * song (6, ExclusionsViewModel.REASON_DONT_PLAY_BANNED). Not this song alone (a ban, 1) keeps to Home's rows.
     */
    const val DONT_PLAY_SONGS = "SELECT x.targetId AS id, COALESCE(song.title, x.label) AS title, " +
            "(SELECT artist.name FROM song_artist_map JOIN artist ON artist.id = song_artist_map.artistId " +
            "WHERE song_artist_map.songId = x.targetId ORDER BY song_artist_map.position LIMIT 1) AS artist " +
            "FROM my_recommendation_exclusion x LEFT JOIN song ON song.id = x.targetId " +
            "WHERE x.kind = 1 AND x.reason IN (5, 6)"

    /** Lifting Don't play this song from a song: a plain one goes, a row of any other reason stays as it is. The active profile's. */
    const val LIFT_DONT_PLAY = "DELETE FROM recommendation_exclusion WHERE kind = 1 AND reason = 5 AND targetId = :songId AND profileId = ${ProfileSql.ACTIVE}"

    /**
     * And one set over Not this song is that ban again: the song may play anywhere, and stays out of the recommendation
     * rows as the listener had asked before. Don't play used to write over the ban, and lifting it lost it.
     */
    const val LIFT_DONT_PLAY_BANNED = "UPDATE recommendation_exclusion SET reason = 1 WHERE kind = 1 AND reason = 6 AND targetId = :songId AND profileId = ${ProfileSql.ACTIVE}"

    /**
     * Whether a song is kept from playing by Don't play this song or Dislike now, set over Not this song (6) or not (5):
     * what Dislike reads once YouTube Music has answered. With 5 alone, a Dislike over Not this song read as lifted.
     */
    const val IS_DONT_PLAY = "SELECT EXISTS(SELECT 1 FROM my_recommendation_exclusion WHERE kind = 1 AND reason IN (5, 6) AND targetId = :songId)"

    /**
     * Songs related to your seed songs, ranked by how many of the seeds point at each one.
     *
     * The inherited version grouped every related row in the whole history before filtering, then
     * filtered on songId, which in a GROUP BY without an aggregate is a bare column: SQLite fills it
     * from an arbitrary row in each group. So referredCount counted referrals from every song ever
     * played rather than from the seeds, and a candidate related to several seeds was kept or thrown
     * away depending on which of them SQLite happened to pick. Reproduced with the verbatim query:
     * the same data gave two different rows depending only on the order the edges were inserted,
     * once dropping a song related to a current seed and once ranking it first on a count of four
     * when only one seed pointed at it.
     *
     * Now it filters to the seeds first and counts distinct seeds, so the ranking means what the
     * name says. DISTINCT because related_song_map can hold the same pair twice, which a plain COUNT
     * would read as two seeds agreeing.
     *
     * A play whose listen is not to be learned from seeds nothing: someone else's song in a
     * listening room (his word of 23 Nov 2026, together/WhoAdded), a queue told "Don't learn from
     * this", a session forgotten. Still a play, counted and listed as ever.
     */
    const val QUICK_PICKS = """
        SELECT song.*
        FROM (SELECT relatedSongId, COUNT(DISTINCT songId) AS referredCount
              FROM related_song_map
              WHERE source = 0 AND songId IN (SELECT songId
                               FROM (SELECT songId
                                     FROM my_event event
                                     WHERE NOT EXISTS (SELECT 1 FROM my_listen listen WHERE listen.sourceEventId = event.id AND listen.learn = 0)
                                     ORDER BY id DESC
                                     LIMIT 5)
                               UNION
                               SELECT songId
                               FROM (SELECT songId
                                     FROM my_event event
                                     WHERE timestamp > :now - 86400000 * 7
                                         AND NOT EXISTS (SELECT 1 FROM my_listen listen WHERE listen.sourceEventId = event.id AND listen.learn = 0)
                                     GROUP BY songId
                                     ORDER BY SUM(playTime) DESC
                                     LIMIT 5)
                               UNION
                               SELECT id
                               FROM (SELECT id
                                     FROM song
                                     WHERE liked
                                     ORDER BY likedDate DESC
                                     LIMIT 10))
              GROUP BY relatedSongId) map
                 JOIN song ON song.id = map.relatedSongId
        ORDER BY referredCount DESC
        LIMIT 100
    """

    /**
     * Songs you played a lot more than thirty days ago and have mostly or entirely stopped playing.
     *
     * The inherited version inner joined the old plays against songs played in the last thirty
     * days, so a song had to have been played recently to appear at all. A favourite you had stopped
     * playing entirely, the one case the row exists for, could never show up; only songs you had
     * merely cut back on could. A LEFT JOIN alone is not the fix either: every song ever heard once
     * would then qualify, down to a forty second skip two months ago. Requiring three counted plays
     * before the window is what makes it a favourite, the same floor Flow uses for its rediscover
     * shelf. Ordered most loved first so the LIMIT keeps the strongest hundred rather than an
     * arbitrary hundred; the Home screen shuffles within them.
     */
    const val FORGOTTEN_FAVORITES = """
        SELECT song.*
        FROM (SELECT songId AS eid, SUM(playTime) AS oldPlayTime
              FROM my_event event
              WHERE timestamp < (:now - 86400000 * 30) AND $LEARNED_FROM
              GROUP BY songId
              HAVING COUNT(*) >= 3) AS old
                 LEFT JOIN (SELECT songId, SUM(playTime) AS newPlayTime
                            FROM my_event event
                            WHERE timestamp > (:now - 86400000 * 30) AND $LEARNED_FROM
                            GROUP BY songId) AS recent
                           ON recent.songId = old.eid
                 JOIN song ON song.id = old.eid
        WHERE 0.2 * old.oldPlayTime > COALESCE(recent.newPlayTime, 0)
        ORDER BY old.oldPlayTime DESC
        LIMIT 100
    """

    /** Keep listening's albums on Home, the most listened to first. */
    const val KEEP_LISTENING_ALBUMS = """
        SELECT album.*, count(song.dateDownload) downloadCount
        FROM album
            JOIN song ON album.id = song.albumId
            JOIN my_event event ON song.id = event.songId
        WHERE event.timestamp > :fromTimeStamp AND $LEARNED_FROM
        GROUP BY album.id
        ORDER BY SUM(event.playTime) DESC
        LIMIT :limit OFFSET :offset;
    """

    /**
     * Home's most played artists, for Keep listening and for the rows "Similar to" them. Their songs' plays by month
     * (playCount) do not say whose song each play was, so the counted ones not to learn from are taken off ([LEARNED_FROM]
     * says which those are, and the same months are looked at).
     */
    const val MOST_PLAYED_ARTISTS = """
        SELECT 
            artist.*,
            COUNT(song.id) AS songCount,
            SUM(CASE WHEN song.dateDownload IS NOT NULL THEN 1 ELSE 0 END) AS downloadCount
        FROM artist
            LEFT JOIN song_artist_map sam ON artist.id = sam.artistId
            LEFT JOIN song ON sam.songId = song.id
            LEFT JOIN (
                SELECT 
                    song AS songId, 
                    SUM(count) AS songTotalPlays
                FROM my_play_count
                WHERE year > :fromYear OR (year = :fromYear AND month >= :fromMonth)
                GROUP BY song
            ) AS pc ON sam.songId = pc.songId
            LEFT JOIN (
                SELECT songId, COUNT(*) AS notLearned
                FROM my_listen
                WHERE learn = 0 AND counted = 1
                    AND CAST(strftime('%Y%m', startedAt / 1000, 'unixepoch', 'localtime') AS INTEGER) >= :fromYear * 100 + :fromMonth
                GROUP BY songId
            ) AS notMine ON sam.songId = notMine.songId
        WHERE song.inLibrary IS NOT NULL
        GROUP BY artist.id
        ORDER BY SUM(MAX(COALESCE(pc.songTotalPlays, 0) - COALESCE(notMine.notLearned, 0), 0)) DESC
        LIMIT :limit
    """
}
