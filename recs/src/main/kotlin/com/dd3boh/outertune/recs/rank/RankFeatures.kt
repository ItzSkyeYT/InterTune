/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recs.rank

import com.dd3boh.outertune.recs.CandidatePool
import com.dd3boh.outertune.recs.Origin
import com.dd3boh.outertune.recs.Pooled
import com.dd3boh.outertune.recs.RecentReferrers
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.ln1p
import kotlin.math.min
import kotlin.math.pow

/** A listen heard well and meant to teach (not a listening room's, not one marked not to learn from), as the ranker reads it. */
class Played(val songId: String, val startedAt: Long, val endedAt: Long, val sessionId: Long, val tzOffsetMin: Int = 0)

/**
 * What the learned ranker reads at one row build, all of it on the phone: the time, the listens heard well (oldest first),
 * each song's artist, and the candidate pool with every place its sources gave each song.
 */
class RankInput(
    val now: Long,
    val tzOffsetMin: Int,
    val played: List<Played>,
    val artistOf: (String) -> String?,
    val pool: CandidatePool,
)

/**
 * The learned ranker's features (track B of the 0.14 engine, STEP-LTR.md): for a song of the pool, what the listening, its
 * artist, the related lists and the moment say of it, every one a number the phone works out from what it holds, and the
 * crowd too, so the ranker can be trained on the crowd. Nothing the crowd lacks is here (likes, the library, skips, how a
 * play started): the crowd could not teach a model what they mean.
 *
 * The groups, by the first letters of [NAMES]:
 * - c_ the build's own moment, the same for every candidate: hours since the last listen, the last session's length, how
 *   much the listener has heard, how many sessions, how much of it was new to them lately.
 * - s_ the song's own listening (a song never heard: 0, or -1 where 0 would mean something): how many plays and sessions,
 *   ACT-R activation (decay 0.5) and the steeper Familiar first one (decay 1), decayed counts at four half-lives, hours
 *   since and days since first, songs heard since, its rank by activation, how often it opened a session (and how lately,
 *   and its share), the last session (in it, how often, how far from its end), what usually comes after the last song and
 *   the last session (inside a session and at the next one's start, FamiliarRanker's three), what opened the session after
 *   one opened like the last, how it sits with this hour and kind of day, its plays this week and today.
 * - a_ its artist: plays, sessions, activation, hours and songs since, distinct songs heard, sessions opened, plays in the
 *   last session, the song's share of the artist, the artist's rank, how widely the listener roams in it, its songs in the
 *   pool, days since the artist was first heard.
 * - r_ the related lists of the songs heard that name it: how many, step 4's vote (RecentReferrers), songs and minutes since
 *   the latest, their activation, its best place and its place in the latest list, a vote by place, whether the last song
 *   or the last session names it, those songs' plays and session openings, how many sources' lists, how many of the ten
 *   songs heard last name it.
 * - o_ which sources offered it; k_new whether it is new to the listener (the caller's rule: its version never heard well).
 *
 * Every value is rounded to a float's precision, the precision the trainer stores, so the phone scores exactly the numbers
 * the model was trained on. Built once a row; [of] is then a few lookups and a walk over the song's places in the pool.
 */
class RankFeatures(private val input: RankInput) {
    private class Song {
        var plays = 0; var sessions = 0; var act05 = 0.0; var act10 = 0.0; val dec = DoubleArray(4)
        var first = Long.MAX_VALUE; var last = Long.MIN_VALUE; var opens = 0; var opensDec = 0.0; var lastOpen = -1
        var hourFit = 0.0; var dayFit = 0.0; var hourAct = 0.0; var plays7 = 0; var plays1 = 0; var lastSession = -1
    }

    private class Artist {
        var plays = 0; var sessions = 0; var act05 = 0.0; var first = Long.MAX_VALUE; var last = Long.MIN_VALUE; var since = -1; var opens = 0
        val songs = HashSet<String>(); var inLast = 0; var lastSession = -1; var rank = -1; var inPool = 0
    }

