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
        assertTrue("val SMART_SHUFFLE = BuildConfig.DEBUG && BuildConfig.BUILD_TYPE == \"debug\"" in flags)
        assertEquals(
            starts + setOf(
                "playback/MusicService.kt", "playback/PlayerConnection.kt", "ui/player/Queue.kt",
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
        val plus = queue.substringAfter("val keepSmart: (MediaMetadata) -> Unit = {").substringBefore("val smartKeepWhere")
        assertTrue("addAndSay(context, database, playlist, listOf(song.id), null)" in plus)
        // Only into a playlist the picker would offer; anything else opens the picker itself.
        assertTrue("SmartShuffle.oneTap(" in plus)
        assertTrue("smartPickerFor = song" in plus)
        assertTrue("onKeep = { keepSmart(window) }," in queue)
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
        // And nowhere else: a radio, a search, the history, a folder or the library's shuffle start no list.
        val others = sources.walkTopDown().filter { it.extension == "kt" }.map { it.relativeTo(sources).path }
            .filter { it !in starts && it != "playback/queues/ListQueue.kt" }
            .filter { path -> code(path).lines().any { Regex("""\bsmartList = """).containsMatchIn(it) && "MutableStateFlow" !in it } }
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
            "fun smartKept(song: MediaMetadata)",
        )) {
            assertTrue(name, service.substringAfter("$name {").trimStart().startsWith("if (!Unreleased.SMART_SHUFFLE) return"))
        }
        // Each way in from the rest of the service is behind the flag.
        for (call in listOf(
            "if (Unreleased.SMART_SHUFFLE) smartOff(currentQueue, unshuffling = true)",
            "if (Unreleased.SMART_SHUFFLE) smartAfterSongChange(mediaItem)",
            "if (closed && Unreleased.SMART_SHUFFLE) scope.launch { smartAgainAfterSheet() }",
            "smartStart = { keep -> if (Unreleased.SMART_SHUFFLE) linkSmartQueue((queue as? ListQueue)?.smartList, keep) },",
            "if (Unreleased.SMART_SHUFFLE && !smartMarksRead) {",
            "get() = Unreleased.SMART_SHUFFLE && smartOn.value",
        )) assertTrue(call, call in service)
        // Read with its comments, which mark where the collectors are.
        val collectors = File(sources, "playback/MusicService.kt").readText()
            .substringAfter("// Smart Shuffle: its switch, and a listening room").substringBefore("// NewPipe's player script")
        assertTrue(collectors.trimStart().lines().drop(1).first().trim() == "if (Unreleased.SMART_SHUFFLE) {")
        // The switch is drawn only with the flag, and found by the settings' search only then.
        assertTrue("if (Unreleased.SMART_SHUFFLE) SmartShuffleFrag()" in code("ui/screens/settings/PlayerSettings.kt"))
        assertTrue(
            "SettingEntry(Tour.ROUTE_PLAYER, R.string.smart_shuffle, words = listOf(R.string.search_words_smart_shuffle), there = Unreleased.SMART_SHUFFLE),"
                in code("ui/screens/settings/SettingsIndex.kt"),
        )
        // The queue sheet's marks, buttons and line only for it.
        assertTrue("val smartSaying = Unreleased.SMART_SHUFFLE && " in code("ui/player/Queue.kt"))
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
            "smart_shuffle_kept", "smart_shuffle_drop", "smart_shuffle_nothing", "smart_shuffle_nothing_why",
            "smart_shuffle_offline", "search_words_smart_shuffle",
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
