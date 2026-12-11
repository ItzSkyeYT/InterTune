/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.models

import com.zionhuang.innertube.YouTube
import com.zionhuang.innertube.models.AlbumItem
import com.zionhuang.innertube.models.Artist
import com.zionhuang.innertube.models.ArtistItem
import com.zionhuang.innertube.models.PlaylistItem
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.models.WatchEndpoint
import com.zionhuang.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_ATV
import com.zionhuang.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_OMV
import com.zionhuang.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_PODCAST_EPISODE
import com.zionhuang.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_UGC
import com.zionhuang.innertube.pages.SearchSummary
import com.zionhuang.innertube.pages.SearchSummaryPage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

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

    private fun idsOf(section: SearchSummary) = section.items.map { it.id }

    private fun SearchSummaryPage.titled(title: String) = summaries.single { it.title == title }

    private fun text(name: String) = requireNotNull(javaClass.getResourceAsStream("/search/$name")) { "missing fixture $name" }
        .readBytes().decodeToString()

    /**
     * YouTube's own answer, asked as the app asks it, signed out, on 8 Dec 2026: on the Dell's emulator the
     * same morning the app showed exactly these results in this order (resources/search, its _fixture note).
     * Flat: a card with no heading (the music video, and the live one and two covers YouTube lists under it),
     * then one row per section, each labelled Song, Video, Artist, Album, Playlist, Episode or Profile.
     */
    private val sharpDressedMan by lazy { YouTube.decodeSearchSummary(text("sharp-dressed-man.json")) }

    private val musicVideo = "7wRHBLwpASw"
    private val topVideos = listOf(musicVideo, "mB3SOEsk3zw", "Eh9Q6BGGU50", "spJ-nQ1iiH0")
    private val remaster2008 = "PAyOcwZggnA"

    /**
     * YouTube's own answer for "Thunderstruck", asked the same way on 11 Dec 2026 (resources/search, its _fixture
     * note). The card is the music video, with three videos under it, and AC/DC's song leads the rows. His S25U,
     * signed in, showed T.N.T. on top that morning and AC/DC's song nowhere: his card's top result was that song,
     * which the card reader dropped (innertube's TopResultCardTest).
     */
    private val thunderstruck by lazy { YouTube.decodeSearchSummary(text("thunderstruck.json")) }

    private val thunderstruckVideos = listOf("v2AC41dglnM", "n_GFN3a0yj0", "e4Ao-iNPPUc", "Af0P6XEkI7Y")
    private val acdcThunderstruck = "lhg9bYNLvOg"

    /** The top result YouTube's card names in a saved answer: what a tap on the card plays. */
    private fun cardTopOf(name: String): String {
        val contents = Json.parseToJsonElement(text(name)).jsonObject["contents"]!!.jsonObject["tabbedSearchResultsRenderer"]!!
            .jsonObject["tabs"]!!.jsonArray[0].jsonObject["tabRenderer"]!!.jsonObject["content"]!!
            .jsonObject["sectionListRenderer"]!!.jsonObject["contents"]!!.jsonArray
        val card = contents.first { "musicCardShelfRenderer" in it.jsonObject }.jsonObject["musicCardShelfRenderer"]!!.jsonObject
        return card["onTap"]!!.jsonObject["watchEndpoint"]!!.jsonObject["videoId"]!!.jsonPrimitive.content
    }

    @Test
    fun `the real answer for sharp dressed man parses as his phone showed it, videos on top`() {
        val sent = sharpDressedMan
        val top = sent.summaries.first()
        assertEquals("", top.title)
        assertEquals(topVideos, idsOf(top))
        assertTrue(top.items.all { it is SongItem && it.isVideoSong })
        // The rows YouTube labels Song, and only those, are the Songs: the 2008 Remaster first. The uploads
        // it labels Video (RetroTVCentral, Daryl Hall, Mercury Studios) were among them.
        assertEquals(listOf(remaster2008, "uE8bHvumxbc", "bSt4myecN_c", "yPsYZ1uzM9A", "c_gLjh6aZ6k"), idsOf(sent.titled(SearchSummary.SONGS)))
        assertEquals(listOf("X_5YJoMNmXc", "nzYPXxuCTHs", "0_EFdod4YDo"), idsOf(sent.titled(SearchSummary.VIDEOS)))
        assertTrue(sent.titled(SearchSummary.EPISODES).items.all { (it as SongItem).musicVideoType == MUSIC_VIDEO_TYPE_PODCAST_EPISODE })
    }

    @Test
    fun `searching sharp dressed man opens on its songs, the 2008 Remaster first`() {
        val sent = sharpDressedMan
        val out = sent.songsFirst()
        assertEquals(SearchSummary.SONGS, out.summaries[0].title)
        assertEquals(remaster2008, out.summaries[0].items.first().id)
        assertTrue(out.summaries[0].items.all { it is SongItem && !it.isVideoSong })
        // The top result's videos come just under the songs, the music video first, then YouTube's other videos.
        assertEquals(SearchSummary.VIDEOS, out.summaries[1].title)
        assertEquals(topVideos + idsOf(sent.titled(SearchSummary.VIDEOS)), idsOf(out.summaries[1]))
        // Every other section where it was, as it was.
        val others = sent.summaries.filter { it.title !in listOf("", SearchSummary.SONGS, SearchSummary.VIDEOS) }
        assertTrue(others.isNotEmpty())
        assertEquals(others, out.summaries.drop(2))
    }

    @Test
    fun `nothing of either real answer is lost, and each section keeps YouTube's order`() {
        for (sent in listOf(sharpDressedMan, thunderstruck)) {
            val out = sent.songsFirst()
            val asSent = sent.summaries.flatMap { idsOf(it) }
            val shown = out.summaries.flatMap { idsOf(it) }
            assertEquals(asSent.size, shown.size)
            assertEquals(asSent.toSet(), shown.toSet())
            for (section in out.summaries) {
                val places = idsOf(section).map { asSent.indexOf(it) }
                assertEquals("${section.title} in YouTube's order", places.sorted(), places)
            }
        }
    }

    @Test
    fun `in both real answers the card's own top result leads, with what YouTube lists under it after it in order`() {
        for ((name, sent) in listOf("sharp-dressed-man.json" to sharpDressedMan, "thunderstruck.json" to thunderstruck)) {
            val top = sent.summaries.first()
            assertEquals(name, cardTopOf(name), top.items.first().id)
            // Wherever the top section's items go, the card's top result is still first among them.
            val out = sent.songsFirst()
            val there = out.summaries.single { section -> section.items.any { it.id == cardTopOf(name) } }
            assertEquals(name, idsOf(top), idsOf(there).take(top.items.size))
        }
    }

    @Test
    fun `the real answer for Thunderstruck parses with the music video on top and AC-DC's song leading the songs`() {
        val sent = thunderstruck
        val top = sent.summaries.first()
        assertEquals("", top.title)
        assertEquals(thunderstruckVideos, idsOf(top))
        assertTrue(top.items.all { it is SongItem && it.isVideoSong })
        // T.N.T. is a row of its own here, third of the songs.
        assertEquals(
            listOf(acdcThunderstruck, "ezDGKWQhHqM", "NhsK5WExrnE", "GL56LY6fE0E", "wP1J13GrEDc"),
            idsOf(sent.titled(SearchSummary.SONGS)),
        )
        assertEquals(listOf("skwZ5MQ7CfE", "VcByktP-mdE", "wlDlQquwxZk"), idsOf(sent.titled(SearchSummary.VIDEOS)))
    }

    @Test
    fun `searching Thunderstruck opens on AC-DC's Thunderstruck, the music video leading the videos`() {
        val sent = thunderstruck
        val out = sent.songsFirst()
        assertEquals(SearchSummary.SONGS, out.summaries[0].title)
        assertEquals(acdcThunderstruck, out.summaries[0].items.first().id)
        assertEquals(SearchSummary.VIDEOS, out.summaries[1].title)
        assertEquals(thunderstruckVideos + idsOf(sent.titled(SearchSummary.VIDEOS)), idsOf(out.summaries[1]))
    }

    @Test
    fun `a song on top stays first, the song and videos YouTube lists under it after it as sent`() {
        // His card for Thunderstruck as his screen of 11 Dec gives it away: AC/DC's song, then T.N.T. and three
        // videos; Artists before Songs, since YouTube left the top result out of the rows.
        val sent = SearchSummaryPage(listOf(
            SearchSummary("", listOf(song("thunderstruck"), song("tnt"), video("riverplate"), video("seagulls"), video("donington"))),
            SearchSummary("Artists", listOf(artist)),
            SearchSummary("Songs", listOf(song("loveday"), song("rumac"))),
        ))
        assertSame(sent, sent.songsFirst())
    }

    @Test
    fun `only the All page is reordered, never a chip's results`() {
        val model = File("src/main/java/com/dd3boh/outertune/viewmodels/OnlineSearchViewModel.kt").readText()
        assertEquals(1, Regex("""\.songsFirst\(\)""").findAll(model).count())
        assertTrue(model.substringAfter("private fun showSummary()").substringBefore("private fun showItems").contains(".songsFirst()"))
        assertFalse(model.substringAfter("private fun showItems").substringBefore("private fun showAll").contains("songsFirst"))
    }

    @Test
    fun `a top section of nothing but videos moves under the songs`() {
        // "sharp dressed man" on his S25U: the music video, a live one and a cover up top, the songs below.
        val sent = SearchSummaryPage(listOf(
            SearchSummary("", listOf(video("mv"), video("live", MUSIC_VIDEO_TYPE_UGC), video("cover"))),
            SearchSummary("Songs", listOf(song("one"), song("two", type = null))),
            SearchSummary("Albums", listOf(album("al"))),
        ))
        val out = sent.songsFirst()
        // With no heading, under the songs they would read as more songs: they are the Videos.
        assertEquals(listOf("Songs", "Videos", "Albums"), out.summaries.map { it.title })
        // YouTube's order inside each section, and nothing dropped.
        assertEquals(listOf(listOf("one", "two"), listOf("mv", "live", "cover"), listOf("al")), ids(out))
    }

    @Test
    fun `a titled top section of videos keeps its title under the songs`() {
        // The older answer in shelves, whose top result card has a heading of its own.
        val sent = SearchSummaryPage(listOf(
            SearchSummary("Top result", listOf(video("mv"))),
            SearchSummary("Songs", listOf(song("one"))),
            SearchSummary("Videos", listOf(video("more"))),
        ))
        val out = sent.songsFirst()
        assertEquals(listOf("Songs", "Top result", "Videos"), out.summaries.map { it.title })
        assertEquals(listOf(listOf("one"), listOf("mv"), listOf("more")), ids(out))
    }

    @Test
    fun `an artist, an album or a playlist on top is what was searched for and stays`() {
        val songs = SearchSummary("Songs", listOf(song("one")))
        for (top in listOf(artist, album("al"), playlist("pl"))) {
            val sent = SearchSummaryPage(listOf(SearchSummary("Top result", listOf(top)), songs))
            assertSame(sent, sent.songsFirst())
            val flat = SearchSummaryPage(listOf(SearchSummary("", listOf(top, video("mv"))), songs))
            assertSame(flat, flat.songsFirst())
        }
    }

    @Test
    fun `a song YouTube lists under a music video on top never goes above it`() {
        // The top section mixing songs and videos used to list its songs first, above the top result.
        val sent = SearchSummaryPage(listOf(
            SearchSummary("", listOf(video("mv"), song("one"), video("live", MUSIC_VIDEO_TYPE_UGC), song("two", type = null))),
            SearchSummary("Songs", listOf(song("three"))),
        ))
        assertSame(sent, sent.songsFirst())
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
        assertEquals(sent.summaries.flatMap { it.items }.map { it.id }.toSet(), out.summaries.flatMap { it.items }.map { it.id }.toSet())
        assertEquals(sent.summaries.sumOf { it.items.size }, out.summaries.sumOf { it.items.size })
        // The songs move, a section of videos is not taken for one, and the top's videos lead the other videos.
        assertEquals(listOf("Songs", "Videos"), out.summaries.map { it.title })
        assertEquals(listOf(listOf("one"), listOf("mv", "live", "more")), ids(out))
    }

    @Test
    fun `a section of podcast episodes is not taken for the songs`() {
        val sent = SearchSummaryPage(listOf(
            SearchSummary("", listOf(video("mv"))),
            SearchSummary("Episodes", listOf(song("ep", MUSIC_VIDEO_TYPE_PODCAST_EPISODE))),
            SearchSummary("Songs", listOf(song("one"))),
        ))
        assertEquals(listOf("Songs", "Videos", "Episodes"), sent.songsFirst().summaries.map { it.title })
    }
}
