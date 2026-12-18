/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * What decides a list's rows is set on the main thread (#473).
 *
 * A LazyColumn works out its rows from its content as it is measured, and one measure reads that
 * content twice: once for how many rows there are, and once for the row it puts down. A state the
 * content decides its rows by (an `if` around an item, the list handed to items) that a coroutine
 * on IO sets can change between the two reads, and the list then asks for a row that is not there:
 * "Index 2, size 2", and the app closed. Add to playlist's note about files from this phone was
 * such a row, its flag set on IO by the database's answer a moment after the picker opened, as it
 * is first measured; opened from Folders, every song is a file. Import playlist filled its two
 * lists on the scanner's thread.
 *
 * This reads the source, as ToastOnMainThreadTest does. In every lazy list, ListDialog and
 * GridMenu, a state of the function around it that its rows are decided by is never written in a
 * block that runs on IO, Default or the scanner's dispatcher with no switch back to Main. What the
 * rows show is left out: the items' bodies, and the lambdas the content only hands on (a menu
 * entry's tap), which do not run while the rows are counted.
 */
class ListRowsOnMainThreadTest {
    private val sources = File("src/main/java/com/dd3boh/outertune")

    private val offMainStart = Regex(
        """\b(launch|withContext|async)\((Dispatchers\.IO|Dispatchers\.Default|lmScannerCoroutine)""" +
            """|\bCoroutineScope\((Dispatchers\.IO|Dispatchers\.Default|lmScannerCoroutine)\)\.(launch|async)"""
    )
    private val onMainStart = Regex(
        """\bwithContext\((Dispatchers\.)?Main|\blaunch\(Dispatchers\.Main|\brunBlocking\(Dispatchers\.Main""" +
            """|\bHandler\(Looper\.getMainLooper\(\)\)\.post|\brunOnUiThread\b|\bCoroutineScope\((Dispatchers\.)?Main"""
    )
    private val suspendFunction = Regex("""\bsuspend\b(\s+\w+)*\s+fun\b""")
    private val anyFunction = Regex("""\bfun\b""")

    /** The calls whose trailing block lays out rows. */
    private val listCall = Regex(
        """(?<![\w.])(?<!fun )(ListDialog|LazyColumn|LazyRow|LazyVerticalGrid|LazyHorizontalGrid|""" +
            """LazyVerticalStaggeredGrid|LazyHorizontalStaggeredGrid|GridMenu)\s*([({])"""
    )

    /** The blocks that run where they stand while the rows are counted. Any other block is handed on. */
    private val runsInPlace = setOf(
        "if", "else", "when", "for", "while", "do", "try", "catch", "finally",
        "run", "let", "also", "apply", "with", "repeat", "use", "takeIf", "takeUnless",
        "forEach", "forEachIndexed", "fastForEach", "fastForEachIndexed",
    )

    private val stateBy = Regex("""\b(?:var|val)\s+(\w+)\s+by\s+(?:remember|rememberSaveable)\b""")
    private val stateHeld = Regex("""\b(?:val|var)\s+(\w+)\s*=\s*remember(?:Saveable)?\b[^\n{]*\{\s*mutableState(?:List|Map)?Of""")
    private val topFunction = Regex("""^(?:[\w@]+\s+)*fun\s""", RegexOption.MULTILINE)
    private val identifier = Regex("""\b[A-Za-z_]\w*\b""")

    /** Just past the string, character or comment that starts at [at], or -1 when none starts there. */
    private fun pastQuoted(text: String, at: Int): Int {
        val end = text.length
        return when {
            text.startsWith("//", at) -> text.indexOf('\n', at).let { if (it < 0) end else it }
            text.startsWith("/*", at) -> text.indexOf("*/", at + 2).let { if (it < 0) end else it + 2 }
            text.startsWith("\"\"\"", at) -> pastString(text, at + 3, raw = true)
            text[at] == '"' -> pastString(text, at + 1, raw = false)
            text[at] == '\'' && at + 1 < end && text[at + 1] == '\\' -> text.indexOf('\'', at + 3).let { if (it < 0) end else it + 1 }
            text[at] == '\'' -> minOf(at + 3, end)
            else -> -1
        }
    }

