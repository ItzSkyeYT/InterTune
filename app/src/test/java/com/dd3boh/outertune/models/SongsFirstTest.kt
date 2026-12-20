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

/** The All page of a search opening on the song searched for rather than on its music video (SongsFirst.kt). */
class SongsFirstTest {

    private fun song(id: String, type: String? = MUSIC_VIDEO_TYPE_ATV) =
        SongItem(id = id, title = id, artists = listOf(Artist("A", null)), thumbnail = "", musicVideoType = type)

    private fun video(id: String, type: String = MUSIC_VIDEO_TYPE_OMV) = song(id, type)

    /** A song, or with [type] a video, with a title and an artist of its own. */
    private fun track(id: String, title: String, by: Artist, type: String? = MUSIC_VIDEO_TYPE_ATV) =
        SongItem(id = id, title = title, artists = listOf(by), thumbnail = "", musicVideoType = type)

    private val acdc = Artist("AC/DC", "UCacdc")
    private val loveday = Artist("Stephen Loveday", "UCloveday")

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
    fun `searching sharp dressed man opens on the 2008 Remaster, its music video second`() {
        val sent = sharpDressedMan
        val out = sent.songsFirst()
        // The video's own song: the same name once "(2008 Remaster)" is read as the tag it is, by the same ZZ Top.
        assertEquals("", out.summaries[0].title)
        assertEquals(listOf(remaster2008) + topVideos, idsOf(out.summaries[0]))
        // The other songs stay, in YouTube's order: Strike One's Single Mix, La Grange, and the covers of the same
        // title by Ministry with Billy Gibbons and by The Filthy Animals.
        assertEquals(SearchSummary.SONGS, out.summaries[1].title)
        assertEquals(listOf("uE8bHvumxbc", "bSt4myecN_c", "yPsYZ1uzM9A", "c_gLjh6aZ6k"), idsOf(out.summaries[1]))
        // Every other section where it was, as it was.
        assertTrue(sent.summaries.size > 2)
        assertEquals(sent.summaries.drop(2), out.summaries.drop(2))
    }

    @Test
    fun `searching Thunderstruck opens on AC-DC's Thunderstruck, its music video second`() {
        val sent = thunderstruck
        val out = sent.songsFirst()
        assertEquals("", out.summaries[0].title)
        assertEquals(listOf(acdcThunderstruck) + thunderstruckVideos, idsOf(out.summaries[0]))
        // Stephen Loveday's cover, T.N.T., Hells Bells and RuMac's cover stay, in YouTube's order.
        assertEquals(SearchSummary.SONGS, out.summaries[1].title)
        assertEquals(listOf("ezDGKWQhHqM", "NhsK5WExrnE", "GL56LY6fE0E", "wP1J13GrEDc"), idsOf(out.summaries[1]))
        assertTrue(sent.summaries.size > 2)
        assertEquals(sent.summaries.drop(2), out.summaries.drop(2))
    }

    @Test
    fun `nothing of either real answer is lost, and past the song lifted to the top each section keeps YouTube's order`() {
        for (sent in listOf(sharpDressedMan, thunderstruck)) {
            val out = sent.songsFirst()
            val asSent = sent.summaries.flatMap { idsOf(it) }
            val shown = out.summaries.flatMap { idsOf(it) }
            assertEquals(asSent.size, shown.size)
            assertEquals(asSent.toSet(), shown.toSet())
            for (section in out.summaries) {
                val places = idsOf(section).filter { it != shown.first() }.map { asSent.indexOf(it) }
                assertEquals("${section.title} in YouTube's order", places.sorted(), places)
            }
        }
    }

