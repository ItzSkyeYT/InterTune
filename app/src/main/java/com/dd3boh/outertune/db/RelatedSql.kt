/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db

/**
 * Every query over related_song_map that has to know which source an edge came from, kept as
 * constants so the DAOs and RelatedSqlTest run the same text, the way RecommendationSql is.
 *
 * The table has carried a source column since the listen log arrived, 0 for YouTube's related
 * shelf and 1 for Last.fm's similar tracks, but until the listener could choose Last.fm nothing
 * wrote a 1, so none of these filtered on it. Once both kinds live in one table, a query that
 * ignores the column quietly answers for both. The YouTube bookkeeping is the dangerous half: a
 * song with only Last.fm edges would read as "YouTube's list already fetched" and never get one,
 * a YouTube refresh would delete Last.fm's edges along with its own, and the duplicate sweep would
 * drop exactly the edges both sources agree on. So each query here says which source it means.
 *
 * Quick picks, the classic row, already reads source 0 only (RecommendationSql.QUICK_PICKS), and
 * keeps doing so: the choice between the two applies to the engine's row, which is where it was
 * measured.
 *
 * Both, the third choice, merges the two lists ([ENGINE_EDGES_ALL]). A pair both sources list is
 * one edge carrying both bits, so it counts once as a referrer and x_seed does not double for the
 * songs the two agree on.
 */
object RelatedSql {

    /** Whether YouTube's related list for this song has been written. */
    const val HAS_YOUTUBE_RELATED =
        "SELECT COUNT(1) FROM related_song_map WHERE songId = :songId AND source = 0 LIMIT 1"

    /**
     * YouTube's related list for one song, each song once, in the order it was written, which is
     * YouTube's. What a radio YouTube answered with nothing but that song is filled from
     * (QueueStart). The older relatedSongs groups the whole table before it picks the song, so a
     * song that other seeds list too can go missing from it, and it keeps no order.
     */
    const val YOUTUBE_RELATED_SONGS = """
        SELECT song.* FROM song
        JOIN (SELECT relatedSongId, MIN(id) AS firstEdge FROM related_song_map
              WHERE songId = :songId AND source = 0 GROUP BY relatedSongId) edge
          ON song.id = edge.relatedSongId
        ORDER BY edge.firstEdge
    """

    /** When YouTube's list was fetched (its oldest edge), null with none, 0 for a legacy list. */
    const val YOUTUBE_FETCHED_AT =
        "SELECT MIN(fetchedAt) FROM related_song_map WHERE songId = :songId AND source = 0"

    /** The same for Last.fm's similar tracks. */
    const val LASTFM_FETCHED_AT =
        "SELECT MIN(fetchedAt) FROM related_song_map WHERE songId = :songId AND source = 1"

    /** And a Last.fm refresh replaces Last.fm's and leaves YouTube's alone. */
    const val DELETE_LASTFM_SIMILAR =
        "DELETE FROM related_song_map WHERE songId = :songId AND source = 1"

    /**
     * One Last.fm edge, written only when both songs exist. Both ends are foreign keys, and an
     * insert that failed on one inside the transaction would not just lose that row: the failed
     * inner transaction marks the whole one failed, and the delete and every other insert roll
     * back with it. Checking first means nothing ever fails.
     */
    const val INSERT_LASTFM_EDGE = """
        INSERT INTO related_song_map(songId, relatedSongId, fetchedAt, source)
        SELECT :songId, :relatedSongId, :fetchedAt, 1
        WHERE EXISTS (SELECT 1 FROM song WHERE id = :songId)
          AND EXISTS (SELECT 1 FROM song WHERE id = :relatedSongId)
    """

    /** A YouTube refresh replaces YouTube's list and leaves Last.fm's alone. */
    const val DELETE_YOUTUBE_RELATED =
        "DELETE FROM related_song_map WHERE songId = :songId AND source = 0"

    /**
     * One edge per pair per source. Grouping by the pair alone would keep whichever source was
     * written first and delete the other, and the pairs both sources share are the ones they agree
     * on, which is the last thing to throw away.
     */
    const val DROP_DUPLICATE_EDGES = """
        DELETE FROM related_song_map WHERE id NOT IN
            (SELECT MIN(id) FROM related_song_map GROUP BY songId, relatedSongId, source)
    """

