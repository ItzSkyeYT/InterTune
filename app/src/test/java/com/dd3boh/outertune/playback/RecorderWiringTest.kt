/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Where 0.13.5's recorder writes, read in the code that writes it, so no path the listener takes can quietly stop
 * recording, and none starts sending anything: Play next and Add to queue, unlikes, the date a song goes into a
 * playlist, what each play came out of, cast plays as listens, and Home's cards (their signals, time on screen and
 * dismissal). The rules themselves are tested on their own (CastPlaysTest, OutputKindTest, VisibleTimeTest,
 * PlaylistAddedAtTest, CardSignalsTest, RecorderSqlTest, RecorderMigrationTest).
 */
class RecorderWiringTest {
    private val root = File("src/main/java/com/dd3boh/outertune")
    private fun code(path: String) = File(root, path).readText()
    private fun body(text: String, head: String): String {
        val at = text.indexOf(head)
        assertTrue("found: $head", at >= 0)
        return text.substring(at).substringBefore("\n    }\n")
    }

    private val service = code("playback/MusicService.kt")

    @Test
    fun `Play next and Add to queue are the listener's, recorded before a room or the service takes them`() {
        val connection = code("playback/PlayerConnection.kt")
        val next = body(connection, "fun enqueueNext(items: List<MediaItem>) {")
        assertTrue(next.indexOf("ActivityLog.noteAll(service, database, items.map { it.mediaId }, SignalKind.PLAY_NEXT)") in 0 until next.indexOf("toRoom("))
        val end = body(connection, "fun enqueueEnd(items: List<MediaItem>) {")
        assertTrue(end.indexOf("ActivityLog.noteAll(service, database, items.map { it.mediaId }, SignalKind.ADD_TO_QUEUE)") in 0 until end.indexOf("toRoom("))
        // The menus' Add to queue, whichever queue it goes to.
        val add = body(code("playback/QueueBoard.kt"), "fun addQueue(")
        assertTrue(add.indexOf("if (origin == PlayOrigin.QUEUE) ActivityLog.noteAll(player, player.database, mediaList.mapNotNull { it?.id }, SignalKind.ADD_TO_QUEUE)") in 0 until add.indexOf("val match ="))
        // A room's songs, put in by someone else, reach the service without passing through the connection.
        val room = code("together/TogetherSession.kt")
        assertFalse("ActivityLog" in room)
    }

    @Test
    fun `every way the listener takes a song's like back records the unlike first, and a sync never does`() {
        val sites = mapOf(
            "playback/SongLike.kt" to "if (!song.liked && context != null) ActivityLog.unlikeNow(context, this, id)",
            "ui/menu/SongMenu.kt" to "if (!s.liked) ActivityLog.unlikeNow(context, this, s.id)",
            "ui/menu/YouTubeSongMenu.kt" to "if (!s.liked) ActivityLog.unlikeNow(context, this, s.id)",
            "ui/menu/SelectionSongsMenu.kt" to "unliked.forEach { ActivityLog.unlikeNow(context, this, it.id); update(it) }",
            "ui/menu/DontPlaySong.kt" to "ActivityLog.unlikeNow(context, this, id)",
        )
        for ((file, line) in sites) assertTrue(file, line in code(file))
        // Remove from library takes the like with it: each place that does it, before its write.
        val library = mapOf(
            "playback/MusicService.kt" to "if (it.inLibrary != null) ActivityLog.unlikeNow(this@MusicService, this, it.id)",
            "ui/menu/SongMenu.kt" to "ActivityLog.unlikeNow(context, this, song.id)\n                        update(song.song.toggleLibrary())",
            "ui/menu/SelectionSongsMenu.kt" to "ActivityLog.unlikeNow(context, this, song.id)\n                            toggleInLibrary(song.id, null)",
            "ui/menu/AlbumMenu.kt" to "ActivityLog.unlikeNow(context, this, it.id)\n                        toggleInLibrary(it.id, null)",
            "ui/menu/PlayerMenu.kt" to "ActivityLog.unlikeNow(context, this, mediaMetadata.id)\n                    toggleInLibrary(mediaMetadata.id, null)",
            "ui/player/PinActions.kt" to "ActivityLog.unlikeNow(context, this, song.id); toggleInLibrary(song.id, null)",
            "utils/scanners/LocalRemoval.kt" to "ActivityLog.unlikeNow(context, this, song.id); toggleInLibrary(song.id, null)",
        )
        for ((file, line) in library) assertTrue(file, line in code(file))
        // Every toggleInLibrary that takes a song out is one of those.
        val outOfLibrary = root.walkTopDown().filter { it.extension == "kt" }.flatMap { f ->
            f.readLines().filter { "toggleInLibrary(" in it && ", null)" in it }.map { f.relativeTo(root).path to it.trim() }
        }.toList()
        for ((file, line) in outOfLibrary) assertTrue("$file: $line", file in library || file.startsWith("db/"))
        // The player's heart and the widget's pass the context the unlike is recorded with; Saved twice does not.
        assertTrue("turnLike(it, downloadUtil, context = this@MusicService)" in service)
        assertTrue("turnLike(id, app.downloadUtil(), context = context)" in code("widget/WidgetActions.kt"))
        // A sync takes likes back from what YouTube Music says, not from anything done here: nothing is recorded.
        assertFalse("ActivityLog" in code("utils/SyncUtils.kt"))
        // The unlike's row is never a transaction of its own: one that failed inside the unlike's would roll the unlike back.
        val dao = code("db/daos/ListenDao.kt")
        assertTrue("fun noteUnlike(" in dao)
        assertFalse(dao.substringBefore("fun noteUnlike(").trimEnd().endsWith("@Transaction"))
    }