    private val now = input.now
    private val songs = HashMap<String, Song>()
    private val artists = HashMap<String, Artist>()
    private val since: Map<String, Int>
    private val actRank = HashMap<String, Int>()
    private val lastSessionOrder: List<String>
    private val lastSessionPos = HashMap<String, Int>()
    private val lastSessionCount = HashMap<String, Int>()
    private val next: Map<String, Double>
    private val afterSession: Map<String, Double>
    private val nextSession: Map<String, Double>
    private val openAfterOpen = HashMap<String, Double>()
    private val context: DoubleArray
    /** The last session's index among the sessions, oldest 0; -1 with no listen. */
    private val lastIndex: Int

    init {
        val played = input.played
        val hourNow = hourOf(now, input.tzOffsetMin)
        val weekendNow = weekendOf(now, input.tzOffsetMin)
        // Sessions in order, each with its opener; the index of the session each listen is in.
        val openers = ArrayList<String>()
        val sessionOf = IntArray(played.size)
        for ((i, l) in played.withIndex()) {
            if (i == 0 || played[i - 1].sessionId != l.sessionId) openers += l.songId
            sessionOf[i] = openers.size - 1
        }
        val nSessions = openers.size
        lastIndex = nSessions - 1
        for ((i, l) in played.withIndex()) {
            val s = songs.getOrPut(l.songId) { Song() }
            val age = maxOf(0L, now - l.endedAt).toDouble()
            val h = age / HOUR
            val pw = (h + 1.0).pow(-0.5)
            s.plays++; s.act05 += pw; s.act10 += 1.0 / (h + 1.0)
            for (k in HALF_LIVES.indices) s.dec[k] += 2.0.pow(-age / HALF_LIVES[k])
            s.first = min(s.first, l.endedAt); s.last = maxOf(s.last, l.endedAt)
            if (s.lastSession != sessionOf[i]) { s.sessions++; s.lastSession = sessionOf[i] }
            var dh = abs(hourOf(l.endedAt, l.tzOffsetMin) - hourNow)
            dh = min(dh, 24 - dh)
            val kernel = (1 + cos(2 * PI * dh / 24)) / 2
            val same = if (weekendOf(l.endedAt, l.tzOffsetMin) == weekendNow) 1.0 else 0.0
            s.hourFit += kernel; s.dayFit += same
            s.hourAct += pw * (0.1 + 0.9 * kernel) * (0.5 + 0.5 * same)
            if (age <= 7 * DAY) s.plays7++
            if (age <= DAY) s.plays1++
            val opened = i == 0 || played[i - 1].sessionId != l.sessionId
            if (opened) { s.opens++; s.opensDec += 2.0.pow(-age / (30 * DAY)); s.lastOpen = sessionOf[i] }
            val artistId = input.artistOf(l.songId) ?: continue
            val a = artists.getOrPut(artistId) { Artist() }
            a.plays++; a.act05 += pw; a.first = min(a.first, l.endedAt); a.last = maxOf(a.last, l.endedAt); a.songs += l.songId
            if (a.lastSession != sessionOf[i]) { a.sessions++; a.lastSession = sessionOf[i] }
            if (opened) a.opens++
            if (sessionOf[i] == lastIndex) a.inLast++
        }
        // Songs heard since, newest first: step 4's distance, for the song itself and for the songs naming it.
        since = RecentReferrers.since(played.asReversed().map { it.songId })
        // An artist's distance: the distinct songs heard after its latest song.
        for ((id, d) in since) input.artistOf(id)?.let { artists[it] }?.let { if (it.since < 0 || d < it.since) it.since = d }
        songs.entries.sortedWith(compareByDescending<Map.Entry<String, Song>> { it.value.act05 }.thenBy { it.key })
            .forEachIndexed { r, e -> actRank[e.key] = r }
        artists.entries.sortedWith(compareByDescending<Map.Entry<String, Artist>> { it.value.plays }.thenBy { it.key })
            .forEachIndexed { r, e -> e.value.rank = r }
        for (e in input.pool.all) input.artistOf(e.songId)?.let { artists[it] }?.let { it.inPool++ }

        // The last session: its songs newest first, each song's place from its end and plays in it.
        val last = ArrayList<String>()
        for (i in played.indices.reversed()) {
            if (sessionOf[i] != lastIndex) break
            val id = played[i].songId
            lastSessionCount[id] = (lastSessionCount[id] ?: 0) + 1
            if (id !in lastSessionPos) { lastSessionPos[id] = last.size; last += id }
        }
        lastSessionOrder = last

        // What comes after what (FamiliarRanker's three): straight after a song of the last session inside a session, and
        // the opener of the session after a session that held one, each source song weighed 1 / (1 + its place from the end).
        val weight = HashMap<String, Double>()
        for ((r, id) in last.withIndex()) weight[id] = 1.0 / (1 + r)
        val within = HashMap<String, HashMap<String, Double>>()
        val across = HashMap<String, HashMap<String, Double>>()
        var held = HashSet<String>()
        for ((i, l) in played.withIndex()) {
            val id = l.songId
            if (i == 0 || played[i - 1].sessionId != l.sessionId) {
                for (a in held) if (a in weight) across.getOrPut(a) { HashMap() }.merge(id, 1.0, Double::plus)
                held = HashSet()
            } else {
                val y = played[i - 1].songId
                if (y != id && y in weight) within.getOrPut(y) { HashMap() }.merge(id, 1.0, Double::plus)
            }
            held += id
        }
        fun spread(table: Map<String, Map<String, Double>>, from: List<String>): Map<String, Double> {
            val out = HashMap<String, Double>()
            var total = 0.0
            for (a in from) {
                val row = table[a] ?: continue
                if (row.isEmpty()) continue
                val w = if (from.size == 1) 1.0 else weight.getValue(a)
                val sum = row.values.sum()
                total += w
                for ((b, c) in row) out.merge(b, w * c / sum, Double::plus)
            }
            return if (total > 0) out.mapValues { it.value / total } else out
        }
        next = spread(within, last.take(1))
        afterSession = spread(within, last)
        nextSession = spread(across, last)
        // What opened the session after each earlier session opened by the last session's opener.
        if (nSessions >= 2) {
            val o = openers[lastIndex]
            var n = 0
            for (i in 0 until lastIndex) if (openers[i] == o) { n++; openAfterOpen.merge(openers[i + 1], 1.0, Double::plus) }
            if (n > 0) for (k in openAfterOpen.keys.toList()) openAfterOpen[k] = openAfterOpen.getValue(k) / n
        }

        // The moment: hours since the last listen, the last session's length, the listener's size, and how much of the
        // latest 300 plays was a song heard for the first time.
        val firstPlay = BooleanArray(played.size)
        val seen = HashSet<String>()
        for ((i, l) in played.withIndex()) firstPlay[i] = seen.add(l.songId)
        val window = maxOf(0, played.size - NEW_SHARE_WINDOW)
        var fresh = 0
        for (i in window until played.size) if (firstPlay[i]) fresh++
        val gap = played.lastOrNull()?.let { maxOf(0L, now - it.endedAt).toDouble() / HOUR }
        context = doubleArrayOf(
            gap?.let { ln1p(it) } ?: -1.0,
            ln1p(last.sumOf { lastSessionCount.getValue(it) }.toDouble()),
            ln1p(played.size.toDouble()),
            ln1p(songs.size.toDouble()),
            ln1p(nSessions.toDouble()),
            if (played.size > window) fresh.toDouble() / (played.size - window) else 0.0,
        )
    }

