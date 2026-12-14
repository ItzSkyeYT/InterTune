/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.zionhuang.innertube

import com.zionhuang.innertube.models.AlbumItem
import com.zionhuang.innertube.models.ArtistItem
import com.zionhuang.innertube.models.MusicCardShelfRenderer
import com.zionhuang.innertube.models.PlaylistItem
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_ATV
import com.zionhuang.innertube.models.YTItem
import com.zionhuang.innertube.pages.SearchSummaryPage
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The top result of a search is read from YouTube's card whatever part of the card is missing
 * (SearchSummaryPage.fromMusicCardShelfRenderer). Offline.
 *
 * "Thunderstruck" on his S25U, 11 Dec 2026: the card's own song, AC/DC's Thunderstruck, was
 * dropped, and only the few things YouTube lists under it showed, T.N.T. first. YouTube leaves the
 * top result out of the rows below the card (none of eight saved answers repeats it), so a dropped
 * card loses the song for good. His answer was asked signed in and is not here; signed out,
 * YouTube's card for "Thunderstruck" is the music video, which was read all along.
 *
 * The cards are YouTube's own, signed out (resources/search/card-*.json, each with its _fixture
 * note). Each shape that dropped a card is made from one of them with one part changed.
 */
@OptIn(ExperimentalSerializationApi::class)
class TopResultCardTest {

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    private fun card(name: String): JsonObject =
        json.parseToJsonElement(javaClass.getResource("/search/$name")!!.readText()).jsonObject

    private fun read(card: JsonObject): YTItem? =
        SearchSummaryPage.fromMusicCardShelfRenderer(json.decodeFromJsonElement(MusicCardShelfRenderer.serializer(), card))

    private fun JsonObject.with(key: String, value: JsonElement) = JsonObject(this + (key to value))

    /** "Thunderstruck" by Stephen Loveday, a song with no video: Song • Stephen Loveday • 2:02. */
    private val song by lazy { card("card-song-thunderstruck-stephen-loveday.json") }

    private val songId = "ezDGKWQhHqM"

    @Test
    fun `a song's card is the song`() {
        val item = read(song) as SongItem
        assertEquals(songId, item.id)
        assertEquals("Thunderstruck", item.title)
        assertEquals(listOf("Stephen Loveday"), item.artists.map { it.name })
        assertEquals(MUSIC_VIDEO_TYPE_ATV, item.musicVideoType)
        assertEquals(122, item.duration)
        assertTrue(item.thumbnail, item.thumbnail.startsWith("https://yt3.googleusercontent.com/"))
    }

    @Test
    fun `a song whose picture comes in another form is still the song`() {
        val picture = song["thumbnail"]!!.jsonObject["musicThumbnailRenderer"]!!
        val url = (read(song) as SongItem).thumbnail
        // An animated cover with a still one behind it, and the square crop older answers used.
        val animated = JsonObject(mapOf("musicAnimatedThumbnailRenderer" to JsonObject(mapOf(
            "animatedThumbnail" to picture.jsonObject["thumbnail"]!!,
            "backupRenderer" to picture,
        ))))
        val cropped = JsonObject(mapOf("croppedSquareThumbnailRenderer" to picture))
        for (thumbnail in listOf(animated, cropped)) {
            assertEquals(url, (read(song.with("thumbnail", thumbnail)) as SongItem).thumbnail)
        }
        // No picture in a form read here: the video's own, and the song all the same.
        val none = read(song.with("thumbnail", JsonObject(emptyMap()))) as SongItem
        assertEquals(songId, none.id)
        assertEquals("https://i.ytimg.com/vi/$songId/hqdefault.jpg", none.thumbnail)
    }

    @Test
    fun `a song whose artist is not where expected is still the song, with no label or count for an artist`() {
        val runs = song["subtitle"]!!.jsonObject["runs"]!!.jsonArray
        // The artist alone, nothing after the place it usually takes.
        val artistOnly = read(song.with("subtitle", JsonObject(mapOf("runs" to JsonArray(listOf(runs[2])))))) as SongItem
        assertEquals(songId, artistOnly.id)
        assertEquals(listOf("Stephen Loveday"), artistOnly.artists.map { it.name })
        // No artist at all, a play count in its place: no artist rather than "Song" or the count.
        val count = JsonArray(listOf(runs[0], runs[1], JsonObject(mapOf("text" to JsonPrimitive("7.8K plays"))), runs[3], runs[4]))
        val noArtist = read(song.with("subtitle", JsonObject(mapOf("runs" to count)))) as SongItem
        assertEquals(songId, noArtist.id)
        assertEquals(emptyList<String>(), noArtist.artists.map { it.name })
    }

    @Test
    fun `a card whose tap is only on its title keeps its item`() {
        val item = read(song.with("onTap", JsonObject(emptyMap()))) as SongItem
        assertEquals(songId, item.id)
        assertEquals(MUSIC_VIDEO_TYPE_ATV, item.musicVideoType)
    }

    @Test
    fun `a card that says neither what it plays nor where it goes gives nothing`() {
        val title = JsonObject(mapOf("runs" to JsonArray(listOf(JsonObject(mapOf("text" to JsonPrimitive("Thunderstruck")))))))
        assertNull(read(song.with("onTap", JsonObject(emptyMap())).with("title", title)))
    }

    @Test
    fun `a playlist on top is kept though its card has no header`() {
        // YouTube's card of 9 Dec 2026: the title on the card itself, as in every flat answer. It was dropped.
        val item = read(card("card-playlist-breakcore-bangers.json")) as PlaylistItem
        assertEquals("PLxyo8x_SaMZazE_iKB3WA4v4hEOlsJttR", item.id)
        assertEquals("breakcore bangers", item.title)
        assertEquals("giovana", item.author?.name)
        assertEquals("PLxyo8x_SaMZazE_iKB3WA4v4hEOlsJttR", item.playEndpoint?.playlistId)
        assertEquals("PLxyo8x_SaMZazE_iKB3WA4v4hEOlsJttR", item.shuffleEndpoint?.playlistId)
    }

    @Test
    fun `an album's card is the album`() {
        val item = read(card("card-album-the-razors-edge.json")) as AlbumItem
        assertEquals("MPREb_Dlj3PZaTijk", item.browseId)
        assertEquals("OLAK5uy_lJ-FMxRxV5G3qhTT1Rw4-pKqcPvUXWj_Y", item.playlistId)
        assertEquals("The Razors Edge", item.title)
        assertEquals(listOf("AC/DC"), item.artists?.map { it.name })
    }

    @Test
    fun `an artist's card is the artist, with or without its Shuffle and Mix`() {
        val daftPunk = card("card-artist-daft-punk.json")
        val item = read(daftPunk) as ArtistItem
        assertEquals("UCRr1xG_2WIDs18a6cIiCxeA", item.id)
        assertEquals("Daft Punk", item.title)
        assertNotNull(item.shuffleEndpoint)
        assertNotNull(item.radioEndpoint)
        val bare = read(daftPunk.with("buttons", JsonArray(emptyList()))) as ArtistItem
        assertEquals("UCRr1xG_2WIDs18a6cIiCxeA", bare.id)
        assertNull(bare.shuffleEndpoint)
        assertNull(bare.radioEndpoint)
    }
}
