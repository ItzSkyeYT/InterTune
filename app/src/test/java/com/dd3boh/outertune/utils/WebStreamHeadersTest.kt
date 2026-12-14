/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import com.zionhuang.innertube.models.YouTubeClient
import okhttp3.Call
import okhttp3.Connection
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit

/** Which stream addresses are fetched with a web page's headers. Every address here is made up. */
class WebStreamHeadersTest {
    private fun address(client: String?, host: String = "rr3---sn-test.googlevideo.com") =
        "https://$host/videoplayback?expire=1791548840&ip=198.51.100.7&itag=251&mime=audio%2Fwebm" +
            (client?.let { "&c=$it" } ?: "") + "&n=abc&sig=def&pot=TOKEN&cpn=0123456789abcdef"

    @Test
    fun `the web music client's address is fetched as its page fetches it`() {
        assertEquals(
            mapOf(
                "User-Agent" to YouTubeClient.USER_AGENT_WEB,
                "Accept" to "*/*",
                "Accept-Language" to "en-US,en;q=0.9",
                "Origin" to "https://music.youtube.com",
                "Referer" to "https://music.youtube.com/",
            ),
            WebStreamHeaders.of(address("WEB_REMIX").toHttpUrl()),
        )
    }

    @Test
    fun `the embedded player's address names YouTube's own site`() {
        val headers = WebStreamHeaders.of(address("WEB_EMBEDDED_PLAYER").toHttpUrl())
        assertEquals("https://www.youtube.com", headers["Origin"])
        assertEquals("https://www.youtube.com/", headers["Referer"])
    }

    @Test
    fun `an app client's address, one that names no client and one on another host go out as they always have`() {
        for (plain in listOf(address("VISIONOS"), address("IOS"), address("ANDROID_VR"), address(null), address("WEB_REMIX", host = "example.com"),
            address("WEB_REMIX", host = "googlevideo.com.example.org"), address("WEB_REMIX").replace("https://", "http://"))) {
            assertTrue(plain, WebStreamHeaders.of(plain.toHttpUrl()).isEmpty())
        }
    }

    @Test
    fun `a request for a web client's address gets those headers, over whatever it had set, and keeps the rest`() {
        val asked = Request.Builder().url(address("WEB_REMIX")).header("Range", "bytes=2097152-2097167").header("User-Agent", "okhttp/5.1.0").build()
        val sent = WebStreamHeaders.on(asked)
        assertEquals(YouTubeClient.USER_AGENT_WEB, sent.header("User-Agent"))
        assertEquals("one User-Agent, the page's, and not the library's beside it", 1, sent.headers("User-Agent").size)
        assertEquals("https://music.youtube.com", sent.header("Origin"))
        assertEquals("https://music.youtube.com/", sent.header("Referer"))
        assertEquals("the range it asked for is still asked for", "bytes=2097152-2097167", sent.header("Range"))
        assertEquals(asked.url, sent.url)
        assertEquals("GET", sent.method)
    }

    @Test
    fun `a check keeps being a check, and any other request is handed back as it came`() {
        val check = WebStreamHeaders.on(Request.Builder().url(address("WEB_REMIX")).head().build())
        assertEquals("HEAD", check.method)
        assertEquals("https://music.youtube.com", check.header("Origin"))

        val app = Request.Builder().url(address("VISIONOS")).head().build()
        assertSame(app, WebStreamHeaders.on(app))
        assertNull(app.header("Origin"))
        assertNull(app.header("User-Agent"))
    }

    // ---- a song somebody uploaded to YouTube Music (#282) ----

    private val upload = "https://rr1---sn-test.c.youtube.com/videoplayback?expire=1791548840&ip=198.51.100.7&itag=141" +
        "&mime=audio%2Fmp4&c=WEB_REMIX&pot=TOKEN&cpn=0123456789abcdef"
    private val cookie = "SID=made-up; SAPISID=made-up/abc"

    @Test
    fun `an upload's address is fetched as YouTube Music's page fetches it, whichever client it names`() {
        for (address in listOf(upload, upload.replace("&c=WEB_REMIX", ""))) {
            val headers = WebStreamHeaders.of(address.toHttpUrl())
            assertEquals(address, "https://music.youtube.com", headers["Origin"])
            assertEquals(address, "https://music.youtube.com/", headers["Referer"])
            assertEquals(address, YouTubeClient.USER_AGENT_WEB, headers["User-Agent"])
            assertNull("never on the call: see accountCookie", headers["Cookie"])
        }
        // A page of YouTube's site that is not a stream gets nothing at all.
        assertTrue(WebStreamHeaders.of(upload.replace("/videoplayback", "/watch").toHttpUrl()).isEmpty())
    }

    @Test
    fun `the account's cookie is for an upload's address and for no other`() {
        assertEquals(cookie, WebStreamHeaders.cookieFor(upload.toHttpUrl(), cookie))
        for (other in listOf(
            address("WEB_REMIX"), address("WEB_EMBEDDED_PLAYER"), address("VISIONOS"), address("WEB_REMIX", host = "example.com"),
            upload.replace("/videoplayback", "/watch"), upload.replace("https://", "http://"), "https://music.youtube.com/youtubei/v1/player",
        )) {
            assertNull(other, WebStreamHeaders.cookieFor(other.toHttpUrl(), cookie))
        }
        // Signed out there is none, and one no header can carry is not sent.
        for (none in listOf(null, "", "   ", "SID=made\nup", "SID=caf\u00e9")) {
            assertNull(none, WebStreamHeaders.cookieFor(upload.toHttpUrl(), none))
        }
    }

