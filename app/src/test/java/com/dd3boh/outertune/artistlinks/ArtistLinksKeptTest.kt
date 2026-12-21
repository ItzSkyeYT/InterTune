/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.artistlinks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** What MusicBrainz said, kept on the phone: a month for an artist with links, a day for one with none (ArtistLinksKept). */
class ArtistLinksKeptTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file by lazy { File(folder.root, "cache/artist-links.json") }
    private var now = 1_797_857_256_000L
    private fun opened() = ArtistLinksKept(file) { now }

    private val day = 24L * 60 * 60 * 1000
    private val subFocus = ArtistChannels.of("UC5voZL17OfUOvy8EcCGHZog", null)
    private val links = ArtistLinks("8cf49f40-b8fe-4a63-b4ea-f922d6145bb4", listOf(ArtistLink(LinkPlace.WEBSITE, "http://www.subfocus.com/"), ArtistLink(LinkPlace.X, "https://twitter.com/subfocus")))

    private fun channel(n: Int) = ArtistChannels.of("UC" + n.toString().padStart(22, '0'), null)

    @Test
    fun `an answer is the same after the app is closed, for thirty days`() {
        assertNull("nothing kept yet, and no file", opened().of(subFocus))
        opened().keep(subFocus, links)
        assertEquals(links, opened().of(subFocus))
        now += 30 * day - 1
        assertEquals(links, opened().of(subFocus))
        now += 1
        assertNull(opened().of(subFocus))
    }

    @Test
    fun `an artist with no links is asked for again the next day, known there or not`() {
        for (none in listOf(ArtistLinks.NONE, ArtistLinks(links.artist, emptyList()))) {
            opened().keep(subFocus, none)
            now += day - 1
            assertEquals(none, opened().of(subFocus))
            now += 1
            assertNull(opened().of(subFocus))
        }
    }

    @Test
    fun `a clock set back asks again, it doesn't keep an answer for years`() {
        opened().keep(subFocus, links)
        now -= day
        assertNull(opened().of(subFocus))
    }

    @Test
    fun `an artist opened to add a link is asked for again the next time, and nobody else`() {
        val kept = opened()
        kept.keep(subFocus, links)
        kept.keep(channel(1), links)
        kept.forget(subFocus)
        kept.forget(channel(2))
        assertNull(opened().of(subFocus))
        assertEquals(links, opened().of(channel(1)))
    }

    @Test
    fun `the Subscribe button's channel is part of whose answer it is`() {
        // Opened from the library, with the page's id alone, nobody was found: with both, somebody may be.
        opened().keep(subFocus, ArtistLinks.NONE)
        assertNull(opened().of(ArtistChannels.of("UC5voZL17OfUOvy8EcCGHZog", "UCLkAepWjdylmXSltofFvsYQ")))
    }

    @Test
    fun `the oldest answers make room`() {
        val kept = opened()
        repeat(ArtistLinksKept.MOST + 5) { kept.keep(channel(it), links); now++ }
        // One kept again is the newest.
        kept.keep(channel(5), links)
        kept.keep(channel(900), links)
        val again = opened()
        assertNull(again.of(channel(4)))
        assertEquals(links, again.of(channel(5)))
        assertNull(again.of(channel(6)))
        assertEquals(links, again.of(channel(900)))
        assertTrue("${file.length()} bytes", file.length() < 250_000)
    }

    @Test
    fun `a file that can't be read is an artist asked for again`() {
        file.parentFile!!.mkdirs()
        for (broken in listOf("", "[]", "{\"UC\"", """{"UC5voZL17OfUOvy8EcCGHZog":{"at":"x"}}""", """{"UC5voZL17OfUOvy8EcCGHZog":7}""")) {
            file.writeText(broken)
            assertNull(broken, opened().of(subFocus))
        }
        opened().keep(subFocus, links)
        assertEquals(links, opened().of(subFocus))
        assertTrue("nothing half written is left behind", file.parentFile!!.list()!!.toList() == listOf(file.name))
    }

    @Test
    fun `a place that an update no longer has is left out, and the others stay`() {
        opened().keep(subFocus, links)
        file.writeText(file.readText().replace("\"X\"", "\"ORKUT\""))
        assertEquals(links.copy(links = links.links.take(1)), opened().of(subFocus))
    }
}