    @Test
    fun `a song put into a playlist is dated, a playlist that came in whole is not`() {
        val dated = mapOf(
            "db/daos/PlaylistsDao.kt" to "addedAt = addedAt,",
            "ui/player/Queue.kt" to "position = position, addedAt = at))",
            "recognition/RecognitionViewModel.kt" to "position = position, addedAt = at))",
            "recap/RecapPlaylist.kt" to "position = position, addedAt = at) })",
            "utils/SyncUtils.kt" to "addedAt = addedAt[position],",
        )
        for ((file, line) in dated) assertTrue(file, line in code(file))
        assertEquals(2, Regex("addedAt = System.currentTimeMillis\\(\\),").findAll(code("recognition/RecognitionEngine.kt")).count())
        // Every PlaylistSongMap made in the app is one of these, or a whole playlist copied in: a YouTube playlist
        // saved to the library, an import, the database's own oldest migration.
        val whole = setOf("ui/menu/YouTubePlaylistMenu.kt", "ui/screens/playlist/OnlinePlaylistScreen.kt", "migration/LibraryImport.kt", "db/MusicDatabase.kt")
        val made = root.walkTopDown().filter { it.extension == "kt" }.filter { "PlaylistSongMap(" in it.readText() }
            .map { it.relativeTo(root).path }.filter { it != "db/entities/PlaylistSongMap.kt" }.toSet()
        assertEquals(made.toString(), dated.keys + "recognition/RecognitionEngine.kt" + whole, made)
        // Saved twice's Undo puts a copy back that was already there: not dated now.
        assertTrue("addSongToPlaylist(playlist, listOf(songId), addedAt = null)" in code("savedtwice/SavedTwiceShelf.kt"))
        assertTrue("- \"id\" - \"addedAt\"" in code("migration/MetrolistImport.kt"))
    }

    @Test
    fun `each play's row says what it came out of`() {
        val open = body(service, "private fun openListen(")
        assertTrue("info.output = if (cast) OutputKind.CAST else OutputKind.of(SoundRoute.type(this), inCar, false)" in open)
        assertTrue(open.indexOf("info.output =") in 0 until open.indexOf("if (listenHistoryPaused)"))
        assertTrue("output = info.output," in open)
        assertTrue("output = info?.takeIf { it.opened }?.output ?: OutputKind.of(SoundRoute.type(this@MusicService), inCar, false)," in body(service, "private suspend fun logListen("))
    }