    /** The features of [e], a song of the pool; [isNew] when the listener has never heard it well, by the caller's rule. */
    fun of(e: Pooled, isNew: Boolean): DoubleArray {
        val x = DoubleArray(NAMES.size)
        var k = 0
        fun put(v: Double) { x[k++] = v.toFloat().toDouble() }
        for (c in context) put(c)

        val id = e.songId
        val s = songs[id]
        if (s == null) {
            put(0.0); put(0.0); put(ln(1e-4)); put(ln(1e-4)); repeat(4) { put(0.0) }
            put(-1.0); put(-1.0); put(-1.0); put(-1.0)
            put(0.0); put(0.0); put(-1.0); put(0.0)
            put(0.0); put(0.0); put(-1.0)
            put(next[id] ?: 0.0); put(afterSession[id] ?: 0.0); put(nextSession[id] ?: 0.0); put(openAfterOpen[id] ?: 0.0)
            put(0.0); put(0.0); put(0.0); put(0.0); put(0.0)
        } else {
            put(ln1p(s.plays.toDouble())); put(ln1p(s.sessions.toDouble()))
            put(ln(s.act05 + 1e-4)); put(ln(s.act10 + 1e-4))
            for (d in s.dec) put(ln1p(d))
            put(ln1p(maxOf(0L, now - s.last).toDouble() / HOUR))
            put(ln1p(maxOf(0L, now - s.first).toDouble() / DAY))
            put(since[id]?.let { ln1p(it.toDouble()) } ?: -1.0)
            put(actRank[id]?.let { ln1p(it.toDouble()) } ?: -1.0)
            put(ln1p(s.opens.toDouble())); put(ln1p(s.opensDec))
            put(if (s.lastOpen < 0) -1.0 else ln1p((lastIndex - s.lastOpen).toDouble()))
            put(s.opens.toDouble() / maxOf(1, s.sessions))
            put(if (id in lastSessionPos) 1.0 else 0.0)
            put((lastSessionCount[id] ?: 0).toDouble())
            put(lastSessionPos[id]?.toDouble() ?: -1.0)
            put(next[id] ?: 0.0); put(afterSession[id] ?: 0.0); put(nextSession[id] ?: 0.0); put(openAfterOpen[id] ?: 0.0)
            put(s.hourFit / maxOf(1, s.plays)); put(s.dayFit / maxOf(1, s.plays)); put(ln1p(s.hourAct))
            put(ln1p(s.plays7.toDouble())); put(ln1p(s.plays1.toDouble()))
        }

        val a = input.artistOf(id)?.let { artists[it] }
        if (a == null || a.plays == 0) {
            put(0.0); put(0.0); put(ln(1e-4)); put(-1.0); put(-1.0); put(0.0); put(0.0); put(0.0); put(0.0); put(-1.0); put(0.0)
            put(a?.inPool?.let { ln1p(it.toDouble()) } ?: 0.0)
            put(-1.0)
        } else {
            put(ln1p(a.plays.toDouble())); put(ln1p(a.sessions.toDouble())); put(ln(a.act05 + 1e-4))
            put(ln1p(maxOf(0L, now - a.last).toDouble() / HOUR))
            put(if (a.since < 0) -1.0 else ln1p(a.since.toDouble()))
            put(ln1p(a.songs.size.toDouble())); put(ln1p(a.opens.toDouble())); put(a.inLast.toDouble())
            put((s?.plays ?: 0).toDouble() / a.plays)
            put(ln1p(a.rank.toDouble()))
            put(a.songs.size.toDouble() / a.plays)
            put(ln1p(a.inPool.toDouble()))
            put(ln1p(maxOf(0L, now - a.first).toDouble() / DAY))
        }

        // The related lists naming it: each song heard that names it once, with its best place in that song's lists.
        val placeOf = LinkedHashMap<String, Int>()
        var sources = 0
        for (p in e.places) {
            if (p.origin !in RELATED || p.via == null) continue
            sources = sources or p.origin.bit
            val r = placeOf[p.via]
            if (r == null || p.rank < r) placeOf[p.via] = p.rank
        }
        var newest: String? = null; var newestSince = Int.MAX_VALUE; var newestAt = Long.MIN_VALUE
        var famVote = 0.0; var actVote = 0.0; var placeVote = 0.0; var viaPlays = 0; var viaOpens = 0; var lastSess = 0; var best = -1; var near = 0
        for ((via, rank) in placeOf) {
            if (best < 0 || rank < best) best = rank
            val d = since[via]
            val vs = songs[via]
            if (d != null && d < newestSince) { newestSince = d; newest = via }
            if (vs != null) { famVote += vs.act10; actVote += vs.act05; viaPlays += vs.plays; viaOpens += vs.opens; newestAt = maxOf(newestAt, vs.last) }
            if (d != null) placeVote += 1.0 / (1 + d) / (1 + rank)
            if (d != null && d < NEAR) near++
            if (via in lastSessionPos) lastSess++
        }
        put(ln1p(placeOf.size.toDouble()))
        put(RecentReferrers.vote(placeOf.keys, since))
        put(if (newest == null) -1.0 else ln1p(newestSince.toDouble()))
        put(if (newestAt == Long.MIN_VALUE) -1.0 else ln1p(maxOf(0L, now - newestAt).toDouble() / 60_000.0))
        put(ln1p(famVote)); put(ln1p(actVote))
        put(best.toDouble())
        put(newest?.let { placeOf.getValue(it).toDouble() } ?: -1.0)
        put(placeVote)
        put(if (lastSessionOrder.isNotEmpty() && lastSessionOrder[0] in placeOf) 1.0 else 0.0)
        put(lastSess.toDouble())
        put(ln1p(viaPlays.toDouble())); put(ln1p(viaOpens.toDouble()))
        put(RELATED.count { sources and it.bit != 0 }.toDouble())
        put(near.toDouble())

        put(if (e.from(Origin.ARTIST_SONGS)) 1.0 else 0.0)
        put(if (RELATED.any { e.from(it) }) 1.0 else 0.0)
        put(Origin.entries.count { it != Origin.HEARD && e.from(it) }.toDouble())
        put(if (isNew) 1.0 else 0.0)
        check(k == NAMES.size) { "$k features written of ${NAMES.size}" }
        return x
    }