    /**
     * Songs a row is likely to be built around that have no Last.fm list yet: anything given half
     * a minute or more in the window, latest first, then liked songs, newest like first. What the
     * catch-up asks Last.fm about when it is switched on.
     */
    const val LASTFM_CATCH_UP = """
        SELECT s.id AS id, s.title AS title,
            (SELECT a.name FROM song_artist_map m JOIN artist a ON a.id = m.artistId
             WHERE m.songId = s.id ORDER BY m.position LIMIT 1) AS artist
        FROM song s
        LEFT JOIN (SELECT songId, MAX(startedAt) AS heardAt FROM my_listen
                   WHERE startedAt >= :since AND playedMs >= 30000 GROUP BY songId) h ON h.songId = s.id
        WHERE (h.songId IS NOT NULL OR s.liked)
          AND NOT EXISTS (SELECT 1 FROM related_song_map r WHERE r.songId = s.id AND r.source = 1)
        ORDER BY h.heardAt IS NULL, h.heardAt DESC, s.likedDate DESC
        LIMIT :limit
    """

    /**
     * ListenBrainz's similar recordings, source 2, in Last.fm's place with Unreleased.LB_SIMILAR
     * (ListenBrainzSimilar). Its own source, so Last.fm's lists kept from before are neither read
     * as ListenBrainz's nor replaced by them, and without the flag nothing here is asked. These
     * four are the four above for Last.fm, word for word but the source.
     */
    const val LISTENBRAINZ_FETCHED_AT =
        "SELECT MIN(fetchedAt) FROM related_song_map WHERE songId = :songId AND source = 2"

    const val DELETE_LISTENBRAINZ_SIMILAR =
        "DELETE FROM related_song_map WHERE songId = :songId AND source = 2"

    /** One ListenBrainz edge, written only when both songs exist, for the reason [INSERT_LASTFM_EDGE] gives. */
    const val INSERT_LISTENBRAINZ_EDGE = """
        INSERT INTO related_song_map(songId, relatedSongId, fetchedAt, source)
        SELECT :songId, :relatedSongId, :fetchedAt, 2
        WHERE EXISTS (SELECT 1 FROM song WHERE id = :songId)
          AND EXISTS (SELECT 1 FROM song WHERE id = :relatedSongId)
    """

    /** The songs [LASTFM_CATCH_UP] reads, those with no ListenBrainz list yet. */
    const val LISTENBRAINZ_CATCH_UP = """
        SELECT s.id AS id, s.title AS title,
            (SELECT a.name FROM song_artist_map m JOIN artist a ON a.id = m.artistId
             WHERE m.songId = s.id ORDER BY m.position LIMIT 1) AS artist
        FROM song s
        LEFT JOIN (SELECT songId, MAX(startedAt) AS heardAt FROM my_listen
                   WHERE startedAt >= :since AND playedMs >= 30000 GROUP BY songId) h ON h.songId = s.id
        WHERE (h.songId IS NOT NULL OR s.liked)
          AND NOT EXISTS (SELECT 1 FROM related_song_map r WHERE r.songId = s.id AND r.source = 2)
        ORDER BY h.heardAt IS NULL, h.heardAt DESC, s.likedDate DESC
        LIMIT :limit
    """

    /**
     * The engine's graph: the chosen source's edges, and YouTube's for any seed the chosen source
     * has none for. With YouTube chosen that is simply YouTube's.
     *
     * Replayed over the 11 Sep history, five draws each: Last.fm alone found 59 new songs the
     * listener went on to play against YouTube's 45, but fewer of the songs they came back to (175
     * against 190). Falling back to YouTube for the seeds Last.fm does not know, which is most of
     * them, kept the 59 and raised the returns to 194, the best hit rate of the three. Mixing both
     * sources for every seed, measured earlier, found the fewest new songs of all. The fallback
     * also means switching to Last.fm changes nothing for the worse on the day: a seed has YouTube's
     * list until it has one of its own.
     *
     * The chosen source is Last.fm's (1) or, in its place, ListenBrainz's (2, Unreleased.LB_SIMILAR):
     * Last.fm's edge carries bit 2, ListenBrainz's its own bit 8 (Provenance.LISTENBRAINZ, the 0.14
     * engine's Origin.LISTENBRAINZ_SIMILAR), so the impression log tells the two apart, and YouTube's
     * bit 1.
     */
    const val ENGINE_EDGES = """
        SELECT songId, relatedSongId, CASE r.source WHEN 0 THEN 1 WHEN 1 THEN 2 WHEN 2 THEN 8 ELSE 0 END AS sources FROM related_song_map r
        WHERE r.source = :source
           OR (r.source = 0 AND NOT EXISTS
                (SELECT 1 FROM related_song_map c WHERE c.songId = r.songId AND c.source = :source))
    """

