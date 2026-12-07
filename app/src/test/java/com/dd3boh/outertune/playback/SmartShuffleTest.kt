/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import com.dd3boh.outertune.models.MediaMetadata
import com.dd3boh.outertune.models.MultiQueueObject
import com.dd3boh.outertune.playback.SmartShuffle.Kind.BY_HAND
import com.dd3boh.outertune.playback.SmartShuffle.Kind.LIST
import com.dd3boh.outertune.playback.SmartShuffle.Kind.SUGGESTION
import com.dd3boh.outertune.playback.SmartShuffle.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

/**
 * Smart Shuffle's rules (SmartShuffle, #379): when the button has its third step, where its songs go in a queue, which
 * songs, and what turning it off takes out again.
 */
class SmartShuffleTest {

    private fun song(id: String, artist: String = "artist-$id", title: String = "Song $id", local: Boolean = false, saved: Boolean = false) =
        MediaMetadata(
            id = id, title = title, duration = 200, genre = null, isLocal = local,
            inLibrary = if (saved) LocalDateTime.of(2026, 12, 1, 12, 0) else null,
            artists = listOf(MediaMetadata.Artist(id = "UC-$artist", name = artist)),
        )

    private fun lists(vararg seeds: Pair<String, List<String>>) =
        seeds.associate { (seed, ids) -> seed to SmartShuffle.Lists(seed, ids.map { song(it) }) }

    // ---- The steps.

    @Test
    fun `the third step needs the switch, a list of four songs or more, and neither a room nor a cast`() {
        assertTrue(SmartShuffle.offered(switchOn = true, list = "playlist:LP1", songs = 4, inRoom = false, casting = false))
        assertFalse("the switch starts off", SmartShuffle.offered(false, "playlist:LP1", 40, inRoom = false, casting = false))
        assertFalse("a radio, a search, history, a folder", SmartShuffle.offered(true, null, 40, inRoom = false, casting = false))
        assertFalse("three songs", SmartShuffle.offered(true, "album:MPRE1", 3, inRoom = false, casting = false))
        assertFalse("a listening room", SmartShuffle.offered(true, "liked", 40, inRoom = true, casting = false))
        assertFalse("a cast", SmartShuffle.offered(true, "liked", 40, inRoom = false, casting = true))
    }

    @Test
    fun `a tap goes off, Shuffle, Smart Shuffle and off again, or skips the third when it is not offered`() {
        assertEquals(Step.SHUFFLE, SmartShuffle.next(Step.OFF, offered = true))
        assertEquals(Step.SMART, SmartShuffle.next(Step.SHUFFLE, offered = true))
        assertEquals(Step.OFF, SmartShuffle.next(Step.SMART, offered = true))
        assertEquals(Step.SHUFFLE, SmartShuffle.next(Step.OFF, offered = false))
        assertEquals(Step.OFF, SmartShuffle.next(Step.SHUFFLE, offered = false))
        // Shown from the player's shuffle and the queue's mark.
        assertEquals(Step.OFF, SmartShuffle.step(shuffled = false, smart = true))
        assertEquals(Step.SHUFFLE, SmartShuffle.step(shuffled = true, smart = false))
        assertEquals(Step.SMART, SmartShuffle.step(shuffled = true, smart = true))
    }

