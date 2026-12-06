/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.models

import com.zionhuang.innertube.models.AlbumItem
import com.zionhuang.innertube.models.Artist
import com.zionhuang.innertube.models.ArtistItem
import com.zionhuang.innertube.models.PlaylistItem
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.models.WatchEndpoint
import com.zionhuang.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_ATV
import com.zionhuang.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_OMV
import com.zionhuang.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_UGC
import com.zionhuang.innertube.pages.SearchSummary
import com.zionhuang.innertube.pages.SearchSummaryPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** The All page of a search opening on songs rather than on the top section's videos (SongsFirst.kt). */
class SongsFirstTest {

    private fun song(id: String, type: String? = MUSIC_VIDEO_TYPE_ATV) =
        SongItem(id = id, title = id, artists = listOf(Artist("A", null)), thumbnail = "", musicVideoType = type)

    private fun video(id: String, type: String = MUSIC_VIDEO_TYPE_OMV) = song(id, type)

    private fun album(id: String) = AlbumItem(browseId = id, playlistId = "OLAK$id", title = id, artists = null, thumbnail = "")

    private fun playlist(id: String) = PlaylistItem(
        id = id, title = id, author = null, songCountText = null, thumbnail = "",
        playEndpoint = WatchEndpoint(playlistId = id), shuffleEndpoint = WatchEndpoint(playlistId = id), radioEndpoint = null,
    )

    private val artist = ArtistItem(id = "UC1", title = "A", thumbnail = null, shuffleEndpoint = null, radioEndpoint = null)

    private fun ids(page: SearchSummaryPage) = page.summaries.map { section -> section.items.map { it.id } }

    @Test
    fun `a top section of nothing but videos moves under the songs`() {
        // "sharp dressed man" on his S25U: the music video, a live one and a cover up top, the songs below.
        val sent = SearchSummaryPage(listOf(
            SearchSummary("", listOf(video("mv"), video("live", MUSIC_VIDEO_TYPE_UGC), video("cover"))),
            SearchSummary("Songs", listOf(song("one"), song("two", type = null))),
            SearchSummary("Albums", listOf(album("al"))),
        ))
        val out = sent.songsFirst()
        assertEquals(listOf("Songs", "", "Albums"), out.summaries.map { it.title })
        // YouTube's order inside each section, and nothing dropped.
        assertEquals(listOf(listOf("one", "two"), listOf("mv", "live", "cover"), listOf("al")), ids(out))
    }

    @Test
    fun `an artist, an album or a playlist on top is what was searched for and stays`() {
        val songs = SearchSummary("Songs", listOf(song("one")))
        for (top in listOf(artist, album("al"), playlist("pl"))) {
            val sent = SearchSummaryPage(listOf(SearchSummary("Top result", listOf(top)), songs))
            assertSame(sent, sent.songsFirst())
        }
    }

    @Test
    fun `a top section mixing songs and videos lists its songs first`() {
        val sent = SearchSummaryPage(listOf(
            SearchSummary("", listOf(video("mv"), song("one"), video("live", MUSIC_VIDEO_TYPE_UGC), song("two", type = null))),
            SearchSummary("Songs", listOf(song("three"))),
        ))
        val out = sent.songsFirst()
        // The top section's own songs lead it; the sections stay where they were.
        assertEquals(listOf(listOf("one", "two", "mv", "live"), listOf("three")), ids(out))
        assertEquals(listOf("", "Songs"), out.summaries.map { it.title })
    }

    @Test
    fun `a page already opening on songs is left alone`() {
        val sent = SearchSummaryPage(listOf(
            SearchSummary("Songs", listOf(song("one"))),
            SearchSummary("Videos", listOf(video("mv"))),
        ))
        assertSame(sent, sent.songsFirst())
    }

    @Test
    fun `videos on top with no songs section to move stay as sent`() {
        val sent = SearchSummaryPage(listOf(
            SearchSummary("", listOf(video("mv"))),
            SearchSummary("Albums", listOf(album("al"))),
        ))
        assertSame(sent, sent.songsFirst())
    }

    @Test
    fun `no item is dropped and none is added, whichever section moves`() {
        val sent = SearchSummaryPage(listOf(
            SearchSummary("", listOf(video("mv"), video("live", MUSIC_VIDEO_TYPE_UGC))),
            SearchSummary("Songs", listOf(song("one"))),
            SearchSummary("Videos", listOf(video("more"))),
        ))
        val out = sent.songsFirst()
        assertEquals(sent.summaries.size, out.summaries.size)
        assertEquals(sent.summaries.flatMap { it.items }.map { it.id }.toSet(), out.summaries.flatMap { it.items }.map { it.id }.toSet())
        // The songs move, a section of videos is not taken for one.
        assertEquals(listOf("Songs", "", "Videos"), out.summaries.map { it.title })
    }
}
