/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.watch

import com.dd3boh.outertune.constants.PlayOrigin
import dev.skye.intertune.wearlink.ControlAction
import dev.skye.intertune.wearlink.Home
import dev.skye.intertune.wearlink.Item
import dev.skye.intertune.wearlink.NowPlaying
import dev.skye.intertune.wearlink.Origin
import dev.skye.intertune.wearlink.PAGE_SIZE
import dev.skye.intertune.wearlink.Play
import dev.skye.intertune.wearlink.Ref
import dev.skye.intertune.wearlink.Section

/**
 * The rules of the phone's answers to a watch, apart from Android and the database, so the tests
 * hold them: how long a page is, what Home brings, the order of search results, where a list
 * starts, when a control has nothing to do, and how a start is counted.
 */
internal object WatchRules {
    const val QUICK_PICKS = 3

    /** Liked songs and this many of the library's playlists. */
    const val PLAYLISTS = 3
    const val RADIOS = 3

    const val SEARCH_SONGS = 8
    const val SEARCH_LISTS = 4
    const val SEARCH_ARTISTS = 3

    /** The rows of a list of [total] that a page from [from] holds. */
    fun page(total: Int, from: Int): IntRange {
        val start = from.coerceAtLeast(0)
        if (start >= total) return IntRange.EMPTY
        return start until minOf(total, start + PAGE_SIZE)
    }

    /**
     * Home as the watch shows it: Quick picks, then Liked songs and the playlists, then the radios,
     * each cut to what a watch shows, and a section left out when it has nothing.
     */
    fun home(requestId: Int, quickPicks: List<Item>, likedSongs: Item?, playlists: List<Item>, radios: List<Item>): Home {
        val sections = listOf(
            Section(Section.Kind.QUICK_PICKS, items = quickPicks.distinctBy { it.ref }.take(QUICK_PICKS)),
            Section(Section.Kind.PLAYLISTS, items = listOfNotNull(likedSongs) + playlists.distinctBy { it.ref }.take(PLAYLISTS)),
            Section(Section.Kind.RADIOS, items = radios.distinctBy { it.ref }.take(RADIOS)),
        ).filter { it.items.isNotEmpty() }
        return Home(requestId, sections)
    }

    /** Search results in the watch's order: songs, then albums and playlists, then artists, each cut short. */
    fun searchResults(songs: List<Item>, lists: List<Item>, artists: List<Item>): List<Item> =
        songs.distinctBy { it.ref }.take(SEARCH_SONGS) +
            lists.distinctBy { it.ref }.take(SEARCH_LISTS) +
            artists.distinctBy { it.ref }.take(SEARCH_ARTISTS)

    /**
     * Where a list starts when a row was tapped on the watch: the row that holds the song the
     * watch showed there, nearest the place tapped, in case the list changed on the phone since;
     * the place tapped when that song is not in it; the top when neither is any good.
     */
    fun startIndex(songIds: List<String>, startSongId: String, startIndex: Int): Int {
        if (songIds.isEmpty()) return 0
        if (startSongId.isNotEmpty()) {
            val holding = songIds.indices.filter { songIds[it] == startSongId }
            if (holding.isNotEmpty()) return holding.minBy { kotlin.math.abs(it - startIndex) }
        }
        return if (startIndex in songIds.indices) startIndex else 0
    }

    /** Whether a like or unlike has anything to change, so a tap sent twice never undoes itself. */
    fun likeChanges(liked: Boolean, action: ControlAction): Boolean = when (action) {
        ControlAction.LIKE -> !liked
        ControlAction.UNLIKE -> liked
        else -> false
    }

    /** Whether adding to or removing from the library has anything to change. */
    fun libraryChanges(inLibrary: Boolean, action: ControlAction): Boolean = when (action) {
        ControlAction.ADD_TO_LIBRARY -> !inLibrary
        ControlAction.REMOVE_FROM_LIBRARY -> inLibrary
        else -> false
    }

    /**
     * How a start from the watch is counted, as the phone's own taps are: the origin the watch
     * names, a Quick picks tap with its slot and its time, and the queue replaced, which is what
     * every start in the phone's own screens does.
     */
    data class Start(val origin: PlayOrigin, val originSlot: Int, val tappedAt: Long?, val isRadio: Boolean, val replace: Boolean = true)

    fun start(play: Play, now: Long): Start {
        val origin = PlayOrigin.fromCode(play.origin.wire)
        val quickPick = play.origin == Origin.QUICK_PICKS
        return Start(
            origin = origin,
            originSlot = if (quickPick) play.slot else -1,
            tappedAt = if (quickPick) now else null,
            isRadio = play.ref.kind == Ref.Kind.SONG || play.ref.kind == Ref.Kind.ARTIST,
        )
    }
}

/** The steps of the watch's crown as the phone turns them into volume. */
internal object WatchVolume {
    /** A remote receiver's volume runs from 0 to this, and a step moves it as the phone's keys do. */
    const val REMOTE_MAX = 100
    const val REMOTE_STEP = 5