    @Test
    fun `in both real answers the music video's own song comes first, then the card as YouTube sent it`() {
        for ((name, sent) in listOf("sharp-dressed-man.json" to sharpDressedMan, "thunderstruck.json" to thunderstruck)) {
            val top = sent.summaries.first()
            assertEquals(name, cardTopOf(name), top.items.first().id)
            val first = sent.songsFirst().summaries.first()
            assertEquals(name, idsOf(top), idsOf(first).drop(1))
            val song = first.items.first() as SongItem
            val video = top.items.first() as SongItem
            assertFalse(name, song.isVideoSong)
            assertEquals(name, video.artists.first().id, song.artists.first().id)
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
        assertEquals(1, Regex("""\.songsFirst\(""").findAll(model).count())
        assertTrue(model.substringAfter("private fun showSummary()").substringBefore("private fun showItems").contains(".songsFirst("))
        assertFalse(model.substringAfter("private fun showItems").substringBefore("private fun showAll").contains("songsFirst"))
    }

    @Test
    fun `a music video on top gives way to its own song from the songs below, and to no other`() {
        val sent = SearchSummaryPage(listOf(
            SearchSummary("", listOf(
                track("mv", "Thunderstruck", acdc, MUSIC_VIDEO_TYPE_OMV),
                track("live", "Thunderstruck (Live)", acdc, MUSIC_VIDEO_TYPE_OMV),
            )),
            SearchSummary("Songs", listOf(
                track("cover", "Thunderstruck", loveday),
                track("liveSong", "Thunderstruck (Live)", acdc),
                track("song", "Thunderstruck", acdc),
                track("tnt", "T.N.T.", acdc),
            )),
            SearchSummary("Albums", listOf(album("al"))),
        ))
        val out = sent.songsFirst()
        // That one song to the very top; nothing dropped or added, everything else in YouTube's order.
        assertEquals(listOf("", "Songs", "Albums"), out.summaries.map { it.title })
        assertEquals(listOf(listOf("song", "mv", "live"), listOf("cover", "liveSong", "tnt"), listOf("al")), ids(out))
    }

    @Test
    fun `the video's own song listed under it goes above it, everything else as sent`() {
        // What YouTube lists under the top result is looked through first.
        val sent = SearchSummaryPage(listOf(
            SearchSummary("", listOf(
                track("mv", "Thunderstruck", acdc, MUSIC_VIDEO_TYPE_OMV),
                track("tnt", "T.N.T.", acdc),
                track("song", "Thunderstruck", acdc),
                track("live", "Thunderstruck (Live)", acdc, MUSIC_VIDEO_TYPE_UGC),
            )),
            SearchSummary("Songs", listOf(track("hells", "Hells Bells", acdc))),
        ))
        assertEquals(listOf(listOf("song", "mv", "tnt", "live"), listOf("hells")), ids(sent.songsFirst()))
    }

    @Test
    fun `a top video with only an unrelated song extra stays first`() {
        val sent = SearchSummaryPage(listOf(
            SearchSummary("", listOf(track("mv", "Thunderstruck", acdc, MUSIC_VIDEO_TYPE_OMV), track("tnt", "T.N.T.", acdc))),
            SearchSummary("Songs", listOf(track("hells", "Hells Bells", acdc), track("liveSong", "Thunderstruck (Live)", acdc))),
        ))
        assertSame(sent, sent.songsFirst())
    }

    @Test
    fun `a cover by another artist with the same title never moves`() {
        val sent = SearchSummaryPage(listOf(
            SearchSummary("", listOf(track("mv", "Thunderstruck", acdc, MUSIC_VIDEO_TYPE_OMV), track("cover", "Thunderstruck", loveday))),
            SearchSummary("Songs", listOf(track("another", "Thunderstruck", Artist("RuMac", "UCrumac")))),
        ))
        assertSame(sent, sent.songsFirst())
    }

    @Test
    fun `the same first artist is the same page, or the same name where one has no page`() {
        // Tags that only describe the upload leave the same song: "(Official Video)", "(2008 Remaster)".
        val byName = SearchSummaryPage(listOf(
            SearchSummary("", listOf(track("mv", "Sharp Dressed Man (Official Video)", Artist("ZZ Top", null), MUSIC_VIDEO_TYPE_OMV))),
            SearchSummary("Songs", listOf(track("song", "Sharp Dressed Man (2008 Remaster)", Artist("ZZ Top", "UCzz")))),
        ))
        // A section of songs left empty goes with its song.
        assertEquals(listOf(listOf("song", "mv")), ids(byName.songsFirst()))
        val twoPages = SearchSummaryPage(listOf(
            SearchSummary("", listOf(track("mv", "Sharp Dressed Man", Artist("ZZ Top", "UCzz"), MUSIC_VIDEO_TYPE_OMV))),
            SearchSummary("Songs", listOf(track("song", "Sharp Dressed Man", Artist("ZZ Top", "UCother")))),
        ))
        assertSame(twoPages, twoPages.songsFirst())
    }

    @Test
    fun `a titled top section keeps its title, the song at its head`() {
        // The older answer in shelves, whose top result card has a heading of its own.
        val sent = SearchSummaryPage(listOf(
            SearchSummary("Top result", listOf(track("mv", "Thunderstruck", acdc, MUSIC_VIDEO_TYPE_OMV))),
            SearchSummary("Songs", listOf(song("one"), track("song", "Thunderstruck", acdc))),
            SearchSummary("Videos", listOf(video("more"))),
        ))
        val out = sent.songsFirst()
        assertEquals(listOf("Top result", "Songs", "Videos"), out.summaries.map { it.title })
        assertEquals(listOf(listOf("song", "mv"), listOf("one"), listOf("more")), ids(out))
    }

    @Test
    fun `a podcast episode of the same name is not the song, nor a section of them a section of songs`() {
        val sent = SearchSummaryPage(listOf(
            SearchSummary("", listOf(
                track("mv", "Thunderstruck", acdc, MUSIC_VIDEO_TYPE_OMV),
                track("ep1", "Thunderstruck", acdc, MUSIC_VIDEO_TYPE_PODCAST_EPISODE),
            )),
            SearchSummary("Episodes", listOf(track("ep2", "Thunderstruck", acdc, MUSIC_VIDEO_TYPE_PODCAST_EPISODE))),
            SearchSummary("Songs", listOf(track("song", "Thunderstruck", acdc))),
        ))
        val out = sent.songsFirst()
        assertEquals(listOf("", "Episodes"), out.summaries.map { it.title })
        assertEquals(listOf(listOf("song", "mv", "ep1"), listOf("ep2")), ids(out))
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

    // The words a search names a song by, a song's name and then its artists, as a recognised song's search is made
    // (Recognised.searchQuery). His S25U on 20 Dec 2026: the recognition of MONTAGEM POLYCHROME opened its search on
    // PHONK 47's "(SUPER SLOWED)" re-upload, the artists' own songs lower down.

    private val polychrome = "MONTAGEM POLYCHROME NTLXSQ?, ?VLNS?, RONVXER & TRXSHBXY"
    private val polychromeArtists = listOf(
        Artist("NTLXSQ?", "UCntlxsq"), Artist("?VLNS?", "UCvlns"), Artist("RONVXER", "UCronvxer"), Artist("TRXSHBXY", "UCzjZn0YccJiee911hx-rqJg"),
    )

    private fun byThem(id: String, title: String, type: String? = MUSIC_VIDEO_TYPE_ATV) =
        SongItem(id = id, title = title, artists = polychromeArtists, thumbnail = "", musicVideoType = type)

    private fun uploadBy(id: String, title: String, channel: String, type: String = MUSIC_VIDEO_TYPE_UGC) =
        SongItem(id = id, title = title, artists = listOf(Artist(channel, "UC" + channel.filter { it.isLetterOrDigit() })), thumbnail = "", musicVideoType = type)

    /**
     * His page of that evening (experiments/bugs/recognise-minimises-1220/his-search.jpg), signed in: PHONK 47's song on
     * top, the artists' two EPs, three videos of other people's uploads, then the songs, which his mini player hides.
     * Those are YouTube's Songs for the same words signed out (montagem-polychrome.json and the Songs chip, same day).
     */
    private fun hisPage(vararg songs: SongItem) = SearchSummaryPage(listOf(
        SearchSummary("", listOf(uploadBy("phonk47", "MONTAGEM POLYCHROME (SUPER SLOWED)", "PHONK 47", MUSIC_VIDEO_TYPE_ATV))),
        SearchSummary("Albums", listOf(album("polychrome2"), album("polychrome"))),
        SearchSummary("Videos", listOf(
            uploadBy("loophit", "MONTAGEM POLYCHROME (SUPER SLOWED)", "Loop Hit Music"),
            uploadBy("realfriend", "MONTAGEM POLYCHROME (Super Slowed)", "Real_Friend"),
            uploadBy("phonk47ultra", "MONTAGEM POLYCHROME (ULTRA SLOWED)", "PHONK 47"),
        )),
        SearchSummary("Songs", songs.toList()),
    ))

    private val slowed = byThem("IpYscYW5oE8", "MONTAGEM POLYCHROME (Slowed)")
    private val superSlowed = byThem("EiyLYsLxD64", "MONTAGEM POLYCHROME (Super Slowed)")
    private val ultraSlowed = byThem("aX70xwbX674", "MONTAGEM POLYCHROME (Ultra Slowed)")
    private val second = byThem("-sGTM6fxlXo", "MONTAGEM POLYCHROME 2")
    private val spedUp = byThem("2P05brbo4-4", "MONTAGEM POLYCHROME (Speed Up)")
    private val itself = byThem("dS3zysw7D_s", "MONTAGEM POLYCHROME")

    @Test
    fun `the recognised MONTAGEM POLYCHROME opens on the artists' own song, not PHONK 47's re-upload`() {
        val sent = hisPage(superSlowed, ultraSlowed, second, spedUp)
        val out = sent.songsFirst(polychrome)
        // No song of that very name on his page: the artists' own version first, the first YouTube lists, then the re-upload.
        assertEquals(listOf("", "Albums", "Videos", "Songs"), out.summaries.map { it.title })
        assertEquals(listOf(superSlowed.id, "phonk47"), idsOf(out.summaries[0]))
        assertEquals(listOf(ultraSlowed.id, second.id, spedUp.id), idsOf(out.summaries[3]))
        // Everything else where YouTube put it.
        assertEquals(sent.summaries.subList(1, 3), out.summaries.subList(1, 3))
    }

    @Test
    fun `the song of that very name by the same artists goes first, above their versions of it`() {
        val out = hisPage(superSlowed, ultraSlowed, second, spedUp, itself).songsFirst(polychrome)
        assertEquals(listOf(itself.id, "phonk47"), idsOf(out.summaries[0]))
        assertEquals(listOf(superSlowed.id, ultraSlowed.id, second.id, spedUp.id), idsOf(out.summaries[3]))
        // Also when the artists' own version is the top result: the song itself goes above it.
        val theirsOnTop = SearchSummaryPage(listOf(
            SearchSummary("", listOf(slowed, album("polychrome"))),
            SearchSummary("Songs", listOf(superSlowed, itself)),
        ))
        assertEquals(listOf(listOf(itself.id, slowed.id, "polychrome"), listOf(superSlowed.id)), ids(theirsOnTop.songsFirst(polychrome)))
    }

    @Test
    fun `YouTube's real answer for those words parses with the four artists named as they are, and stays as sent`() {
        val sent = YouTube.decodeSearchSummary(text("montagem-polychrome.json"))
        val top = sent.summaries.first().items.first() as SongItem
        assertEquals(slowed.id, top.id)
        assertEquals("MONTAGEM POLYCHROME (Slowed)", top.title)
        // Their names keep their question marks.
        assertEquals(listOf("NTLXSQ?", "?VLNS?", "RONVXER", "TRXSHBXY"), top.artists.map { it.name })
        // Signed out the top result is their own (Slowed) and no song of that very name is on the page: nothing moves.
        assertSame(sent, sent.songsFirst(polychrome))
    }

    @Test
    fun `YouTube's real answer for METAMORPHOSIS INTERWORLD opens on INTERWORLD's song, not Chill Nation's upload`() {
        // Signed out, the same evening: the top result is Chill Nation's "INTERWORLD - METAMORPHOSIS", an upload that the
        // music video rule leaves first (another channel, another name), and INTERWORLD's song leads the Songs.
        val sent = YouTube.decodeSearchSummary(text("metamorphosis-interworld.json"))
        val top = sent.summaries.first()
        assertEquals("NS9z2QHcZdY", top.items.first().id)
        assertEquals(listOf("Chill Nation"), (top.items.first() as SongItem).artists.map { it.name })
        assertSame(sent, sent.songsFirst())
        val songs = sent.titled(SearchSummary.SONGS)
        assertEquals("lJvRohYSrZM", songs.items.first().id)
        val out = sent.songsFirst("METAMORPHOSIS INTERWORLD")
        // INTERWORLD's song first, then the card as YouTube sent it, its own slowed and sped up uploads among it.
        assertEquals(listOf("lJvRohYSrZM") + idsOf(top), idsOf(out.summaries.first()))
        assertEquals(idsOf(songs).drop(1), idsOf(out.titled(SearchSummary.SONGS)))
        // Nothing else moves.
        assertEquals(sent.summaries.flatMap { idsOf(it) }.toSet(), out.summaries.flatMap { idsOf(it) }.toSet())
        assertEquals(sent.summaries.filter { it !== top && it !== songs }, out.summaries.filter { it.title != "" && it.title != SearchSummary.SONGS })
    }

    @Test
    fun `a name is the same only with its odd characters, so a VLNS is not ?VLNS?`() {
        assertEquals(listOf("ntlxsq?", "?vlns?", "ronvxer", "trxshbxy"), searchWords("NTLXSQ?, ?VLNS?, RONVXER & TRXSHBXY"))
        // Letters drawn in another style, accents and apostrophes fold; feat., x and and only join names.
        assertEquals(listOf("montagem", "polychrome"), searchWords("𝙈𝙊𝙉𝙏𝘼𝙂𝙀𝙈 𝙋𝙊𝙇𝙔𝘾𝙃𝙍𝙊𝙈𝙀"))
        assertEquals(listOf("dont", "beyonce", "jay", "z"), searchWords("Don't (Beyoncé feat. JAY-Z)"))
        val vlns = SearchSummaryPage(listOf(
            SearchSummary("", listOf(uploadBy("copy", "Echo (Slowed)", "Somebody", MUSIC_VIDEO_TYPE_ATV))),
            SearchSummary("Songs", listOf(track("plain", "Echo", Artist("VLNS", "UCplain")))),
        ))
        assertSame(vlns, vlns.songsFirst("Echo ?VLNS?"))
        val theirs = SearchSummaryPage(listOf(
            SearchSummary("", listOf(uploadBy("copy", "Echo (Slowed)", "Somebody", MUSIC_VIDEO_TYPE_ATV))),
            SearchSummary("Songs", listOf(track("plain", "Echo", Artist("VLNS", "UCplain")), track("theirs", "Echo", Artist("?VLNS?", "UCvlns")))),
        ))
        assertEquals(listOf(listOf("theirs", "copy"), listOf("plain")), ids(theirs.songsFirst("Echo ?VLNS?")))
    }

    @Test
    fun `another artist's song of the same name never goes first, nor another song by the same artists`() {
        val covers = SearchSummaryPage(listOf(
            SearchSummary("", listOf(uploadBy("phonk47", "MONTAGEM POLYCHROME (SUPER SLOWED)", "PHONK 47", MUSIC_VIDEO_TYPE_ATV))),
            SearchSummary("Songs", listOf(
                uploadBy("nomxn", "MONTAGEM POLYCHROME (Slowed)", "Nomxn14", MUSIC_VIDEO_TYPE_ATV),
                second,
                byThem("hardstyle", "MONTAGEM POLYCHROME HARDSTYLE"),
            )),
        ))
        assertSame(covers, covers.songsFirst(polychrome))
    }

    @Test
    fun `a top result that is the song the words name stays first`() {
        val sent = SearchSummaryPage(listOf(
            SearchSummary("", listOf(itself, uploadBy("phonk47", "MONTAGEM POLYCHROME (SUPER SLOWED)", "PHONK 47", MUSIC_VIDEO_TYPE_ATV))),
            SearchSummary("Songs", listOf(superSlowed)),
        ))
        assertSame(sent, sent.songsFirst(polychrome))
    }

    @Test
    fun `an artist, an album or a playlist on top stays, whatever the words name`() {
        for (top in listOf(artist, album("al"), playlist("pl"))) {
            val sent = SearchSummaryPage(listOf(SearchSummary("", listOf(top)), SearchSummary("Songs", listOf(itself))))
            assertSame(sent, sent.songsFirst(polychrome))
        }
    }

    @Test
    fun `words that do not end with a song's artists change nothing the music video rule does not`() {
        for (sent in listOf(sharpDressedMan, thunderstruck)) {
            for (words in listOf("sharp dressed man", "Thunderstruck", "ZZ Top sharp dressed man")) {
                assertEquals(words, sent.songsFirst(), sent.songsFirst(words))
            }
        }
        // Named with its artist, the song still goes above its music video.
        assertEquals(listOf(acdcThunderstruck) + thunderstruckVideos, idsOf(thunderstruck.songsFirst("Thunderstruck AC/DC").summaries[0]))
    }

    @Test
    fun `the All page is ordered with the words searched`() {
        val model = File("src/main/java/com/dd3boh/outertune/viewmodels/OnlineSearchViewModel.kt").readText()
        assertTrue(model.substringAfter("private fun showSummary()").substringBefore("private fun showItems").contains(".songsFirst(query)"))
    }
}
