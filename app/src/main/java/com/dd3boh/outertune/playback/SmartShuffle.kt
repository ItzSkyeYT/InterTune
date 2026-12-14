/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import com.dd3boh.outertune.models.MediaMetadata
import kotlin.random.Random

/**
 * Smart Shuffle (#379, Unreleased.SMART_SHUFFLE): while a playlist or an album plays shuffled, songs that fit are mixed
 * into its queue, one after every three of the listener's, each marked in the queue sheet with a plus to keep it and a
 * minus for Not this one. The playlist itself never changes: only the plus writes to it, and that is the listener's tap
 * (ui/player/Queue.kt). Shuffle turned off takes the songs out of the queue again.
 *
 * Copied from Spotify's (its support page "Smart Shuffle", its newsroom of 8 Mar 2023 and 5 Sep 2025): a third step of
 * the shuffle button, a mark on what it adds, one song for every three, plus to keep, minus to drop, and a setting that
 * takes the third step away. Unlike Spotify's, that setting starts off: a playlist is what the person put in it (his
 * rule of 5 Dec 2026, Smart Shuffle reopened as an option on 6 Dec).
 *
 * The songs come from what the app's radios already read, each list song's stored list of songs that fit it, and for
 * files the phone's own lists (LocalRadio's), ranked by one rule for everyone: how many of the songs around the place
 * name a song, then its best place in their lists. Nothing is fitted to anyone's history.
 *
 * The rules are here, with no Android, so that a test holds them (SmartShuffleTest). MusicService reads the lists on the
 * adaptive queue's thread and puts the songs in on the player's, as the adaptive queue does with its picks.
 */
internal object SmartShuffle {

    /** The shuffle button's three looks: off, Shuffle, Smart Shuffle. */
    enum class Step { OFF, SHUFFLE, SMART }

    /** A list with fewer of the listener's songs than this has too little to mix into: two steps. */
    const val MIN_SONGS = 4

    /** The songs after the one playing that never change. */
    const val LOCKED = 3

    /** One suggestion after this many of the listener's songs. */
    const val EVERY = 3

    /** At most this many suggestions still to come at any time; a song change tops them up. */
    const val AHEAD = 3

    /** The list songs drawn once a run, beside the songs around each place, whose lists a place is filled from. */
    const val DRAWN_SEEDS = 20

    /** What one of the [EVERY] list songs before a place counts for, against one for a song drawn. */
    const val NEIGHBOUR_WEIGHT = 2

    /**
     * Whether a tap on shuffle offers the third step: Smart Shuffle's switch on ([switchOn], under Player and audio), a
     * queue started from a list ([list], one of the keys below) holding at least [MIN_SONGS] of the listener's songs
     * ([songs]), and neither a listening room nor a cast, which keep the two steps.
     */
    fun offered(switchOn: Boolean, list: String?, songs: Int, inRoom: Boolean, casting: Boolean): Boolean =
        switchOn && list != null && songs >= MIN_SONGS && !inRoom && !casting

    /** Where a tap on shuffle goes from [step]: off, Shuffle, then Smart Shuffle when it is [offered], and off again. */
    fun next(step: Step, offered: Boolean): Step = when (step) {
        Step.OFF -> Step.SHUFFLE
        Step.SHUFFLE -> if (offered) Step.SMART else Step.OFF
        Step.SMART -> Step.OFF
    }

    /** The step the buttons show: [shuffled] the player's shuffle, [smart] Smart Shuffle on in the queue playing. */
    fun step(shuffled: Boolean, smart: Boolean): Step = when {
        !shuffled -> Step.OFF
        smart -> Step.SMART
        else -> Step.SHUFFLE
    }

    // ---- The list a queue was started from (ListQueue.smartList), which the plus keeps a song in. Only these: the
    // library's other lists (Downloaded songs, played offline or to save data, and the like) keep the two steps.

    fun playlistList(id: String) = "playlist:$id"
    const val LIKED = "liked"
    fun albumList(id: String) = "album:$id"
    fun onlineList(browseId: String) = "online:$browseId"

    /** What the plus on a suggestion does. */
    sealed interface Keep {
        /** Added at the end of the library playlist [id] in one tap, when it is one the Add to playlist picker offers. */
        data class IntoPlaylist(val id: String) : Keep

        /** Liked, for a queue started from Liked songs. */
        data object Like : Keep

        /** The usual Add to playlist picker: an album, or any other list. */
        data object Picker : Keep
    }