    /** One hop of a fetch, as OkHttp hands it to a network interceptor: what is sent on is kept. */
    private class OneHop(private val asked: Request) : Interceptor.Chain {
        var sent: Request? = null
        override fun request(): Request = asked
        override fun proceed(request: Request): Response {
            sent = request
            return Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK").build()
        }
        override fun connection(): Connection? = null
        override fun call(): Call = throw UnsupportedOperationException("not asked here")
        override fun connectTimeoutMillis(): Int = 0
        override fun withConnectTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
        override fun readTimeoutMillis(): Int = 0
        override fun withReadTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
        override fun writeTimeoutMillis(): Int = 0
        override fun withWriteTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
    }

    @Test
    fun `the cookie goes on at each hop by that hop's address, so a redirect elsewhere goes without it`() {
        val interceptor = WebStreamHeaders.accountCookie { cookie }
        val toUpload = OneHop(Request.Builder().url(upload).header("Range", "bytes=0-").build())
        interceptor.intercept(toUpload)
        assertEquals(cookie, toUpload.sent?.header("Cookie"))
        assertEquals("bytes=0-", toUpload.sent?.header("Range"))
        // A redirect's next hop, to a stream host or anywhere else: decided anew, and without it.
        for (elsewhere in listOf(address("WEB_REMIX"), "https://example.com/videoplayback?itag=141")) {
            val hop = OneHop(Request.Builder().url(elsewhere).build())
            interceptor.intercept(hop)
            assertNull(elsewhere, hop.sent?.header("Cookie"))
        }
        val signedOut = OneHop(Request.Builder().url(upload).build())
        WebStreamHeaders.accountCookie { null }.intercept(signedOut)
        assertNull(signedOut.sent?.header("Cookie"))
    }

    @Test
    fun `the cookie is never put on the call, only by the network interceptor Calls gives an upload's fetch`() {
        // On the call it would follow a redirect anywhere: OkHttp keeps a call's headers for the next address.
        val sent = WebStreamHeaders.on(Request.Builder().url(upload).header("Range", "bytes=0-").build())
        assertNull(sent.header("Cookie"))
        assertEquals("https://music.youtube.com", sent.header("Origin"))
        assertEquals("bytes=0-", sent.header("Range"))
        val calls = code(File(sources, "utils/StreamFamily.kt").readText())
        assertTrue(calls.contains("addNetworkInterceptor(accountCookie)"))
        assertTrue(calls.contains("if (StreamCipher.isUploadAddress(request.url.toString())) withAccountCookie(client) else client"))
        assertFalse("an application interceptor's headers follow a redirect", Regex("""addInterceptor\(\s*accountCookie""").containsMatchIn(calls))
    }

    // ---- nothing but the address decides ----

    private val sources = File("src/main/java/com/dd3boh/outertune")

    /** The text without its comments, so a sentence that names a flag is not taken for a check. */
    private fun code(text: String) = text
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .lines().joinToString("\n") { it.substringBefore("//") }

    @Test
    fun `no flag and no kind of build stands between a web client's address and its headers`() {
        // They were put on only where the developer options' "Ask YouTube Music's web client
        // first" exists, which no release has. A flag is a constant of the build and a test
        // cannot turn it, so this reads the source: neither file so much as names one, in its
        // comments either.
        for (path in listOf("utils/WebStreamHeaders.kt", "utils/StreamFamily.kt")) {
            val text = File(sources, path).readText()
            assertFalse("$path names the flags", "Unreleased" in text)
            assertFalse("$path names the kind of build", "BuildConfig" in text)
        }
    }

    @Test
    fun `the developer's switch decides who is asked first and nothing about how a stream is fetched`() {
        // One read in each place its doc comment names: the row, the stored switch, and the walk
        // of the chain. The check's client and the player's each had a second one.
        val reads = sources.walkTopDown()
            .filter { it.extension == "kt" && it.name != "Unreleased.kt" }
            .associate { it.relativeTo(sources).path to Regex("""Unreleased\.WEB_CLIENT_FIRST\b""").findAll(code(it.readText())).count() }
            .filterValues { it > 0 }
        assertEquals(
            mapOf(
                "playback/MusicService.kt" to 1,
                "ui/screens/settings/fragments/DeveloperFrag.kt" to 1,
                "utils/YTPlayerUtils.kt" to 1,
            ),
            reads,
        )
        val walk = code(File(sources, "utils/YTPlayerUtils.kt").readText())
        assertTrue(Regex("""val trialOn = Unreleased\.WEB_CLIENT_FIRST && askWebClientFirst""").containsMatchIn(walk))
        // And none of the three places that fetch a stream puts the headers on for itself, where
        // one could again be left out: StreamFamily.Calls does it for all of them.
        for (path in listOf("utils/YTPlayerUtils.kt", "playback/MusicService.kt", "playback/DownloadUtil.kt")) {
            assertFalse("$path has headers of its own for a stream", "WebStreamHeaders" in code(File(sources, path).readText()))
        }
    }
}