    @Test
    fun `a cast play is a listen, opened at its first sound and closed by the service, and tells nobody`() {
        val transition = body(service, "override fun onMediaItemTransition(")
        assertTrue("if (!isCasting) noteTransition(mediaItem, reason) else castTransition(mediaItem, reason)" in transition)
        val cast = body(service, "private fun castTransition(")
        assertTrue(cast.indexOf("closeCastPlay(reason)") in 0 until cast.indexOf("startOf(mediaItem, reason)"))
        assertTrue("if (activePlayer.isPlaying) openListen(id, info, cast = true)" in cast)
        // Opened at the receiver's first sound like any play, and ticked on a pause.
        val playing = body(service, "override fun onIsPlayingChanged(")
        assertTrue("openListen(id, it, cast = isCasting)" in playing)
        assertTrue("if (isCasting) { if (it.opened) castTick(it, pos, write = true) } else checkpointListen(it, pos)" in playing)
        // Seeks and the change that leaves a song, from the receiver's player.
        assertTrue("if (isCasting) { castDiscontinuity(oldPosition, newPosition, reason); return }" in service)
        // Begun at the handover, after the queue went to the receiver; ended at the take-back, before the phone's own
        // play begins, so the phone's row carries the receiver's on.
        val hand = body(service, "internal fun handOverTo(")
        assertTrue(hand.indexOf("castTransition(remote.currentMediaItem, Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)") > hand.indexOf("remote.prepare()"))
        val back = body(service, "internal fun takeBack(")
        assertTrue(back.indexOf("closeCastPlay(null, positionNow = position)") in 0 until back.indexOf("isCasting = false"))
        assertTrue(back.indexOf("closeCastPlay(") < back.indexOf("noteTransition("))
        // Nothing of a cast play leaves the phone: no now playing, no scrobble, no YouTube history.
        for (word in listOf("scrobbler", "registerPlayback", "YouTube.", "ListenReporting")) assertFalse(word, word in body(service, "private suspend fun logCastListen("))
        assertTrue("if (!cast) metadata?.let { meta -> scope.launch { scrobbler.nowPlaying(meta) } }" in body(service, "private fun openListen("))
        // A cast play counts as a play on the phone does: the play count, Most played, linked to its event.
        val log = body(service, "private suspend fun logCastListen(")
        assertTrue("incrementPlayCount(songId)" in log && "setListenSource(openId, eventId)" in log)
    }

    @Test
    fun `Home's cards keep their signals, their time on screen and their dismissal`() {
        val home = code("viewmodels/HomeViewModel.kt")
        assertTrue("signals = buildSignals[buildId]?.get(songId)," in body(home, "private fun impressionOf("))
        assertEquals(2, Regex("recordSignals\\((currentBuildId|discoverBuildId), ids\\)").findAll(home).count())
        // Never a read of the engine's input of its own: only what Home holds for its builds.
        val record = body(home, "private fun recordSignals(")
        assertTrue("engineInputCache?.takeIf { now - it.first < ENGINE_INPUT_TTL_MS }?.second } ?: return@launch" in record)
        assertFalse("EngineLoader.load" in record)
        assertTrue("cardDismissed(song.id, kind, reason)" in body(home, "fun excludeSong("))
        assertTrue("cardDismissed(song.id, kind, reason)" in body(home, "fun excludeYt("))
        val screen = code("ui/screens/HomeScreen.kt")
        assertEquals(2, Regex("viewModel.quickPicksInView\\(slots, at\\)|viewModel.discoverInView\\(slots, at\\)").findAll(screen).count())
        assertTrue("viewModel.quickPicksInView(emptySet(), System.currentTimeMillis())" in screen)
        assertTrue("viewModel.discoverInView(emptySet(), System.currentTimeMillis())" in screen)
    }

    @Test
    fun `the card log's signals are trimmed with the rest of the log's upkeep, and never a card`() {
        val start = service.substringAfter("Log.i(TAG, \"Launching MusicService offloadScope tasks\")").substringBefore("combine(")
        assertTrue("database.trimCardSignals(System.currentTimeMillis())" in start)
        // How it's doing counts every card ever seen, and Rebuild and the two Forgets replay every card learned from:
        // the recorder lets go of what it added, never of a card.
        val sql = code("db/ListenSql.kt")
        assertFalse("DELETE FROM impression" in sql)
        assertTrue("UPDATE impression SET signals = NULL" in sql)
    }
}
