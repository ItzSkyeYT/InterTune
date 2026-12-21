/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.player

import com.dd3boh.outertune.extensions.move
import com.dd3boh.outertune.models.MediaMetadata
import kotlin.math.abs

/**
 * The rows of the queue's list, each under a name of its own that it keeps.
 *
 * A list tells its rows apart by a key, and here that is made of the song's id and a number that
 * says which place in the queue is meant (MediaMetadata.composeUidWorkaround: a queue can hold one
 * song twice). That number used to be the row's position. So a song removed, moved or
 * added gave every row after it a new key, the list took them all for rows it had never seen and
 * drew them from nothing, which was the flash, and nothing could be animated into its new place.
 *
 * A song in a queue already carries a number made when it was put there, and it keeps it for as
 * long as it stays. That is the row's name now. Should two entries carry the same one (the same
 * object queued twice), the later ones are told apart by how many came before, which is stable
 * for as long as their order is.
 */
internal object QueueRows {
    fun of(songs: List<MediaMetadata>): List<MediaMetadata> {
        val met = HashMap<Double, Int>()
        return songs.map { song ->
            val before = met[song.composeUidWorkaround] ?: 0
            met[song.composeUidWorkaround] = before + 1
            if (before == 0) song else song.copy(composeUidWorkaround = song.composeUidWorkaround + before)
        }
    }

    /**
     * A row's key: which song, and which of its places in the queue. Nothing else of the song is
     * in it, so a row is still itself when the song is liked or its details arrive.
     */
    fun key(song: MediaMetadata): Int = 31 * song.id.hashCode() + song.composeUidWorkaround.hashCode()

    /** Whether [shown] is what the list [has] already: the same rows in the same order. */
    fun same(shown: List<MediaMetadata>, has: List<MediaMetadata>): Boolean =
        shown.size == has.size && shown.indices.all { shown[it] == has[it] }

    /**
     * Where the song of [row], a row of the list as [of] made it, stands now in [songs], the list
     * as it is at the moment of a tap (the player's, or before play the saved queue's): its place in
     * [songs], an entry with no song taking a place of its own, or null once it has gone. Found by
     * the row's own name, as [key] has it, never by the place it was drawn at: a song put in, moved
     * or taken out since the list was drawn leaves another song at that place, and a tap played that
     * one (his bug of 12 Dec 2026: an automatic pick tapped, another song in its row). The nearest
     * to [shownAt] should one name ever stand twice.
     */
    fun placeOf(row: MediaMetadata, songs: List<MediaMetadata?>, shownAt: Int): Int? {
        // Named as [of] names them: a song queued twice as the same entry is told apart by how
        // many came before it.
        val met = HashMap<Double, Int>()
        var found: Int? = null
        songs.forEachIndexed { at, song ->
            if (song == null) return@forEachIndexed
            val before = met[song.composeUidWorkaround] ?: 0
            met[song.composeUidWorkaround] = before + 1
            val uid = if (before == 0) song.composeUidWorkaround else song.composeUidWorkaround + before
            if (song.id != row.id || uid != row.composeUidWorkaround) return@forEachIndexed
            if (found.let { it == null || abs(at - shownAt) < abs(it - shownAt) }) found = at
        }
        return found
    }

    /**
     * Where the song of [row], a row as [of] made it, stands in [shown], the rows on screen; -1 when it is not among them, or
     * without a [row]. Found by the row's own name: while a row is dragged the list moves it at once and the player hears
     * of it only as it is let go, so the player's place for a song, [near], is one off once the drag has passed it.
     */
    fun placeIn(shown: List<MediaMetadata>, row: MediaMetadata?, near: Int): Int {
        if (row == null) return -1
        val itsRow = { song: MediaMetadata -> song.id == row.id && song.composeUidWorkaround == row.composeUidWorkaround }
        // There or right beside it as a rule, so a long queue is not gone through at every step of a drag.
        for (at in intArrayOf(near, near - 1, near + 1)) if (shown.getOrNull(at)?.let(itsRow) == true) return at
        return shown.indexOfFirst(itsRow)
    }

    /**
     * Where a row dragged on screen goes in [player], the queue's songs as rows as they are now: its place there and
     * the place it moves to, as MediaItems are moved; null when it stays, when no row is [dragged] (its key), or when its
     * song has gone. It goes right under the row it stands under in [shown], the rows on screen, or under the next one
     * up that is still in the queue. By the rows' names, not by numbers from the start of the drag: songs can have come
     * in or gone since, and the numbers then moved another song.
     */
    fun dropped(player: List<MediaMetadata>, shown: List<MediaMetadata>, dragged: Int?): Pair<Int, Int>? {
        if (dragged == null) return null
        val from = player.indexOfFirst { key(it) == dragged }
        val on = shown.indexOfFirst { key(it) == dragged }
        if (from < 0 || on < 0) return null
        val above = (on - 1 downTo 0).firstNotNullOfOrNull { i -> placeIn(player, shown[i], near = i).takeIf { it >= 0 } } ?: -1
        // Taken out first, it leaves every row after it one place up.
        val to = if (above < from) above + 1 else above
        return if (to == from) null else from to to
    }

    /**
     * [player], the queue's songs as rows, with the row being [dragged] (its key) where the list on screen, [shown], has it.
     * The player hears of a drag only once the row is let go, and with the music playing its list is said anew before
     * that: each time a song starts, as its length becomes known and the next one is made ready, and as a radio goes on.
     * Shown as it came, it put the dragged row back where it had been taken from, out from under the finger, and with
     * that out of sight the drag ended there (his report of 21 Dec 2026). [player] itself when nothing is dragged.
     */
    fun withDrag(player: List<MediaMetadata>, shown: List<MediaMetadata>, dragged: Int?): List<MediaMetadata> =
        dropped(player, shown, dragged)?.let { (from, to) -> player.toMutableList().apply { move(from, to) } } ?: player

    /**
     * The songs the queue's list shows: [kept], the sheet's own copy, where a drag moves a row and a
     * swipe takes one out before the player has, once it has been filled from the player's list
     * that is current ([caughtUp]); until then [player], the player's songs as rows, worked out in
     * the same frame as the song playing and the fold, the row being [dragged] where the finger has it
     * ([withDrag]). A [preview] of a queue the player does not hold is the sheet's own copy whatever the
     * player's list is.
     */
    fun onShow(kept: List<MediaMetadata>, player: List<MediaMetadata>, caughtUp: Boolean, preview: Boolean, dragged: Int? = null): List<MediaMetadata> =
        if (preview || caughtUp) kept else withDrag(player, kept, dragged)
}