    /** The plus of a queue started from [list]. */
    fun keep(list: String?): Keep = when {
        list == LIKED -> Keep.Like
        list != null && list.startsWith("playlist:") && list.length > "playlist:".length -> Keep.IntoPlaylist(list.removePrefix("playlist:"))
        else -> Keep.Picker
    }

    /**
     * Whether the one tap may write to the playlist: one the Add to playlist picker offers, a playlist in the library
     * ([bookmarked]) that is the phone's own with YouTube Music synced read only ([readOnlySync]), else one that can be
     * edited (PlaylistsDao.playlists, variants 1 and 2). Otherwise the plus opens the picker.
     */
    fun oneTap(bookmarked: Boolean, isLocal: Boolean, isEditable: Boolean, readOnlySync: Boolean): Boolean =
        bookmarked && if (readOnlySync) isLocal else isEditable

    // ---- Where the songs go.

    /** A song of the queue as a pass reads it: the list's, one put in, moved or kept by hand, or Smart Shuffle's. */
    enum class Kind { LIST, BY_HAND, SUGGESTION }

    /**
     * The queue's songs ([ids], in play order) as a pass reads them: Smart Shuffle's own ([picks]) first, a suggestion
     * moved by hand being still one, then those put in or moved by hand ([byHand]), and the list's.
     */
    fun kinds(ids: List<String>, picks: Set<String>, byHand: Set<String>): List<Kind> = ids.map { id ->
        when (id) {
            in picks -> Kind.SUGGESTION
            in byHand -> Kind.BY_HAND
            else -> Kind.LIST
        }
    }

    /** The listener's songs of a queue whose songs are [kinds]: every song but Smart Shuffle's. */
    fun yours(kinds: List<Kind>): Int = kinds.count { it != Kind.SUGGESTION }

    /**
     * Where a pass puts suggestions in a queue whose songs are [kinds], in play order, the one playing at [current]:
     * places in play order, each the place the song takes before any of this pass's go in, lowest first.
     *
     * The next [LOCKED] songs stay as they are. After them, one suggestion after every [EVERY] of the listener's songs
     * (the list's and those put in by hand), counted from the song after the one playing and again from each suggestion.
     * Never two together, never right before a song put in by hand, which plays where it was put, and never more than
     * [AHEAD] still to come, those in the queue already counted.
     */
    fun places(kinds: List<Kind>, current: Int): List<Int> {
        if (current !in kinds.indices) return emptyList()
        val out = ArrayList<Int>()
        var ahead = (current + 1 until kinds.size).count { kinds[it] == Kind.SUGGESTION }
        var yours = 0
        var at = current + 1
        while (at <= kinds.size && ahead < AHEAD) {
            // [at] is the place a suggestion would take: before the song there, or after the last one.
            val before = kinds.getOrNull(at - 1)
            val after = kinds.getOrNull(at)
            if (yours >= EVERY && at > current + LOCKED && before != Kind.SUGGESTION && after != Kind.SUGGESTION && after != Kind.BY_HAND) {
                out += at
                ahead++
                yours = 0
            }
            if (after == null) break
            if (after == Kind.SUGGESTION) yours = 0 else yours++
            at++
        }
        return out
    }

    // ---- Which songs.

    /**
     * One seed's songs that fit it, best first: its stored lists, or for a file the phone's own; [page] when they are
     * that seed's radio page, which has been through the content switches already.
     */
    class Lists(val seed: String, val songs: List<MediaMetadata>, val page: Boolean = false)

    /** [lists] taken from in turn, a song from each, each song once: no one list makes a seed's songs. */
    fun interleave(lists: List<List<MediaMetadata>>): List<MediaMetadata> {
        val out = ArrayList<MediaMetadata>()
        val seen = HashSet<String>()
        val iterators = lists.map { it.iterator() }
        var moved = true
        while (moved) {
            moved = false
            for (list in iterators) {
                while (list.hasNext()) {
                    val song = list.next()
                    if (seen.add(song.id)) {
                        out += song
                        moved = true
                        break
                    }
                }
            }
        }
        return out
    }