    /** Just past the end of a string whose text starts at [from], its templates' braces stepped over. */
    private fun pastString(text: String, from: Int, raw: Boolean): Int {
        var i = from
        while (i < text.length) {
            when {
                raw && text.startsWith("\"\"\"", i) -> return i + 3
                !raw && text[i] == '"' -> return i + 1
                !raw && text[i] == '\\' -> i += 2
                text.startsWith("\${", i) -> i = closing(text, i + 1) + 1
                else -> i++
            }
        }
        return text.length
    }

    /** Where the bracket at [at] is closed, strings and comments stepped over. */
    private fun closing(text: String, at: Int): Int {
        var depth = 0
        var i = at
        while (i < text.length) {
            val past = pastQuoted(text, i)
            if (past >= 0) {
                i = past
                continue
            }
            when (text[i]) {
                '(', '{', '[' -> depth++
                ')', '}', ']' -> if (--depth == 0) return i
            }
            i++
        }
        return text.length - 1
    }

    /** What opens the block at [at]: the name before it ("if", "items"), "->" for a branch of a when, "" for a lambda handed on. */
    private fun head(text: String, at: Int): String {
        var i = at - 1
        while (i >= 0 && text[i].isWhitespace()) i--
        if (i >= 0 && text[i] == ')') {
            var depth = 0
            while (i >= 0) {
                if (text[i] == ')') depth++
                if (text[i] == '(' && --depth == 0) break
                i--
            }
            i--
            while (i >= 0 && text[i].isWhitespace()) i--
        }
        if (i < 0) return ""
        if (i >= 1 && text[i] == '>' && text[i - 1] == '-') return "->"
        val end = i + 1
        while (i >= 0 && (text[i].isLetterOrDigit() || text[i] == '_')) i--
        return text.substring(i + 1, end)
    }

    /** [block] with what does not run while the rows are counted set aside: the items' bodies, and every lambda handed on. */
    private fun rowsLevel(block: String): String {
        val kept = StringBuilder()
        var i = 0
        while (i < block.length) {
            val past = pastQuoted(block, i)
            if (past >= 0) {
                kept.append(' ')
                i = past
            } else if (block[i] == '{' && head(block, i).let { it != "->" && it !in runsInPlace }) {
                kept.append(' ')
                i = closing(block, i) + 1
            } else {
                kept.append(block[i])
                i++
            }
        }
        return kept.toString()
    }

    /** Each list in [text], or each made by [call]: where its call starts, and the block that lays out its rows. */
    private fun lists(text: String, call: String? = null): List<Pair<Int, String>> = listCall.findAll(text).mapNotNull { m ->
        if (call != null && m.groupValues[1] != call) return@mapNotNull null
        val lineStart = text.lastIndexOf('\n', m.range.first) + 1
        val before = text.substring(lineStart, m.range.first)
        if ("//" in before || before.trimStart().startsWith("*")) return@mapNotNull null
        var brace = m.groups[2]!!.range.first
        if (text[brace] == '(') {
            brace = closing(text, brace) + 1
            while (brace < text.length && text[brace].isWhitespace()) brace++
            if (brace >= text.length || text[brace] != '{') return@mapNotNull null
        }
        m.range.first to text.substring(brace + 1, closing(text, brace))
    }.toList()

    /** The top-level function around [at]: where it starts, and its text up to the brace that ends it at the start of a line. */
    private fun functionAround(text: String, at: Int): Pair<Int, String> {
        val start = topFunction.findAll(text).map { it.range.first }.lastOrNull { it <= at } ?: 0
        val close = text.indexOf("\n}", at)
        return start to text.substring(start, if (close < 0) text.length else close + 2)
    }

    /** The states [function] keeps: `var x by remember { ... }`, `val list = remember { mutableStateListOf() }`. */
    private fun states(function: String): Set<String> =
        (stateBy.findAll(function) + stateHeld.findAll(function)).map { it.groupValues[1] }.toSet()

