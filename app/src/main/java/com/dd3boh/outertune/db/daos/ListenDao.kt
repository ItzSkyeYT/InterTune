/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.db.daos

import com.dd3boh.outertune.db.entities.EngineWeight
import com.dd3boh.outertune.db.ListenSql
import com.dd3boh.outertune.constants.SignalKind
import com.dd3boh.outertune.db.RecommendationSql
import com.dd3boh.outertune.db.RelatedSql
import com.dd3boh.outertune.db.HistorySql
import com.dd3boh.outertune.db.ProfileSql
import com.dd3boh.outertune.db.entities.HistoryPiece
import com.dd3boh.outertune.db.entities.HistoryPlayWithSong
import com.dd3boh.outertune.db.StatsSql
import com.dd3boh.outertune.db.RecapSql
import com.dd3boh.outertune.recap.RecapAmount
import com.dd3boh.outertune.recap.RecapCredit
import com.dd3boh.outertune.recap.RecapListen
import com.dd3boh.outertune.engine.EngineSql
import com.dd3boh.outertune.stats.FoundFirstListen
import com.dd3boh.outertune.stats.StatsBounds
import com.dd3boh.outertune.stats.StatsListen
import com.dd3boh.outertune.stats.StatsSongArtist
import com.dd3boh.outertune.stats.StatsSongBefore
import com.dd3boh.outertune.stats.StatsTotals
import com.dd3boh.outertune.db.entities.RecommendationExclusion
import com.dd3boh.outertune.engine.EngineSeedsRow
import com.dd3boh.outertune.engine.EngineExclusionRow
import com.dd3boh.outertune.engine.EngineSeenRow
import com.dd3boh.outertune.engine.EngineEdgeRow
import com.dd3boh.outertune.engine.EngineSongRow
import com.dd3boh.outertune.engine.PlayedSong
import com.dd3boh.outertune.models.DontPlaySong
import com.dd3boh.outertune.engine.LegacyEventRow
import androidx.room.Transaction
import androidx.room.Dao
import androidx.room.Insert
import com.dd3boh.outertune.db.entities.SongVersionMap
import com.dd3boh.outertune.db.entities.ListenSignal
import androidx.room.OnConflictStrategy
import androidx.room.Update
import androidx.room.Query
import com.dd3boh.outertune.db.entities.Impression
import com.dd3boh.outertune.db.entities.Listen
import com.dd3boh.outertune.db.entities.RowBuild
import kotlinx.coroutines.flow.Flow

/** A person's listening, kept to the active profile (Unreleased.PROFILES): ProfilesDao says which profile a write names. */
@Dao
interface ListenDao : ProfilesDao {

    @Insert
    fun insert(listen: Listen): Long

    @Update
    fun update(listen: Listen)

    /**
     * Rows opened at play start that were never closed: the app died with them playing, or a close
     * is still queued behind other work. Newest first, so a caller that takes one gets the play in
     * progress rather than a row a failed close left behind. The active profile's, for its session
     * (Unreleased.PROFILES): another person's song still playing is not this one's session.
     */
    @Query("SELECT * FROM my_listen WHERE endReason = 6 ORDER BY startedAt DESC")
    fun openListens(): List<Listen>

    /** [openListens] of every profile: the rows a death left open, closed at the next start whoever they were. */
    @Query("SELECT * FROM listen WHERE endReason = 6 ORDER BY startedAt DESC")
    fun openListensOfEveryProfile(): List<Listen>

    /**
     * The open row [id], whoever's it is: the play it records closes it, even after a switch of profile, since the song
     * playing stays with whoever started it.
     */
    @Query("SELECT * FROM listen WHERE id = :id AND endReason = 6")
    fun openListenRow(id: Long): Listen?

    @Query("UPDATE listen SET playedMs = :playedMs, endPositionMs = :positionMs WHERE id = :id AND endReason = 6")
    fun checkpoint(id: Long, playedMs: Long, positionMs: Long)

    /** The latest stopped, failed or still-open play of this song, for linking a resume to it. */
    @Query(ListenSql.LAST_RESUMABLE)
    fun lastStoppedListen(songId: String): Listen?

    @Insert
    fun insertSignal(signal: ListenSignal)