    /**
     * Only what [RankPrefilter.of]'s criteria read of [of]'s row for [e], each the very number [of] gives (rounded the same
     * way), every other feature left 0: for a song heard well (not [isNew]) its plays, activation, songs heard since,
     * sessions opened and what comes after; for a new one its artist's plays and the three votes of the related lists
     * naming it (12 Dec 2026, his "make it FASTER": a build worked out all 66 for every song of the pool, tens of thousands,
     * for the few hundred the prefilter keeps). RankFeaturesTest holds each to [of]'s; [PREFILTERED] names them.
     */
    fun prefilterRow(e: Pooled, isNew: Boolean): DoubleArray {
        val x = DoubleArray(NAMES.size)
        fun put(at: Int, v: Double) { x[at] = v.toFloat().toDouble() }
        val id = e.songId
        if (!isNew) {
            val s = songs[id]
            put(S_PLAYS, if (s == null) 0.0 else ln1p(s.plays.toDouble()))
            put(S_ACT05, if (s == null) ln(1e-4) else ln(s.act05 + 1e-4))
            put(S_SINCE, if (s == null) -1.0 else since[id]?.let { ln1p(it.toDouble()) } ?: -1.0)
            put(S_OPENS_DEC, if (s == null) 0.0 else ln1p(s.opensDec))
            put(S_NEXT, next[id] ?: 0.0); put(S_NEXT + 1, afterSession[id] ?: 0.0); put(S_NEXT + 2, nextSession[id] ?: 0.0); put(S_NEXT + 3, openAfterOpen[id] ?: 0.0)
            return x
        }
        val a = input.artistOf(id)?.let { artists[it] }
        put(A_PLAYS, if (a == null || a.plays == 0) 0.0 else ln1p(a.plays.toDouble()))
        // The related lists naming it, as [of] reads them: each song heard that names it once, its best place, in order.
        val placeOf = LinkedHashMap<String, Int>()
        for (p in e.places) {
            if (p.origin !in RELATED || p.via == null) continue
            val r = placeOf[p.via]
            if (r == null || p.rank < r) placeOf[p.via] = p.rank
        }
        var famVote = 0.0; var placeVote = 0.0
        for ((via, rank) in placeOf) {
            val d = since[via]
            val vs = songs[via]
            if (vs != null) famVote += vs.act10
            if (d != null) placeVote += 1.0 / (1 + d) / (1 + rank)
        }
        put(R_VOTE, RecentReferrers.vote(placeOf.keys, since))
        put(R_FAM_VOTE, ln1p(famVote))
        put(R_PLACE_VOTE, placeVote)
        return x
    }

