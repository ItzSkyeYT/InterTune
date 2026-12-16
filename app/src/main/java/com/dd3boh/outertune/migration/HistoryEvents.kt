/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.migration

/** A song of an imported history as it was found on YouTube Music: its id, and its length in ms where that is known. */
data class MatchedSong(val id: String, val lengthMs: Long?)

/** A play to write into the history as InterTune writes its own (MusicService): when it ended, and how long it played. */
data class PlayToWrite(val songId: String, val endedAtMs: Long, val playTimeMs: Long)

/**
 * The plays of an imported history (PastPlays) that go into InterTune's own, in plain Kotlin. A play goes in once: one the
 * history already has, imported before or told by another service (Spotify and Last.fm both had it), is left out, and
 * so are a song that was not found and a play that has not ended yet by the clock.
 */
object HistoryEvents {
    /**
     * Two plays of one song ending this close together are the same play: Spotify gives the time a play ended, Last.fm and
     * ListenBrainz the time it began, so the end of theirs comes from the song's length, which may be a little off.
     */
    const val SAME_PLAY_MS = 120_000L

    /**
     * What to write for [plays]. [matched]: each song found, by PastPlays.key of its track. [already]: the end of each play
     * the history holds, by song id. [own]: the same plays by PastPlays.key of the song's title and first artist, which
     * catches InterTune's own plays that Last.fm was told of (it keeps no word of who sent a play), found again under
     * another upload of the song. [now]: the wall clock.
     */
    fun toWrite(
        plays: List<PastPlay>,
        matched: Map<String, MatchedSong>,
        already: Map<String, List<Long>>,
        now: Long,
        own: Map<String, List<Long>> = emptyMap(),
    ): List<PlayToWrite> {
        val ends = HashMap<String, MutableList<Long>>()
        already.forEach { (id, times) -> ends[id] = times.toMutableList() }
        val out = ArrayList<PlayToWrite>()
        for (play in plays.sortedBy { it.startedAtMs }) {
            val song = matched[PastPlays.key(play.track)] ?: continue
            val playTime = play.playedMs ?: song.lengthMs ?: play.track.durationSeconds?.let { it * 1000L } ?: continue
            if (playTime <= 0) continue
            val ended = play.startedAtMs + playTime
            if (ended > now) continue
            if (own[PastPlays.key(play.track)].orEmpty().any { kotlin.math.abs(it - ended) < SAME_PLAY_MS }) continue
            val times = ends.getOrPut(song.id) { ArrayList() }
            if (times.any { kotlin.math.abs(it - ended) < SAME_PLAY_MS }) continue
            times += ended
            out += PlayToWrite(song.id, ended, playTime)
        }
        return out.sortedBy { it.endedAtMs }
    }
}