    /** Takes back the newest signal of [kind] about [songId] noted at [since] or later (an Undo). */
    @Query(ListenSql.DROP_LAST_SIGNAL)
    fun dropLastSignal(songId: String, kind: Int, since: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertVersionMap(rows: List<SongVersionMap>)

    /** The active profile's open listen of [songId]: a signal of one person's is never tied to another's play. */
    @Query("SELECT id FROM my_listen WHERE songId = :songId AND endReason = 6 ORDER BY id DESC LIMIT 1")
    fun openListenId(songId: String): Long?

    /**
     * Something done about a song from the interface, tied to its open listen if it is playing right now: the active
     * profile's, who did it.
     */
    @Transaction
    fun noteSignal(songId: String, kind: Int, value: Float) {
        insertSignal(ListenSignal(listenId = openListenId(songId), songId = songId, kind = kind, value = value, at = System.currentTimeMillis(), profileId = activeProfileId()))
    }

    // ---- 0.13.5's recorder (ListenSql): kept on the phone for the 0.14 engine, read by nothing yet.

    @Query(ListenSql.LIKE_OF)
    fun likeOf(songId: String): LikeState?

    /**
     * An UNLIKE for [songId] at [at], if it is liked now, with how many days its like had stood at [nowStored] (the
     * clock as Converters stores a date). Called before the write that takes the like back: see ActivityLog.unlikeNow.
     * Not a transaction of its own: it runs inside the one that takes the like back, where a nested transaction that
     * failed would roll that one back too, and the unlike would be lost for a row of the log.
     */
    fun noteUnlike(songId: String, at: Long, nowStored: Long) {
        val like = likeOf(songId) ?: return
        if (!like.liked) return
        insertSignal(ListenSignal(listenId = openListenId(songId), songId = songId, kind = SignalKind.UNLIKE,
            value = ListenSql.daysLiked(like.likedDate, nowStored), at = at, profileId = activeProfileId()))
    }

    @Query(ListenSql.ADD_VISIBLE_MS)
    fun addVisibleMs(buildId: Long, slot: Int, ms: Long)

    @Query(ListenSql.TRIM_OLD_RECORDED)
    fun trimOldRecorded(before: Long): Int

    @Query(ListenSql.TRIM_RECORDED_OVER_CAP)
    fun trimRecordedOverCap(cap: Int): Int

    /**
     * The rows of the recorder's own kinds ([ListenSql.RECORDED_KINDS]) kept to the newest [ListenSql.RECORDED_DAYS]
     * days and at most [ListenSql.RECORDED_CAP] of them; nothing else of the log goes, and never a card
     * (ListenSql.RECORDED_DAYS says why): how many went. On the service's start, with the other upkeep of the log.
     */
    @Transaction
    fun trimRecorded(now: Long): Int =
        trimOldRecorded(now - ListenSql.RECORDED_DAYS * 86_400_000L) + trimRecordedOverCap(ListenSql.RECORDED_CAP)

    @Query("UPDATE impression SET tappedAt = :at WHERE id = :id")
    fun markImpressionTapped(id: Long, at: Long)

    @Query("SELECT id FROM my_impression WHERE tappedAt = :tappedAt ORDER BY id DESC LIMIT 1")
    fun impressionIdByTap(tappedAt: Long): Long?

    // ---- Backfill of the legacy play log, see engine/LegacyBackfill.kt. The same SQL runs in its JVM test. Every
    // profile's events, each listen made with its event's profile (Unreleased.PROFILES): an import into one profile is
    // backfilled whoever is listening when it runs.
    @Query("""SELECT e.id, e.songId, e.timestamp, e.playTime, s.duration, e.profileId FROM event e JOIN song s ON s.id = e.songId
        WHERE e.id > :afterId AND NOT EXISTS (SELECT 1 FROM listen l WHERE l.sourceEventId = e.id) ORDER BY e.id LIMIT :limit""")
    fun pendingLegacyEvents(afterId: Long, limit: Int): List<LegacyEventRow>

    @Query("SELECT * FROM listen WHERE sourceEventId IS NOT NULL ORDER BY sourceEventId DESC LIMIT 1")
    fun lastBackfilledListen(): Listen?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertLegacyListens(rows: List<Listen>)

    @Query("""UPDATE related_song_map SET fetchedAt = (SELECT MIN(l.startedAt) FROM listen l WHERE l.songId = related_song_map.songId)
        WHERE fetchedAt = 0 AND EXISTS (SELECT 1 FROM listen l WHERE l.songId = related_song_map.songId)""")
    fun dateLegacyRelatedEdges()

    @Query(RelatedSql.DROP_DUPLICATE_EDGES)
    fun dropDuplicateRelatedEdges()

    /** A live listen that also wrote a legacy event row, so the backfill never doubles it. */
    @Query("UPDATE listen SET sourceEventId = :eventId WHERE id = :id")
    fun setListenSource(id: Long, eventId: Long)

    /** What the listener has just had, failed plays aside; see [ListenSql.JUST_PLAYED]. */
    @Query(ListenSql.JUST_PLAYED)
    fun justPlayed(dayAgo: Long, sessionId: Long): List<PlayedSong>

    /** When a seed's YouTube related list was fetched (its oldest edge), null with no edges, 0 for a legacy list of unknown age. */
    @Query(RelatedSql.YOUTUBE_FETCHED_AT)
    fun relatedFetchedAt(songId: String): Long?

    /** When a seed's Last.fm similar tracks were fetched, null if never. */
    @Query(RelatedSql.LASTFM_FETCHED_AT)
    fun lastFmSimilarFetchedAt(songId: String): Long?

    @Query(RelatedSql.DELETE_YOUTUBE_RELATED)
    fun deleteRelated(songId: String)

    @Query(RelatedSql.DELETE_LASTFM_SIMILAR)
    fun deleteLastFmSimilar(songId: String)

    @Query(RelatedSql.INSERT_LASTFM_EDGE)
    fun insertLastFmEdge(songId: String, relatedSongId: String, fetchedAt: Long)

    @Query(RelatedSql.LASTFM_CATCH_UP)
    fun lastFmCatchUp(since: Long, limit: Int): List<PlayedSong>

    /** ListenBrainz's similar recordings, in Last.fm's place with Unreleased.LB_SIMILAR: see ListenBrainzSimilar. */
    @Query(RelatedSql.LISTENBRAINZ_FETCHED_AT)
    fun listenBrainzSimilarFetchedAt(songId: String): Long?

    @Query(RelatedSql.DELETE_LISTENBRAINZ_SIMILAR)
    fun deleteListenBrainzSimilar(songId: String)

    @Query(RelatedSql.INSERT_LISTENBRAINZ_EDGE)
    fun insertListenBrainzEdge(songId: String, relatedSongId: String, fetchedAt: Long)

    @Query(RelatedSql.LISTENBRAINZ_CATCH_UP)
    fun listenBrainzCatchUp(since: Long, limit: Int): List<PlayedSong>

    // ---- The engine's input, see engine/EngineLoader.kt. Plain rows, no entities.
    @Query(EngineSql.SONGS)
    fun engineSongs(): List<EngineSongRow>

    /** The input's songs written since [after], and those flagged now: a kept input's reads (EngineInputKeeper). */
    @Query(EngineSql.SONGS_AFTER)
    fun engineSongsAfter(after: Long): List<EngineSongRow>

    @Query(EngineSql.SONGS_FLAGGED)
    fun engineSongsFlagged(): List<EngineSongRow>

    @Query(EngineSql.SONG_MARK)
    fun engineSongMark(): Long

    @Query(EngineSql.SONGS_BY_IDS)
    fun engineSongsByIds(ids: List<String>): List<EngineSongRow>

    /** Every song the listener knows, for Discover's rule: see [EngineSql.KNOWN_SONGS] and HeardSet. */
    @Query(EngineSql.KNOWN_SONGS)
    fun knownSongs(): List<com.dd3boh.outertune.engine.KnownSong>

    /** The songs the adaptive queue reads, see [EngineSql.SONGS_HEARD_OR_LIKED]. */
    @Query(EngineSql.SONGS_HEARD_OR_LIKED)
    fun engineSongsHeardOrLiked(): List<EngineSongRow>

    @Query(EngineSql.LISTENS)
    fun engineListens(): List<com.dd3boh.outertune.engine.ListenRow>

    /** The adaptive queue's taste reads the log through these, a little at a time: see ListenLog. */
    @Query(EngineSql.LISTENS_IN_ORDER)
    fun engineListensInOrder(): List<com.dd3boh.outertune.engine.ListenRow>

    @Query(EngineSql.LISTENS_NEW_OR_OPEN)
    fun engineListensNewOrOpen(after: Long, open: Collection<Long>): List<com.dd3boh.outertune.engine.ListenRow>

    @Query(EngineSql.LISTEN_MARK)
    fun engineListenMark(upTo: Long, except: Collection<Long>): com.dd3boh.outertune.engine.ListenLog.Mark

    /** The listens started after [since], in the engine's shape, for Playing now's rebuild on return to Home. */
    @Query(EngineSql.LISTENS_SINCE)
    fun listensSince(since: Long): List<com.dd3boh.outertune.engine.ListenRow>

    /**
     * How many listens started after [since], failed plays left out: what Battery use on Balanced
     * counts before Home's engine rows are built again (BatteryUse.rowStands).
     */
    @Query("SELECT COUNT(*) FROM my_listen WHERE startedAt > :since AND endReason != 5")
    fun listenCountSince(since: Long): Int

    /** When the latest listen started, open ones included and failed plays left out; null with none. */
    @Query(EngineSql.LATEST_LISTEN_START)
    fun latestListenStart(): Long?

    /** The lean each of these builds followed and what its lead lane weighs, for grading their impressions. */
    @Query(EngineSql.BUILD_LEANS)
    fun buildLeans(ids: List<Long>): List<com.dd3boh.outertune.engine.BuildLean>

    // ---- The loop: grading what was shown, applying what was graded, keeping the weights.
    @Query("SELECT * FROM my_impression WHERE gradedAt IS NULL AND visibleAt IS NOT NULL ORDER BY id")
    fun pendingImpressions(): List<Impression>

    /** [listenId] is the play the grade came from, when there was one; null leaves the column as it is. */
    @Query("UPDATE impression SET outcome = :outcome, y = :y, u = :u, gradedAt = :at, listenId = COALESCE(:listenId, listenId) WHERE id = :id")
    fun markGraded(id: Long, outcome: Int, y: Float, u: Float, at: Long, listenId: Long?)

    /** A tapped card whose play failed and may yet be resumed: still pending, see Outcome.WAITING. */
    @Query(EngineSql.MARK_WAITING)
    fun markWaiting(id: Long)

    /** Graded examples the engine placed, not yet applied, oldest first. */
    @Query("SELECT * FROM my_impression WHERE gradedAt IS NOT NULL AND appliedAt IS NULL AND features IS NOT NULL AND u > 0 ORDER BY gradedAt, id")
    fun unappliedExamples(): List<Impression>

    /** Everything applied so far, in the order it was applied: a rebuild replays exactly this. */
    @Query(EngineSql.APPLIED_EXAMPLES)
    fun appliedExamples(): List<Impression>

    /** The cards among [appliedExamples], pool picks left out. */
    @Query(EngineSql.APPLIED_CARDS)
    fun appliedCardCount(): Int

    @Query("UPDATE impression SET appliedAt = :at WHERE id = :id")
    fun markApplied(id: Long, at: Long)

    @Query("UPDATE impression SET appliedAt = NULL WHERE appliedAt IS NOT NULL AND id IN (SELECT id FROM my_impression)")
    fun unapplyAll()

    @Query("SELECT * FROM my_engine_weight")
    fun engineWeights(): List<EngineWeight>

    @Query("SELECT * FROM my_engine_weight")
    fun engineWeightsFlow(): Flow<List<EngineWeight>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertEngineWeights(rows: List<EngineWeight>)

    @Query(EngineSql.GRADED_BY_TEAM)
    fun gradedByTeam(): Flow<List<TeamOutcome>>

    /** The engine's slotted, graded cards: prediction beside grade, for the Brier score and the reliability table. */
    @Query("SELECT p AS p, y AS y FROM my_impression WHERE team = 1 AND slot >= 0 AND gradedAt IS NOT NULL AND u > 0 AND p IS NOT NULL AND y IS NOT NULL")
    fun engineCalibration(): Flow<List<PredictionGrade>>

    /**
     * The engine's graded cards in two back to back windows, for whether How it's doing is going
     * up: those of rows built under [lean], a Lean code.
     */
    @Query(EngineSql.CARD_TREND)
    fun engineCardTrend(from: Long, mid: Long, to: Long, lean: Int): Flow<CardTrendRow>

    /** One source's edges, RelatedSongMap.SOURCE_YOUTUBE, SOURCE_LASTFM or SOURCE_LISTENBRAINZ. */
    @Query(RelatedSql.ENGINE_EDGES)
    fun engineEdges(source: Int): List<EngineEdgeRow>

    /** Both sources' edges merged, one per pair, for Both. */
    @Query(RelatedSql.ENGINE_EDGES_ALL)
    fun engineEdgesAll(): List<EngineEdgeRow>

    /** The same with ListenBrainz's in Last.fm's place (Unreleased.LB_SIMILAR). */
    @Query(RelatedSql.ENGINE_EDGES_ALL_LISTENBRAINZ)
    fun engineEdgesAllListenBrainz(): List<EngineEdgeRow>

    /** The newest edge's id, and the seeds with an edge written after one: a kept input's reads (EngineInputKeeper). */
    @Query(RelatedSql.EDGE_MARK)
    fun engineEdgeMark(): Long

    @Query(RelatedSql.SEEDS_AFTER)
    fun engineSeedsAfter(after: Long): List<String>

    /** [engineEdges], [engineEdgesAll] and [engineEdgesAllListenBrainz] for [seeds] alone. */
    @Query(RelatedSql.ENGINE_EDGES_OF)
    fun engineEdgesOf(source: Int, seeds: List<String>): List<EngineEdgeRow>

    @Query(RelatedSql.ENGINE_EDGES_ALL_OF)
    fun engineEdgesAllOf(seeds: List<String>): List<EngineEdgeRow>

    @Query(RelatedSql.ENGINE_EDGES_ALL_LISTENBRAINZ_OF)
    fun engineEdgesAllListenBrainzOf(seeds: List<String>): List<EngineEdgeRow>

    /** What the Last.fm share in Both is learned from, see SourceMix. */
    @Query(EngineSql.SOURCE_EVIDENCE)
    fun sourceEvidence(since: Long): List<com.dd3boh.outertune.engine.SourceEvidence>

    @Query("SELECT songId, versionId, fetchedAt FROM song_version_map")
    fun engineVersionLinks(): List<SongVersionMap>

    /** See [com.dd3boh.outertune.engine.EngineSql.SEEN]. */
    @Query(com.dd3boh.outertune.engine.EngineSql.SEEN)
    fun engineSeen(since: Long): List<EngineSeenRow>

    @Query("SELECT kind, targetId, label, reason FROM my_recommendation_exclusion WHERE expiresAt IS NULL OR expiresAt > :now")
    fun engineExclusions(now: Long): List<EngineExclusionRow>

    @Query("SELECT builtAt, seeds FROM my_row_build WHERE rowKey IN (1, 4) AND builtAt >= :since")
    fun engineRecentSeeds(since: Long): List<EngineSeedsRow>

    // ---- Exclusions: what the recommendation rows must never suggest.
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertExclusion(exclusion: RecommendationExclusion): Long

    @Query("SELECT * FROM my_recommendation_exclusion WHERE kind = :kind AND targetId = :targetId LIMIT 1")
    fun exclusion(kind: Int, targetId: String): RecommendationExclusion?

    /** [exclusion] of [profileId]'s, whoever is listening: what a play leaves behind is its own profile's (playProfile). */
    @Query("SELECT * FROM recommendation_exclusion WHERE profileId = :profileId AND kind = :kind AND targetId = :targetId LIMIT 1")
    fun exclusionOf(kind: Int, targetId: String, profileId: Long): RecommendationExclusion?

    /** The songs kept out because YouTube no longer serves them (reason 4), while that is in force. See GoneSongs. */
    @Query("SELECT targetId FROM my_recommendation_exclusion WHERE kind = 1 AND reason = 4 AND (expiresAt IS NULL OR expiresAt > :now)")
    fun goneSongIds(now: Long): List<String>

    /** Takes [ids] back off that list, and only off that one: a ban or a rest on the same song stays. */
    @Query("DELETE FROM recommendation_exclusion WHERE kind = 1 AND reason = 4 AND targetId IN (:ids) AND profileId = ${ProfileSql.ACTIVE}")
    fun deleteGone(ids: List<String>)

    @Query("DELETE FROM recommendation_exclusion WHERE id = :id")
    fun deleteExclusion(id: Long)

    /**
     * The songs the listener chose not to play (ExclusionsViewModel.isDontPlay), each with its title
     * and first artist as the library has them, so that its other uploads are known by them
     * (DontPlay). Followed by App while Unreleased.ARTIST_BLOCK is on.
     */
    @Query(RecommendationSql.DONT_PLAY_SONGS)
    fun dontPlaySongs(): Flow<List<DontPlaySong>>

    /**
     * Lifts Don't play this song from [songId], from its menu: set over Not this song, that ban is
     * back; otherwise it goes. A row of another reason is left as it is.
     */
    @Transaction
    fun liftDontPlay(songId: String) {
        deleteDontPlay(songId)
        banAgain(songId)
    }

    @Query(RecommendationSql.LIFT_DONT_PLAY)
    fun deleteDontPlay(songId: String)

    @Query(RecommendationSql.LIFT_DONT_PLAY_BANNED)
    fun banAgain(songId: String)

    /** Whether [songId] is kept from playing by Don't play this song (or Dislike) now, set over a ban or not, read at once. */
    @Query(RecommendationSql.IS_DONT_PLAY)
    fun isDontPlay(songId: String): Boolean

    @Query("SELECT * FROM my_recommendation_exclusion ORDER BY createdAt DESC")
    fun exclusions(): Flow<List<RecommendationExclusion>>

    @Query("SELECT COUNT(*) FROM my_recommendation_exclusion WHERE expiresAt IS NULL OR expiresAt > :now")
    fun activeExclusionCount(now: Long): Flow<Int>

    /** An exclusion in force, with its target's version group left to the caller. */
    @Query("SELECT kind, targetId, label, reason FROM my_recommendation_exclusion WHERE expiresAt IS NULL OR expiresAt > :now")
    fun activeExclusions(now: Long): Flow<List<EngineExclusionRow>>

    // ---- Forget this listening: a session or a day stops teaching, and what it taught is skipped.
    /** How many listens it marked: only those that still taught, so a second tap gets 0. */
    @Query(EngineSql.FORGET_SESSION)
    fun forgetSession(sessionId: Long): Int

    /** How many listens it marked: only those that still taught, so a second tap gets 0. */
    @Query(EngineSql.FORGET_BETWEEN)
    fun forgetBetween(from: Long, to: Long): Int

    /** How many listens [forgetSession] would mark now. */
    @Query(EngineSql.FORGETTABLE_IN_SESSION)
    fun forgettableInSession(sessionId: Long): Int

    /** How many listens [forgetBetween] would mark now. */
    @Query(EngineSql.FORGETTABLE_BETWEEN)
    fun forgettableBetween(from: Long, to: Long): Int

    /** When a session began: its first listen's start. */
    @Query("SELECT MIN(startedAt) FROM my_listen WHERE sessionId = :sessionId")
    fun sessionStart(sessionId: Long): Long?

    // Also by the play a grade recorded: a tap whose link was lost is graded by its song's play just
    // after it (Grading), and only the impression knows which play that was. The active profile's
    // listens: the forgetting is theirs, and so are the cards their plays graded.
    @Query("UPDATE impression SET u = 0, outcome = 6 WHERE id IN (SELECT impressionId FROM my_listen WHERE learn = 0 AND impressionId IS NOT NULL) OR listenId IN (SELECT id FROM my_listen WHERE learn = 0)")
    fun dropForgottenExamples()

    /** [songId]'s counted plays of [profileId]'s, whoever is listening: what a play leaves behind is its own profile's. */
    @Query("SELECT COUNT(*) FROM event WHERE profileId = :profileId AND songId = :songId")
    fun playCountOf(songId: String, profileId: Long): Int

    // ---- History, see db/HistorySql.kt and history/HistoryRemoval.kt.
    @Transaction
    @Query(HistorySql.PLAYS)
    fun historyPlays(): Flow<List<HistoryPlayWithSong>>

    @Query(HistorySql.CHAIN)
    fun historyChain(head: Long): List<HistoryPiece>

    @Query(HistorySql.MARK_REMOVED)
    fun markRemovedFromHistory(listenId: Long, songId: String, at: Long)

    @Query(HistorySql.DELETE_EVENT)
    fun deleteEvent(id: Long)

    @Query("SELECT liked FROM song WHERE id = :id")
    fun isLiked(id: String): Boolean?

    @Query(HistorySql.SIGNAL_COUNT)
    fun signalCount(): Flow<Int>

    @Insert
    fun insert(build: RowBuild): Long

    @Insert
    fun insertImpressions(impressions: List<Impression>): List<Long>

    /** The latest closed listen, for the session rule; an open row has no end yet. */
    @Query("SELECT * FROM my_listen WHERE endReason != 6 ORDER BY endedAt DESC LIMIT 1")
    fun lastListen(): Listen?

    /** Pulls a queue out of what the engine learns from, after the fact: the active profile's plays of it. */
    @Query("UPDATE listen SET learn = :learn WHERE queueId = :queueId AND profileId = ${ProfileSql.ACTIVE}")
    fun setQueueLearns(queueId: Long, learn: Boolean)

    @Query("SELECT COUNT(*) FROM my_listen")
    fun listenCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM my_listen WHERE counted")
    fun countedListenCount(): Flow<Int>

    @Query("SELECT COUNT(DISTINCT sessionId) FROM my_listen")
    fun sessionCount(): Flow<Int>

    @Query(EngineSql.LISTENS_BY_END)
    fun listensByEnd(): Flow<List<EndCount>>

    @Query(EngineSql.STARTS_BY_ORIGIN)
    fun startsByOrigin(): Flow<List<CodeCount>>

    @Query(EngineSql.CARDS_SEEN)
    fun cardsSeen(): Flow<List<CardsSeenRow>>

    @Query("SELECT * FROM my_listen ORDER BY endedAt DESC LIMIT :limit")
    fun recentListens(limit: Int): Flow<List<Listen>>

    @Query("""
        SELECT listen.id, song.title, listen.endReason, listen.origin, listen.originSlot, listen.ratio,
               listen.playedMs, listen.endedAt, listen.counted, listen.autoplayDepth, listen.learn
        FROM my_listen listen JOIN song ON song.id = listen.songId
        ORDER BY CASE WHEN listen.endedAt = 0 THEN 1 ELSE 0 END DESC, listen.endedAt DESC LIMIT :limit
    """)
    /** The newest listens, the one still going (endedAt 0) first: it came last, as the oldest of all (26 Nov 2026). */
    fun recentListenRows(limit: Int): Flow<List<ListenRow>>

    @Query("SELECT duration FROM song WHERE id = :id")
    fun songDurationSec(id: String): Int?

    @Query("UPDATE song SET duration = :duration WHERE id = :id")
    fun setSongDuration(id: String, duration: Int)

    @Query("SELECT EXISTS(SELECT 1 FROM song WHERE id = :id)")
    fun songExists(id: String): Boolean

    @Query("SELECT * FROM my_row_build WHERE rowKey = :rowKey ORDER BY builtAt DESC LIMIT 1")
    fun lastBuild(rowKey: Int): RowBuild?

    /** A row's last [n] builds, newest first: the build a row shown again was first shown in is among them (RowAge). */
    @Query("SELECT * FROM my_row_build WHERE rowKey = :rowKey ORDER BY builtAt DESC LIMIT :n")
    fun lastBuilds(rowKey: Int, n: Int): List<RowBuild>

    /** Builds whose day is over and not yet scored, oldest first. */
    /**
     * Builds old enough to judge. Any row that recorded what it showed qualifies, not only the
     * engine's: cards is null for the library and YouTube rows, and requiring it meant those two
     * were written down and never scored.
     */
    @Query("SELECT * FROM my_row_build WHERE gradedAt IS NULL AND (cards IS NOT NULL OR shownIds != '') AND builtAt < :before ORDER BY builtAt")
    fun buildsToScore(before: Long): List<RowBuild>

    @Query("SELECT MIN(builtAt) FROM my_row_build WHERE rowKey = :rowKey AND builtAt > :after")
    fun nextBuildAt(rowKey: Int, after: Long): Long?

    @Query("UPDATE row_build SET plays = :plays, hits = :hits, gradedAt = :at WHERE id = :id")
    fun scoreBuild(id: Long, plays: Int, hits: Int, at: Long)

    @Query("SELECT rowKey AS rowKey, COUNT(*) AS builds, SUM(plays) AS plays, SUM(hits) AS hits FROM my_row_build WHERE gradedAt IS NOT NULL GROUP BY rowKey")
    fun buildScores(): Flow<List<BuildScore>>

    @Query("SELECT COUNT(*) FROM my_impression WHERE buildId = :buildId AND slot < 0")
    fun poolPicksOf(buildId: Long): Int

    // ---- The Stats page's insights, see stats/ListeningInsights.kt. Plain reads, once for each
    // period picked, never observed: a Flow here would work it all out again on every write.
    @Query(StatsSql.LISTENS)
    fun statsListens(from: Long): List<StatsListen>

    @Query(StatsSql.SONG_ARTISTS)
    fun statsSongArtists(): List<StatsSongArtist>

    @Query(StatsSql.SONGS_BEFORE)
    fun statsSongsBefore(before: Long): List<StatsSongBefore>

    @Query(StatsSql.TOTALS)
    fun statsTotals(from: Long, to: Long): StatsTotals

    @Query(StatsSql.BOUNDS)
    fun statsBounds(): StatsBounds

    // ---- The InterTune Recap, see recap/Recaps.kt. Plain reads, once when it is worked out, with
    // the Stats page's reads above for what was heard before the year and where the log begins.
    @Query(RecapSql.LISTENS)
    fun recapListens(from: Long): List<RecapListen>

    @Query(RecapSql.CREDITS)
    fun recapCredits(from: Long): List<RecapCredit>

    @Query(RecapSql.LIKED)
    fun recapLiked(from: Long): List<String>

    @Query(RecapSql.AMOUNT)
    fun recapAmount(from: Long, to: Long): RecapAmount

    @Query(StatsSql.FOUND_FIRST_LISTENS)
    fun statsFoundFirstListens(): List<FoundFirstListen>

    data class CodeCount(val code: Int, val n: Int)

    /** How many listens ended one way; [early] when one that reached its end was mostly not heard. */
    data class EndCount(val code: Int, val early: Boolean, val n: Int)

    /** One listen with its title, for the report; nothing else needs the join. */
    data class ListenRow(
        val id: Long, val title: String, val endReason: Int, val origin: Int, val originSlot: Int,
        val ratio: Float, val playedMs: Long, val endedAt: Long, val counted: Boolean, val autoplayDepth: Int,
        /** False once forgotten, or when its queue was set not to teach: it no longer teaches. */
        val learn: Boolean = true,
    )
}

data class TeamOutcome(val team: Int, val outcome: Int, val n: Int, val wins: Int)
data class PredictionGrade(val p: Float, val y: Float)
data class BuildScore(val rowKey: Int, val builds: Int, val plays: Int, val hits: Int)
/** One source's cards that were on screen, see EngineSql.CARDS_SEEN. */
data class CardsSeenRow(val team: Int, val judged: Int, val waiting: Int, val leftOut: Int, val tapped: Int)
/**
 * Two fortnights of the engine's cards under one Quick picks choice, see EngineSql.CARD_TREND.
 * [recentAny] and [earlierAny] are each fortnight's cards under any choice.
 */
data class CardTrendRow(
    val recentSeen: Int,
    val recentPlayed: Int,
    val earlierSeen: Int,
    val earlierPlayed: Int,
    val recentAny: Int = recentSeen,
    val earlierAny: Int = earlierSeen,
)

/** A song's like as stored ([ListenSql.LIKE_OF]): whether it is liked, and its date as Converters stores it. */
data class LikeState(val liked: Boolean, val likedDate: Long?)
