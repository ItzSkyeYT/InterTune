/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A playlist shared with its songs in the link (SharedPlaylistLink, option A of 20 Dec 2026): what Share writes is
 * what opens, in its order, songs from files included, and a link from anywhere else is read with care: only ids,
 * at most a thousand songs, names cut to their length with nothing in them that could make them read as another.
 */
class SharedPlaylistLinkTest {
    private val page = "https://intertune.app/s/"
    private val ids = listOf("dQw4w9WgXcQ", "BSTsnWoslP4", "3dT8Wm5oI_o", "kJQP7kiw5Fk", "fJ9rUzIMcZQ", "9bZkp7q19f0")

    private fun id(n: Int): String {
        // An id of 11 characters from a number, as many different ones as a test needs.
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        var x = n.toLong() * 2654435761L + 12345L
        return buildString { repeat(11) { append(alphabet[(x and 63).toInt()]); x = x ushr 6 xor (x * 31) } }
    }

    private fun keysOf(link: String) = link.substringAfter('#')

    @Test
    fun `a playlist of YouTube songs goes into the link and comes back the same`() {
        val playlist = SharedPlaylist("Road trip", ids.map { SharedSong.Id(it) })
        val link = SharedPlaylistLink.link(page, playlist)
        assertEquals("https://intertune.app/s/#t=Road%20trip&p=" + ids.joinToString(""), link)
        assertEquals(playlist, SharedPlaylistLink.read(keysOf(link)))
    }

    @Test
    fun `songs from files ride as their names, in their place among the others`() {
        val playlist = SharedPlaylist(
            "Mixed",
            listOf(
                SharedSong.File("Intro (demo)", "Me"),
                SharedSong.Id(ids[0]),
                SharedSong.File("Alors on danse (Radio Edit)", "Stromae", 208),
                SharedSong.Id(ids[1]),
                SharedSong.Id(ids[0]),
                SharedSong.File("Untitled", ""),
            ),
        )
        val link = SharedPlaylistLink.link(page, playlist)
        // p= last, so a chat that drops a full stop at the end of a link never cuts a name.
        assertTrue(link, link.substringAfter("&p=").matches(Regex("~${ids[0]}~${ids[1]}${ids[0]}~")))
        // A file's length rides with its name: without it YouTube Music's search is never sure of a song.
        assertTrue(link, "&f=Alors%20on%20danse%20%28Radio%20Edit%29~Stromae~208&" in link)
        assertTrue(link, "&f=Intro%20%28demo%29~Me&" in link)
        assertEquals(playlist, SharedPlaylistLink.read(keysOf(link)))
    }

    @Test
    fun `names with every awkward character come back as they were`() {
        for (name in listOf(
            "Rock & Roll = \"Live\" #1? 100%", "a~b~c", "Beyoncé · Déjà vu", "東京 ナイト", "مرحبا بالعالم", "🎸 Road trip 🚗",
            "Tab\tand + plus", "50% off & more=less", "A/B\\C", "'quotes' and <tags>",
        )) {
            val playlist = SharedPlaylist(name.replace('\t', ' '), listOf(SharedSong.File(name.replace('\t', ' '), name.replace('\t', ' ')), SharedSong.Id(ids[2])))
            val keys = SharedPlaylistLink.keys(playlist)
            // Nothing in a name can split the keys or a file's title from its artist.
            assertEquals(name, 3, keys.split('&').size)
            assertEquals(name, 1, keys.substringAfter("&f=").substringBefore('&').count { it == '~' })
            assertEquals(name, playlist, SharedPlaylistLink.read(keys))
        }
    }

