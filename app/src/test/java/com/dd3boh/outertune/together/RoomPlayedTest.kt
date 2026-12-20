/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

import com.dd3boh.outertune.ui.player.roomRowFixed
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A guest in a room saw none of the songs that had played (Mel, 20 Dec 2026: "on a client device, the previous queue is
 * unviewable/cant see previous songs"). The host's queue went from the song playing on (TogetherSession.ownQueue), and a
 * guest's queue was made that one at each of its words, so whatever was before the song playing went. Since 0.14 the
 * host sends the songs before it too, in a field of their own (TogetherMessage.Queue.played), and a guest's queue holds
 * them before the song playing, as a queue of one's own does (RoomPlayed).
 */
class RoomPlayedTest {
    private val src = File("src/main/java/com/dd3boh/outertune")
    private val session = File(src, "together/TogetherSession.kt").readText()

    private val lh3 = "https://lh3.googleusercontent.com/" + "Q".repeat(110) + "=w544-h544-l90-rj"
    private val key = "ab".repeat(32)

    private fun song(n: Int, picture: String = lh3, by: String? = null) =
        TogetherMessage.Song("song-%06d".format(n), "Song $n", "Artist $n", picture, by)

    private fun roundTrip(message: TogetherMessage) = TogetherMessage.decodeFrom(TogetherMessage.encode(message, sender = key), key)

    @Test
    fun `the songs before the one playing go and come back whole, in a field of their own`() {
        val played = listOf(song(1, picture = ""), song(2, picture = "", by = "cd".repeat(32)), song(3))
        val queue = TogetherMessage.Queue(listOf(song(4), song(5)), repeat = 0, shuffle = false, played = played)
        assertEquals(queue, roundTrip(queue))
        val o = Json.parseToJsonElement(TogetherMessage.encode(queue, sender = key)).jsonObject
        // The queue's own list as it always was, the song playing first; the songs before it beside it.
        assertEquals(listOf("song-000004", "song-000005"), o["songs"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.content })
        assertEquals(listOf("song-000001", "song-000002", "song-000003"), o["played"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.content })
        // Without a picture, no picture's field: a song's bytes are mostly its picture's address.
        assertNull(o["played"]!!.jsonArray[0].jsonObject["thumb"])
        assertEquals(lh3, o["played"]!!.jsonArray[2].jsonObject["thumb"]!!.jsonPrimitive.content)
        // Whoever put it in, when that is not the host (WhoAdded), as in the queue's own list.
        assertEquals("cd".repeat(32), o["played"]!!.jsonArray[1].jsonObject["by"]!!.jsonPrimitive.content)
    }

    @Test
    fun `a 0_14 host with nothing before the song says so, and a host before 0_14 says nothing`() {
        val none = TogetherMessage.Queue(listOf(song(1)), repeat = 0, shuffle = false, played = emptyList())
        assertEquals(none, roundTrip(none))
        assertEquals(emptyList<TogetherMessage.Song>(), (roundTrip(none) as TogetherMessage.Queue).played)
        // As v0.13.6 sends its queue: no such field, read as nothing said.
        val old = """{"t":"queue","repeat":2,"shuffle":true,"songs":[{"id":"song-000001","title":"A","artist":"x","thumb":""}],"k":"$key"}"""
        val heard = TogetherMessage.decodeFrom(old, key) as TogetherMessage.Queue
        assertNull(heard.played)
        assertEquals(listOf("song-000001"), heard.songs.map { it.id })
        assertEquals(2, heard.repeat)
        assertTrue(heard.shuffle)
    }

    /**
     * A build before 0.14 takes the first song of the queue's list for the one playing (TogetherSession.matchQueue, and
     * toLeadersSong's wait for "a queue whose first song is the leader's"): the songs before it never go there. Read here as
     * v0.13.6 reads a queue word, its TogetherProtocol's songsOf and queue branch word for word.
     */
    @Test
    fun `a build before 0_14 reads the new word as it read the old one`() {
        val songs = (10 until 40).map { song(it) }
        val before = TogetherMessage.Queue(songs, repeat = 1, shuffle = false)
        val after = before.copy(played = (1..20).map { song(it, picture = if (it > 15) lh3 else "") })
        val oldWord = readAs0136(TogetherMessage.encode(before, sender = key))!!
        val newWord = readAs0136(TogetherMessage.encode(after, sender = key))!!
        assertEquals(oldWord, newWord)
        assertEquals("song-000010", newWord.songs.first()[0])
        assertEquals(30, newWord.songs.size)
        assertEquals(1, newWord.repeat)
        // A guest of this build reads the same list, the songs before it apart.
        val heard = roundTrip(after) as TogetherMessage.Queue
        assertEquals(songs, heard.songs)
        assertEquals(20, heard.played!!.size)
    }

    /** What a v0.13.6 phone takes from a queue word: each song's id, title, artist and picture, the repeat and the shuffle. */
    private data class OldQueue(val songs: List<List<String>>, val repeat: Int, val shuffle: Boolean)

    private fun readAs0136(text: String): OldQueue? = runCatching {
        val o = Json.parseToJsonElement(text) as JsonObject
        if (o["t"]!!.jsonPrimitive.content != "queue") return null
        val songs = o["songs"]!!.jsonArray.take(30).mapNotNull { item ->
            val song = item.jsonObject
            fun f(key: String) = song[key]!!.jsonPrimitive.content
            if (!Regex("[A-Za-z0-9_-]{11}|LS[A-Za-z0-9]{8}").matches(f("id"))) return@mapNotNull null
            listOf(f("id"), f("title").take(300), f("artist").take(300), TogetherMessage.thumbnailFor(f("thumb")))
        }
        OldQueue(songs, o["repeat"]!!.jsonPrimitive.int.coerceIn(0, 2), o["shuffle"]!!.jsonPrimitive.boolean)
    }.getOrNull()

    @Test
    fun `a word read with more songs before the one playing than a room sends keeps its last ones, and a bad one is passed over`() {
        val many = TogetherMessage.Queue(listOf(song(100)), repeat = 0, shuffle = false, played = (1..35).map { song(it) })
        val heard = roundTrip(many) as TogetherMessage.Queue
        assertEquals(TogetherMessage.PLAYED_SONGS, heard.played!!.size)
        // the newest, the one just before the song playing, kept
        assertEquals("song-000035", heard.played!!.last().id)
        assertEquals("song-000016", heard.played!!.first().id)
        // A song that is not a song, a field that is not a list, a song with no picture: the rest of the word still taken.
        val odd = """{"t":"queue","repeat":0,"shuffle":false,"songs":[{"id":"song-000001","title":"A","artist":"x","thumb":""}],""" +
            """"played":[{"id":"no"},{"title":"no id"},7,{"id":"song-000002","title":"B","artist":"y"},""" +
            """{"id":"song-000003","title":"C","artist":"z","thumb":"/storage/emulated/0/Music/me.mp3"}],"k":"$key"}"""
        val read = TogetherMessage.decodeFrom(odd, key) as TogetherMessage.Queue
        assertEquals(listOf("song-000002", "song-000003"), read.played!!.map { it.id })
        assertEquals(listOf("", ""), read.played!!.map { it.thumbnail })
        val notAList = """{"t":"queue","repeat":0,"shuffle":false,"songs":[],"played":"song-000002","k":"$key"}"""
        assertNull((TogetherMessage.decodeFrom(notAList, key) as TogetherMessage.Queue).played)
    }

    @Test
    fun `the guest's queue holds them before the song playing, the oldest first, and plays that one`() {
        val room = TogetherMessage.Queue(listOf(song(4), song(5)), repeat = 0, shuffle = false, played = listOf(song(1), song(2), song(3)))
        val (items, start) = RoomPlayed.order(room, played = { "played ${it.id}" }, toPlay = { it.id })
        assertEquals(listOf("played song-000001", "played song-000002", "played song-000003", "song-000004", "song-000005"), items)
        assertEquals(3, start)
        // A host before 0.14: the queue from the song playing on, as before.
        val (old, oldStart) = RoomPlayed.order(room.copy(played = null), played = { "played ${it.id}" }, toPlay = { it.id })
        assertEquals(listOf("song-000004", "song-000005"), old)
        assertEquals(0, oldStart)
    }

    @Test
    fun `each song before the one playing shows the picture it had here, else YouTube's own`() {
        val known = mapOf("song-000001" to lh3, "song-000002" to "/storage/emulated/0/Music/cover.jpg")
        // its word's, when it carried one (a newcomer's queue)
        assertEquals("https://i.ytimg.com/vi/x/hqdefault.jpg", RoomPlayed.cover(song(1, picture = "https://i.ytimg.com/vi/x/hqdefault.jpg"), known::get))
        // the one this phone's queue had for it, from when it was still to play
        assertEquals(lh3, RoomPlayed.cover(song(1, picture = ""), known::get))
        // never a path or anything not from YouTube's servers, and YouTube's picture of the song when nothing is known
        assertEquals("https://i.ytimg.com/vi/song-000002/hqdefault.jpg", RoomPlayed.cover(song(2, picture = ""), known::get))
        assertEquals("https://i.ytimg.com/vi/song-000003/hqdefault.jpg", RoomPlayed.cover(song(3, picture = ""), known::get))
    }

    @Test
    fun `a guest's queue is made the room's again only when its songs before the one playing are not the room's`() {
        val ids = (1..5).map { "song-%06d".format(it) }
        // a host before 0.14 says nothing of them: whatever is there stays, as before
        assertTrue(RoomPlayed.kept(ids, null))
        assertTrue(RoomPlayed.kept(emptyList(), null))
        // fewer than a room sends: exactly the room's
        assertTrue(RoomPlayed.kept(ids, ids))
        assertFalse(RoomPlayed.kept(ids, ids.drop(1)))
        assertFalse(RoomPlayed.kept(ids.dropLast(1), ids))
        assertFalse(RoomPlayed.kept(ids.reversed(), ids))
        assertFalse(RoomPlayed.kept(ids, emptyList()))
        assertTrue(RoomPlayed.kept(emptyList(), emptyList()))
        // As many as a room sends: the room's are the last ones here. A guest that moved on by itself has one more.
        val twenty = (1..20).map { "song-%06d".format(it) }
        assertTrue(RoomPlayed.kept(twenty, twenty))
        assertTrue(RoomPlayed.kept(listOf("song-000000") + twenty, twenty))
        assertFalse(RoomPlayed.kept(twenty.drop(1), twenty))
        assertFalse(RoomPlayed.kept(twenty + "song-000021", twenty))
    }

    @Test
    fun `a host sends the last of the songs before the one playing, all of them when it has fewer`() {
        val queue = (0 until 40).map { song(it) }
        fun before(current: Int) = RoomPlayed.before(current, previous = { (it - 1).takeIf { at -> at >= 0 } }, song = { queue[it] })
        assertEquals(emptyList<TogetherMessage.Song>(), before(0))
        assertEquals(listOf(song(0), song(1), song(2)), before(3))
        assertEquals((10 until 30).map { song(it) }, before(30))
        assertEquals(TogetherMessage.PLAYED_SONGS, before(39).size)
        assertEquals(song(38), before(39).last())
    }

    /**
     * A song from a file on the host's phone never goes as itself (ownQueue's rule, PhoneSongs): its match on YouTube Music
     * when one was found, else it is left out. And none is looked for: they have played.
     */
    @Test
    fun `a phone's own files among them go as their match on YouTube Music, or not at all`() {
        val file = "LSab12cd34"
        val match = song(7)
        val queue = listOf(song(1), TogetherMessage.Song(file, "voice memo", "Mel", "/storage/emulated/0/Music/memo.mp3"), song(2), TogetherMessage.Song("LSzz99yy88", "x", "y", ""), song(3))
        val answers = mapOf(file to match)
        val sent = RoomPlayed.before(queue.size, previous = { (it - 1).takeIf { at -> at >= 0 } }) { i ->
            val item = queue[i]
            if (fromThisPhone(null, item.id)) answers[item.id] else item
        }
        assertEquals(listOf(song(1), match, song(2), song(3)), sent)
        assertFalse(sent.any { fromThisPhone(null, it.id) || "/storage" in it.thumbnail || it.title == "voice memo" })
        // A queue of such files is not walked to its start for them.
        val files = List(500) { TogetherMessage.Song("LS%08d".format(it), "f", "a", "") } + song(1)
        var looked = 0
        val none = RoomPlayed.before(files.size - 1, previous = { (it - 1).takeIf { at -> at >= 0 } }) { looked++; null }
        assertEquals(emptyList<TogetherMessage.Song>(), none)
        assertEquals(RoomPlayed.LOOK_BACK, looked)
        // The session's walk back: the same rule as its walk on (roomSong), nothing looked for.
        val played = session.substringAfter("private fun playedQueue(").substringBefore("\n    }\n")
        assertTrue("RoomPlayed.before(" in played)
        assertTrue("roomSong(timeline.getWindow(it, window).mediaItem) { false }" in played)
        val roomSong = session.substringAfter("private fun roomSong(").substringBefore("\n    }\n")
        assertTrue("if (!fromThisPhone(item.metadata?.isLocal, item.mediaId)) {" in roomSong)
        val fromFile = roomSong.substringAfter("val heard = phoneSongs.forRoom(")
        assertTrue("return if (heard is PhoneSongs.Heard) heard.song.copy(by = whoAdded.sent(heard.song.id)) else null" in fromFile)
        for (part in listOf("TogetherMessage.Song(", "item.mediaMetadata", "artworkUri", "localPath")) {
            assertFalse(part, part in fromFile)
        }
    }

    /**
     * The extra is kept small (the lean beat of 0.14, RESULT-0140.md): they go with the queue as it changes and with the
     * beat's copy of it every 90 s, never more often, and without their pictures but in the queue a newcomer gets at once
     * and the one sent as control changes hands.
     */
    @Test
    fun `they go with the queue and no more often, their pictures only to a newcomer and a new person in control`() {
        val send = session.substringAfter("private fun sendQueue(").substringBefore("\n    }\n")
        assertTrue("played = playedQueue(pictures)" in send)
        assertEquals(1, Regex("""playedQueue\(""").findAll(session).count() - 1)
        // to a phone new to the room or back after a silence, at once; and from a phone that has just been given control
        val newcomer = session.substringAfter("if (leading && heard.silentFor(from, now) > BACK_AFTER_MS) {").substringBefore("}")
        assertTrue("sendQueue(pictures = true)" in newcomer)
        val lead = session.substringAfter("private fun lead(key: String) {").substringBefore("\n    }\n")
        assertTrue("sendQueue(pictures = true)" in lead)
        // every other queue without them
        assertEquals(2, Regex("""sendQueue\(pictures = true\)""").findAll(session).count())
        assertTrue("if (now - lastSentQueue >= QUEUE_EVERY_MS) sendQueue(lean = true)" in session)
    }

    @Test
    fun `a guest's queue is the room's with the songs before the one playing, and a host before 0_14 changes nothing`() {
        val match = session.substringAfter("private fun matchQueue() {").substringBefore("private fun upcoming(")
        assertTrue("if (here == wanted && RoomPlayed.kept(before(player), room.played?.map { it.id })) return" in match)
        assertTrue("whoAdded.came(room.played.orEmpty() + room.songs, leaderKey ?: WhoAdded.SOMEONE)" in match)
        assertTrue("val (items, start) = roomItems(room, player)" in match)
        assertTrue("ListQueue(items = items, startIndex = start, songPicked = false)" in match)
        val toLeader = session.substringAfter("private fun toLeadersSong(").substringBefore("private fun matchQueue()")
        assertTrue("val (songs, start) = room?.let { roomItems(it, player) } ?: (" in toLeader)
        assertTrue("ListQueue(items = songs, startIndex = start, songPicked = false)" in toLeader)
        assertTrue("whoAdded.came(it.played.orEmpty() + it.songs, leaderKey ?: WhoAdded.SOMEONE)" in toLeader)
        val items = session.substringAfter("private fun roomItems(").substringBefore("\n    }\n")
        assertTrue("RoomPlayed.order(" in items)
        assertTrue("RoomPlayed.cover(" in items)
    }

    /**
     * The person in control looks for a guest's change after the song playing alone (RoomArrange): one made among the songs
     * before it would go nowhere, and the guest's copy would keep it until the next copy of the room's queue, 90 s on.
     */
    @Test
    fun `on a guest that may change the room's queue, the song playing and those before it stay put`() {
        // a guest that may not change it: every song
        assertTrue(roomRowFixed(readOnly = true, arranges = false, index = 5, current = 2))
        // one that may: the song playing and those before it, which have played; the songs to come move
        assertTrue(roomRowFixed(readOnly = false, arranges = true, index = 2, current = 2))
        assertTrue(roomRowFixed(readOnly = false, arranges = true, index = 0, current = 2))
        assertFalse(roomRowFixed(readOnly = false, arranges = true, index = 3, current = 2))
        // a queue of one's own, in control or out of a room: as ever
        assertFalse(roomRowFixed(readOnly = false, arranges = false, index = 0, current = 2))
        // the song playing not known yet: nothing held
        assertFalse(roomRowFixed(readOnly = false, arranges = true, index = 0, current = -1))
    }

    /** What a queue word weighs on the wire, as a relay is handed it: sealed, signed, in its EVENT frame. */
    @Test
    fun `the queue word grows by under 2 KB with twenty songs before the one playing`() {
        val code = RoomCode.parse("K7QX-M2PA-9DTE")!!
        val secret = Secp256k1.newSecretKey()
        val me = Secp256k1.publicKey(secret).toHex()
        fun wire(message: TogetherMessage): Int {
            val event = NostrEvent.signed(secret, TogetherMessage.KIND, listOf(listOf("t", code.tag)), code.seal(TogetherMessage.encode(message, sender = me)))
            return buildJsonArray { add("EVENT"); add(event.toJson()) }.toString().toByteArray().size
        }
        // A queue of 30 songs whose pictures are as long as YouTube Music's (peer.py's, 10,236 B on 20 Dec 2026).
        val songs = (0 until 30).map { TogetherMessage.Song("song-%06d".format(it), "Mr. Brightside", "The Killers", lh3) }
        val played = (100 until 120).map { TogetherMessage.Song("song-%06d".format(it), "Mr. Brightside", "The Killers", lh3) }
        val before = wire(TogetherMessage.Queue(songs, repeat = 0, shuffle = false))
        val after = wire(TogetherMessage.Queue(songs, repeat = 0, shuffle = false, played = played.map { it.copy(thumbnail = "") }))
        val newcomer = wire(TogetherMessage.Queue(songs, repeat = 0, shuffle = false, played = played))
        val none = wire(TogetherMessage.Queue(songs, repeat = 0, shuffle = false, played = emptyList()))
        println("queue word on the wire: 30 songs $before B; with 20 before the one playing $after B (+${after - before}); " +
            "with their pictures, a newcomer's, $newcomer B (+${newcomer - before}); with none before it $none B (+${none - before})")
        assertTrue("$before", before in 9_500..11_000)
        assertTrue("+${after - before}", after - before in 1..2_000)
        assertTrue("+${newcomer - before}", newcomer - before < 7_000)
        assertTrue("+${none - before}", none - before <= 16)
        // Far under what the relays take (nos.lol and nostr.mom: 128 KB, NIP-11 on 20 Dec 2026).
        assertTrue(newcomer < 32_000)
    }
}
