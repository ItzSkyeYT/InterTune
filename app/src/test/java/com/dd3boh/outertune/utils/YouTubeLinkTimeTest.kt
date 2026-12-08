/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Where a YouTube link starts its video (YouTubeLink.startIn, Unreleased.YOUTUBE_LINKS): "Play from 1:30" in the song's
 * menu. YouTube writes the time as t= in a watch or youtu.be link (90, 90s, 1m30s, 1h2m3s), start= in an embed,
 * time_continue= where a video went on from a page, and #t= after the address. The share page's #t= is the song's name,
 * never a time. And the first web address in some words (YouTubeLink.webAddressIn), and the one a link that opens nothing
 * is told by (YouTubeLink.notOpenedIn), never on the app's own site.
 */
class YouTubeLinkTimeTest {
    private val id = "3dT8Wm5oI_o"

    @Test
    fun `every way YouTube writes a time`() {
        for ((link, seconds) in listOf(
            "https://www.youtube.com/watch?v=$id&t=754" to 754,
            "https://www.youtube.com/watch?v=$id&t=754s" to 754,
            "https://www.youtube.com/watch?v=$id&t=12m34s" to 754,
            "https://www.youtube.com/watch?v=$id&t=1h2m3s" to 3723,
            "https://www.youtube.com/watch?v=$id&t=1h" to 3600,
            "https://www.youtube.com/watch?v=$id&t=2m" to 120,
            "https://www.youtube.com/watch?t=90&v=$id" to 90,
            "https://youtube.com/watch?v=$id&t=90" to 90,
            "https://m.youtube.com/watch?v=$id&t=90" to 90,
            "https://music.youtube.com/watch?v=$id&t=90" to 90,
            "https://youtu.be/$id?t=90" to 90,
            "https://youtu.be/$id?si=AbCdEfGhIjKlMnOp&t=90" to 90,
            "https://www.youtube.com/embed/$id?start=90" to 90,
            "https://www.youtube.com/watch?v=$id&time_continue=90" to 90,
            "https://www.youtube.com/watch?v=$id#t=1m30s" to 90,
            "https://www.youtube.com/shorts/$id?t=5" to 5,
            "https://www.youtube.com/live/$id?t=600" to 600,
            "vnd.youtube:$id?t=90" to 90,
            "vnd.youtube://$id?t=90" to 90,
            "vnd.youtube://www.youtube.com/watch?v=$id&t=90" to 90,
        )) {
            assertEquals(link, seconds, YouTubeLink.startIn(link))
        }
    }

    @Test
    fun `a time in a link shared with words around it`() {
        assertEquals(754, YouTubeLink.startIn("The lecture, from the good part: https://youtu.be/$id?t=754."))
        assertEquals(90, YouTubeLink.startIn("(https://www.youtube.com/watch?v=$id&t=1m30s)"))
    }

    @Test
    fun `t= before start= before time_continue=, and the address's own before the #`() {
        assertEquals(10, YouTubeLink.startIn("https://www.youtube.com/watch?v=$id&start=20&t=10&time_continue=30"))
        assertEquals(20, YouTubeLink.startIn("https://www.youtube.com/watch?v=$id&start=20&time_continue=30"))
        assertEquals(10, YouTubeLink.startIn("https://www.youtube.com/watch?v=$id&t=10#t=40"))
    }

    @Test
    fun `no time, a time of nothing, a time that is none, and one over a day give none`() {
        for (link in listOf(
            "https://www.youtube.com/watch?v=$id",
            "https://youtu.be/$id",
            "https://www.youtube.com/watch?v=$id&t=0",
            "https://www.youtube.com/watch?v=$id&t=0s",
            "https://www.youtube.com/watch?v=$id&t=",
            "https://www.youtube.com/watch?v=$id&t=abc",
            "https://www.youtube.com/watch?v=$id&t=-30",
            "https://www.youtube.com/watch?v=$id&t=1.5",
            "https://www.youtube.com/watch?v=$id&t=1:30",
            "https://www.youtube.com/watch?v=$id&t=s",
            "https://www.youtube.com/watch?v=$id&t=86401",
            "https://www.youtube.com/watch?v=$id&t=25h",
            "https://www.youtube.com/watch?v=$id&t=9999999999",
            "https://www.youtube.com/watch?v=$id&tt=90",
        )) {
            assertNull(link, YouTubeLink.startIn(link))
        }
        assertEquals(86400, YouTubeLink.startIn("https://www.youtube.com/watch?v=$id&t=86400"))
    }