    /** The states of [function] that the rows of [block] are decided by. */
    private fun decidedBy(block: String, function: String): Set<String> =
        identifier.findAll(rowsLevel(block)).map { it.value }.toSet() intersect states(function)

    /** The states that the rows of the lists [call] makes in [text] are decided by. */
    private fun decidedIn(text: String, call: String): Set<String> =
        lists(text, call).flatMap { (at, block) -> decidedBy(block, functionAround(text, at).second) }.toSet()

    /** Where [name] is set, or changed as a list. */
    private fun writes(name: String) = Regex(
        """(?<![\w.])(?<!val )(?<!var )""" + Regex.escape(name) +
            """\s*(=(?![=>])|\+=|-=|\[[^\]]*]\s*=(?!=)|\.\s*(add|addAll|clear|remove|removeAll|removeAt|removeRange|set|retainAll|apply|sort|sortBy|sortWith|swap)\b)"""
    )

    /** Whether what is at [col] of line [at] runs off the main thread: the nearest block around it that says so decides. */
    private fun runsOffMain(lines: List<String>, at: Int, col: Int): Boolean {
        val before = lines[at].substring(0, col)
        if (onMainStart.containsMatchIn(before)) return false
        if (offMainStart.containsMatchIn(before)) return true
        var depth = 0
        for (j in at - 1 downTo 0) {
            val line = lines[j]
            depth += line.count { it == '}' } - line.count { it == '{' }
            if (depth < 0) {
                if (onMainStart.containsMatchIn(line)) return false
                if (offMainStart.containsMatchIn(line)) return true
                // The body of a function: a suspend function's thread is its caller's.
                declaration(lines, j)?.let { return suspendFunction.containsMatchIn(it) }
                depth = 0
            }
        }
        return false
    }

    /** The function declaration whose body opens on line [at], or null when the block there is not one. */
    private fun declaration(lines: List<String>, at: Int): String? {
        for (i in at downTo maxOf(0, at - 12)) {
            if (anyFunction.containsMatchIn(lines[i])) return lines.subList(i, at + 1).joinToString(" ")
            // Past the start of the signature: the block is a lambda or a class, not a function.
            if (i != at && ('{' in lines[i] || '}' in lines[i])) return null
        }
        return null
    }

    /** In [text], each write off the main thread of a state some list decides its rows by: its line, from 1, and the state. */
    private fun violations(text: String): List<Pair<Int, String>> = lists(text).flatMap { (at, block) ->
        val (start, function) = functionAround(text, at)
        val firstLine = text.substring(0, start).count { it == '\n' }
        val lines = function.lines()
        decidedBy(block, function).flatMap { name ->
            val write = writes(name)
            lines.indices.filter { i -> write.findAll(lines[i]).any { runsOffMain(lines, i, it.range.first) } }
                .map { i -> firstLine + i + 1 to name }
        }
    }.distinct().sortedBy { it.first }

    /** The same for every source file, as "file:line state". */
    private fun violations(): List<String> = sources.walkTopDown().filter { it.isFile && it.extension == "kt" }.flatMap { file ->
        violations(file.readText()).map { (line, name) -> "${file.relativeTo(sources).path}:$line $name" }
    }.toList()

    @Test
    fun `no list's rows are decided by a state written off the main thread`() {
        assertEquals(emptyList<String>(), violations())
    }

    @Test
    fun `the search sees what decides the rows of Add to playlist and of Folders`() {
        // So that it cannot pass by looking at nothing.
        val dialog = decidedIn(File(sources, "ui/dialog/AddToPlaylistDialog.kt").readText(), "ListDialog")
        assertTrue(dialog.toString(), "localAmongSongs" in dialog)
        val folders = decidedIn(File(sources, "ui/screens/library/FolderScreen.kt").readText(), "LazyColumn")
        assertTrue(folders.toString(), folders.containsAll(listOf("isSearching", "shownFolders", "mutableSongs", "searchedSongs")))
    }

