/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback.queues

import com.zionhuang.innertube.YouTube
import com.zionhuang.innertube.models.PlaylistItem
import com.zionhuang.innertube.models.WatchEndpoint
import com.zionhuang.innertube.pages.PlaylistPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Play and Shuffle on a YouTube playlist's page and in its menu (YouTubePlaylistPlay, PlaylistPage.headerEndpoints).
 *
 * 9 Dec 2026, his S25U signed in: a user's playlist, "breakcore bangers", showed its songs and no Play, no Shuffle.
 * Both were drawn only with the endpoint the page gave for each, and the page read them from its header's buttons
 * by place. YouTube now gives about half of its visitors a newer header, on every kind of playlist page (that
 * playlist came in it to 5 of 9 new visitors the same evening): read that way, it gives none of them
 * (resources/playlist).
 */
class YouTubePlaylistPlayTest {

    private fun page(name: String, id: String): PlaylistPage {
        val text = requireNotNull(javaClass.getResourceAsStream("/playlist/$name")) { "missing fixture $name" }
            .readBytes().decodeToString()
        return YouTube.decodePlaylistPage(id, text)
    }

    private val breakcoreId = "PLxyo8x_SaMZazE_iKB3WA4v4hEOlsJttR"

    /** "breakcore bangers" in the newer header: what his phone was most likely given. */
    private val breakcoreNewer by lazy { page("newer-header-$breakcoreId.json", breakcoreId) }

    /** The same playlist in the older header (Save, Play, the menu), as the rest of the visitors got it. */
    private val breakcoreOlder by lazy { page("older-header-$breakcoreId.json", breakcoreId) }

    /** One of YouTube Music's own playlists, in the newer header. */
    private val curated by lazy {
        page("newer-header-RDCLAK5uy_kCDbzbMLGgT3X4ouS0ILznDKj_JpvxdKE.json", "RDCLAK5uy_kCDbzbMLGgT3X4ouS0ILznDKj_JpvxdKE")
    }

    private fun playlist(
        id: String = "PLsome",
        play: WatchEndpoint? = null,
        shuffle: WatchEndpoint? = null,
    ) = PlaylistItem(
        id = id, title = "A playlist", author = null, songCountText = null, thumbnail = null,
        playEndpoint = play, shuffleEndpoint = shuffle, radioEndpoint = null,
    )

    @Test
    fun `with songs Play and Shuffle are there, endpoints or not`() {
        val bare = playlist()
        assertTrue(YouTubePlaylistPlay.showsPlay(bare, hasSongs = true))
        assertTrue(YouTubePlaylistPlay.showsShuffle(bare, hasSongs = true))
    }

    @Test
    fun `without songs YouTube's own Play and Shuffle decide, as before`() {
        // The menu opened anywhere but the playlist's page has no songs: the endpoints start it from YouTube.
        val bare = playlist()
        assertFalse(YouTubePlaylistPlay.showsPlay(bare, hasSongs = false))
        assertFalse(YouTubePlaylistPlay.showsShuffle(bare, hasSongs = false))
        val both = playlist(play = WatchEndpoint(playlistId = "PLsome"), shuffle = WatchEndpoint(playlistId = "PLsome"))
        assertTrue(YouTubePlaylistPlay.showsPlay(both, hasSongs = false))
        assertTrue(YouTubePlaylistPlay.showsShuffle(both, hasSongs = false))
        val shuffleOnly = playlist(shuffle = WatchEndpoint(playlistId = "PLsome"))
        assertFalse(YouTubePlaylistPlay.showsPlay(shuffleOnly, hasSongs = false))
        assertTrue(YouTubePlaylistPlay.showsShuffle(shuffleOnly, hasSongs = false))
    }

    @Test
    fun `the queue's playlist id is Play's, else Shuffle's, else the playlist's own without VL`() {
        val play = WatchEndpoint(playlistId = "PLplay")
        val shuffle = WatchEndpoint(playlistId = "PLshuffle")
        assertEquals("PLplay", YouTubePlaylistPlay.queuePlaylistId(playlist(play = play, shuffle = shuffle)))
        assertEquals("PLshuffle", YouTubePlaylistPlay.queuePlaylistId(playlist(shuffle = shuffle)))
        // A Play that names no playlist gives way too.
        assertEquals("PLshuffle", YouTubePlaylistPlay.queuePlaylistId(playlist(play = WatchEndpoint(videoId = "v"), shuffle = shuffle)))
        assertEquals("PLxyo8x_SaMZazE_iKB3WA4v4hEOlsJttR", YouTubePlaylistPlay.queuePlaylistId(playlist(id = "PLxyo8x_SaMZazE_iKB3WA4v4hEOlsJttR")))
        assertEquals("PLxyo8x_SaMZazE_iKB3WA4v4hEOlsJttR", YouTubePlaylistPlay.queuePlaylistId(playlist(id = "VLPLxyo8x_SaMZazE_iKB3WA4v4hEOlsJttR")))
        assertEquals("LM", YouTubePlaylistPlay.queuePlaylistId(playlist(id = "LM")))
    }

    @Test
    fun `his playlist in the newer header gives Play, Shuffle and Radio, through frameworkUpdates`() {
        // Read by place this header gave none of the three: his screen.
        val list = breakcoreNewer.playlist
        assertEquals("breakcore bangers", list.title)
        val play = requireNotNull(list.playEndpoint) { "no Play" }
        assertEquals(breakcoreId, play.playlistId)
        assertEquals("9KMYttc_CDQ", play.videoId)
        val shuffle = requireNotNull(list.shuffleEndpoint) { "no Shuffle" }
        assertEquals(breakcoreId, shuffle.playlistId)
        assertEquals("wAEB8gECKAE%3D", shuffle.params)
        assertEquals("RDAMPL$breakcoreId", list.radioEndpoint?.playlistId)
        // Newlove, The Jungle Witch, Mr. Kill Myself: the rows on his screen.
        assertEquals(listOf("9KMYttc_CDQ", "4NTa0GRJMN8", "y55fzyXZDSE"), breakcoreNewer.songs.map { it.id })
    }