    @Test
    fun `the share page's #t= is the song's name, and the app's own links carry no time`() {
        for (page in AddressBook.sharePages) {
            assertNull(page, YouTubeLink.startIn("${page}v/$id#t=90"))
            assertNull(page, YouTubeLink.startIn("${page}v/$id#t=Lecture%201&a=MIT"))
            assertNull(page, YouTubeLink.startIn("$page#v=$id&t=90"))
        }
        assertNull(YouTubeLink.startIn("intertune://watch?v=$id&t=90"))
        assertNull(YouTubeLink.startIn("intertune://play?v=$id&t=90"))
    }

    @Test
    fun `what isn't a link that opens something has no time`() {
        for (text in listOf("t=90", "lecture t=90", "https://example.com/watch?v=$id&t=90", "https://vimeo.com/90?t=90", "")) {
            assertNull(text, YouTubeLink.startIn(text))
        }
    }

    @Test
    fun `a link's time changes nothing of what it opens`() {
        assertEquals(YouTubeLink.Video(id, null), YouTubeLink.parse("https://youtu.be/$id?t=754"))
        assertEquals(YouTubeLink.Video(id, "PLUl4u3cNGP63"), YouTubeLink.parse("https://www.youtube.com/watch?v=$id&list=PLUl4u3cNGP63&t=90"))
    }

    @Test
    fun `the first web address in some words`() {
        assertEquals("https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC", YouTubeLink.webAddressIn("Listen: https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC."))
        assertEquals("https://www.youtube.com/@LofiGirl", YouTubeLink.webAddressIn("https://www.youtube.com/@LofiGirl"))
        assertEquals("https://www.youtube.com/results?search_query=lofi", YouTubeLink.webAddressIn("  https://www.youtube.com/results?search_query=lofi  "))
        assertEquals("http://example.com/a", YouTubeLink.webAddressIn("(http://example.com/a) and https://example.org/b"))
        for (words in listOf("lofi hip hop", "youtube.com/watch?v=$id", "vnd.youtube:$id", "intertune://watch?v=$id", "")) {
            assertNull(words, YouTubeLink.webAddressIn(words))
        }
    }

    @Test
    fun `a web address that opens nothing is told so, and the app's own site never is`() {
        for (text in listOf(
            "https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC", "https://www.youtube.com/@LofiGirl",
            "https://www.youtube.com/results?search_query=lofi", "Read this: https://news.example.com/story.",
        )) {
            assertEquals(text, YouTubeLink.webAddressIn(text), YouTubeLink.notOpenedIn(text))
        }
        // Its share page and its rooms are the app's to open, a broken invite too, and the rest of its site is left alone.
        for (own in listOf(
            "https://intertune.app/", "https://www.intertune.app/privacy", "https://intertune.app/together/#NOPE",
            "https://INTERTUNE.app/together/#K7QXM2PA9DTZ", "Join my room on InterTune:\nhttps://intertune.app/together/#K7QXM2PA9DTZ",
        )) {
            assertNull(own, YouTubeLink.notOpenedIn(own))
        }
        // By the host, not the start of it.
        assertEquals("https://intertune.app.example.com/x", YouTubeLink.notOpenedIn("https://intertune.app.example.com/x"))
        // Where the address book says the site is.
        assertNull(YouTubeLink.notOpenedIn("https://new.example/together/#K7QX", ownPages = listOf("https://new.example/s/")))
        assertEquals("https://intertune.app/", YouTubeLink.notOpenedIn("https://intertune.app/", ownPages = listOf("https://new.example/s/")))
        for (words in listOf("lofi hip hop", "youtube.com/watch?v=$id", "")) assertNull(words, YouTubeLink.notOpenedIn(words))
    }
}
