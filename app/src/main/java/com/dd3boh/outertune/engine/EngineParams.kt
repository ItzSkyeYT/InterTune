/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

/**
 * Every tunable the engine has, with the value it ships with. Each one marked (T) in the spec is a
 * starting point rather than a measured optimum; they live here, in one place, so the developer
 * page can show and change them and the replay can try alternatives.
 */
data class EngineParams(
    // ---- What a listen is worth
    /** Below this a stop is not a positive: nobody has heard enough to have an opinion. */
    val minPositiveMs: Long = 30_000L,
    /** Engagement ramps from [rampFrom] to [rampTo] of the song's length. */
    val rampFrom: Double = 0.10,
    val rampTo: Double = 0.80,
    /** With no known length: how much of the played time past the floor counts, and the ceiling. */
    val unknownLengthFullAtMs: Long = 180_000L,
    val unknownLengthCap: Double = 0.7,
    /** A like during the listen or within this after it makes the listen a full positive. */
    val likeCountsWithinMs: Long = 10L * 60_000,
    /** A skip counts against the song only before this fraction; leaving in the fade-out is not a verdict. */
    val skipIgnoredFrom: Double = 0.90,
    /** How much a counted skip takes off engagement. */
    val skipWeight: Double = 0.5,

    // ---- Intent, by how the play started
    val intentSearch: Double = 1.0,
    val intentChosen: Double = 0.8,
    val intentRow: Double = 0.7,
    val intentInsideContainer: Double = 0.8,
    val intentRadioBase: Double = 0.6,
    val intentRadioDecay: Double = 0.85,
    val intentRadioFloor: Double = 0.2,

    // ---- Activation and its neighbours
    /** ACT-R's relistening decay. */
    val activationDecay: Double = 0.5,
    /**
     * The decay Familiar first ranks by (Lean.FAMILIAR): recent listens weigh more than in
     * [activationDecay]. 1.0 held the session's first song best across 467 Last.fm listeners, the
     * value chosen on 474 others (experiments/features/recs-bakeoff, 16 Oct 2026).
     */
    val familiarDecay: Double = 1.0,
    /**
     * Familiar first with the mix learned (a test, see MixShare): the row's new cards follow the
     * listener's own share of new songs, from [mixNewMin] to [mixNewMax] of the twenty, and every
     * other card is a familiar one. Off, Familiar first keeps its fixed [leanCards].
     */
    val mixLearned: Boolean = false,
    /** Familiar first orders its songs by FamiliarRanker's eighteen signals instead of [familiarDecay] alone (a test). */
    val familiarRanker: Boolean = false,
    /**
     * With the mix learned, every new card comes from one list: the new songs most related to all
     * the listener has heard well, each related list weighed by its song's [familiarDecay] score,
     * instead of the related, artist and explore lanes from a few sampled seeds (a test). Across
     * 467 Last.fm listeners such a list's songs were played within the week 4.0 times in 100, the
     * engine's new cards 2.4 (experiments/features/recs-crowd/new_sources.py, 16 Oct 2026).
     */
    val mixNewFromAll: Boolean = false,
    /**
     * Four, not two: across 467 Last.fm listeners a floor of four held the session's first song as
     * often as two (14.7 against 14.6 in 100) and offered half a card more of new songs, two more
     * to someone who mostly replays (experiments/features/recs-crowd/runs/mix-467x10, 16 Oct 2026).
     */
    val mixNewMin: Int = 4,
    val mixNewMax: Int = 10,
    /**
     * New cards added to or taken from the learned number by the Adventurousness slider under the
     * new Auto (MixShare.nudge), up to [MixShare.NUDGE] either way. Nudged, the row may hold from
     * one new card to [MixShare.NUDGED_MAX]; never none, or it could not learn that more are wanted.
     */
    val mixNudge: Int = 0,
    /** The share is read over this many of the latest listens heard well, those started from the engine's own rows left out. */
    val mixWindowListens: Int = 300,
    /**
     * Raise only, 0 = off: the share is also read over this many of the latest such listens, with no prior, and the
     * higher of the two is used, so a run of new songs right now brings more new cards and a quiet run never takes any
     * away (engine round 5, 12 Dec 2026: a short window with the prior took new cards from half the crowd).
     */
    val mixRaiseListens: Int = 0,
    /**
     * The 0.14 engine's step 4: in the lanes that hold new songs, a song never heard well gains this times the vote of
     * the songs heard well whose related lists name it, each by how recently it was heard (RecentReferrers in :recs).
     * NewAuto sets it (NEW_RECENT) for Auto under Unreleased.NEW_ENGINE; 0, as for every other row, leaves the row as it
     * was. TrialArm's recent<N> tries other weights.
     */
    val newRecent: Double = 0.0,
    /**
     * The 0.14 engine's step 7: the assembly counts an artist's new cards apart from its familiar ones (Again and
     * Rediscover) under the cap of cards an artist and the rule of one artist a column, so a familiar card never takes a
     * new card's place. NewAuto sets it for Auto under Unreleased.NEW_ENGINE; off, as for every other row, they share them.
     */
    val newApart: Boolean = false,
    /**
     * Track B of the 0.14 engine (STEP-LTR.md): the new Auto's order is a learned ranker's (LearnedOrder), given the
     * model its build is handed (EngineRow.build's learned); with no model, or off, as for every other row, EngineRow's
     * lanes order it. NewAuto sets it for Auto under Unreleased.NEW_ENGINE.
     */
    val learnedOrder: Boolean = false,
    /** Where the share starts on a new install, and how many listens that start counts as. */
    val mixPrior: Double = 0.25,
    val mixPriorListens: Double = 30.0,
    /** A song counts at most this many listens per session in its activation, so a loop is not a thousand votes. */
    val activationPerSession: Int = 3,
    /** A usable like is a pseudo-listen worth this at its instant. */
    val likePseudoListen: Double = 0.6,
    /** More than this many likes stamped inside one minute is an import, and those dates mean nothing. */
    val bulkLikeThreshold: Int = 20,

    // ---- Satiation
    val satiationWindowDays: Int = 90,
    /** Exposure at which satiation starts and the width of its ramp. */
    val satiationStart: Double = 10.0,
    val satiationRamp: Double = 20.0,
    /** Gap growth: listens considered, the minimum needed, and the octaves of growth that saturate. */
    val gapListens: Int = 20,
    val gapMinListens: Int = 3,
    val gapOctaves: Double = 3.0,

    // ---- Dormancy and novelty
    val dormantAfterDays: Int = 45,
    val likedQuietDays: Int = 60,
    val dormantFloorForLiked: Double = 0.3,
    /** Half-saturation of old activation for the dormancy feature. */
    val dormancyHalf: Double = 0.25,

    // ---- Impressions, co-occurrence, context, over-play
    val impressionWindowDays: Int = 14,
    val impressionScale: Double = 3.0,
    val coSessions: Int = 30,
    val coSaturation: Double = 5.0,
    val contextWindowDays: Int = 90,
    val contextMinListens: Int = 20,
    val contextPrior: Double = 4.0,
    val overplayShortDays: Int = 7,
    val overplayLongDays: Int = 90,
    /** Artist strength's half-saturation. */
    val artistHalf: Double = 2.0,

    // ---- The row
    val rowSize: Int = 20,
    val columns: Int = 4,
    /**
     * Explore share is [exploreBase] + [exploreSpan] times the dial in [0, 1]: one card of twenty at
     * 0, two at the default of 50 and three at 100. It used to reach seven, and in one real library the
     * explore cards were played about one time in fifty against one in four for again, so the top
     * of the slider was a third of the row nobody played.
     */
    val exploreBase: Double = 0.05,
    val exploreSpan: Double = 0.10,
    /** The rest of the row after explore, split between the four other lanes. */
    val relatedShare: Double = 0.40,
    val againShare: Double = 0.25,
    val artistShare: Double = 0.20,
    val rediscoverShare: Double = 0.15,
    /** Again: songs heard well inside this many days, but not inside [engineFreshHours]. */
    val againWindowDays: Int = 14,
    /**
     * The engine row's own freshness rule: nothing heard well this recently, nor anything from the
     * current session. One hour rather than four: on the maintainer's history the shorter rule
     * lifted the familiar row's hits by a fifth, and the current session is excluded either way.
     */
    val engineFreshHours: Int = 1,
    val maxPerArtist: Int = 2,
    /** Whether the Again lane may exceed the per-artist cap: a listener's favourites often share an artist. */
    val againIgnoresArtistCap: Boolean = false,
    val maxPerSeed: Int = 3,
    val temperature: Double = 1.0,
    /** A lane samples from this many times its quota, after its best picks. */
    val sampleBreadth: Int = 3,
    /** Below this many cards the visit falls through to the classic row, then YouTube's shelf. */
    val minCards: Int = 8,
    /** Artists considered for the artist lane, and how long a song must rest before that lane offers it again. */
    val artistLaneArtists: Int = 30,
    val artistLaneQuietDays: Int = 14,

    // ---- Seeds
    val seedsTotal: Int = 16,
    val seedsNow: Int = 4,
    val seedsToday: Int = 3,
    val seedsStrong: Int = 4,
    val seedsSearched: Int = 2,
    val seedsLikedRecent: Int = 2,
    val seedsLikedOld: Int = 1,
    val strongPool: Int = 30,
    val searchedDays: Int = 14,
    val searchedMinEngagement: Double = 0.8,
    val likedRecentPool: Int = 20,
    val likedOldAfterDays: Int = 60,
    /** A seed of a row shown in the last [seedDampHours] hours has its weight multiplied by [seedDamp] per such build. */
    val seedDampHours: Int = 3,
    val seedDamp: Double = 0.3,

    // ---- Just played
    val justPlayedHours: Int = 24,
    val justPlayedEngagement: Double = 0.5,
    val sessionGapMs: Long = 30L * 60_000,

    // ---- Quick picks leans toward (see Lean)
    /** The cards a lean gives its lane, the first column included; the other lanes share the rest as in the blend. */
    val leanCards: Int = 12,
    /** A song loved before: liked, or heard well this many times. */
    val leanLovedListens: Int = 3,
    /** An artist kept coming back to: heard well in this many sessions, on [leanReturnDays] local days, inside the context window. */
    val leanReturnSessions: Int = 3,
    val leanReturnDays: Int = 2,
    /**
     * Under Playing now, the row is built again when Home comes back into view after this many
     * listens heard well have started since the build, none of them from the row itself. 0 turns
     * it off, and the row then follows the session only at the usual rebuilds.
     */
    val leanSimilarRebuildListens: Int = 3,
    /** Playing now: seeds from the session under way, and the related cards one of them may refer. */
    val leanSimilarSeedsNow: Int = 10,
    val leanSimilarMaxPerSeed: Int = 5,
    /** The most cards one returning artist may hold in the Your artists lane. */
    val leanLeadArtistCapMax: Int = 4,
    /** The lead lane is cut to its best this many before assembly, which reads a lane whole on every pick. */
    val leanLaneTrim: Int = 400,
    /** Lead-lane cards kept after the pool's forty, for the tidy pass to put in place of a lead card it drops. */
    val leanSpares: Int = 8,
) {
    /** The Again lane's share of the row after explore, the other three lanes scaled to the rest. */
    fun withFamiliarity(share: Double): EngineParams {
        val again = share.coerceIn(0.0, 0.6)
        val others = relatedShare + artistShare + rediscoverShare
        val scale = (1 - again) / others
        return copy(againShare = again, relatedShare = relatedShare * scale, artistShare = artistShare * scale, rediscoverShare = rediscoverShare * scale)
    }

    companion object {
        val DEFAULT = EngineParams()
    }
}
