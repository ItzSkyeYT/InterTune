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
 * Smart Shuffle's rules that live in the wiring (#379, Unreleased.SMART_SHUFFLE), read from the source as
 * ReleasedFlagsTest reads it: a flag is a constant of the build and a test cannot turn it.
 *
 * His rule of 5 Dec 2026 (a playlist is exactly what the person added) and its revision of 6 Dec (an optional Smart
 * Shuffle, in the queue only): nothing of Smart Shuffle's writes a playlist; the plus in the queue sheet is the one way
 * a song goes in, the listener's tap, through the Add to playlist picker's own add. And with the flag off nothing new is
 * reachable: no list is linked, the switch is not drawn, the shuffle button keeps its two steps.
 */
class SmartShuffleRulesTest {

    private val sources = File("src/main/java/com/dd3boh/outertune")

    /** The text without its comments, so that a sentence that names the flag is not taken for a read of it. */
    private fun code(file: File) = file.readText()
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.substringBefore("//") }

    private fun code(path: String) = code(File(sources, path))

    private fun readers(): Set<String> = sources.walkTopDown()
        .filter { it.extension == "kt" && it.name != "Unreleased.kt" }
        .filter { Regex("""Unreleased\.SMART_SHUFFLE\b""").containsMatchIn(code(it)) }
        .map { it.relativeTo(sources).path }
        .toSet()

    /** The nine places a list starts from, which pass the queue its list. */
    private val starts = setOf(
        "ui/screens/playlist/LocalPlaylistScreen.kt", "ui/screens/playlist/AutoPlaylistScreen.kt",
        "ui/screens/playlist/OnlinePlaylistScreen.kt", "ui/screens/AlbumScreen.kt", "ui/menu/PlaylistMenu.kt",
        "ui/menu/YouTubePlaylistMenu.kt", "ui/component/items/Items.kt", "ui/component/items/AlbumItems.kt",
        "MainActivity.kt",
    )

    @Test
    fun `the flag is for debug builds only, and read only where it was written`() {
        val flags = code("constants/Unreleased.kt")
        assertTrue("val SMART_SHUFFLE = BuildConfig.DEV_BUILD && BuildConfig.BUILD_TYPE == \"debug\"" in flags)
        assertEquals(
            starts + setOf(
                "playback/MusicService.kt", "playback/PlayerConnection.kt", "ui/player/Queue.kt", "ui/player/Player.kt",
                "ui/screens/settings/PlayerSettings.kt", "ui/screens/settings/SettingsIndex.kt",
            ),
            readers(),
        )
    }

    @Test
    fun `nothing of Smart Shuffle's writes a playlist, and the plus goes through the picker's own add`() {
        val writes = listOf("addSongToPlaylist", "PlaylistSongMap", "YouTube.addToPlaylist", "pushToYouTube", "addAndSay(")
        for (path in listOf("playback/SmartShuffle.kt", "playback/SmartShuffleMarks.kt", "ui/player/SmartShuffleRow.kt")) {
            val text = code(path)
            for (write in writes) assertFalse("$path: $write", write in text)
        }
        // The service's part of it, from its first line to the next part of the service.
        val service = code("playback/MusicService.kt")
        val part = service.substringAfter("private var smartSwitch = false").substringBefore("fun updateNotification()")
        assertTrue("the service's part was found", "fun smartKept(" in part && "private fun applySmart(" in part)
        for (write in writes) assertFalse("MusicService's Smart Shuffle: $write", write in part)
        // In the queue sheet, one add: the plus's, on the listener's tap, into the playlist the queue came from.
        val queue = code("ui/player/Queue.kt")
        assertEquals(1, Regex("""addAndSay\(""").findAll(queue).count())
        val plus = plus(queue)
        assertTrue("addAndSay(context, database, playlist, listOf(song.id), onAdded = { wrote = true })" in plus)
        // Only into a playlist the picker would offer; anything else opens the picker itself.
        assertTrue("SmartShuffle.oneTap(" in plus)
        assertTrue("smartPickerFor = song" in plus)
        assertTrue("onKeep = { keepSmart(window) }," in queue)
    }

    /** The plus's tap, from the queue sheet: what it does, up to what it says to a screen reader. */
    private fun plus(queue: String) =
        queue.substringAfter("val keepSmart: (MediaMetadata) -> Unit = tap@{ song ->").substringBefore("val smartKeepName")

    @Test
    fun `the plus ticks only once the song is in, and a song left out stays Smart Shuffle's`() {
        // addAndSay says a failed write or a song left out itself, and calls onAdded only for what went in: "Added to"
        // and the plain row came after a failed write too (review of 7 Dec 2026).
        val plus = plus(code("ui/player/Queue.kt"))
        assertTrue("if (already || wrote) SmartOneTap.Kept(entity.name) else SmartOneTap.NotKept" in plus)
        assertTrue("SmartOneTap.NotKept -> notKept()" in plus)
        // The tick comes from the keep that landed, and the row turns plain only after it (MusicService.smartKept).
        assertTrue("is SmartOneTap.Kept -> smartKeptNow(song, context.getString(R.string.smart_shuffle_kept, done.name))" in plus)
        assertTrue("if (liked) smartKeptNow(song, context.getString(R.string.smart_shuffle_kept_liked)) else notKept()" in plus)
        // The add is noted for the engine once it is in, not before.
        assertTrue(plus.indexOf("if (wrote) ActivityLog.note(context, database, song.id, SignalKind.ADD_TO_PLAYLIST)") > plus.indexOf("addAndSay("))
    }

    @Test
    fun `a quick second tap on the plus does nothing, and its like is never taken back`() {
        val plus = plus(code("ui/player/Queue.kt"))
        // Marked in the tap itself, before anything is launched: a double tap put the song in twice, or liked and unliked it.
        assertTrue(plus.trimStart().startsWith("if (song.id in smartKeeping) return@tap\n        smartKeeping = smartKeeping + song.id\n"))
        assertTrue(plus.indexOf("smartKeeping = smartKeeping + song.id") < plus.indexOf(".launch"))
        // Let go of when the picker opens instead (twice), or the keep failed (twice).
        assertEquals(4, Regex("""notKept\(\)""").findAll(plus).count())
        // And the button itself takes no tap while its keep is on its way, or once it has landed.
        assertTrue("onClick = { if (kept == null && !keeping) onKeep() }," in code("ui/player/SmartShuffleRow.kt"))
        // Liked songs: a like, never a toggle.
        assertTrue("playerConnection.service.smartLike(song.id)" in plus)
        assertFalse("toggleLike(" in plus)
        val service = code("playback/MusicService.kt")
        val like = service.substringAfter("fun smartLike(id: String): Boolean {").substringBefore("\n    }\n")
        assertTrue("val turned = database.likeOn(id, downloadUtil) ?: return false" in like)
        assertFalse("toggleLike(" in like || "turnLike(" in like)
        // Read and written in one transaction, turned over only when it is not liked: two at once like it once.
        val on = code("playback/SongLike.kt").substringAfter("fun MusicDatabase.likeOn(").substringBefore("\n}\n")
        val transaction = on.substringAfter("transactionNow {").substringBefore("} ?: return null")
        assertTrue("val row = songRow(id) ?: return@transactionNow null" in transaction)
        assertTrue("if (!row.liked) liked = row.toggleLike().also { update(it) }" in transaction)
    }

    @Test
    fun `a screen reader hears the keep land`() {
        // A polite live region on the plus, whose name turns into the tick's words: before, only the icon's description
        // changed, and the button was gone a moment later.
        val row = code("ui/player/SmartShuffleRow.kt")
        val buttons = row.substringAfter("internal fun SmartShuffleButtons(").substringBefore("internal fun SmartShuffleNothingLine(")
        assertTrue("liveRegion = LiveRegionMode.Polite" in buttons)
        assertTrue("contentDescription = kept ?: keepName" in buttons)
        // Liked songs have their own words, which read right in French ("aux titres aimés", not "à Titres aimés").
        val queue = code("ui/player/Queue.kt")
        assertTrue("SmartShuffle.Keep.Like -> stringResource(R.string.smart_shuffle_keep_liked)" in queue)
    }

    @Test
    fun `nothing to mix in is said under the song playing, not at the foot of the list`() {
        // At the foot, a long playlist's queue (never folded) put it hundreds of rows below the song playing.
        val queue = code("ui/player/Queue.kt")
        assertTrue("if (smartNone != null && index == currentWindowIndex && !detachedHead && !isSearching) {\n                            SmartShuffleNothingLine(smartNone)" in queue)
        assertFalse("smart-shuffle-nothing" in queue)
        assertEquals(1, Regex("""SmartShuffleNothingLine\(""").findAll(queue).count())
    }

    @Test
    fun `a song picked from a list keeps Smart Shuffle on only where a tap could have turned it on`() {
        // A song picked from an album of three while Smart Shuffle showed left it on, with nothing ever added (review of
        // 7 Dec 2026): the pick is held to the tap's own rule.
        val service = code("playback/MusicService.kt")
        val link = service.substringAfter("private fun linkSmartQueue(list: String?, keep: Boolean) {").substringBefore("\n    }\n")
        assertTrue("val keepOn = keep && smartOfferedFor(q, list, picks = emptySet())" in link)
        assertTrue("keepOn = keepOn," in link)
        val offered = service.substringAfter("fun smartShuffleOffered(): Boolean {").substringBefore("\n    }\n")
        assertTrue("return smartOfferedFor(q, smartMarks.lists[q.id], smartMarks.picksOf(q.id, q.runId))" in offered)
        val rule = service.substringAfter("private fun smartOfferedFor(").substringBefore("\n    }\n")
        assertTrue("SmartShuffle.offered(smartSwitch, linked, yours, inRoom = together.value != null, casting = isCasting)" in rule)
    }

    @Test
    fun `every list start passes its list only with the flag on`() {
        for (path in starts) {
            val text = code(path)
            val passed = text.lines().filter { Regex("""\bsmartList = """).containsMatchIn(it) && "val smartList" !in it }
            assertTrue("$path passes no list", passed.isNotEmpty())
            for (line in passed) {
                val gated = "takeIf { Unreleased.SMART_SHUFFLE }" in line ||
                    (line.trim() == "smartList = smartList," &&
                        Regex("""val smartList = [^\n]*\n\s*\.takeIf \{ Unreleased\.SMART_SHUFFLE \}""").containsMatchIn(text))
                assertTrue("$path: $line", gated)
            }
        }
        // Of the library's own lists, Liked songs only: Downloaded songs, played offline or to save data, keep two steps.
        assertTrue("val smartList = SmartShuffle.LIKED.takeIf { playlistType == PlaylistType.LIKE }" in code("ui/screens/playlist/AutoPlaylistScreen.kt"))
        // And nowhere else: a radio, a search, the history, a folder or the library's shuffle start no list.
        val others = sources.walkTopDown().filter { it.extension == "kt" }.map { it.relativeTo(sources).path }
            .filter { it !in starts && it != "playback/queues/ListQueue.kt" }
            .filter { path -> code(path).lines().any { Regex("""\bsmartList = """).containsMatchIn(it) && "MutableStateFlow" !in it && "val smartList" !in it } }
            .toSet()
        assertEquals(emptySet<String>(), others)
    }

    @Test
    fun `without the flag the shuffle button keeps its two steps, and nothing is linked, asked for or kept`() {
        val connection = code("playback/PlayerConnection.kt")
        assertTrue(connection.substringAfter("private fun smartStepTaken(): Boolean {").trimStart().startsWith("if (!Unreleased.SMART_SHUFFLE) return false"))
        assertTrue("if (smartStepTaken()) return" in connection.substringAfter("fun triggerShuffle() {").substringBefore("\n    }\n"))
        val service = code("playback/MusicService.kt")
        for (name in listOf(
            "private fun refreshSmart()", "private fun linkSmartQueue(list: String?, keep: Boolean)", "fun smartShuffleOffered(): Boolean",
            "private fun askSmartPass(asked: Boolean)", "fun smartNotThis(song: MediaMetadata)", "fun smartNotThisUndone(song: MediaMetadata)",
            "fun smartKept(song: MediaMetadata)", "fun smartLike(id: String): Boolean",
        )) {
            assertTrue(name, service.substringAfter("$name {").trimStart().startsWith("if (!Unreleased.SMART_SHUFFLE) return"))
        }
        // Each way in from the rest of the service is behind the flag.
        for (call in listOf(
            "if (Unreleased.SMART_SHUFFLE) smartOff(currentQueue, unshuffling = true)",
            "if (Unreleased.SMART_SHUFFLE) smartAfterSongChange(mediaItem, reloaded = reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)",
            "if (closed && Unreleased.SMART_SHUFFLE) scope.launch { smartAgainAfterSheet() }",
            "smartStart = { keep -> if (Unreleased.SMART_SHUFFLE) linkSmartQueue((queue as? ListQueue)?.smartList, keep) },",
            "if (Unreleased.SMART_SHUFFLE && !smartMarksRead) {",
            "get() = Unreleased.SMART_SHUFFLE && smartOn.value",
        )) assertTrue(call, call in service)
        // Read with its comments, which mark where the collectors are.
        val collectors = File(sources, "playback/MusicService.kt").readText()
            .substringAfter("// Smart Shuffle: its switch, and a listening room").substringBefore("// NewPipe's player script")
        assertTrue(collectors.trimStart().lines().drop(1).first().trim() == "if (Unreleased.SMART_SHUFFLE) {")
        // The switch is drawn only with the flag, and found by the settings' search only then, by its name: the search's
        // own words go to translators (SettingsSearchTest), and these wait for his yes.
        assertTrue("if (Unreleased.SMART_SHUFFLE) SmartShuffleFrag()" in code("ui/screens/settings/PlayerSettings.kt"))
        assertTrue(
            "SettingEntry(Tour.ROUTE_PLAYER, R.string.smart_shuffle, there = Unreleased.SMART_SHUFFLE),"
                in code("ui/screens/settings/SettingsIndex.kt"),
        )
        // The queue sheet's marks, buttons and line only for it.
        val queue = code("ui/player/Queue.kt")
        assertTrue("val smartSaying = Unreleased.SMART_SHUFFLE && " in queue)
        // And nothing of it read without the flag: its flows, the step's, the sync mode only at the plus's tap.
        for (flow in listOf("smartPicks", "smartList", "smartNothing")) {
            assertTrue(flow, "val $flow = if (Unreleased.SMART_SHUFFLE) playerConnection.service.$flow.collectAsState().value else " in queue)
        }
        assertTrue("val smartOn = Unreleased.SMART_SHUFFLE && playerConnection.service.smartOn.collectAsState().value" in queue)
        assertFalse("rememberEnumPreference(key = YtmSyncModeKey" in queue)
        for (sheet in listOf(queue, code("ui/player/Player.kt"))) {
            assertTrue("val shuffleStep = if (Unreleased.SMART_SHUFFLE) playerConnection.shuffleStep.collectAsState().value" in sheet)
            assertFalse("playerConnection.shuffleStep.collectAsState()\n" in sheet)
        }
        // Made at its first read, which only those two make.
        assertTrue("internal val shuffleStep: StateFlow<SmartShuffle.Step> by lazy {" in connection)
    }

    @Test
    fun `its switch starts off, and the third step follows Shuffle`() {
        assertTrue("rememberPreference(SmartShuffleKey, defaultValue = false)" in code("ui/screens/settings/fragments/PlayerFrag.kt"))
        assertTrue("dataStore.data.map { it[SmartShuffleKey] ?: false }" in code("playback/MusicService.kt"))
        // Off takes the songs out from whatever turned shuffle off, before the queue loses its shuffle.
        val shuffle = code("playback/MusicService.kt").substringAfter("fun triggerShuffle() {").substringBefore("\n    }\n")
        assertTrue(shuffle.indexOf("smartOff(currentQueue, unshuffling = true)") in 0 until shuffle.indexOf("queueBoard.unShuffleCurrent()"))
    }

    @Test
    fun `its texts are short and plain, in both languages, and held from translators`() {
        val names = listOf(
            "smart_shuffle", "smart_shuffle_explain", "action_shuffle_smart", "smart_shuffle_mark", "smart_shuffle_keep",
            "smart_shuffle_kept", "smart_shuffle_keep_liked", "smart_shuffle_kept_liked", "smart_shuffle_drop",
            "smart_shuffle_nothing", "smart_shuffle_offline",
        )
        for (folder in listOf("values", "values-fr")) {
            val file = File("src/main/res/$folder/strings-ot.xml").readText()
            for (name in names) {
                val line = Regex("""<string name="$name"([^>]*)>(.*?)</string>""").find(file)
                assertTrue("$folder: $name", line != null)
                val (attributes, text) = line!!.destructured
                assertTrue("$folder: $name is held from translators", "translatable=\"false\"" in attributes)
                assertFalse("$folder: $name has a long dash", '—' in text || '–' in text)
                assertTrue("$folder: $name is three sentences at most", Regex("[.!?](?=\\s|$)").findAll(text).count() <= 3)
                assertFalse("$folder: $name has a semicolon", ';' in text)
            }
        }
    }
}
