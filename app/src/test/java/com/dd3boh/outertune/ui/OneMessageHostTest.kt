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
 * Every message of the app is drawn once, by the host in MainActivity.
 *
 * Fourteen screens drew a copy of their own from the same state as well (LocalSnackbarHostState), so
 * every message was shown twice. Where both stood in one place it went unseen; a local playlist's copy
 * had no insets and sat at the foot of the screen, under the tab dock, which the glass dock showed
 * blurred and the Material bar hid (a tester's screenshot of 8 Dec 2026, "plays next" twice). A screen
 * may still keep a state of its own with its own host, as Blocked artists does.
 */
class OneMessageHostTest {

    private val sources = File("src/main/java")

    @Test
    fun `no screen draws the app's messages a second time`() {
        val twice = sources.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name != "MainActivity.kt" }
            .filter { file ->
                val text = file.readText()
                "LocalSnackbarHostState" in text && Regex("""\bSnackbarHost\(""").containsMatchIn(text)
            }
            .map { it.path }
            .toList()
        assertTrue("these draw the shared messages again: $twice", twice.isEmpty())
    }

    @Test
    fun `MainActivity draws them, over the mini player and the tabs, and over the keyboard`() {
        val main = File(sources, "com/dd3boh/outertune/MainActivity.kt").readText()
        assertEquals(1, Regex("""\bSnackbarHost\(""").findAll(main).count())
        assertTrue(main.contains("hostState = snackbarHostState,"))
        assertTrue(main.contains(".windowInsetsPadding(LocalPlayerAwareWindowInsets.current.union(WindowInsets.ime))"))
    }
}
