/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.zionhuang.innertube

import com.zionhuang.innertube.models.BrowseEndpoint
import com.zionhuang.innertube.models.BrowseEndpoint.BrowseEndpointContextSupportedConfigs
import com.zionhuang.innertube.models.BrowseEndpoint.BrowseEndpointContextSupportedConfigs.BrowseEndpointContextMusicConfig
import com.zionhuang.innertube.models.MusicCarouselShelfRenderer
import com.zionhuang.innertube.models.MusicResponsiveListItemRenderer
import com.zionhuang.innertube.models.NavigationEndpoint
import com.zionhuang.innertube.models.Run
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.models.WatchEndpoint
import com.zionhuang.innertube.models.response.NextResponse
import com.zionhuang.innertube.pages.HomePage
import com.zionhuang.innertube.pages.PageHelper
import com.zionhuang.innertube.pages.SearchSummaryPage
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A play or view count is never a song's artist. Offline.
 *
 * Mel's player, 2 Dec 2026: "soulless (Slowed)" by "6.5M plays", in the "soulless (Slowed) Mix" started from
 * IRsxXw38WKc. The song's artist, rivoices, has no page on YouTube Music, so its name comes as plain text, and a row
 * of Home's list shelves (Quick picks) reads "rivoices • 6.5M plays" with nothing in front: the row reader took the
 * unlinked first part for the "Song" a search result starts with and dropped it, and the count stood where the artist
 * goes. "Bad Times" by "70M plays" on 19 Nov was the same. The mix keeps the song as it was tapped, artist and all.
 *
 * The answers here are YouTube's of 3 Dec 2026, signed out in English, with only what the readers read: `next` for
 * IRsxXw38WKc and its mix (RDAMVMIRsxXw38WKc), the search row of the song, and Explore's Trending shelf, a list shelf
 * of the kind Quick picks is, which a visitor gets. The counts are every form YouTube Music wrote a play or view count
 * in, in 80 of its languages (experiments/bugs/plays-as-artist-1203).
 */
@OptIn(ExperimentalSerializationApi::class)
class PlayCountNotArtistTest {

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    private fun raw(path: String): String = javaClass.getResource(path)!!.readText()

    private fun queue(raw: String, endpoint: WatchEndpoint) = YouTube.nextResult(json.decodeFromString<NextResponse>(raw), endpoint)

    private val seed = WatchEndpoint(videoId = "IRsxXw38WKc")

    @Test
    fun `the mix's first song is by rivoices, as YouTube Music's queue names it`() {
        val first = queue(raw("/next/IRsxXw38WKc.json"), seed)
        assertEquals("soulless (Slowed) Mix", first.title)
        val song = first.items.single()
        assertEquals("soulless (Slowed)", song.title)
        assertEquals(listOf("rivoices"), song.artists.map { it.name })
        assertNull("no page of their own: plain text", song.artists.single().id)
        assertEquals("soulless", song.album?.name)
    }

    @Test
    fun `the mix's songs name their artists, and a video's views and likes are nobody`() {
        val mix = queue(raw("/next/RDAMVMIRsxXw38WKc.json"), WatchEndpoint(playlistId = "RDAMVMIRsxXw38WKc"))
        val byTitle = mix.items.associate { it.title to it.artists.map { artist -> artist.name } }
        assertEquals(listOf("Beneath My Shade"), byTitle["Sublime (Ultra Slowed)"])
        assertEquals(listOf("VNXIOUS", "angeltears", "Nakedleisure"), byTitle["losing touch"])
        // "Hardstylish • 22M views • 173K likes".
        assertEquals(listOf("Hardstylish"), byTitle["L.P. Rhythm - Versatile (Hardstylish Remix) (slowed)"])
        assertEquals("an artist with no page of their own is still the artist", listOf("melanies husband"), byTitle["lilacs (slowed)"])
        assertTrue(mix.items.flatMap { it.artists }.none { PageHelper.readsAsCount(it.name) })
    }

    @Test
    fun `a queue row whose byline has a play count where the artist goes names nobody`() {
        val countFirst = raw("/next/IRsxXw38WKc.json").replace("\"text\": \"rivoices\"", "\"text\": \"6.5M plays\"")
        val song = queue(countFirst, seed).items.single()
        assertEquals(emptyList<String>(), song.artists.map { it.name })
        assertEquals("the rest of the byline is read as before", "soulless", song.album?.name)
    }

    private fun row(raw: String) = json.decodeFromString<MusicResponsiveListItemRenderer>(raw)

    @Test
    fun `the song as search lists it is by rivoices, with the kind of thing in front left out`() {
        // "Song • rivoices", "6.6M plays" in the next column.
        val song = SearchSummaryPage.fromMusicResponsiveListItemRenderer(row(raw("/search/soulless-slowed-row.json"))) as SongItem
        assertEquals(listOf("rivoices"), song.artists.map { it.name })
    }