    @Test
    fun `the page's own way of writing a link reads too`() {
        // URLSearchParams writes a space as +; a name may come escaped in lower case.
        assertEquals(
            SharedPlaylist("Road trip", listOf(SharedSong.Id(ids[0]))),
            SharedPlaylistLink.read("t=Road+trip&p=${ids[0]}"),
        )
        assertEquals(
            SharedPlaylist("Été", listOf(SharedSong.Id(ids[0]))),
            SharedPlaylistLink.read("t=%c3%89t%c3%a9&p=${ids[0]}"),
        )
        // The keys in another order, and a key nobody knows.
        assertEquals(
            SharedPlaylist("X", listOf(SharedSong.File("A", "B"), SharedSong.Id(ids[1]))),
            SharedPlaylistLink.read("p=~${ids[1]}&z=1&f=A~B&t=X"),
        )
        // Only the first of a key counts, as the page's URLSearchParams.get takes it.
        assertEquals(
            SharedPlaylist("First", listOf(SharedSong.Id(ids[0]))),
            SharedPlaylistLink.read("t=First&t=Second&p=${ids[0]}&p=${ids[1]}"),
        )
        // A ~ written as an escape by some copy is still the mark in p=.
        assertEquals(
            SharedPlaylist("", listOf(SharedSong.File("A", ""), SharedSong.Id(ids[0]))),
            SharedPlaylistLink.read("f=A&p=%7E${ids[0]}"),
        )
    }

    @Test
    fun `no name is an empty name, and a playlist needs a song`() {
        assertEquals(SharedPlaylist("", listOf(SharedSong.Id(ids[0]))), SharedPlaylistLink.read("p=${ids[0]}"))
        assertNull(SharedPlaylistLink.read("t=Empty&p="))
        assertNull(SharedPlaylistLink.read("t=Empty"))
        assertNull(SharedPlaylistLink.read(""))
        assertNull(SharedPlaylistLink.read(null))
        // A song's link, an album's: not a playlist's.
        assertNull(SharedPlaylistLink.read("v=${ids[0]}&t=Bohemian%20Rhapsody&a=Queen"))
        assertNull(SharedPlaylistLink.read("l=OLAK5uy_nHlcGzMzrlzyjd82XbcfULZKFjHuNNC_8&t=Five%20More%20Hours"))
        // Marks with no file behind them, or files with no title: nothing to open.
        assertNull(SharedPlaylistLink.read("t=X&p=~~~"))
        assertNull(SharedPlaylistLink.read("t=X&f=~Artist&p=~"))
    }

    @Test
    fun `something that is no id is no playlist`() {
        for (p in listOf(
            "dQw4w9WgXc!" + ids[1], "dQw4w9WgXcQ" + "BSTsnWos" + "~" + "lP4", "%41%42%43%44%45%46%47%48%49%4A%4B",
            "dQw4w9WgXcQ BSTsnWoslP4", "dQw4w9WgXcQ%20BSTsnWoslP4", "dQw4w9WgXcQ\u0000BSTsnWoslP4", "ＡＢＣＤＥＦＧＨＩＪＫ",
        )) {
            assertNull(p, SharedPlaylistLink.read("t=X&p=$p"))
        }
    }

    @Test
    fun `a file's length is a number of seconds up to a day, or none`() {
        fun seconds(written: String) = (SharedPlaylistLink.read("f=A~B~$written&p=~")!!.songs.single() as SharedSong.File).seconds
        assertEquals(208, seconds("208"))
        assertEquals(86400, seconds("86400"))
        for (bad in listOf("0", "-5", "86401", "9999999", "2e3", "3:28", "%32%30%38", "", "１２", "208~9")) {
            assertEquals(bad, if (bad == "208~9") 208 else 0, seconds(bad))
        }
        // Not sent when it is not one.
        for (n in listOf(0, -1, 86401)) {
            assertTrue("&f=A~B&" in SharedPlaylistLink.keys(SharedPlaylist("X", listOf(SharedSong.File("A", "B", n), SharedSong.Id(ids[0])))))
        }
    }

    @Test
    fun `a link cut short keeps the songs it still has whole`() {
        val full = SharedPlaylistLink.keys(SharedPlaylist("Long", ids.map { SharedSong.Id(it) }))
        val cut = full.dropLast(4)
        assertEquals(ids.dropLast(1).map { SharedSong.Id(it) }, SharedPlaylistLink.read(cut)?.songs)
    }

