/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a room's words carry is checked as they are read: everyone with the room's code can write in it, and the ids,
 * numbers and texts of its words go into the player, the queue and onto the screen (1 Dec 2026).
 */
class RoomWordsCheckedTest {

    private val video = "dQw4w9WgXcQ"

    private fun state(song: String = video, speed: String = "1.0", pos: String = "1000", title: String = "T") =
        TogetherMessage.decode("""{"t":"state","song":"$song","title":"$title","artist":"A","pos":$pos,"playing":true,"speed":$speed,"at":5}""")
            as TogetherMessage.State?

    private fun songs(vararg ids: String) = ids.joinToString(",", "[", "]") { """{"id":"$it","title":"T","artist":"A","thumb":""}""" }

    private val odd = listOf(
        "", " ", "x.m3u8", "a.mpd", "b.ism", "rtsp://host/x", "ssai://x", "https://example.org/x.mp3", "file:///sdcard/x", "content://x/1",
        "dQw4w9WgXc", "dQw4w9WgXcQQ", "dQw4w9WgXc.", "dQw4w9WgXcQ\\n", "../../x/y/z", "LSabcdefg", "LSabcdefghij", "LAabcdefgh",
    )

    @Test
    fun `the ids a room really has are read`() {
        for (id in listOf(video, "-abc_DEF123", "___________", "LSabcdEFGH", "LSabc123xY")) {
            assertEquals(id, state(song = id)?.songId)
            assertNotNull(id, TogetherMessage.decode("""{"t":"suggest","song":"$id","title":"T","artist":"A","thumb":"","by":"Me"}"""))
            assertNotNull(id, TogetherMessage.decode("""{"t":"arrange","song":"$id","after":"$video"}"""))
            assertNotNull(id, TogetherMessage.decode("""{"t":"notnow","to":"k","song":"$id"}"""))
            assertNotNull(id, TogetherMessage.decode("""{"t":"control","to":"k","song":"$id"}"""))
        }
    }

    @Test
    fun `a word about a song whose id is none is left out whole`() {
        for (id in odd) {
            assertNull("state: $id", state(song = id))
            assertNull("suggest: $id", TogetherMessage.decode("""{"t":"suggest","song":"$id","title":"T","artist":"A","thumb":"","by":"Me"}"""))
            assertNull("arrange: $id", TogetherMessage.decode("""{"t":"arrange","song":"$id"}"""))
            assertNull("arrange after: $id", TogetherMessage.decode("""{"t":"arrange","song":"$video","after":"$id"}"""))
            assertNull("notnow: $id", TogetherMessage.decode("""{"t":"notnow","to":"k","song":"$id"}"""))
            assertNull("control: $id", TogetherMessage.decode("""{"t":"control","to":"k","song":"$id"}"""))
        }
        // The message's own signer is checked the same way.
        assertNull(TogetherMessage.decodeFrom("""{"t":"suggest","song":"x.m3u8","title":"T","artist":"A","thumb":"","by":"Me","k":"me"}""", "me"))
    }

    @Test
    fun `in a list, only the songs whose id is none are left out`() {
        for (id in odd) {
            val queue = TogetherMessage.decode("""{"t":"queue","repeat":0,"shuffle":false,"songs":${songs(video, id, "LSabcdEFGH")}}""") as TogetherMessage.Queue
            assertEquals(id, listOf(video, "LSabcdEFGH"), queue.songs.map { it.id })
            val propose = TogetherMessage.decode("""{"t":"propose","pos":0,"by":"Me","songs":${songs(id)}}""") as TogetherMessage.Propose
            assertTrue(id, propose.songs.isEmpty())
            val control = TogetherMessage.decode("""{"t":"control","to":"k","songs":${songs(id, video)}}""") as TogetherMessage.Control
            assertEquals(id, listOf(video), control.songs.map { it.id })
        }
    }

    @Test
    fun `no more songs are read than a word of the app's has`() {
        val many = songs(*Array(500) { video })
        val queue = TogetherMessage.decode("""{"t":"queue","repeat":0,"shuffle":false,"songs":$many}""") as TogetherMessage.Queue
        assertEquals(TogetherMessage.QUEUE_SONGS, queue.songs.size)
    }

    @Test
    fun `the speed is always one the player takes`() {
        assertEquals(1.25, state(speed = "1.25")!!.speed, 0.0)
        for ((said, read) in listOf("0" to 0.1, "-1" to 0.1, "0.0001" to 0.1, "1000" to 8.0, "\"NaN\"" to 1.0, "\"Infinity\"" to 8.0, "\"-Infinity\"" to 0.1)) {
            assertEquals(said, read, state(speed = said)!!.speed, 0.0)
        }
    }