    companion object {
        private const val HOUR = 3_600_000.0
        private const val DAY = 86_400_000.0
        private const val DAY_MS = 86_400_000L
        private val HALF_LIVES = doubleArrayOf(6 * HOUR, DAY, 7 * DAY, 30 * DAY)
        private const val NEW_SHARE_WINDOW = 300
        /** The songs heard last that count as near for r_near10. */
        private const val NEAR = 10
        private val RELATED = listOf(Origin.YOUTUBE_RELATED, Origin.LASTFM_SIMILAR, Origin.LISTENBRAINZ_SIMILAR, Origin.PLAYED_TOGETHER)

        /** Every feature's name, in the order [of] writes them: the model file names them in this order too. */
        val NAMES: List<String> = listOf(
            "c_gap_h", "c_last_sess_len", "c_plays", "c_distinct", "c_sessions", "c_new_share",
            "s_plays", "s_sessions", "s_act05", "s_act10", "s_dec6h", "s_dec1d", "s_dec7d", "s_dec30d",
            "s_hours", "s_days_known", "s_since", "s_act_rank",
            "s_opens", "s_opens_dec", "s_open_ago", "s_open_share",
            "s_in_last", "s_last_count", "s_last_pos",
            "s_next", "s_after_sess", "s_next_sess", "s_open_after_open",
            "s_hour_fit", "s_day_fit", "s_hour_act", "s_plays7", "s_plays1",
            "a_plays", "a_sessions", "a_act05", "a_hours", "a_since", "a_distinct", "a_opens", "a_in_last", "a_share", "a_rank",
            "a_breadth", "a_in_pool", "a_days_known",
            "r_vias", "r_vote", "r_since", "r_minutes", "r_fam_vote", "r_act_vote", "r_best_place", "r_place_newest",
            "r_place_vote", "r_last_song", "r_last_sess", "r_via_plays", "r_via_opens", "r_lists", "r_near10",
            "o_artist_songs", "o_related", "o_count", "k_new",
        )

        private val S_PLAYS = NAMES.indexOf("s_plays")
        private val S_ACT05 = NAMES.indexOf("s_act05")
        private val S_SINCE = NAMES.indexOf("s_since")
        private val S_OPENS_DEC = NAMES.indexOf("s_opens_dec")
        /** s_next, then s_after_sess, s_next_sess and s_open_after_open, in [NAMES]' order. */
        private val S_NEXT = NAMES.indexOf("s_next")
        private val A_PLAYS = NAMES.indexOf("a_plays")
        private val R_VOTE = NAMES.indexOf("r_vote")
        private val R_FAM_VOTE = NAMES.indexOf("r_fam_vote")
        private val R_PLACE_VOTE = NAMES.indexOf("r_place_vote")

        /** The features [prefilterRow] works out, by name: for a song heard well, then for a new one. */
        val PREFILTERED: Pair<Set<String>, Set<String>> = setOf(
            "s_plays", "s_act05", "s_since", "s_opens_dec", "s_next", "s_after_sess", "s_next_sess", "s_open_after_open",
        ) to setOf("a_plays", "r_vote", "r_fam_vote", "r_place_vote")

        private fun hourOf(at: Long, tzOffsetMin: Int): Double = (at + tzOffsetMin * 60_000L).mod(DAY_MS) / HOUR
        private fun weekendOf(at: Long, tzOffsetMin: Int): Boolean = ((at + tzOffsetMin * 60_000L).floorDiv(DAY_MS) + 3).mod(7L) >= 5
    }
}