    @Test
    fun `a link carries a thousand songs at most, and no more is read from one`() {
        val many = (0 until 1500).map { SharedSong.Id(id(it)) }
        val keys = SharedPlaylistLink.keys(SharedPlaylist("Big", many))
        val read = SharedPlaylistLink.read(keys)!!
        assertEquals(SharedPlaylistLink.MAX_SONGS, read.songs.size)
        assertEquals(many.take(SharedPlaylistLink.MAX_SONGS), read.songs)
        // Written by hand with more, it is still a thousand.
        val handMade = "t=Big&p=" + (0 until 1500).joinToString("") { id(it) }
        assertEquals(SharedPlaylistLink.MAX_SONGS, SharedPlaylistLink.read(handMade)!!.songs.size)
        // As many marks, and files beside them.
        val marks = "t=Files&" + (0 until 3000).joinToString("&") { "f=Song$it~A" } + "&p=" + "~".repeat(3000)
        assertEquals(SharedPlaylistLink.MAX_SONGS, SharedPlaylistLink.read(marks)!!.songs.size)
    }

    @Test
    fun `a link longer than any chat app sends is not read at all`() {
        val huge = "t=" + "a".repeat(SharedPlaylistLink.MAX_KEYS) + "&p=" + ids[0]
        assertNull(SharedPlaylistLink.read(huge))
        assertTrue(SharedPlaylistLink.read("t=" + "a".repeat(1000) + "&p=" + ids[0]) != null)
    }

    @Test
    fun `names are cut to their length, never between the halves of an emoji`() {
        val long = SharedPlaylistLink.read("t=" + "a".repeat(500) + "&p=" + ids[0])!!
        assertEquals(SharedPlaylistLink.MAX_NAME, long.name.length)
        val emoji = SharedPlaylistLink.read("t=" + "a".repeat(199) + SharedPlaylistLink.encode("🎸🎸") + "&p=" + ids[0])!!
        assertEquals("a".repeat(199), emoji.name)
        assertFalse(emoji.name.any { Character.isSurrogate(it) })
        val file = SharedPlaylistLink.read("f=" + "t".repeat(300) + "~" + "r".repeat(300) + "&p=~")!!.songs.single() as SharedSong.File
        assertEquals(SharedPlaylistLink.MAX_FILE_PART, file.title.length)
        assertEquals(SharedPlaylistLink.MAX_FILE_PART, file.artist.length)
        // Sent, a name is cut the same way, so what is sent is what is read.
        val sent = SharedPlaylistLink.keys(SharedPlaylist("b".repeat(300), listOf(SharedSong.Id(ids[0]))))
        assertEquals("b".repeat(SharedPlaylistLink.MAX_NAME), SharedPlaylistLink.read(sent)!!.name)
    }

    @Test
    fun `no new line, control or direction character survives in a name`() {
        val read = SharedPlaylistLink.read(
            "t=" + SharedPlaylistLink.encode("Line one\nLine two\r\u0000\u0007 ‮evil‬ ⁦x⁩ ‏") +
                "&f=" + SharedPlaylistLink.encode("A‮b") + "~" + SharedPlaylistLink.encode("C\nD") + "&p=~",
        )!!
        assertEquals("Line one Line two evil x", read.name)
        assertEquals(SharedSong.File("Ab", "C D"), read.songs.single())
    }

    @Test
    fun `an escape that is not one, or bytes that are no text, never stop the link from opening`() {
        assertEquals("100% sure", SharedPlaylistLink.read("t=100%25%20sure&p=${ids[0]}")!!.name)
        assertEquals("50%", SharedPlaylistLink.read("t=50%&p=${ids[0]}")!!.name)
        assertEquals("%zz and %4", SharedPlaylistLink.read("t=%zz%20and%20%4&p=${ids[0]}")!!.name)
        assertEquals("�", SharedPlaylistLink.read("t=%FF&p=${ids[0]}")!!.name)
        // An emoji typed straight into a link, not escaped.
        assertEquals("🎸 jam", SharedPlaylistLink.read("t=🎸%20jam&p=${ids[0]}")!!.name)
    }

