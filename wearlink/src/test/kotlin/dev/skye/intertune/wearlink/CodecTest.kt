/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wearlink

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CodecTest {

    private val glassHarbour = Item(
        ref = Ref(Ref.Kind.SONG, "song-glass-harbour"),
        title = "Glass Harbour",
        artist = "Lumen Coast",
        durationMs = 238_000,
        artId = "art-glass-harbour",
    )
    private val morningRun = Item(Ref(Ref.Kind.PLAYLIST, "list-morning-run"), "Morning run", songCount = 34, artId = "art-morning-run")
    private val teal = SongColors(0xFF78D6CF.toInt(), 0xFF003734.toInt(), 0xFF03504C.toInt(), 0xFFADEFE9.toInt())

    /** One of every message, every field away from its default, so a field the codec drops shows up. */
    private val samples: List<Message> = listOf(
        Hello(Role.WATCH, lowest = 1, highest = 3, appVersion = "0.13", device = "Pixel Watch 4"),
        Bye(ByeReason.NO_COMMON_VERSION),
        PairStart(ByteArray(32) { it.toByte() }),
        PairKey(ByteArray(91) { (it * 3).toByte() }, ByteArray(16) { (it + 40).toByte() }),
        PairReveal(ByteArray(91) { (it * 5).toByte() }, ByteArray(16) { (it + 80).toByte() }),
        PairConfirm(accepted = true),
        Open(ByteArray(8) { (it + 1).toByte() }, ByteArray(16) { (200 - it).toByte() }),
        Ready,
        Control(4, ControlAction.LIKE, "song-glass-harbour"),
        Volume(5, -3),
        GetHome(6),
        GetList(7, Ref(Ref.Kind.PLAYLIST, "list-morning-run"), from = 25),
        Search(8, "glass"),
        Play(9, Ref(Ref.Kind.PLAYLIST, "list-morning-run"), startIndex = 2, startSongId = "song-glass-harbour", shuffle = true, origin = Origin.QUICK_PICKS, slot = 1),
        PlayQueueItem(10, 3, "song-small-hours"),
        GetArt(11, "art-glass-harbour", 192),
        NowPlaying(
            song = glassHarbour,
            playing = true,
            positionMs = 102_000,
            positionAgeMs = 40,
            durationMs = 238_000,
            speed = 1.25f,
            liked = true,
            inLibrary = true,
            shuffle = true,
            repeat = Repeat.ONE,
            queueTitle = "Morning run",
            queueVersion = 12,
            queueIndex = 2,
            queueSize = 34,
            volume = 8,
            volumeMax = 15,
            colors = teal,
            outputKind = OutputKind.CAST_SPEAKER,
            outputName = "Kitchen speaker",
        ),
        Home(
            12,
            listOf(
                Section(Section.Kind.QUICK_PICKS, items = listOf(glassHarbour)),
                Section(Section.Kind.PLAYLISTS, items = listOf(Item(Ref(Ref.Kind.LIKED_SONGS), "Liked songs", songCount = 212), morningRun)),
                Section(Section.Kind.RADIOS, "Start radio", listOf(Item(Ref(Ref.Kind.ARTIST, "artist-lumen-coast"), "Lumen Coast"))),
            ),
        ),
        ListPage(13, Ref(Ref.Kind.PLAYLIST, "list-morning-run"), "Morning run", "Mel", "art-morning-run", total = 34, totalDurationMs = 7_560_000, from = 0, items = listOf(glassHarbour)),
        SearchResults(14, "glass", listOf(glassHarbour, Item(Ref(Ref.Kind.ALBUM, "album-harbour-lights"), "Harbour Lights", "Lumen Coast"))),
        Art(15, "art-glass-harbour", 192, byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3)),
        Done(16),
        Failed(17, FailReason.NOT_SIGNED_IN, "Sign in on your phone"),
        Unsupported(18, 99),
    )

    private fun roundTrip(message: Message): Message {
        val reader = FrameReader()
        val frames = reader.read(Frames.encode(Codec.encode(message)))
        assertEquals(1, frames.size)
        return Codec.decode(frames.single())
    }

    @Test
    fun `every message comes back as it was sent`() {
        for (message in samples) assertEquals(message, roundTrip(message))
    }

    @Test
    fun `the samples hold one of every type, so a new message gets a round trip too`() {
        val types = with(Codec) {
            setOf(HELLO, BYE, PAIR_START, PAIR_KEY, PAIR_REVEAL, PAIR_CONFIRM, OPEN, READY,
                CONTROL, VOLUME, GET_HOME, GET_LIST, SEARCH, PLAY, PLAY_QUEUE_ITEM, GET_ART,
                NOW_PLAYING, HOME, LIST_PAGE, SEARCH_RESULTS, ART, DONE, FAILED, UNSUPPORTED)
        }
        assertEquals(types, samples.map { Codec.typeOf(it) }.toSet())
        assertEquals("type numbers are never shared", 24, types.size)
    }

    @Test
    fun `the link's own messages are its own, and each comes from the side that sends it`() {
        assertEquals(listOf(Codec.HELLO, Codec.PAIR_START, Codec.PAIR_KEY, Codec.PAIR_REVEAL, Codec.PAIR_CONFIRM, Codec.OPEN, Codec.READY),
            (1..40).filter { Codec.isLinkMessage(it) })
        assertEquals(Role.WATCH, Codec.senderOf(Codec.PAIR_START))
        assertEquals(Role.PHONE, Codec.senderOf(Codec.PAIR_KEY))
        assertEquals(Role.WATCH, Codec.senderOf(Codec.PAIR_REVEAL))
        assertEquals(Role.WATCH, Codec.senderOf(Codec.READY))
        assertNull(Codec.senderOf(Codec.PAIR_CONFIRM))
        assertNull(Codec.senderOf(Codec.OPEN))
        assertFalse("pairing is not a request the app answers", (Codec.PAIR_START..Codec.READY).any { Codec.isRequest(it) })
    }

    @Test
    fun `a byte field compares by content`() {
        assertEquals(Open(byteArrayOf(1, 2), byteArrayOf(3)), Open(byteArrayOf(1, 2), byteArrayOf(3)))
        assertTrue(Open(byteArrayOf(1, 2), byteArrayOf(3)) != Open(byteArrayOf(1, 2), byteArrayOf(4)))
        assertEquals(PairStart(byteArrayOf(7)).hashCode(), PairStart(byteArrayOf(7)).hashCode())
    }

    @Test
    fun `missing fields read as their defaults`() {
        val hello = roundTrip(Hello(Role.PHONE, 0, 0)) as Hello
        assertEquals(Hello(Role.PHONE, 0, 0, "", ""), hello)
        val nothing = roundTrip(NowPlaying(song = null)) as NowPlaying
        assertNull(nothing.song)
        assertNull(nothing.colors)
        assertEquals(1f, nothing.speed)
        assertEquals(Repeat.OFF, nothing.repeat)
        assertEquals(OutputKind.UNKNOWN, nothing.outputKind)
        assertEquals("", nothing.outputName)
        // A message of nothing but its type number: a Done with no id.
        assertEquals(Done(0), Codec.decode(Frame(byteArrayOf(Codec.DONE.toByte()))))
    }

    @Test
    fun `a song that is there but bare is not taken for no song`() {
        val bare = NowPlaying(song = Item(Ref(Ref.Kind.SONG), ""))
        assertEquals(bare, roundTrip(bare))
    }

    @Test
    fun `fields from a newer version are skipped`() {
        val newer = WireWriter().apply {
            int(90, 7)
            string(91, "a field this version has never heard of")
            message(92) { int(1, 3) }
        }.toByteArray()
        for (sample in samples) {
            val frame = Codec.encode(sample)
            assertEquals(sample, Codec.decode(Frame(frame.message + newer, frame.attachment)))
        }
    }

    @Test
    fun `a type from a newer version comes out as unknown, with the id to answer`() {
        val bytes = WireWriter().apply {
            varint(120)
            int(1, 42)
            string(2, "something new")
        }.toByteArray()
        assertEquals(UnknownMessage(120, 42), Codec.decode(Frame(bytes)))
    }

    @Test
    fun `an enum value from a newer version falls back`() {
        val control = WireWriter().apply {
            varint(Codec.CONTROL.toLong())
            int(1, 3)
            int(2, 999)
        }.toByteArray()
        assertEquals(Control(3, ControlAction.UNKNOWN), Codec.decode(Frame(control)))
        val nowPlaying = WireWriter().apply {
            varint(Codec.NOW_PLAYING.toLong())
            int(11, 7)
        }.toByteArray()
        assertEquals(Repeat.OFF, (Codec.decode(Frame(nowPlaying)) as NowPlaying).repeat)
    }

    @Test
    fun `a cover travels as the attachment, not inside the message`() {
        val cover = ByteArray(20_000) { it.toByte() }
        val frame = Codec.encode(Art(1, "art", 192, cover))
        assertArrayEquals(cover, frame.attachment)
        assertTrue(frame.message.size < 20)
        assertNull(Codec.encode(Done(1)).attachment)
    }

    @Test
    fun `a full page of rows fits in a frame many times over`() {
        val rows = (1..PAGE_SIZE).map {
            Item(Ref(Ref.Kind.SONG, "song-id-of-eleven-$it"), "A title long enough to be cut on any watch $it", "An artist with a long name", durationMs = 300_000, artId = "art-id-of-the-cover-$it")
        }
        val bytes = Frames.encode(Codec.encode(ListPage(1, Ref(Ref.Kind.PLAYLIST, "list"), "A playlist", total = 400, items = rows)))
        assertTrue("${bytes.size} bytes", bytes.size < Frames.MAX_LENGTH / 8)
    }

    @Test
    fun `an unknown message is never sent`() {
        try {
            Codec.encode(UnknownMessage(120, 1))
            throw AssertionError("encoded an unknown message")
        } catch (expected: IllegalArgumentException) {
        }
    }
}
