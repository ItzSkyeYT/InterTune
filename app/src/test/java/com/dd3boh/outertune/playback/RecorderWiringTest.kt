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
 * playlist, what each play came out of, cast plays as listens, and Home's cards (their place, source and outcome as
 * before, their time on screen and dismissal, and no ranking signals: schema 27's column for them stays empty), and the
 * upkeep that keeps the recorder's own rows to the newest 180 days. The rules themselves are tested on their own
 * (CastPlaysTest, OutputKindTest, VisibleTimeTest, PlaylistAddedAtTest, RecorderSqlTest, RecorderMigrationTest).
 */
class RecorderWiringTest {
    private val root = File("src/main/java/com/dd3boh/outertune")
    private fun code(path: String) = File(root, path).readText()
    private fun body(text: String, head: String): String {
        val at = text.indexOf(head)
        assertTrue("found: $head", at >= 0)
        return text.substring(at).substringBefore("\n    }\n")
    }

    /**
     * Each call in [text] of [head] (a name and its opening parenthesis, not the end of a longer name), to its closing
     * parenthesis.
     */
    private fun calls(text: String, head: String): List<String> {
        val out = ArrayList<String>()
        var at = text.indexOf(head)
        while (at >= 0) {
            var end = at + head.length - 1
            if (at == 0 || !Character.isJavaIdentifierPart(text[at - 1])) {
                var depth = 0
                while (end < text.length) {
                    if (text[end] == '(') depth++ else if (text[end] == ')' && --depth == 0) break
                    end++
                }
                out += text.substring(at, minOf(end + 1, text.length))
            }
            at = text.indexOf(head, end + 1)
        }
        return out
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
        // saved to the library, a shared one kept with the heart, an import, the database's own oldest migration.
        val whole = setOf(
            "ui/menu/YouTubePlaylistMenu.kt", "ui/screens/playlist/OnlinePlaylistScreen.kt", "viewmodels/SharedPlaylistViewModel.kt",
            "migration/LibraryImport.kt", "db/MusicDatabase.kt",
        )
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
        assertTrue(open.indexOf("info.output =") in 0 until open.indexOf("if (listenHistoryPaused || info.roomOff)"))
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
    fun `Home's cards keep their place, their source, what came of them, their time on screen and their dismissal`() {
        val home = code("viewmodels/HomeViewModel.kt")
        // Each card as 0.13 wrote it: its build and slot, whose card it was, where it came from, when it was seen. Since
        // the 0.14 engine's cards carry their origins (372f81578), one writer builds it for every card: CardImpressions.
        assertTrue("CardImpressions.shown(buildId, songId, slot, team, at, card)" in home)
        val made = calls(code("engine/CardImpressions.kt"), "Impression(").single()
        for (field in listOf("buildId = buildId", "songId = songId", "slot = slot", "team = team", "visibleAt = at", "sources = card?.let { sources(it) } ?: 0")) {
            assertTrue(field, field in made)
        }
        // Written when Quick picks' or Discover's card is seen, marked when it is tapped, graded against the plays.
        assertEquals(2, Regex("insertImpressions\\(listOf\\((impression|discoverImpression)\\(songId, slot, now\\)\\)\\)").findAll(home).count())
        assertEquals(2, Regex("markImpressionTapped\\(id, tappedAt\\)").findAll(home).count())
        assertTrue("markGraded(g.impressionId, g.outcome, g.y.toFloat(), u.toFloat(), now, g.listenId)" in code("engine/EngineLearning.kt"))
        assertTrue("cardDismissed(song.id, kind, reason)" in body(home, "fun excludeSong("))
        assertTrue("cardDismissed(song.id, kind, reason)" in body(home, "fun excludeYt("))
        val screen = code("ui/screens/HomeScreen.kt")
        assertEquals(2, Regex("viewModel.quickPicksInView\\(slots, at\\)|viewModel.discoverInView\\(slots, at\\)").findAll(screen).count())
        assertTrue("viewModel.quickPicksInView(emptySet(), System.currentTimeMillis())" in screen)
        assertTrue("viewModel.discoverInView(emptySet(), System.currentTimeMillis())" in screen)
    }

    @Test
    fun `no card keeps ranking signals, and schema 27 keeps their column, empty`() {
        // Since 5 Dec 2026 a card keeps neither the 18 ranking signals nor the vote: the 0.14 engine's learned order
        // works its own features out from the listen log, and nothing read these. Nothing works them out, writes them
        // or trims them any more.
        val files = root.walkTopDown().filter { it.extension == "kt" }.associate { it.relativeTo(root).path to it.readText() }
        val intoImpression = Regex("(?is)(UPDATE\\s+impression\\s+SET|INSERT\\s+(OR\\s+\\w+\\s+)?INTO\\s+impression)[^\"]*\\bsignals\\b")
        for ((file, text) in files) {
            for (word in listOf("CardSignals", "recordSignals", "setImpressionSignals", "trimCardSignals")) assertFalse("$file: $word", word in text)
            if (file != "db/entities/Impression.kt") for (call in calls(text, "Impression(")) assertFalse("$file: $call", "signals" in call)
            assertFalse(file, intoImpression.containsMatchIn(text))
        }
        // The column stays as schema 27 has it, null on every card, so a database at 27 opens as it did.
        assertTrue("val signals: String? = null," in files.getValue("db/entities/Impression.kt"))
        // And never a card goes: How it's doing counts every card ever seen, Rebuild and the two Forgets replay every
        // card learned from.
        assertFalse("DELETE FROM impression" in files.getValue("db/ListenSql.kt"))
    }

    @Test
    fun `what the recorder notes is kept to 180 days and its cap, with the rest of the log's upkeep, and nothing else goes`() {
        // At each start of the service, beside the log's other upkeep, off the main thread.
        val start = service.substringAfter("Log.i(TAG, \"Launching MusicService offloadScope tasks\")").substringBefore("combine(")
        assertTrue("database.trimRecorded(System.currentTimeMillis())" in start)
        val dao = code("db/daos/ListenDao.kt")
        assertTrue("trimOldRecorded(now - ListenSql.RECORDED_DAYS * 86_400_000L) + trimRecordedOverCap(ListenSql.RECORDED_CAP)" in body(dao, "fun trimRecorded("))
        // Only the recorder's own kinds go, by both of its deletes: the rows the log kept before 0.13.5 stay as long as
        // they always have, and so does every card (How it's doing counts every card ever seen, Rebuild and the two
        // Forgets replay every card learned from).
        val sql = code("db/ListenSql.kt")
        val deletes = Regex("DELETE FROM (\\w+)([^\"]*)").findAll(sql).toList()
        assertEquals(listOf("listen_signal", "listen_signal", "listen_signal"), deletes.map { it.groupValues[1] })
        val recorded = deletes.filter { "RECORDED_KINDS" in it.value }
        assertEquals(2, recorded.size)
        val onlyTheirs = Regex("^DELETE FROM listen_signal\\s+WHERE kind IN \\(\\\$RECORDED_KINDS\\)")
        for (d in recorded) assertTrue(d.value, onlyTheirs.containsMatchIn(d.value))
        // The third is Undo's, one row of the kind it names.
        assertTrue("DELETE FROM listen_signal WHERE id = (" in sql)
        assertFalse("DELETE FROM impression" in sql)
    }
}
