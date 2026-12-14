/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A web view whose page process dies (a crash, or Android ending it for memory) ends the whole app unless its
 * WebViewClient answers onRenderProcessGone. Last.fm's sign-in showed a blank page for a few seconds and then the app
 * closed on a realme (#401): the two sign-in pages didn't answer it, while the hidden PoToken and cipher pages did.
 * Every file that makes a web view and loads a page in it answers it now; WebViewCheck's throwaway one loads nothing.
 */
class WebViewsSurviveTheirPageTest {

    private val main = File("src/main/java")

    private fun makersOfWebViews(): List<File> =
        main.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { Regex("""\bWebView\(\s*(context|ctx|appContext|it)\b""").containsMatchIn(it.readText()) }
            .toList()

    @Test
    fun `every web view that loads a page answers the death of its page process`() {
        val makers = makersOfWebViews().filterNot { it.name == "WebViewCheck.kt" }
        assertTrue("no web view found: the scan looks in the wrong place", makers.size >= 4)
        val missing = makers.filterNot { "override fun onRenderProcessGone" in it.readText() }.map { it.name }
        assertEquals("these make a web view without answering onRenderProcessGone", emptyList<String>(), missing)
    }

    @Test
    fun `the sign-in pages keep the app alive and say why`() {
        for (name in listOf("ui/screens/LoginScreen.kt", "ui/screens/LastFmLoginScreen.kt", "ui/screens/DiscordLoginScreen.kt")) {
            val source = File(main, "com/dd3boh/outertune/$name").readText()
            assertTrue("$name doesn't hand the gone page to WebViewCheck.signInPageGone", "WebViewCheck.signInPageGone(view)" in source)
            assertTrue("$name doesn't show SignInPageStoppedNote", "SignInPageStoppedNote(" in source)
        }
        val check = File(main, "com/dd3boh/outertune/utils/WebViewCheck.kt").readText()
        val body = check.substringAfter("fun signInPageGone").substringBefore("const val SYSTEM_WEBVIEW")
        assertTrue("signInPageGone must answer true, or Android ends the app", "return true" in body)
    }
}
