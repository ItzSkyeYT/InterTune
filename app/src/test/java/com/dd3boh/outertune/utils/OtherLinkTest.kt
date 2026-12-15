/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import com.dd3boh.outertune.migration.ImportedTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/** Songs shared from other music services (OtherLink, Unreleased.SHARE_ANY_LINK): the link read, then what each service says. */
class OtherLinkTest {
    private fun sample(name: String) = File("src/test/resources/share-any/$name").readText()

    @Test
    fun `a song's link from each service, found in what was shared`() {
        val links = mapOf(
            "https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC?si=a1b2c3" to OtherLink.Spotify("4uLU6hMCjMI75M1A2tKUQC"),
            "Écoute ça https://open.spotify.com/intl-fr/track/4uLU6hMCjMI75M1A2tKUQC !" to OtherLink.Spotify("4uLU6hMCjMI75M1A2tKUQC"),
            "https://music.apple.com/fr/album/never-gonna-give-you-up/1559523357?i=1559523359" to OtherLink.Apple("1559523359", "fr"),
            "https://music.apple.com/us/album/x/1559523357?l=en&i=1559523359" to OtherLink.Apple("1559523359", "us"),
            "https://music.apple.com/us/song/never-gonna-give-you-up/1559523359" to OtherLink.Apple("1559523359", "us"),
            "Listen to Never Gonna Give You Up by Rick Astley on Deezer https://www.deezer.com/fr/track/781592622" to OtherLink.Deezer("781592622"),
            "https://soundcloud.com/forss/flickermood?utm_source=clipboard" to OtherLink.SoundCloud("forss/flickermood"),
            "https://tidal.com/browse/track/1781887" to OtherLink.Tidal("1781887"),
            "https://listen.tidal.com/track/1781887?u" to OtherLink.Tidal("1781887"),
            "https://music.amazon.com/albums/B095KTN1M1?trackAsin=B095KTGQM7" to OtherLink.Unreadable,
            "https://spotify.link/aBcD1234" to OtherLink.Short("https://spotify.link/aBcD1234"),
            "Écoute sur Deezer https://link.deezer.com/s/31abcdEF" to OtherLink.Short("https://link.deezer.com/s/31abcdEF"),
            "https://on.soundcloud.com/AbCdE" to OtherLink.Short("https://on.soundcloud.com/AbCdE"),
        )
        for ((text, link) in links) assertEquals(text, link, OtherLink.parse(text))
    }

    @Test
    fun `nothing that isn't a song of another service`() {
        for (text in listOf(
            "", "hello", "https://www.youtube.com/watch?v=dQw4w9WgXcQ", "https://music.youtube.com/watch?v=dQw4w9WgXcQ",
            "https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M", "https://open.spotify.com/album/1A2GTWGtFfWp7KSQTwWOyo",
            "https://music.apple.com/fr/album/x/1559523357", "https://soundcloud.com/forss", "https://soundcloud.com/forss/likes",
            "https://soundcloud.com/forss/sets/a-set", "https://music.amazon.com/albums/B095KTN1M1", "https://spotify.link/",
            "https://example.com/track/123", "https://evil.example/?u=https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC",
            "open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC",
        )) assertNull(text, OtherLink.parse(text))
    }

    @Test
    fun `what each service says of its song`() {
        assertEquals(ImportedTrack("Never Gonna Give You Up", listOf("Rick Astley"), durationSeconds = 213), OtherSong.fromSpotifyEmbed(sample("spotify-embed.html")))
        assertEquals(
            ImportedTrack("Never Gonna Give You Up", listOf("Rick Astley"), album = "3 Originals", durationSeconds = 214),
            OtherSong.fromAppleLookup(sample("apple-lookup.json")),
        )
        val deezer = OtherSong.fromDeezer(sample("deezer-track.json"))!!
        assertEquals("Never Gonna Give You Up", deezer.title)
        assertEquals(listOf("Rick Astley"), deezer.artists)
        assertEquals(213, deezer.durationSeconds)
        assertEquals("GBARL9300135", deezer.isrc)
        assertEquals(ImportedTrack("Flickermood", listOf("Forss"), durationSeconds = 213), OtherSong.fromSoundCloudPage(sample("soundcloud-page.html")))
        assertEquals(ImportedTrack("Billie Jean", listOf("Michael Jackson")), OtherSong.fromTidalPage(sample("tidal-page.html")))
    }

    @Test
    fun `a service that says nothing, or something else, gives no song`() {
        assertNull(OtherSong.fromSpotifyEmbed("<html>nothing</html>"))
        assertNull(OtherSong.fromSpotifyEmbed("""<script id="__NEXT_DATA__" type="application/json">{"broken":</script>"""))
        assertNull(OtherSong.fromAppleLookup("""{"resultCount":0,"results":[]}"""))
        assertNull(OtherSong.fromDeezer("""{"error":{"type":"DataException","message":"no data","code":800}}"""))
        assertNull(OtherSong.fromTidalPage("<html><head></head></html>"))
        // A Tidal page with no description: its title split at the first dash.
        assertEquals(ImportedTrack("Halo", listOf("Beyoncé")), OtherSong.fromTidalPage("""<meta property="og:title" content="Beyonc&#233; - Halo">"""))
    }

    @Test
    fun `nothing is asked of a service in between, and a short link may lead only to the services' own hosts`() {
        val code = File("src/main/java/com/dd3boh/outertune/utils/OtherLink.kt").readText()
        for (host in listOf("song.link", "odesli", "songwhip", "linkfire")) assertEquals(host, false, host in code.lowercase())
        assertEquals(true, ".followRedirects(false)" in code)
        // Followed by hand, and only while they stay on the link's own service.
        assertEquals(true, "if (siteOf(hostOf(to)) != siteOf(hostOf(url))) return@runCatching null" in code)
    }
}