    @Test
    fun `the search finds Add to playlist's note as 0_13_5 set it, and not as it is set now`() {
        val was = """
            @Composable
            fun AddToPlaylistDialog(songIds: List<String>?, onDismiss: () -> Unit) {
                val coroutineScope = rememberCoroutineScope()
                var localAmongSongs by remember {
                    mutableStateOf(false)
                }
                var inPlaylists by remember { mutableStateOf(emptySet<String>()) }
                LaunchedEffect(songIds) {
                    coroutineScope.launch(Dispatchers.IO) {
                        localAmongSongs = songIds?.let { s -> database.anyLocalSong(s) } ?: false
                        inPlaylists = database.playlistIdBySongsChunked(songIds.orEmpty())
                    }
                }
                ListDialog(onDismiss = onDismiss) {
                    item { CreatePlaylist() }
                    if (localAmongSongs) {
                        item { InfoLabel() }
                    }
                    items(playlists) { playlist ->
                        PlaylistListItem(playlist, checked = playlist.id in inPlaylists)
                    }
                }
            }
        """.trimIndent()
        // The note's flag decides a row; the ticks, set on IO as well, are only shown in the rows.
        assertEquals(listOf(10 to "localAmongSongs"), violations(was))

        val now = """
            @Composable
            fun AddToPlaylistDialog(songIds: List<String>?, onDismiss: () -> Unit) {
                var localAmongSongs by remember {
                    mutableStateOf(false)
                }
                LaunchedEffect(songIds) {
                    localAmongSongs = songIds?.let { s -> withContext(Dispatchers.IO) { database.anyLocalSong(s) } } ?: false
                }
                ListDialog(onDismiss = onDismiss) {
                    item { CreatePlaylist() }
                    if (localAmongSongs) {
                        item { InfoLabel() }
                    }
                }
            }
        """.trimIndent()
        assertEquals(emptyList<Pair<Int, String>>(), violations(now))
    }

    @Test
    fun `the search finds Import playlist's lists filled on the scanner's thread, and not once filled on the main thread`() {
        val was = """
            @Composable
            fun ImportM3uDialog() {
                val importedSongs = remember { mutableStateListOf<Song>() }
                val launcher = rememberLauncherForActivityResult(OpenDocument()) { uri ->
                    CoroutineScope(lmScannerCoroutine).launch {
                        val result = loadM3u(uri)
                        importedSongs.clear()
                        importedSongs.addAll(result.first)
                    }
                }
                LazyColumn {
                    itemsIndexed(items = importedSongs, key = { index, _ -> index }) { _, song -> Text(song.title) }
                }
            }
        """.trimIndent()
        assertEquals(listOf(7 to "importedSongs", 8 to "importedSongs"), violations(was))

        val now = """
            @Composable
            fun ImportM3uDialog() {
                val importedSongs = remember { mutableStateListOf<Song>() }
                val launcher = rememberLauncherForActivityResult(OpenDocument()) { uri ->
                    CoroutineScope(lmScannerCoroutine).launch {
                        val result = loadM3u(uri)
                        withContext(Dispatchers.Main) {
                            importedSongs.clear()
                            importedSongs.addAll(result.first)
                        }
                    }
                }
                LazyColumn {
                    itemsIndexed(items = importedSongs, key = { index, _ -> index }) { _, song -> Text(song.title) }
                }
            }
        """.trimIndent()
        assertEquals(emptyList<Pair<Int, String>>(), violations(now))
    }

    @Test
    fun `a menu entry's tap is not a row`() {
        // A folder's menu reads its songs on IO when an entry is tapped; the entries themselves are not decided by them.
        val menu = """
            @Composable
            fun FolderMenu(folder: DirectoryTree) {
                val allFolderSongs = remember { mutableStateListOf<Song>() }
                GridMenu {
                    if (folder.toList().isEmpty()) return@GridMenu
                    GridMenuItem(icon = Icons.Rounded.PlaylistAdd, title = R.string.add_to_playlist) {
                        coroutineScope.launch(Dispatchers.IO) {
                            allFolderSongs.clear()
                            allFolderSongs.addAll(database.localSongsInDirDeep(folder.path))
                        }
                    }
                }
            }
        """.trimIndent()
        assertEquals(emptyList<Pair<Int, String>>(), violations(menu))
    }
}
