/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.constants.EndReason
import com.dd3boh.outertune.recs.Origin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Files in the engine's graph (the 0.14 engine's local part, experiments/features/local-recs/DESIGN.md): a list that names a
 * YouTube Music song the listener has as a file names the file, which plays with no network and is never shown as the
 * stream beside itself. With nothing matched the graph is the very one it was, so every row is as it was.
 */
class LocalTwinsTest {
    private val now = 1_789_135_200_000L
    private val day = 86_400_000L

    private fun song(id: String, artist: String = "art_a", title: String = id, isLocal: Boolean = false, inLibrary: Boolean = isLocal, playable: Boolean = true) =
        id to SongRow(id, title, artist, artist.removePrefix("art_"), inLibrary = inLibrary, isLocal = isLocal, playable = playable)

    private fun listen(id: String, daysAgo: Int, session: Long) =
        ListenRow(id, now - daysAgo * day, now - daysAgo * day + 200_000L, 200_000L, 200_000L, EndReason.ENDED, 0, 0, session, 0)

    private val twins = listOf(LocalTwins.Twin("LSowned0001", "ytOwned0001"), LocalTwins.Twin("LSplayed001", "ytPlayed001"))

    @Test
    fun `with nothing matched, or nothing pointing at a match, the graph is the very one it was`() {
        val edges = listOf(Edge("seed", "a"), Edge("seed", "b", Provenance.LASTFM))
        assertSame(edges, LocalTwins.apply(edges, emptyMap()))
        assertSame(edges, LocalTwins.apply(edges, mapOf("ytOwned0001" to "LSowned0001")))
    }

    @Test
    fun `an edge to a song the listener has as a file points at the file, with its lists' bits, the rest as they were`() {
        val files = LocalTwins.files(twins) { true }
        val edges = listOf(
            Edge("LSplayed001", "ytNew000001"), Edge("LSplayed001", "ytOwned0001"), Edge("seed", "ytOwned0001", Provenance.LISTENBRAINZ),
            Edge("seed", "x"), Edge("seed", "x"),
        )
        assertEquals(
            listOf(
                Edge("LSplayed001", "ytNew000001"), Edge("LSplayed001", "LSowned0001"), Edge("seed", "LSowned0001", Provenance.LISTENBRAINZ),
                // Two edges no match touches stay two, exactly as the query gave them.
                Edge("seed", "x"), Edge("seed", "x"),
            ),
            LocalTwins.apply(edges, files),
        )
    }

    @Test
    fun `only a file that can play stands for its song, and of two files of one song the same one every time`() {
        val files = LocalTwins.files(twins + LocalTwins.Twin("LSgone00001", "ytGone00001") + LocalTwins.Twin("LSowned0000", "ytOwned0001")) { it != "LSgone00001" }
        assertEquals(mapOf("ytOwned0001" to "LSowned0000", "ytPlayed001" to "LSplayed001"), files)
        assertEquals(files, LocalTwins.files((twins + LocalTwins.Twin("LSowned0000", "ytOwned0001")).reversed()) { true })
    }

    @Test
    fun `a file's own list never names the file, and a pair two lists name becomes one edge with both bits`() {
        val files = mapOf("ytOwned0001" to "LSowned0001", "ytOther0001" to "LSother0001")
        val edges = listOf(
            // The file's own song in its own list (a list fetched before the match was made, or YouTube's own quirk).
            Edge("LSowned0001", "ytOwned0001"),
            // YouTube names the stream, ListenBrainz names the file itself: one edge, both bits, where the first stood.
            Edge("seed", "ytOther0001", Provenance.YOUTUBE), Edge("seed", "y"), Edge("seed", "LSother0001", Provenance.LISTENBRAINZ),
        )
        assertEquals(
            listOf(Edge("seed", "LSother0001", Provenance.YOUTUBE or Provenance.LISTENBRAINZ), Edge("seed", "y")),
            LocalTwins.apply(edges, files),
        )
    }

    @Test
    fun `in the pool the file is a related song and a library song, and its stream is not there`() {
        val songs = linkedMapOf(
            song("LSplayed001", "art_f", isLocal = true), song("LSowned0001", "art_g", isLocal = true),
            song("ytOwned0001", "art_yt"), song("ytNew000001", "art_yt2"), song("ytPlayed001", "art_yt3"),
        )
        // The played file's list, from the song it was matched to, as LocalMatchWork writes it against the file's own id.
        val graph = listOf(Edge("LSplayed001", "ytOwned0001"), Edge("LSplayed001", "ytNew000001"))
        val input = EngineInput(
            now, songs, listOf(listen("LSplayed001", 2, 1), listen("LSplayed001", 5, 2)),
            LocalTwins.apply(graph, LocalTwins.files(twins) { songs[it]?.playable == true }),
            versionLinks = twins.map { VersionLink(it.fileId, it.youtubeId) },
        )
        val pool = PoolSources.pool(input)
        val owned = checkNotNull(pool["LSowned0001"])
        assertTrue(owned.from(Origin.YOUTUBE_RELATED))
        assertTrue(owned.from(Origin.LIBRARY))
        assertEquals(listOf("LSplayed001"), owned.vias(Origin.YOUTUBE_RELATED))
        assertFalse("the stream of a song the listener owns", "ytOwned0001" in pool)
        // A new YouTube song from local listening comes in as any related song does.
        assertTrue(checkNotNull(pool["ytNew000001"]).from(Origin.YOUTUBE_RELATED))
        // A card says the same of the file as the pool.
        assertEquals(owned.origins, PoolSources.songOrigins(input).of("LSowned0001"))
        // And the file and its song are one song to the engine: heard or new together, one card.
        val groups = VersionGroups(songs.values, input.versionLinks)
        assertTrue(groups.sameGroup("LSowned0001", "ytOwned0001"))
        assertTrue(groups.sameGroup("LSplayed001", "ytPlayed001"))
        assertFalse(groups.sameGroup("LSowned0001", "ytNew000001"))
    }

}
