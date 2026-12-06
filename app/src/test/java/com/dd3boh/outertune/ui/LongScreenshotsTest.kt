/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui

import com.dd3boh.outertune.ui.utils.LongScreenshots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Long screenshots of the lists ("Capture more", One UI's Scroll capture), his complaint of 6 Dec 2026. Compose scrolls
 * the list for Android and paints the window piece by piece (LongScreenshots.kt): what floats over a list came out
 * halfway down the picture over the rows it hid, and a pull to refresh took the scrolling for a pull, so rows came out
 * twice. While Android captures, the floating things are not drawn and the pulls stand aside, and never past a touch on
 * the app or a minute, for a capture Android gives up on without ending it.
 */
class LongScreenshotsTest {
    private val root = File("src/main/java/com/dd3boh/outertune")
    private fun src(path: String) = File(root, path).readText()
    private val sources = root.walkTopDown().filter { it.extension == "kt" }.toList()

    /**
     * The code without its comments, so a comment that names a call is not taken for it: blocks that start a line, and
     * what follows a double slash that starts a line or comes after a space (so not the one of an address in a string,
     * and no star-slash pair inside a string such as a file type is taken for a comment either).
     */
    private fun code(text: String) = text
        .replace(Regex("""(?m)^\s*/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.replace(Regex("""(^|\s)//.*$"""), "") }

    /** The argument list of the call that starts at [at], brackets counted. */
    private fun arguments(text: String, at: Int): String {
        val open = text.indexOf('(', at)
        var depth = 0
        for (i in open until text.length) {
            when (text[i]) {
                '(' -> depth++
                ')' -> if (--depth == 0) return text.substring(open, i + 1)
            }
        }
        error("no end to the call at $at")
    }

    @Test
    fun `every pull to refresh stands aside while Android captures`() {
        val pulls = sources.flatMap { file ->
            val text = code(file.readText())
            // Material's modifier, on a line of a chain of its own or on a modifier: not a view model's pullToRefresh().
            Regex("""(?m)^\s*\.pullToRefresh\(|[mM]odifier\.pullToRefresh\(""").findAll(text)
                .map { file.name to arguments(text, it.range.first) }.toList()
        }
        // Only the quiet box pulls, and it stands aside while Android captures.
        assertEquals(listOf("LongScreenshots.kt"), pulls.map { it.first })
        assertTrue(pulls.single().second, "enabled = !scrollCaptureInProgress()" in pulls.single().second)
        // Material's own box cannot be told, so none is used: the quiet one is that box written out.
        for (file in sources) {
            val text = code(file.readText())
            assertTrue(file.name, Regex("""(?<![A-Za-z])PullToRefreshBox\(""").find(text) == null)
        }
        // Home and the six lists of the library and the auto playlists, each in a quiet box of its own, so that a
        // capture starting composes the box again and not the whole screen.
        val boxes = sources.filter { "QuietPullToRefreshBox(" in code(it.readText()) && it.name != "LongScreenshots.kt" }
        assertEquals(
            setOf("HomeScreen.kt", "LibraryScreen.kt", "LibrarySongsScreen.kt", "LibraryAlbumsScreen.kt", "LibraryArtistsScreen.kt",
                "LibraryPlaylistsScreen.kt", "AutoPlaylistScreen.kt"),
            boxes.map { it.name }.toSet(),
        )
    }

    @Test
    fun `what floats over a page is gone from a long screenshot`() {
        // The app marks what floats over the pages for the arrow keys (dpadOverlay): each of those files hides it too.
        val floating = sources.filter { file ->
            file.name != "DpadFocus.kt" && ".dpadOverlay()" in code(file.readText())
        }.map { it.name }.toSet()
        assertEquals(
            setOf("MainActivity.kt", "BottomSheet.kt", "FloatingTopBar.kt", "HideOnScrollFAB.kt", "OnlineSearchResult.kt", "SearchScreen.kt"),
            floating,
        )
        for (file in sources.filter { it.name in floating }) {
            assertTrue(file.name, ".hiddenWhileScrollCapture(" in code(file.readText()))
        }
        // The scrollbar, which a list's scrolling shows, and the fade at the top of a page without a bar.
        assertTrue("BoxWithConstraints(modifier.fillMaxSize().hiddenWhileScrollCapture())" in src("ui/component/ScrollBar.kt"))
        assertTrue("Box(modifier.fillMaxWidth().hiddenWhileScrollCapture().topBarFade()" in src("ui/component/FloatingTopBar.kt"))
        // The search bar stays while it is open over the whole screen: then it is what is captured.
        assertTrue("Modifier.hiddenWhileScrollCapture(hides = !searchActive)" in src("ui/screens/search/SearchScreen.kt"))
    }

    @Test
    fun `a bar or a button its screen draws goes where the screen draws it`() {
        // With glass on the screen draws the bar from a layer the bar records (drawnBy): hidden after that, the layer
        // goes empty; hidden before it, the layer would keep the bar as it last was and the screen would draw that.
        inOrderOf(code(src("ui/component/FloatingTopBar.kt")), "Modifier.drawnBy(host!!).graphicsLayer()", ".hiddenWhileScrollCapture()", ".topBarFade()")
        inOrderOf(code(src("ui/component/HideOnScrollFAB.kt")), ".drawnBy(host)", ".graphicsLayer()", ".hiddenWhileScrollCapture()", ".floatingGlass(")
    }

    @Test
    fun `the flag is Compose's own, followed once and read where it is drawn`() {
        val util = code(src("ui/utils/LongScreenshots.kt"))
        // Compose's flag is read in one place only, the watch at the top of the window.
        assertEquals(1, util.split("LocalScrollCaptureInProgress.current").size - 1)
        assertTrue("LongScreenshotWatch()" in code(src("MainActivity.kt")))
        // What floats is hidden in its drawing, so nothing is composed again as a capture starts.
        assertTrue("Modifier.drawWithContent { if (!(hidesNow.value && LongScreenshots.active)) drawContent() }" in util)
        // The box written out as Material 3 1.4.0 writes PullToRefreshBox: the content, then the indicator.
        val box = util.substringAfter("fun QuietPullToRefreshBox(")
        inOrderOf(box, "enabled = !scrollCaptureInProgress()", "content()", "indicator()")
    }

    @Test
    fun `a long screenshot Android gives up on cannot keep the bars hidden`() {
        // On the emulator a piece failed in Android's own code and the tool never ended the session: Compose's flag
        // stayed on, and with it the bars stayed gone. A touch on the app, or a minute, brings them back.
        LongScreenshots.follow(true)
        assertTrue(LongScreenshots.active)
        LongScreenshots.touched()
        assertFalse(LongScreenshots.active)
        LongScreenshots.follow(true)
        LongScreenshots.follow(false)
        assertFalse(LongScreenshots.active)
        assertTrue(LongScreenshots.LONGEST_MS in 10_000L..60_000L)
        val main = code(src("MainActivity.kt"))
        inOrderOf(main.substringAfter("override fun onUserInteraction()"), "super.onUserInteraction()", "LongScreenshots.touched()")
        val watch = code(src("ui/utils/LongScreenshots.kt")).substringAfter("fun LongScreenshotWatch()")
        inOrderOf(watch, "LaunchedEffect(capturing)", "delay(LongScreenshots.LONGEST_MS)", "LongScreenshots.follow(false)")
    }

    private fun inOrderOf(text: String, vararg parts: String) {
        var at = -1
        for (part in parts) {
            val next = text.indexOf(part, at + 1)
            assertTrue("$part, in the order ${parts.toList()}", next > at)
            at = next
        }
    }
}