    /** [raw]'s list rows as Home lists them: the same row with nothing in front of the artist. */
    private fun asOnHome(raw: String) = raw.replace(
        Regex("""\{\s*"text": "Song"\s*},\s*\{\s*"text": " • "\s*},\s*"""),
        "",
    )

    @Test
    fun `the song as a list shelf on Home lists it is by rivoices, not by its play count`() {
        val onHome = asOnHome(raw("/search/soulless-slowed-row.json"))
        assertFalse("the row was changed", onHome.contains("\"Song\""))
        val song = SearchSummaryPage.fromMusicResponsiveListItemRenderer(row(onHome), labelled = false) as SongItem
        assertEquals(listOf("rivoices"), song.artists.map { it.name })
    }

    private fun shelf(raw: String) = HomePage.Section.fromMusicCarouselShelfRenderer(json.decodeFromString<MusicCarouselShelfRenderer>(raw))!!

    /** [raw] with every link to an artist taken out, as YouTube Music gives an artist with no page of their own. */
    private fun withoutArtistLinks(raw: String): String {
        fun strip(e: JsonElement): JsonElement = when (e) {
            is JsonObject ->
                if ("text" in e && (e["navigationEndpoint"] as? JsonObject)?.get("browseEndpoint") != null) JsonObject(e - "navigationEndpoint")
                else JsonObject(e.mapValues { strip(it.value) })
            is JsonArray -> JsonArray(e.map(::strip))
            else -> e
        }
        return strip(Json.parseToJsonElement(raw)).toString()
    }

    @Test
    fun `a list shelf on Home names each song's artist and not the count after it`() {
        val trending = shelf(raw("/home/trending-list-shelf.json"))
        assertEquals(4, trending.itemsPerColumn)
        assertEquals(listOf(listOf("Lagui"), listOf("Mauvais djo")), trending.items.map { (it as SongItem).artists.map { a -> a.name } })
    }

    @Test
    fun `an artist with no page of their own is still the artist on Home, and the count after them is nobody`() {
        val unlinked = withoutArtistLinks(raw("/home/trending-list-shelf.json"))
        assertTrue("the links were taken out", "UCqjYDjofnynW6u4SEz7lSyA" !in unlinked)
        val trending = shelf(unlinked)
        // Read with the search result's rule this was "2.8M views" and "2.4M views".
        assertEquals(listOf(listOf("Lagui"), listOf("Mauvais djo")), trending.items.map { (it as SongItem).artists.map { a -> a.name } })
    }

    @Test
    fun `every form YouTube Music writes a play or view count in reads as one`() {
        val counts = json.decodeFromString<Map<String, List<String>>>(raw("/counts/plays-and-views.json"))
        assertTrue("80 languages: ${counts.size}", counts.size >= 80)
        val missed = counts.flatMap { (hl, texts) -> texts.filterNot(PageHelper::readsAsCount).map { "$hl: $it" } }
        assertEquals(emptyList<String>(), missed)
    }

    @Test
    fun `names with a number in them, lengths, years and dates are no counts`() {
        val names = listOf(
            "2Pac", "6LACK", "4K", "1991", "41", "Maroon 5", "Sum 41", "Blink-182", "B-52's", "2hollis", "1nonly", "3OH!3",
            "6ix9ine", "Matchbox 20", "S Club 7", "The 1975", "U2", "UB40", "AKB48", "乃木坂46", "Galaxie 500", "Level 42",
            "88rising", "10cc", "rivoices", "DJ MENOR MESQUINHO 013",
        )
        val facts = listOf("2:39", "3:21", "1:02:45", "2025", "2.39", "Aug 25, 2016", "Song", "Video")
        assertEquals(emptyList<String>(), (names + facts).filter(PageHelper::readsAsCount))
    }

    private fun linked(name: String) = Run(
        name,
        NavigationEndpoint(
            browseEndpoint = BrowseEndpoint(
                browseId = "UC" + name.hashCode(),
                browseEndpointContextSupportedConfigs = BrowseEndpointContextSupportedConfigs(
                    BrowseEndpointContextMusicConfig(BrowseEndpointContextMusicConfig.MUSIC_PAGE_TYPE_ARTIST),
                ),
            ),
        ),
    )

    @Test
    fun `a name that reads like a count is a name among other names, or with a link`() {
        // A count stands alone between two " • ", with no link. "Eminem & 50 Cent" is a credit.
        val credit = listOf(linked("Eminem"), Run(" & ", null), Run("50 Cent", null))
        assertEquals(listOf("Eminem", "50 Cent"), PageHelper.artistsIn(credit)!!.map { it.name })
        assertEquals(listOf("21 Savage"), PageHelper.artistsIn(listOf(linked("21 Savage")))!!.map { it.name })
        // And a whole column keeps its names on either side of a count.
        val column = listOf(linked("Hardstylish"), Run(" • ", null), Run("22M views", null), Run(" • ", null), Run("173K likes", null))
        assertEquals(listOf("Hardstylish"), PageHelper.artistsIn(column)!!.map { it.name })
        assertNull(PageHelper.artistsIn(null))
    }
}