    @Test
    fun `the plus adds to a playlist in one tap, likes in Liked songs, and opens the picker anywhere else`() {
        assertEquals(SmartShuffle.Keep.IntoPlaylist("LP1"), SmartShuffle.keep(SmartShuffle.playlistList("LP1")))
        assertEquals(SmartShuffle.Keep.Like, SmartShuffle.keep(SmartShuffle.LIKED))
        assertEquals(SmartShuffle.Keep.Picker, SmartShuffle.keep(SmartShuffle.albumList("MPREb_1")))
        assertEquals(SmartShuffle.Keep.Picker, SmartShuffle.keep(SmartShuffle.onlineList("VLPL1")))
        assertEquals(SmartShuffle.Keep.Picker, SmartShuffle.keep(SmartShuffle.autoList("downloaded")))
        assertEquals(SmartShuffle.Keep.Picker, SmartShuffle.keep("playlist:"))
        assertEquals(SmartShuffle.Keep.Picker, SmartShuffle.keep(null))
        // One tap only into a playlist the picker offers: the phone's own while YouTube Music is synced read only, else
        // one that can be edited, and in the library either way.
        assertTrue(SmartShuffle.oneTap(bookmarked = true, isLocal = true, isEditable = true, readOnlySync = true))
        assertFalse(SmartShuffle.oneTap(bookmarked = true, isLocal = false, isEditable = true, readOnlySync = true))
        assertTrue(SmartShuffle.oneTap(bookmarked = true, isLocal = false, isEditable = true, readOnlySync = false))
        assertFalse(SmartShuffle.oneTap(bookmarked = true, isLocal = false, isEditable = false, readOnlySync = false))
        assertFalse(SmartShuffle.oneTap(bookmarked = false, isLocal = true, isEditable = true, readOnlySync = false))
    }

    @Test
    fun `a queue's songs read as Smart Shuffle's first, then put in by hand, then the list's`() {
        assertEquals(
            listOf(LIST, SUGGESTION, BY_HAND),
            SmartShuffle.kinds(listOf("a", "b", "c"), picks = setOf("b"), byHand = setOf("b", "c")),
        )
        assertEquals(2, SmartShuffle.yours(listOf(LIST, SUGGESTION, BY_HAND)))
    }

    // ---- Where the songs go.

    @Test
    fun `the next three stay put, then one after every three of yours, three ahead at most`() {
        assertEquals(listOf(4, 7, 10), SmartShuffle.places(List(10) { LIST }, 0))
        // From the song playing, wherever it is.
        assertEquals(listOf(6, 9), SmartShuffle.places(List(10) { LIST }, 2))
        // A list of four: one, after its last song.
        assertEquals(listOf(4), SmartShuffle.places(List(4) { LIST }, 0))
        // Nothing for a song the player is not on.
        assertEquals(emptyList<Int>(), SmartShuffle.places(List(10) { LIST }, -1))
        assertEquals(emptyList<Int>(), SmartShuffle.places(List(10) { LIST }, 10))
    }

    @Test
    fun `the songs ahead already count, and a song change tops them up`() {
        val three = listOf(LIST, LIST, LIST, LIST, SUGGESTION, LIST, LIST, LIST, SUGGESTION, LIST, LIST, LIST, SUGGESTION, LIST)
        assertEquals(emptyList<Int>(), SmartShuffle.places(three, 0))
        // The first of them played: one more, three of yours after the last.
        val later = listOf(LIST, LIST, LIST, LIST, SUGGESTION, LIST, LIST, LIST, SUGGESTION, LIST, LIST, LIST, SUGGESTION, LIST, LIST, LIST, LIST)
        assertEquals(listOf(16), SmartShuffle.places(later, 5))
    }

    @Test
    fun `never two together, and never right before a song put in by hand, which plays where it was put`() {
        assertEquals(listOf(5, 8), SmartShuffle.places(listOf(LIST, LIST, LIST, LIST, BY_HAND, LIST, LIST, LIST, LIST, LIST), 0))
        val places = SmartShuffle.places(listOf(LIST, SUGGESTION, LIST, LIST, LIST, LIST, LIST, LIST), 0)
        assertEquals(listOf(5, 8), places)
    }

    // ---- Which songs.

