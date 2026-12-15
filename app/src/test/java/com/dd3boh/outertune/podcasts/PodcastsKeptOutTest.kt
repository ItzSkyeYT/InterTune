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
        // The related shelf goes through the rule a file's list goes through too (RelatedShelf), which leaves episodes
        // out while the flag is on.
        assertTrue("val related = RelatedShelf.kept(relatedPage.songs, mediaId, seedTitle)" in recover)
        val shelf = File(sources, "utils/RelatedShelf.kt").readText()
        assertTrue("episodesOut: Boolean = Unreleased.PODCASTS" in shelf)
        assertTrue(".filterNot { episodesOut && it.isEpisode }" in shelf)
    }

    @Test
    fun `an episode can't be liked or kept among the songs, and what it had before can always be taken back`() {
        val like = body(service, "fun toggleLike(shown: String? = null)")
        assertTrue("val anEpisode = Unreleased.PODCASTS && (shown ?: currentSong.value?.song?.id)?.let { episode(it) } == true" in like)
        // Refused only when it would give a like: one it has is taken back as a song's is.
        assertBefore(like, "?.takeUnless { anEpisode && songRow(it)?.liked != true }", "turnLike(")
        // And the queue learns nothing from it.
        assertTrue("if (song.id == currentSong.value?.song?.id && !anEpisode) {" in like)
        // Refused only when it would put it in: one in the library comes out.
        assertBefore(body(service, "fun toggleLibrary(shown: String? = null)"),
            "?.takeUnless { Unreleased.PODCASTS && it.inLibrary == null && episode(it.id) }", "toggleLibrary()")
    }

    @Test
    fun `an episode keeps Add to playlist and Download by hand, and every way back`() {
        val menu = code(File(sources, "ui/menu/EpisodeMenu.kt").readText())
        val episodeMenu = body(menu, "fun EpisodeMenu(")
        for (entry in listOf("R.string.add_to_playlist", "DownloadGridMenu(", "R.string.remove_from_playlist", "R.string.remove_from_library",
            "R.string.remove_from_history", "playerConnection.service.toggleLike(episode.id)")) {
            assertTrue(entry, entry in episodeMenu)
        }
        // A song's menu hands an episode's its playlist and its line in History.
        assertTrue("EpisodeMenu(originalSong.toMediaMetadata(), navController, onDismiss, playlistSong = playlistSong, playlist = playlist, event = event)" in
            File(sources, "ui/menu/SongMenu.kt").readText())
        // The player's menu keeps both for an episode, and the pins only grey Radio and putting it in the library.
        val player = code(File(sources, "ui/menu/PlayerMenu.kt").readText())
        assertTrue("if (!episode)\n            GridMenuItem(\n                icon = Icons.AutoMirrored.Rounded.PlaylistAdd" !in player)
        assertTrue("if (!mediaMetadata.isLocal)\n            DownloadGridMenu(" in player)
        assertTrue("private val NOT_FOR_EPISODES = setOf(PlayerPin.RADIO, PlayerPin.LIBRARY)" in File(sources, "ui/player/PinActions.kt").readText())
        // The selection's Like all and Add all to library leave its episodes out; taking back, playlists and downloads don't.
        val selection = code(File(sources, "ui/menu/SelectionSongsMenu.kt").readText())
        assertTrue("val turned = if (allLiked) selection else songsOnly" in selection)
        assertTrue("songsOnly.forEach { song ->" in selection)
        assertTrue("songIds = selection.map { it.id }," in selection)
        assertTrue("val songs = selection.filterNot { it.isLocal }" in selection)
    }

    @Test
    fun `the player's menu reads an episode's played mark only for an episode, and never without the flag`() {
        val player = code(File(sources, "ui/menu/PlayerMenu.kt").readText())
        assertTrue("val episode = Unreleased.PODCASTS && playerConnection.service.episodes.isEpisode(mediaMetadata.id, mediaMetadata)" in player)
        assertTrue("val episodePlayed by rememberEpisodePlayed(mediaMetadata.id, episode)" in player)
        assertEquals(1, Regex("""rememberEpisodePlayed\(""").findAll(player).count())
        val read = body(code(File(sources, "ui/menu/EpisodeMenu.kt").readText()), "fun rememberEpisodePlayed(")
        assertTrue("if (episode) database.episodes(listOf(id)).map { rows -> rows.firstOrNull()?.playedAt != null } else flowOf(false)" in read)
    }

    @Test
    fun `an episode is known by its own metadata as it comes to play, a queue read back after a restart included`() {
        val transition = body(service, "override fun onMediaItemTransition(")
        assertBefore(transition, "if (Episodes.says(mediaItem.metadata)) episodes.know(mediaItem.mediaId)", "episodes.resumeAt(", "noteTransition(")
        val episodes = File(sources, "podcasts/Episodes.kt").readText()
        assertTrue("fun isEpisode(id: String, metadata: MediaMetadata? = null): Boolean = id in ids || says(metadata)" in episodes)
        assertTrue("if (Unreleased.PODCASTS) items.forEach { if (Episodes.says(it.metadata)) service.episodes.know(it.mediaId) }" in
            File(sources, "playback/PlayerConnection.kt").readText())
    }

    @Test
    fun `an episode that comes round again under repeat starts over, never from its last checkpoint`() {
        val transition = body(service, "override fun onMediaItemTransition(")
        assertBefore(transition, "reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT", "episodes.resumeAt(")
    }

    @Test
    fun `clear listen history takes the episodes' places, in the player's memory too`() {
        val frag = File(sources, "ui/screens/settings/fragments/LibraryFrag.kt").readText()
        val clear = frag.indexOf("clearListenHistory()")
        val forget = frag.indexOf("if (Unreleased.PODCASTS) MusicService.alive()?.episodes?.forget()")
        assertTrue(clear >= 0 && forget > clear)
        // In the same job on the database's thread, once the table is cleared.
        assertEquals(0, frag.substring(clear, forget).count { it == '}' })
        assertTrue("clearEpisodes()" in body(File(sources, "db/DatabaseDao.kt").readText(), "fun clearListenHistory()"))
    }

    @Test
    fun `nothing the listener does about an episode is noted for the engine`() {
        val log = File(sources, "utils/ActivityLog.kt").readText()
        assertBefore(body(log, "fun note(context: Context"), "if (Unreleased.PODCASTS && Episodes.isKnown(songId)) return", "noteSignal(")
        assertBefore(body(log, "fun noteAll(context: Context"), "val songIds = if (Unreleased.PODCASTS) songIds.filterNot(Episodes::isKnown) else songIds", "insertSignal(")
    }

    @Test
    fun `Discord's profile shows nothing of an episode`() {
        // Discord presence (Unreleased.DISCORD_PRESENCE) marks an episode as one, and PresencePlan shows nothing for it.
        val presence = File(sources, "discord/DiscordPresence.kt").readText()
        assertTrue("episode = Unreleased.PODCASTS && (Episodes.isKnown(meta.id) || Episodes.says(meta))," in presence.lines().map { it.trim() })
        val plan = File(sources, "discord/PresencePlan.kt").readText()
        assertTrue("val song = s.song?.takeUnless { it.episode } ?: return Plan.Clear" in plan.lines().map { it.trim() })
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
        assertTrue("val PODCASTS = BuildConfig.DEV_BUILD && BuildConfig.BUILD_TYPE == \"debug\"" in flags.lines().map { it.trim() })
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
                // The related shelf a song's list is written from, a streamed song's or a file's: never an episode.
                "utils/RelatedShelf.kt",
                // What the listener does about an episode, shared, opened, put in the queue: noted nowhere.
                "utils/ActivityLog.kt",
                // Clear listen history: the player's copy of the episodes' places goes with the table's.
                "ui/screens/settings/fragments/LibraryFrag.kt",
                // Discord's profile, in the debug app (Unreleased.DISCORD_PRESENCE): nothing of an episode shows there.
                "discord/DiscordPresence.kt",
            ),
            readers,
        )
    }
}
