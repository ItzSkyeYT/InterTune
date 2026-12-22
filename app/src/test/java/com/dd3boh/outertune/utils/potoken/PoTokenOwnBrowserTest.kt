/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils.potoken

import okhttp3.Headers.Companion.headersOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The page that makes YouTube's tokens says which browser it is, and not which phone. BotGuard sees the real browser, and
 * YouTube refuses many of the tokens made under another one's name.
 */
class PoTokenOwnBrowserTest {

    private val source = File("src/main/java/com/dd3boh/outertune/utils/potoken/PoTokenWebView.kt").readText()

    @Test
    fun `the page and its requests go by one name, the real browser's`() {
        assertEquals("one place gives the page its name", 1, Regex("""userAgentString\s*=""").findAll(source).count())
        assertTrue("settings.userAgentString = userAgent" in source)
        assertTrue(""""User-Agent" to userAgent,""" in source)
        assertTrue("shortName(webView.settings.userAgentString)" in source)
        assertFalse("no other browser's name is written down here", "Windows NT" in source)
    }

    @Test
    fun `a phone's model, build and Android version stay out of the name`() {
        val own = "Mozilla/5.0 (Linux; Android 14; Pixel 5 Build/UP1A.231105.001; wv) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Version/4.0 Chrome/143.0.7499.34 Mobile Safari/537.36"
        assertEquals(
            "Mozilla/5.0 (Linux; Android 10; K; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/143.0.0.0 Mobile Safari/537.36",
            PoTokenWebView.shortName(own),
        )
        // What the page can ask the browser for beside its name says neither of them.
        assertTrue("""UserAgentMetadata.Builder(told).setModel("").setPlatformVersion("").build()""" in source)
    }

    @Test
    fun `a tablet's name has no Mobile in it, as its own has none`() {
        val own = "Mozilla/5.0 (Linux; Android 13; SM-X700 Build/TP1A.220624.014; wv) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Version/4.0 Chrome/139.0.7258.94 Safari/537.36"
        assertEquals(
            "Mozilla/5.0 (Linux; Android 10; K; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/139.0.0.0 Safari/537.36",
            PoTokenWebView.shortName(own),
        )
    }

    @Test
    fun `a WebView from before Chrome's short name keeps its Android version, not the model`() {
        val own = "Mozilla/5.0 (Linux; Android 7.0; SM-G930F Build/NRD90M; wv) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Version/4.0 Chrome/64.0.3282.137 Mobile Safari/537.36"
        assertEquals(
            "Mozilla/5.0 (Linux; Android 7.0; K; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/64.0.0.0 Mobile Safari/537.36",
            PoTokenWebView.shortName(own),
        )
    }

    @Test
    fun `a name with other letters in it is still fit for a request`() {
        for (own in listOf("Mozilla/5.0 (Linux; Android 14; 小米 14 Build/UKQ1; wv) Chrome/139.0.0.0 Mobile Safari/537.36", "小米 browser")) {
            val name = PoTokenWebView.shortName(own)
            assertEquals(name, headersOf("User-Agent", name)["User-Agent"])
            assertFalse("小米" in name)
        }
    }
}