    @Test
    fun `the same playlist in the older header reads as it always did, to the same endpoints`() {
        val older = breakcoreOlder.playlist
        val newer = breakcoreNewer.playlist
        assertEquals("breakcore bangers", older.title)
        assertEquals("9KMYttc_CDQ", older.playEndpoint?.videoId)
        for ((what, endpoints) in listOf(
            "Play" to (older.playEndpoint to newer.playEndpoint),
            "Shuffle" to (older.shuffleEndpoint to newer.shuffleEndpoint),
            "Radio" to (older.radioEndpoint to newer.radioEndpoint),
        )) {
            val (fromOlder, fromNewer) = endpoints
            val expected = requireNotNull(fromOlder) { "no $what in the older header" }
            assertEquals("$what's playlist", expected.playlistId, fromNewer?.playlistId)
            assertEquals("$what's params", expected.params, fromNewer?.params)
        }
        assertEquals(breakcoreNewer.songs.map { it.id }, breakcoreOlder.songs.map { it.id })
    }

    @Test
    fun `YouTube Music's own playlists in the newer header give the shuffled command as Shuffle`() {
        val list = curated.playlist
        assertEquals("Dance & Electro Hits 2026", list.title)
        val play = requireNotNull(list.playEndpoint) { "no Play" }
        assertEquals("RDCLAK5uy_kCDbzbMLGgT3X4ouS0ILznDKj_JpvxdKE", play.playlistId)
        assertEquals("izdMkPC_Q_8", play.videoId)
        val shuffle = requireNotNull(list.shuffleEndpoint) { "no Shuffle" }
        assertEquals("RDCLAK5uy_kCDbzbMLGgT3X4ouS0ILznDKj_JpvxdKE", shuffle.playlistId)
        // What the Shuffle switch makes of Play: the shuffled command, not Play's own.
        assertEquals("wAEB8gECGAE%3D", shuffle.params)
        assertEquals("RDAMPLRDCLAK5uy_kCDbzbMLGgT3X4ouS0ILznDKj_JpvxdKE", list.radioEndpoint?.playlistId)
        assertEquals(listOf("izdMkPC_Q_8", "BX0lKSa_PTk", "8C64lkuhnuU"), curated.songs.map { it.id })
    }

    @Test
    fun `a page read without its endpoints still has Play and Shuffle, on the same playlist id`() {
        // What his phone was given: the songs, and no endpoint for either button.
        val page = breakcoreOlder
        val bare = page.playlist.copy(playEndpoint = null, shuffleEndpoint = null, radioEndpoint = null)
        assertTrue(YouTubePlaylistPlay.showsPlay(bare, page.songs.isNotEmpty()))
        assertTrue(YouTubePlaylistPlay.showsShuffle(bare, page.songs.isNotEmpty()))
        // The queue is the one the endpoints would have started.
        assertEquals(YouTubePlaylistPlay.queuePlaylistId(page.playlist), YouTubePlaylistPlay.queuePlaylistId(bare))
    }

    @Test
    fun `no header gives no endpoints, and no failure`() {
        assertEquals(PlaylistPage.HeaderEndpoints(null, null, null), PlaylistPage.headerEndpoints(null, null))
        assertEquals(PlaylistPage.HeaderEndpoints(null, null, null), PlaylistPage.headerEndpoints(emptyList(), null))
    }

    private val src = File("src/main/java/com/dd3boh/outertune")

    @Test
    fun `the page and the menu draw Play and Shuffle by the rule, not by the endpoints`() {
        val files = listOf("ui/screens/playlist/OnlinePlaylistScreen.kt", "ui/menu/YouTubePlaylistMenu.kt")
        for (path in files) {
            val text = File(src, path).readText()
            assertFalse("$path: Play waits on its endpoint", "playlist.playEndpoint?.let" in text)
            assertFalse("$path: Shuffle waits on its endpoint", "playlist.shuffleEndpoint?.let" in text)
            assertTrue("$path: Play by the rule", "YouTubePlaylistPlay.showsPlay(playlist, songs.isNotEmpty())" in text)
            assertTrue("$path: Shuffle by the rule", "YouTubePlaylistPlay.showsShuffle(playlist, songs.isNotEmpty())" in text)
            assertEquals(
                "$path: Play's and Shuffle's queues both carry the rule's id",
                2, Regex("""playlistId = YouTubePlaylistPlay\.queuePlaylistId\(playlist\)""").findAll(text).count(),
            )
        }
    }

    @Test
    fun `a saved playlist with no shuffle params is shuffled here, YouTube's own shuffle is left to YouTube`() {
        // Saved while its page gave no endpoints: Library's menu builds a Shuffle without params, and YouTube
        // answers that in order.
        assertTrue(YouTubePlaylistPlay.shuffleQueue(WatchEndpoint(playlistId = "PLxyo8x_SaMZazE_iKB3WA4v4hEOlsJttR")).startShuffled)
        assertFalse(
            YouTubePlaylistPlay.shuffleQueue(WatchEndpoint(playlistId = "PLxyo8x_SaMZazE_iKB3WA4v4hEOlsJttR", params = "wAEB8gECKAE%3D")).startShuffled,
        )
        val menu = File("src/main/java/com/dd3boh/outertune/ui/menu/YouTubePlaylistMenu.kt").readText()
        assertTrue("YouTubePlaylistPlay.shuffleQueue(shuffleEndpoint)" in menu)
    }
}