    /**
     * What a suggestion may not be, the radios' rules at the door: in the queue already, by id ([inQueue]) or by
     * version ([inQueueVersions], RadioPage.versionOf); played in this run ([played], [playedVersions]); one of the list's
     * Not this one ([notThis]); a song ([keptOut]) or an artist ([artistsKeptOut], ids and lower-case names) the listener
     * keeps out; a song that cannot play now ([plays]: offline, only what is on the phone). With a content switch on
     * ([chosenOnly]), a song of a stored list only when the listener chose it ([chosen]): a stored song does not say what
     * the switches hide. Don't play, the blocked artists and the AI filter are applied as the lists are read.
     */
    class Door(
        val inQueue: Set<String> = emptySet(),
        val inQueueVersions: Set<String> = emptySet(),
        val played: Set<String> = emptySet(),
        val playedVersions: Set<String> = emptySet(),
        val notThis: Set<String> = emptySet(),
        val keptOut: Set<String> = emptySet(),
        val artistsKeptOut: Set<String> = emptySet(),
        val plays: (MediaMetadata) -> Boolean = { true },
        val chosenOnly: Boolean = false,
        val chosen: (MediaMetadata) -> Boolean = { it.liked || it.inLibrary != null || it.isLocal },
    ) {
        fun lets(song: MediaMetadata, fromPage: Boolean = false): Boolean {
            if (song.id in inQueue || song.id in played || song.id in notThis || song.id in keptOut) return false
            val version = RadioPage.versionOf(song)
            if (version != null && (version in inQueueVersions || version in playedVersions)) return false
            if (song.artists.any { a -> a.id?.let { it in artistsKeptOut } == true || a.name.trim().lowercase() in artistsKeptOut }) return false
            if (chosenOnly && !fromPage && !chosen(song)) return false
            return plays(song)
        }
    }

    /**
     * The run's [DRAWN_SEEDS] list songs ([listSongs], their ids), drawn once a run: [runId] seeds the draw, so every pass
     * of the run draws the same, whatever order the queue is in.
     */
    fun drawn(listSongs: List<String>, runId: Long): List<String> =
        listSongs.distinct().sorted().shuffled(Random(runId)).take(DRAWN_SEEDS)

    /**
     * The seeds of the place [at] in [order] (play order, [kinds] beside it), with what each counts for: the [EVERY]
     * list songs before it, nearest first, at [NEIGHBOUR_WEIGHT], then the run's [drawn] songs at one. A seed that is both
     * counts once, at the higher weight.
     */
    fun seeds(order: List<MediaMetadata>, kinds: List<Kind>, at: Int, drawn: List<String>): Map<String, Int> {
        val out = LinkedHashMap<String, Int>()
        var i = at - 1
        var near = 0
        while (i >= 0 && near < EVERY) {
            if (kinds[i] == Kind.LIST && out.put(order[i].id, NEIGHBOUR_WEIGHT) == null) near++
            i--
        }
        for (id in drawn) out.putIfAbsent(id, 1)
        return out
    }

    /**
     * The seeds whose lists a pass reads for the places it has in [order], the one playing at [current]: the songs before
     * each place first, nearest first, then the run's drawn songs. The first of them are the ones whose radio page is
     * worth asking for when too little is stored.
     */
    fun seedsNeeded(order: List<MediaMetadata>, kinds: List<Kind>, current: Int, runId: Long): List<MediaMetadata> {
        val places = places(kinds, current)
        if (places.isEmpty()) return emptyList()
        val drawn = drawn(listIds(order, kinds), runId)
        val ids = LinkedHashSet<String>()
        for (at in places) ids += seeds(order, kinds, at, emptyList()).keys
        ids += drawn
        val byId = HashMap<String, MediaMetadata>()
        order.forEachIndexed { i, song -> if (kinds[i] == Kind.LIST) byId.putIfAbsent(song.id, song) }
        return ids.mapNotNull { byId[it] }
    }

    private fun listIds(order: List<MediaMetadata>, kinds: List<Kind>) = order.filterIndexed { i, _ -> kinds[i] == Kind.LIST }.map { it.id }

    /**
     * The songs for one place, best first: [lists] are the seeds' songs, by seed, and [weights] what each seed counts for
     * at this place ([seeds]). A song is ranked by the weight of the seeds naming it, then by its best place in their
     * lists, then by its id: nothing but the lists decides, one rule for everyone. Only what [door] lets through.
     */
    fun ranked(lists: Map<String, Lists>, weights: Map<String, Int>, door: Door): List<MediaMetadata> {
        class Score(val song: MediaMetadata) {
            var weight = 0
            var best = Int.MAX_VALUE
        }
        val scores = LinkedHashMap<String, Score>()
        for ((seed, weight) in weights) {
            val list = lists[seed] ?: continue
            val named = HashSet<String>()
            list.songs.forEachIndexed { i, song ->
                if (!named.add(song.id) || !door.lets(song, list.page)) return@forEachIndexed
                val score = scores.getOrPut(song.id) { Score(song) }
                score.weight += weight
                if (i < score.best) score.best = i
            }
        }
        return scores.values
            .sortedWith(compareByDescending<Score> { it.weight }.thenBy { it.best }.thenBy { it.song.id })
            .map { it.song }
    }