    @Test
    fun `the repeat mode is always one of the three`() {
        fun repeat(said: String) =
            (TogetherMessage.decode("""{"t":"queue","repeat":$said,"shuffle":false,"songs":[]}""") as TogetherMessage.Queue).repeat
        for (mode in 0..2) assertEquals(mode, repeat("$mode"))
        assertEquals(2, repeat("7"))
        assertEquals(0, repeat("-3"))
    }

    @Test
    fun `a place in a song is never past any song's end`() {
        assertEquals(-300L, state(pos = "-300")!!.positionMs)   // a leader on Bluetooth, at the start of a song
        assertEquals(TogetherMessage.PAST_ANY_SONG_MS, state(pos = "${Long.MAX_VALUE}")!!.positionMs)
        assertEquals(-60_000L, state(pos = "${Long.MIN_VALUE}")!!.positionMs)
        val control = TogetherMessage.decode("""{"t":"control","to":"k","pos":${Long.MAX_VALUE}}""") as TogetherMessage.Control
        assertEquals(TogetherMessage.PAST_ANY_SONG_MS, control.positionMs)
        val propose = TogetherMessage.decode("""{"t":"propose","pos":${Long.MAX_VALUE},"by":"Me","songs":${songs(video)}}""") as TogetherMessage.Propose
        assertEquals(TogetherMessage.PAST_ANY_SONG_MS, propose.positionMs)
    }

    @Test
    fun `titles, artists and names have an end`() {
        val long = "é".repeat(5_000)
        assertEquals(300, state(title = long)!!.title.length)
        val here = TogetherMessage.decode("""{"t":"here","name":"$long","owner":false}""") as TogetherMessage.Here
        assertEquals(40, here.name.length)
        val suggest = TogetherMessage.decode("""{"t":"suggest","song":"$video","title":"$long","artist":"$long","thumb":"","by":"$long"}""") as TogetherMessage.Suggest
        assertEquals(listOf(300, 300, 40), listOf(suggest.title, suggest.artist, suggest.by).map { it.length })
        val item = """{"id":"$video","title":"$long","artist":"$long","thumb":""}"""
        val queue = TogetherMessage.decode("""{"t":"queue","repeat":0,"shuffle":false,"songs":[$item]}""") as TogetherMessage.Queue
        assertEquals(listOf(300, 300), listOf(queue.songs[0].title, queue.songs[0].artist).map { it.length })
    }

    /** What the app sends itself comes back as it was: nothing of a real room is refused or changed. */
    @Test
    fun `the app's own words are read as they were sent`() {
        val song = TogetherMessage.Song(video, "Never Gonna Give You Up", "Rick Astley", "https://i.ytimg.com/vi/$video/hqdefault.jpg")
        val own = TogetherMessage.Song("LSabcdEFGH", "A song from a phone", "Nobody", "")
        for (message in listOf(
            TogetherMessage.State(video, "Never Gonna Give You Up", "Rick Astley", -240, true, 1.5, 1_796_000_000_000),
            TogetherMessage.State("LSabcdEFGH", "", "", 43_200_000, false, 0.25, 1_796_000_000_000, fromFile = true),
            TogetherMessage.Suggest(video, "T", "A", song.thumbnail, "Niko", atEnd = true, batch = "b1", index = 1, count = 3),
            TogetherMessage.Queue(List(TogetherMessage.QUEUE_SONGS) { song }, 1, true),
            TogetherMessage.Queue(listOf(song, own), 2, false),
            TogetherMessage.Queue(listOf(song), 0, false, played = List(TogetherMessage.PLAYED_SONGS) { song.copy(thumbnail = "") }),
            TogetherMessage.Queue(listOf(song), 0, false, played = listOf(song, song.copy(by = "ab".repeat(32)))),
            TogetherMessage.Arrange(video, after = "LSabcdEFGH"),
            TogetherMessage.Arrange(video, remove = true),
            TogetherMessage.Propose(listOf(song, own), 61_000, "Niko"),
            TogetherMessage.NotNow("key", video),
            TogetherMessage.Control("key", playing = true, songId = video, positionMs = 5_000, shuffle = false, repeat = 2, songs = listOf(song), at = 7),
            TogetherMessage.Control("key", playing = false),
        )) assertEquals(message, TogetherMessage.decode(TogetherMessage.encode(message)))
    }
}
