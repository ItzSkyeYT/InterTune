/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

/**
 * The songs before the one playing in a room's queue (Mel's find of 20 Dec 2026: "on a client device, the previous queue
 * is unviewable/cant see previous songs"). A guest's queue is made the room's from the song playing on
 * (TogetherSession.matchQueue), and the host sent nothing before that song, so each of its words took away whatever had
 * played. Since 0.14 the host sends the last [TogetherMessage.PLAYED_SONGS] of them with its queue
 * ([TogetherMessage.Queue.played]), the oldest first, and a guest's queue holds them before the song playing, as a queue
 * of one's own does. A tap on one does what a tap on any other song of the room's queue does on a guest: it is asked of
 * the one in control where the host lets everyone control the music, and held otherwise (TogetherSession.listenerChose).
 *
 * - Never in the queue's own list, whose first song a build before 0.14 takes for the one playing: in a field of their
 *   own, which those builds never read.
 * - A song from a file on the host's phone goes as its match on YouTube Music when one was found, or not at all, as in the
 *   rest of the queue (PhoneSongs); none is looked for, they have played.
 * - Without their pictures, most of a song's bytes, but in the queue that goes at once to a newcomer or a phone back after
 *   a silence, and to everyone from a phone just given control: a guest gives each the picture its own queue had for it
 *   from when it was still to play ([cover]).
 * - A host before 0.14 says nothing of them ([TogetherMessage.Queue.played] null): a guest's queue is then as it was.
 */
internal object RoomPlayed {
    /** How far back the host looks for them: a queue of files that are not on YouTube Music is not walked to its start. */
    const val LOOK_BACK = 100

    /**
     * The songs before the one at [current], as the room gets them by [song] (null for one that does not go), going back
     * by [previous] (null at the queue's start): the last [TogetherMessage.PLAYED_SONGS], within [LOOK_BACK] places, the
     * oldest first.
     */
    fun before(current: Int, previous: (Int) -> Int?, song: (Int) -> TogetherMessage.Song?): List<TogetherMessage.Song> {
        val songs = ArrayList<TogetherMessage.Song>()
        var at = previous(current)
        var looked = 0
        while (at != null && looked < LOOK_BACK && songs.size < TogetherMessage.PLAYED_SONGS) {
            looked++
            song(at)?.let(songs::add)
            at = previous(at)
        }
        return songs.asReversed()
    }

    /**
     * The room's queue [room] as a guest's: the songs before the one playing, each made by [played], then that one and those
     * after it by [toPlay], and where in it the song playing is.
     */
    fun <T> order(room: TogetherMessage.Queue, played: (TogetherMessage.Song) -> T, toPlay: (TogetherMessage.Song) -> T): Pair<List<T>, Int> {
        val before = room.played.orEmpty()
        return before.map(played) + room.songs.map(toPlay) to before.size
    }

    /**
     * Whether a guest's songs before the one playing, [here] (their ids, the oldest first, one more than a room sends at
     * most), are the room's, the ids of [played] in its word: all of them while it sent fewer than it may, its last ones
     * once it sent as many. A host before 0.14 sends none (null): whatever is there stays, as before.
     */
    fun kept(here: List<String>, played: List<String>?): Boolean = when {
        played == null -> true
        played.size < TogetherMessage.PLAYED_SONGS -> here == played
        else -> here.takeLast(played.size) == played
    }

    /**
     * The picture [song], one of the songs before the one playing, has on a guest: the one its word carried, else the one
     * this phone's queue has for it ([known], by the song's id), from when it was still to play, else YouTube's own
     * picture of the song. Only a picture from YouTube's servers, as every picture a room shows (TogetherMessage.thumbnailFor).
     */
    fun cover(song: TogetherMessage.Song, known: (String) -> String?): String =
        song.thumbnail.ifBlank { null }
            ?: TogetherMessage.thumbnailFor(known(song.id)).ifBlank { null }
            ?: "https://i.ytimg.com/vi/${song.id}/hqdefault.jpg"
}