    /** A suggestion: [song] goes in at [at], a place in play order before any of the pass's songs go in. */
    data class Pick(val at: Int, val song: MediaMetadata)

    /** Why a pass that had places found nothing for them: nothing fit, or nothing fit that plays offline. */
    enum class NoneWhy { NONE_FIT, OFFLINE }

    /** What a pass does: [picks] for some of its [places], and when it put nothing in, why. */
    class Plan(val picks: List<Pick>, val places: Int, val none: NoneWhy?)

    /**
     * One song for each of [places] in [order] (play order), each from its own [ranked] list: never a song picked for an
     * earlier place, never an artist among the suggestions still to come ([aheadArtists]) or picked here, and never
     * beside a song of its own artist, the songs on either side of its place. A place no song fits stays empty.
     */
    fun assign(places: List<Int>, order: List<MediaMetadata>, ranked: (Int) -> List<MediaMetadata>, aheadArtists: Set<String>): List<Pick> {
        val picks = ArrayList<Pick>()
        val taken = HashSet<String>()
        val artists = HashSet(aheadArtists)
        for (at in places) {
            val around = artistKeys(order.getOrNull(at - 1)) + artistKeys(order.getOrNull(at))
            val song = ranked(at).firstOrNull { song ->
                val own = artistKeys(song)
                song.id !in taken && own.none { it in artists } && own.none { it in around }
            } ?: continue
            picks += Pick(at, song)
            taken += song.id
            artists += artistKeys(song)
        }
        return picks
    }

    /**
     * A pass over the queue: [order] in play order, [kinds] beside it, the song playing at [current], in the run
     * [runId], from the seeds' [lists], through [door]. [offline] says why when nothing was found.
     */
    fun plan(order: List<MediaMetadata>, kinds: List<Kind>, current: Int, runId: Long, lists: Map<String, Lists>, door: Door, offline: Boolean): Plan {
        val places = places(kinds, current)
        if (places.isEmpty()) return Plan(emptyList(), 0, null)
        val drawn = drawn(listIds(order, kinds), runId)
        val aheadArtists = (current + 1 until order.size).filter { kinds[it] == Kind.SUGGESTION }.flatMapTo(HashSet()) { artistKeys(order[it]) }
        val picks = assign(places, order, { at -> ranked(lists, seeds(order, kinds, at, drawn), door) }, aheadArtists)
        val none = if (picks.isNotEmpty()) null else if (offline) NoneWhy.OFFLINE else NoneWhy.NONE_FIT
        return Plan(picks, places.size, none)
    }

    /** A song's artists, by id and by lower-case name, so the same artist from YouTube and from a file is one. */
    fun artistKeys(song: MediaMetadata?): Set<String> = song?.artists.orEmpty().flatMapTo(HashSet()) { a ->
        listOfNotNull(a.id?.takeIf { it.isNotBlank() }, a.name.trim().lowercase().takeIf { it.isNotEmpty() })
    }

    // ---- Off.

    /**
     * Smart Shuffle going off over a queue whose songs, in play order, are [kinds], the one playing at [current]:
     * [takeOut], every suggestion but the one playing, highest first; and when the one playing is one ([playingLeaves]),
     * it plays to its end and goes then. With shuffle going off it is first parked after the nearest list song before
     * it in play order, [parkAfter], null when there is none: the list then goes on in its own order from that song
     * (MultiQueueObject.parkAfter). Not after a song put in by hand, which a shuffled queue keeps at the end of its own
     * order: parked there, the list would have started over from its end.
     */
    class Off(val takeOut: List<Int>, val playingLeaves: Boolean, val parkAfter: Int?)

    fun off(kinds: List<Kind>, current: Int): Off {
        val takeOut = kinds.indices.filter { kinds[it] == Kind.SUGGESTION && it != current }.sortedDescending()
        val leaves = kinds.getOrNull(current) == Kind.SUGGESTION
        val parkAfter = if (!leaves) null else (current - 1 downTo 0).firstOrNull { kinds[it] == Kind.LIST }
        return Off(takeOut, leaves, parkAfter)
    }
}
