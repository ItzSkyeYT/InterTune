/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.podcasts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A podcast episode stays out of everything that is about music (Unreleased.PODCASTS): it writes no listen, event, play
 * count or signal, is sent to nobody (Last.fm, ListenBrainz, YouTube's history, the lyrics sites), looks up no related
 * songs and can't be liked, so Stats, History, the Recap and every recommendation never see one. This reads the service
 * where each of those is written and checks that an episode has left before it. And without the flag, nothing new is
 * read anywhere but in the files named here.
 */
class PodcastsKeptOutTest {

    private val sources = File("src/main/java/com/dd3boh/outertune")
    private val service = File(sources, "playback/MusicService.kt").readText()

    /** The text without its comments, as ReleasedFlagsTest reads it. */
    private fun code(text: String) = text
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.substringBefore("//") }

    /** The body of the function [signature] opens, braces matched. */
    private fun body(text: String, signature: String): String {
        val start = text.indexOf(signature)
        assertTrue("no `$signature`", start >= 0)
        val open = text.indexOf('{', start + signature.length - 1)
        var depth = 0
        for (i in open until text.length) {
            when (text[i]) {
                '{' -> depth++
                '}' -> if (--depth == 0) return text.substring(start, i + 1)
            }
        }
        error("`$signature` never closes")
    }

    /** [guard] is in [fn], and before every one of [after] that [fn] holds. */
    private fun assertBefore(fn: String, guard: String, vararg after: String) {
        val at = fn.indexOf(guard)
        assertTrue("no `$guard` in ${fn.lineSequence().first()}", at >= 0)
        for (write in after) {
            val there = fn.indexOf(write)
            assertTrue("no `$write` in ${fn.lineSequence().first()}", there >= 0)
            assertTrue("`$write` comes before the episode's way out", at < there)
        }
    }

    @Test
    fun `a play's stats keep an episode's place and nothing else`() {
        val stats = body(service, "override fun onPlaybackStatsReady(")
        val guard = "if (Unreleased.PODCASTS && episode(mediaItem.mediaId, mediaItem.metadata)) {"
        assertBefore(stats, guard, "logListen(", "incrementPlayCount(", "Event(", "scrobbler.scrobble(", "YouTube.registerPlayback(", "insertExclusion(")
        // It leaves from inside its own block, both ways.
        val block = body(stats, guard)
        assertEquals(2, Regex("""return@launch""").findAll(block).count())
        assertTrue("episodes.heard(" in block)
        assertTrue("plays.takeOldest(" in block && "plays.takeUnplayed(" in block)
    }

    @Test
    fun `an episode opens no listen, sends no playing now and notes no signal, on a cast receiver too`() {
        assertBefore(body(service, "private fun openListen("), "if (Unreleased.PODCASTS && episode(mediaId)) { info.rowReady.complete(0L); return }",
            "scrobbler.nowPlaying(", "songId = mediaId, startedAt = info.startedAt")
        assertBefore(body(service, "private fun noteSignal("), "if (Unreleased.PODCASTS && episode(mediaId)) return", "insertSignal(")
        assertBefore(body(service, "private suspend fun logCastListen("), "if (Unreleased.PODCASTS && episode(songId)) return",
            "incrementPlayCount(", "Event(")
    }

    @Test
    fun `an episode looks up nothing to recommend, and no list of related songs takes one`() {
        val recover = body(service, "private suspend fun recoverSong(")
        assertBefore(recover, "if (Unreleased.PODCASTS && (episode(mediaId, mediaMetadata) ||",
            "lastFmSimilar.ensure(", "listenBrainzSimilar.ensure(", "YouTube.next(", "YouTube.related(")
        assertTrue(".filterNot { Unreleased.PODCASTS && it.isEpisode }" in recover)
    }

    @Test
    fun `an episode can't be liked or kept among the songs`() {
        assertBefore(body(service, "fun toggleLike(shown: String? = null)"),
            "if (Unreleased.PODCASTS && (shown ?: currentSong.value?.song?.id)?.let { episode(it) } == true) return", "turnLike(")
        assertBefore(body(service, "fun toggleLibrary(shown: String? = null)"),
            "if (Unreleased.PODCASTS && (shown ?: currentSong.value?.song?.id)?.let { episode(it) } == true) return", "toggleLibrary()")
    }

    @Test
    fun `nothing the listener does about an episode is noted for the engine`() {
        val log = File(sources, "utils/ActivityLog.kt").readText()
        assertBefore(body(log, "fun note(context: Context"), "if (Unreleased.PODCASTS && Episodes.isKnown(songId)) return", "noteSignal(")
        assertBefore(body(log, "fun noteAll(context: Context"), "val songIds = if (Unreleased.PODCASTS) songIds.filterNot(Episodes::isKnown) else songIds", "insertSignal(")
    }

    @Test
    fun `the lyrics sites hear nothing of an episode`() {
        val connection = File(sources, "playback/PlayerConnection.kt").readText()
        assertTrue("if (Unreleased.PODCASTS && service.episodes.isEpisode(mediaMetadata.id, mediaMetadata)) uninitializedLyric" in connection)
        val cast = File(sources, "playback/CastSession.kt").readText()
        assertTrue("song.id to if (Unreleased.PODCASTS && service.episodes.isEpisode(song.id, song)) null else service.lyricsHelper.getLyrics(song)" in cast)
    }

    @Test
    fun `the flag is the debug app's only, as written`() {
        val flags = code(File(sources, "constants/Unreleased.kt").readText())
        assertTrue("val PODCASTS = BuildConfig.DEBUG && BuildConfig.BUILD_TYPE == \"debug\"" in flags.lines().map { it.trim() })
    }

    @Test
    fun `the flag is read only where podcasts reach today's app`() {
        val readers = sources.walkTopDown()
            .filter { it.extension == "kt" && it.name != "Unreleased.kt" }
            .filter { Regex("""Unreleased\.PODCASTS\b""").containsMatchIn(code(it.readText())) }
            .map { it.relativeTo(sources).path }
            .toSortedSet()
        assertEquals(
            sortedSetOf(
                // The one door a podcast has into today's lists, and the chips, the routes and the rows.
                "models/ContentFilter.kt",
                "ui/screens/search/SearchFilters.kt",
                "ui/screens/search/OnlineSearchResult.kt",
                "ui/navigation/AppNavGraph.kt",
                "ui/screens/library/LibraryScreen.kt",
                "ui/component/items/Items.kt",
                // The menus: an episode's own in place of a song's.
                "ui/menu/YouTubeSongMenu.kt",
                "ui/menu/SongMenu.kt",
                "ui/menu/PlayerMenu.kt",
                "ui/menu/SelectionSongsMenu.kt",
                // The player: its place, and everything an episode is kept out of.
                "playback/MusicService.kt",
                "playback/PlayerConnection.kt",
                "playback/CastSession.kt",
                // What the listener does about an episode, shared, opened, put in the queue: noted nowhere.
                "utils/ActivityLog.kt",
            ),
            readers,
        )
    }
}