    @Test
    fun `a place takes the song most of its seeds name, the three list songs before it counting double`() {
        val order = listOf("A", "B", "C", "D", "E", "F", "G").map { song(it) }
        val kinds = List(order.size) { LIST }
        val plan = SmartShuffle.plan(
            order, kinds, current = 0, runId = 7,
            lists = lists("B" to listOf("X1", "X2"), "C" to listOf("X2"), "D" to listOf("X3"), "E" to listOf("X1")),
            door = SmartShuffle.Door(inQueue = order.map { it.id }.toSet()),
            offline = false,
        )
        // At 4, after B, C and D: X2 named by two of them. At 7, after E, F and G: X1, which E names.
        assertEquals(listOf(4 to "X2", 7 to "X1"), plan.picks.map { it.at to it.song.id })
        assertEquals(2, plan.places)
        assertNull(plan.none)
    }

    @Test
    fun `no artist twice among the songs ahead, and none beside its own artist`() {
        val order = listOf("A", "B", "C", "D", "E", "F", "G").map { song(it) }
        val kinds = List(order.size) { LIST }
        val plan = SmartShuffle.plan(
            order, kinds, current = 0, runId = 7,
            lists = mapOf(
                "D" to SmartShuffle.Lists("D", listOf(song("Z1", artist = "Zed"), song("Z2", artist = "Zed"), song("Y1", artist = "Why"))),
                "G" to SmartShuffle.Lists("G", listOf(song("Z3", artist = "Zed"), song("G2", artist = "artist-G"), song("W1", artist = "Dub"))),
            ),
            door = SmartShuffle.Door(inQueue = order.map { it.id }.toSet()),
            offline = false,
        )
        // Zed once; G's own artist not right after G.
        assertEquals(listOf(4 to "Z1", 7 to "W1"), plan.picks.map { it.at to it.song.id })
    }

    @Test
    fun `the radios' rules at the door`() {
        val queued = song("Q", artist = "Queued")
        val door = SmartShuffle.Door(
            inQueue = setOf("Q"),
            inQueueVersions = setOfNotNull(RadioPage.versionOf(queued)),
            played = setOf("P"),
            notThis = setOf("N"),
            keptOut = setOf("K"),
            artistsKeptOut = setOf("banned"),
            plays = { it.isLocal || it.id != "OFF" },
            chosenOnly = false,
        )
        assertTrue(door.lets(song("OK")))
        assertFalse("in the queue", door.lets(song("Q")))
        assertFalse("another upload of a song in the queue", door.lets(song("Q2", artist = "Queued", title = "Song Q")))
        assertFalse("played in this run", door.lets(song("P")))
        assertFalse("Not this one", door.lets(song("N")))
        assertFalse("a song kept out", door.lets(song("K")))
        assertFalse("an artist kept out", door.lets(song("B", artist = "Banned")))
        assertFalse("cannot play now", door.lets(song("OFF")))
        // With a content switch on, a stored song only when the listener chose it; a radio page has been through the switches.
        val strict = SmartShuffle.Door(chosenOnly = true)
        assertFalse(strict.lets(song("S")))
        assertTrue(strict.lets(song("S", saved = true)))
        assertTrue(strict.lets(song("F", local = true)))
        assertTrue(strict.lets(song("S"), fromPage = true))
    }

    @Test
    fun `nothing found says why, and a queue with no room says nothing`() {
        val order = List(8) { song("L$it") }
        val kinds = List(order.size) { LIST }
        val none = SmartShuffle.plan(order, kinds, 0, 1, emptyMap(), SmartShuffle.Door(), offline = false)
        assertEquals(SmartShuffle.NoneWhy.NONE_FIT, none.none)
        assertTrue(none.places > 0)
        val offline = SmartShuffle.plan(order, kinds, 0, 1, emptyMap(), SmartShuffle.Door(), offline = true)
        assertEquals(SmartShuffle.NoneWhy.OFFLINE, offline.none)
        val full = SmartShuffle.plan(order.take(2), kinds.take(2), 0, 1, emptyMap(), SmartShuffle.Door(), offline = false)
        assertEquals(0, full.places)
        assertNull(full.none)
    }

