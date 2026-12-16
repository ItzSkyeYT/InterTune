/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.migration

import org.junit.Assert.assertEquals
import org.junit.Test

/** The plays of an imported history that go into InterTune's own, each once (16 Dec 2026). */
class HistoryEventsTest {
    private val reckoner = ImportedTrack("Reckoner", listOf("Radiohead"), "In Rainbows")
    private val nude = ImportedTrack("Nude", listOf("Radiohead"))
    private val matched = mapOf(PastPlays.key(reckoner) to MatchedSong("yt-reck", 290_000L))
    private val now = 1_800_000_000_000L

    @Test
    fun `a play ends when it began plus how long it played, or the song's length when only that is known`() {
        val spotify = PastPlay(reckoner, startedAtMs = 1_000_000, playedMs = 200_000)
        val lastFm = PastPlay(reckoner, startedAtMs = 5_000_000)
        assertEquals(
            listOf(PlayToWrite("yt-reck", 1_200_000, 200_000), PlayToWrite("yt-reck", 5_290_000, 290_000)),
            HistoryEvents.toWrite(listOf(lastFm, spotify), matched, emptyMap(), now),
        )
    }

    @Test
    fun `a song that was not found, and a play not ended yet, are left out`() {
        val plays = listOf(PastPlay(nude, 1_000_000, 200_000), PastPlay(reckoner, now - 60_000))
        assertEquals(emptyList<PlayToWrite>(), HistoryEvents.toWrite(plays, matched, emptyMap(), now))
    }

    @Test
    fun `a play goes in once, imported before or told by Spotify and by Last_fm`() {
        val spotify = PastPlay(reckoner, startedAtMs = 1_000_000, playedMs = 290_000)        // ended at 1 290 000
        val lastFm = PastPlay(reckoner.copy(title = "reckoner "), startedAtMs = 1_000_500)  // the same play, its end from the length
        assertEquals(1, HistoryEvents.toWrite(listOf(spotify, lastFm), matched, emptyMap(), now).size)
        assertEquals("already in the history", 0, HistoryEvents.toWrite(listOf(spotify), matched, mapOf("yt-reck" to listOf(1_250_000L)), now).size)
        // A song played twice in a row is two plays.
        val again = PastPlay(reckoner, startedAtMs = 1_290_000, playedMs = 290_000)
        assertEquals(2, HistoryEvents.toWrite(listOf(spotify, again), matched, emptyMap(), now).size)
    }

    @Test
    fun `InterTune's own plays come back from Last_fm under another upload and are left out`() {
        val scrobble = PastPlay(reckoner, startedAtMs = 1_000_000)               // ends at 1 290 000 by the song's length
        val own = mapOf(PastPlays.key(reckoner.copy(title = "RECKONER")) to listOf(1_300_000L))
        assertEquals(0, HistoryEvents.toWrite(listOf(scrobble), matched, emptyMap(), now, own).size)
        // Another song, or the same an hour later, is a play of its own.
        assertEquals(1, HistoryEvents.toWrite(listOf(scrobble.copy(startedAtMs = 4_600_000)), matched, emptyMap(), now, own).size)
    }
}