    /**
     * Both lists merged for Both: one row per pair, with bit 1 when YouTube lists it and bit 2
     * when Last.fm does. Grouping also folds a pair listed twice by one source into one edge.
     */
    const val ENGINE_EDGES_ALL = """
        SELECT songId, relatedSongId,
            MAX(CASE source WHEN 0 THEN 1 ELSE 0 END) + MAX(CASE source WHEN 1 THEN 2 ELSE 0 END) AS sources
        FROM related_song_map WHERE source IN (0, 1) GROUP BY songId, relatedSongId
    """

    /**
     * Both with ListenBrainz in Last.fm's place (Unreleased.LB_SIMILAR): YouTube's and ListenBrainz's
     * lists merged the same way, bit 8 for ListenBrainz's (Provenance.LISTENBRAINZ), and Last.fm's kept
     * from before left out.
     */
    const val ENGINE_EDGES_ALL_LISTENBRAINZ = """
        SELECT songId, relatedSongId,
            MAX(CASE source WHEN 0 THEN 1 ELSE 0 END) + MAX(CASE source WHEN 2 THEN 8 ELSE 0 END) AS sources
        FROM related_song_map WHERE source IN (0, 2) GROUP BY songId, relatedSongId
    """

    /** The newest edge's id, 0 with none: where [SEEDS_AFTER] goes on from (the id only grows: AUTOINCREMENT). */
    const val EDGE_MARK = "SELECT COALESCE(MAX(id), 0) FROM related_song_map"

    /** The seeds with an edge written after the edge mark was [after]: a list fetched or replaced since. */
    const val SEEDS_AFTER = "SELECT DISTINCT songId FROM related_song_map WHERE id > :after"

    /**
     * [ENGINE_EDGES], [ENGINE_EDGES_ALL] and [ENGINE_EDGES_ALL_LISTENBRAINZ] for [seeds] alone, each seed's edges in the
     * same order: what a kept input (EngineInputKeeper) reads again for the seeds whose lists changed, instead of every
     * edge. EngineEdgesOfSqlTest holds each to its whole query cut down to the same seeds.
     */
    const val ENGINE_EDGES_OF = """
        SELECT songId, relatedSongId, CASE r.source WHEN 0 THEN 1 WHEN 1 THEN 2 WHEN 2 THEN 8 ELSE 0 END AS sources FROM related_song_map r
        WHERE r.songId IN (:seeds) AND (r.source = :source
           OR (r.source = 0 AND NOT EXISTS
                (SELECT 1 FROM related_song_map c WHERE c.songId = r.songId AND c.source = :source)))
    """

    const val ENGINE_EDGES_ALL_OF = """
        SELECT songId, relatedSongId,
            MAX(CASE source WHEN 0 THEN 1 ELSE 0 END) + MAX(CASE source WHEN 1 THEN 2 ELSE 0 END) AS sources
        FROM related_song_map WHERE songId IN (:seeds) AND source IN (0, 1) GROUP BY songId, relatedSongId
    """

    const val ENGINE_EDGES_ALL_LISTENBRAINZ_OF = """
        SELECT songId, relatedSongId,
            MAX(CASE source WHEN 0 THEN 1 ELSE 0 END) + MAX(CASE source WHEN 2 THEN 8 ELSE 0 END) AS sources
        FROM related_song_map WHERE songId IN (:seeds) AND source IN (0, 2) GROUP BY songId, relatedSongId
    """
}