    @Test
    fun `songs past the thousandth are left out of what is sent, and the rest keep their order`() {
        val songs = (0 until 1002).map { if (it % 100 == 7) SharedSong.File("File $it", "") else SharedSong.Id(id(it)) }
        val read = SharedPlaylistLink.read(SharedPlaylistLink.keys(SharedPlaylist("Order", songs)))!!
        assertEquals(songs.take(SharedPlaylistLink.MAX_SONGS), read.songs)
    }

    @Test
    fun `a song with no id that YouTube could have, or a file with no title, is not sent`() {
        val read = SharedPlaylistLink.read(
            SharedPlaylistLink.keys(
                SharedPlaylist(
                    "Odd",
                    listOf(SharedSong.Id("LA1234567890123"), SharedSong.Id("short"), SharedSong.File("  ", "x"), SharedSong.Id(ids[3])),
                ),
            ),
        )!!
        assertEquals(listOf(SharedSong.Id(ids[3])), read.songs)
    }

    @Test
    fun `the app opens what Share sends, from the page's link or under its own scheme`() {
        val playlist = SharedPlaylist("Road trip", listOf(SharedSong.Id(ids[0]), SharedSong.File("Demo", "Me")))
        val link = SharedPlaylistLink.link(page, playlist)
        val opened = YouTubeLink.SharedList(playlist)
        assertEquals(opened, YouTubeLink.parse(link, lists = true))
        // As the share sheet sends it, its line above it.
        assertEquals(opened, YouTubeLink.parse("Road trip · 2 songs\n$link", lists = true))
        assertEquals(opened, YouTubeLink.parse(link.replace("https://intertune.app/s/", "https://www.intertune.app/s"), lists = true))
        // The share page's InterTune button: the app's own scheme, the same keys in the query.
        assertEquals(opened, YouTubeLink.parse("intertune://shared?" + SharedPlaylistLink.keys(playlist), lists = true))
        // Without the flag, nothing, as before.
        assertNull(YouTubeLink.parse(link, lists = false))
        assertNull(YouTubeLink.parse("intertune://shared?" + SharedPlaylistLink.keys(playlist), lists = false))
    }

    @Test
    fun `a song's or an album's link stays one, and nothing else opens a playlist`() {
        val keys = "t=X&p=${ids[0]}"
        assertEquals(YouTubeLink.Video(ids[1], null), YouTubeLink.parse("https://intertune.app/s/#v=${ids[1]}&$keys", lists = true))
        assertEquals(YouTubeLink.Video(ids[1], null), YouTubeLink.parse("https://intertune.app/s/v/${ids[1]}#$keys", lists = true))
        assertEquals(
            YouTubeLink.Playlist("OLAK5uy_nHlcGzMzrlzyjd82XbcfULZKFjHuNNC_8"),
            YouTubeLink.parse("https://intertune.app/s/#l=OLAK5uy_nHlcGzMzrlzyjd82XbcfULZKFjHuNNC_8&$keys", lists = true),
        )
        for (text in listOf(
            "https://intertune.app/#$keys", "https://intertune.app/wiki/#$keys", "https://intertune.app/s/?$keys",
            "https://example.org/s/#$keys", "intertune://s#$keys", "intertune://shared#$keys", "https://intertune.app/shared?$keys",
            "https://music.youtube.com/shared?$keys", "https://intertune.app/s/#t=X&p=${ids[0].take(5)}",
        )) assertNull(text, YouTubeLink.parse(text, lists = true))
    }

    @Test
    fun `about as long as the notes measured`() {
        // 30 songs and a short name, the link alone: 371 characters in link_lengths.py.
        val link = SharedPlaylistLink.link(page, SharedPlaylist("Road trip", (0 until 30).map { SharedSong.Id(id(it)) }))
        assertEquals(371, link.length)
    }
}