    @Test
    fun `the songs drawn as seeds are the run's, whatever order the queue is in`() {
        val ids = (1..40).map { "S$it" }
        assertEquals(SmartShuffle.drawn(ids, 99), SmartShuffle.drawn(ids.shuffled(), 99))
        assertEquals(SmartShuffle.DRAWN_SEEDS, SmartShuffle.drawn(ids, 99).size)
        // The places' own neighbours come first among the seeds a pass reads.
        val order = ids.take(8).map { song(it) }
        val seeds = SmartShuffle.seedsNeeded(order, List(8) { LIST }, 0, 99).map { it.id }
        assertEquals(listOf("S4", "S3", "S2"), seeds.take(3))
    }

    @Test
    fun `files get their songs from the lists read for them, the same rules`() {
        val order = listOf("A", "B", "C", "D", "E").map { song(it, local = true) }
        val plan = SmartShuffle.plan(
            order, List(5) { LIST }, current = 0, runId = 3,
            lists = mapOf("D" to SmartShuffle.Lists("D", listOf(song("F1", local = true), song("Y1")))),
            // Offline: only what is on the phone plays.
            door = SmartShuffle.Door(inQueue = order.map { it.id }.toSet(), plays = { it.isLocal }),
            offline = true,
        )
        assertEquals(listOf("F1"), plan.picks.map { it.song.id })
    }

    @Test
    fun `lists are taken from in turn, each song once`() {
        val out = SmartShuffle.interleave(listOf(listOf(song("a"), song("b")), listOf(song("a"), song("c")), listOf(song("d"))))
        assertEquals(listOf("a", "c", "d", "b"), out.map { it.id })
    }

    // ---- Off.

    @Test
    fun `off takes every suggestion out but the one playing, which is parked after the list song before it`() {
        val off = SmartShuffle.off(listOf(LIST, LIST, SUGGESTION, LIST, SUGGESTION, LIST, SUGGESTION, LIST), 4)
        assertEquals(listOf(6, 2), off.takeOut)
        assertTrue(off.playingLeaves)
        assertEquals(3, off.parkAfter)
        // Not after a song put in by hand, which waits at the end of the queue's own order.
        assertEquals(1, SmartShuffle.off(listOf(LIST, LIST, BY_HAND, SUGGESTION), 3).parkAfter)
        assertNull(SmartShuffle.off(listOf(SUGGESTION, LIST), 0).parkAfter)
        val listSong = SmartShuffle.off(listOf(LIST, SUGGESTION, LIST), 0)
        assertFalse(listSong.playingLeaves)
        assertNull(listSong.parkAfter)
        assertEquals(listOf(1), listSong.takeOut)
    }

    @Test
    fun `the song parked plays on, then the list carries on in its own order from the song before it`() {
        val a = song("a"); val b = song("b"); val c = song("c"); val d = song("d"); val s = song("s")
        val q = MultiQueueObject(id = 1, title = "Playlist", queue = mutableListOf(a, b, c, d), index = 0)
        q.queue.forEachIndexed { i, song -> song.shuffleIndex = i }
        q.queuePos = 0
        // Shuffled as d, b, a, c, and s put in after b as a pass does.
        q.shufflePlayOrder(keepCurrent = false, order = listOf(2, 1, 3, 0))
        q.insertAtPlayIndex(2, listOf(s), copy = false)
        assertEquals(listOf("d", "b", "s", "a", "c"), q.getCurrentQueueShuffled().map { it.id })
        q.setCurrentQueuePos(2)
        assertSame(s, q.getCurrentSong())
        // Off with s playing: parked after b, then the shuffle goes.
        q.parkAfter(b)
        q.shuffled = false
        assertEquals(listOf("a", "b", "s", "c", "d"), q.getCurrentQueueShuffled().map { it.id })
        assertSame(s, q.getCurrentSong())
        // With no list song before it, the list starts over.
        q.parkAfter(null)
        assertEquals(listOf("s", "a", "b", "c", "d"), q.getCurrentQueueShuffled().map { it.id })
        assertSame(s, q.getCurrentSong())
    }
}