    /** At most this many steps in one message, so a crown flung round cannot blast the room. */
    const val MOST_STEPS = 5

    /** The steps of the phone's own music stream to take for [steps] of the crown, signed. */
    fun streamSteps(steps: Int): Int = steps.coerceIn(-MOST_STEPS, MOST_STEPS)

    /** A receiver's level after [steps] from [current]. */
    fun remoteLevel(current: Int, steps: Int): Int = (current + REMOTE_STEP * streamSteps(steps)).coerceIn(0, REMOTE_MAX)
}

/**
 * When the phone tells the watch what plays: at once for a change, never more than once in
 * [minGapMs], with the latest state sent when the gap is over, and never for the position alone,
 * which the watch runs itself. A seek is a change of its own ([offer] with seek). Main thread.
 */
internal class PushGate(private val minGapMs: Long = 250, private val clock: () -> Long) {
    sealed interface Decision {
        data class Now(val nowPlaying: NowPlaying) : Decision

        /** Hold on: call [due] after this many milliseconds with the state as it is then. */
        data class Later(val delayMs: Long) : Decision

        data object Nothing : Decision
    }

    private var sent: NowPlaying? = null
    private var sentAt = Long.MIN_VALUE / 2

    /** A send is owed when the gap is over, and whether a seek is among what it carries. */
    private var owed = false
    private var owedSeek = false

    /** The state as the phone has it now; [seek] when the position jumped, which is worth telling. */
    fun offer(state: NowPlaying, seek: Boolean = false): Decision {
        val changed = seek || !sameBut(state, sent)
        if (owed) {
            // Back to what was sent, with no seek to tell: nothing is owed after all.
            if (!changed && !owedSeek) owed = false
            owedSeek = owedSeek || seek
            return Decision.Nothing
        }
        if (!changed) return Decision.Nothing
        val now = clock()
        val gap = now - sentAt
        if (gap >= minGapMs) return send(state, now)
        owed = true
        owedSeek = seek
        return Decision.Later(minGapMs - gap)
    }

    /** Called when a [Decision.Later] is due, with the state as it is now: sent if still owed. */
    fun due(state: NowPlaying): Decision {
        if (!owed) return Decision.Nothing
        val now = clock()
        val gap = now - sentAt
        if (gap < minGapMs) return Decision.Later(minGapMs - gap)
        val seek = owedSeek
        owed = false
        owedSeek = false
        if (!seek && sameBut(state, sent)) return Decision.Nothing
        return send(state, now)
    }

    /**
     * How far [state]'s position is from where the watch's clock has got to with the last state
     * sent, in milliseconds; 0 for another song. A song that buffered while the watch's clock ran
     * on is behind it by the time it plays.
     */
    fun drift(state: NowPlaying): Long {
        val last = sent ?: return 0
        if (last.song?.ref != state.song?.ref) return 0
        return kotlin.math.abs(last.positionAt(clock() - sentAt) - state.positionMs)
    }

    /** Forgets what was sent, so the next offer goes whatever it holds: for a watch that just opened. */
    fun reset() {
        sent = null
        sentAt = Long.MIN_VALUE / 2
        owed = false
        owedSeek = false
    }

    private fun send(state: NowPlaying, now: Long): Decision {
        sent = state
        sentAt = now
        return Decision.Now(state)
    }

    companion object {
        /** Whether two states differ only in where the song had got to when each was read. */
        fun sameBut(a: NowPlaying, b: NowPlaying?): Boolean =
            b != null && a.copy(positionMs = 0, positionAgeMs = 0) == b.copy(positionMs = 0, positionAgeMs = 0)
    }
}

/**
 * The covers a watch may ask for, by the phone's own names: "song/<id>", "album/<id>",
 * "playlist/<id>" or "artist/<id>", as the car's covers are named (AutoArt). Anything else is
 * refused, so the watch can only ever be sent a picture of something the phone itself shows.
 */
internal object WatchArt {
    const val SONG = "song"
    const val ALBUM = "album"
    const val PLAYLIST = "playlist"
    const val ARTIST = "artist"
    private val KINDS = setOf(SONG, ALBUM, PLAYLIST, ARTIST)

    fun id(kind: String, id: String): String = "$kind/$id"

    /** The kind and the id an art id names, or null for anything that is not one of the four. */
    fun parse(artId: String): Pair<String, String>? {
        val kind = artId.substringBefore('/', "")
        val id = artId.substringAfter('/', "")
        if (kind !in KINDS || id.isEmpty() || '/' in id || id.length > 200 || id.any { it.isISOControl() }) return null
        return kind to id
    }

    /** The sizes a cover is made at, and the most bytes one may take at each: a full screen's, and a row's. */
    fun limits(sizePx: Int): Pair<Int, Int> = if (sizePx <= 96) 64 to 4_000 else minOf(sizePx, 256) to 20_000
}
