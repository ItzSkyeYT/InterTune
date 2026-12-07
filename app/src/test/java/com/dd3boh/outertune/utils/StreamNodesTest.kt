/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

/**
 * #353: on one phone every connection to some stream servers timed out ("failed to connect to rr6-... after 5000ms"),
 * and 10 of 15 songs failed. A stream address names a second server in its mn= parameter, which serves the very same
 * address under its own name (tried 5 Dec 2026, experiments/release-0.13.5/bugs/353/).
 */
class StreamNodesTest {

    private val first = "rr4---sn-25ge7nsd.googlevideo.com"
    private val second = "rr4---sn-4g5e6nsz.googlevideo.com"
    private val path = "/videoplayback?expire=1796500000&ei=abc&ip=203.0.113.7&id=o-AbC&itag=251" +
        "&mh=Xy&mm=31%2C29&mn=sn-25ge7nsd%2Csn-4g5e6nsz&ms=au%2Crdu&mv=m&mvi=4&pl=24&fvip=1&mime=audio%2Fwebm&sig=AJfQdSs"
    private val address = "https://$first$path"

    private var clock = 1_000_000L
    private val asked = mutableListOf<String>()

    /** The servers that give no answer, by host, and with what. */
    private val silent = mutableMapOf<String, () -> IOException>()

    /** What a server that answers sends. */
    private var code = 200

    private val network = Interceptor { chain ->
        val request = chain.request()
        asked += "${request.method} ${request.url.host}"
        silent[request.url.host]?.let { throw it() }
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("x").body("".toResponseBody(null)).build()
    }

    private val client = OkHttpClient.Builder().addInterceptor(StreamNodes.interceptor).addInterceptor(network).build()

    private fun get(url: String = address, method: String = "GET"): Response =
        client.newCall(Request.Builder().url(url).method(method, if (method == "POST") "x".toRequestBody() else null).build()).execute()

    @Before
    fun setUp() {
        StreamNodes.forget()
        StreamNodes.now = { clock }
    }

    @After
    fun tearDown() {
        StreamNodes.forget()
        StreamNodes.now = { System.nanoTime() / 1_000_000 }
    }

    @Test
    fun `an address's second server is its mn's second name, with nothing else changed`() {
        val url = address.toHttpUrl()
        val other = StreamNodes.second(url)!!
        assertEquals(second, other.host)
        assertEquals(url.encodedPath, other.encodedPath)
        assertEquals(url.encodedQuery, other.encodedQuery)
        assertEquals(url.scheme, other.scheme)
    }

    @Test
    fun `there is none to move to for an address that names none, or is at its second already`() {
        assertNull(StreamNodes.second("https://$first/videoplayback?id=o-AbC&itag=251".toHttpUrl()))
        assertNull(StreamNodes.second("https://$first/videoplayback?mn=sn-25ge7nsd".toHttpUrl()))
        assertNull("one step at most", StreamNodes.second("https://$second$path".toHttpUrl()))
        assertNull(StreamNodes.second("https://redirector.googlevideo.com$path".toHttpUrl()))
        assertNull(StreamNodes.second("https://music.youtube.com$path".toHttpUrl()))
        assertNull(StreamNodes.second("https://$first/videoplayback?mn=sn-25ge7nsd%2Cevil.example.com".toHttpUrl()))
        assertNull(StreamNodes.second("https://$first/videoplayback?mn=sn-25ge7nsd%2Csn-25ge7nsd".toHttpUrl()))
    }

    @Test
    fun `a server that gives no answer has the second asked, which plays`() {
        silent[first] = { SocketTimeoutException("failed to connect to a stream host after 5000ms") }
        get().use { assertEquals(200, it.code); assertEquals(second, it.request.url.host) }
        assertEquals(listOf("GET $first", "GET $second"), asked)
        assertTrue(StreamNodes.isQuiet(first))
    }

    @Test
    fun `while it is quiet the next pieces and checks go to the second at once`() {
        silent[first] = { SocketTimeoutException("failed to connect") }
        get().close()
        asked.clear()
        get().close()
        get(method = "HEAD").close()
        assertEquals(listOf("GET $second", "HEAD $second"), asked)
    }

    @Test
    fun `after the quiet time the first is asked again`() {
        silent[first] = { ConnectException("failed to connect") }
        get().close()
        silent.clear()
        clock += StreamNodes.QUIET_MS
        asked.clear()
        get().use { assertEquals(first, it.request.url.host) }
        assertEquals(listOf("GET $first"), asked)
    }

    @Test
    fun `no name for it and no route to it are no answer too`() {
        silent[first] = { UnknownHostException("no address") }
        get().use { assertEquals(second, it.request.url.host) }
        assertTrue(StreamNodes.noAnswer(java.net.NoRouteToHostException(), false))
        assertTrue("OkHttp's own call limit", StreamNodes.noAnswer(InterruptedIOException("timeout"), false))
    }

    @Test
    fun `an answer is the answer, a refusal too`() {
        code = 403
        get().use { assertEquals(403, it.code); assertEquals(first, it.request.url.host) }
        assertEquals(listOf("GET $first"), asked)
        assertFalse(StreamNodes.isQuiet(first))
    }

    @Test
    fun `an answer that broke off or a refused handshake is not taken for silence`() {
        for (failure in listOf(EOFException("unexpected end of stream"), SSLHandshakeException("bad"), IOException("Canceled"))) {
            silent[first] = { failure }
            asked.clear()
            try {
                get().close()
                fail("$failure should have come out as it was")
            } catch (e: IOException) {
                assertSame(failure, e)
            }
            assertEquals(listOf("GET $first"), asked)
            assertFalse(StreamNodes.isQuiet(first))
        }
    }

    @Test
    fun `a call the app cut is never made again here`() {
        val cutting = Interceptor { chain ->
            asked += chain.request().url.host
            chain.call().cancel()
            throw SocketTimeoutException("failed to connect")
        }
        val cut = OkHttpClient.Builder().addInterceptor(StreamNodes.interceptor).addInterceptor(cutting).build()
        try {
            cut.newCall(Request.Builder().url(address).build()).execute().close()
            fail()
        } catch (_: IOException) {
        }
        assertEquals(listOf(first), asked)
    }

    @Test
    fun `when neither answers the first's failure comes out and both are quiet, so the first is asked next`() {
        val firstFailure = SocketTimeoutException("first")
        silent[first] = { firstFailure }
        silent[second] = { SocketTimeoutException("second") }
        try {
            get().close()
            fail()
        } catch (e: IOException) {
            assertSame(firstFailure, e)
            assertEquals("second", e.suppressed.single().message)
        }
        assertTrue(StreamNodes.isQuiet(first) && StreamNodes.isQuiet(second))
        silent.clear()
        asked.clear()
        get().use { assertEquals(first, it.request.url.host) }
    }

    @Test
    fun `the second going quiet in its turn has the first asked again`() {
        silent[first] = { SocketTimeoutException("first") }
        get().close()
        silent.clear()
        silent[second] = { SocketTimeoutException("second") }
        try {
            get().close()
            fail()
        } catch (_: IOException) {
        }
        assertTrue(StreamNodes.isQuiet(second))
        silent.clear()
        asked.clear()
        get().use { assertEquals(first, it.request.url.host) }
    }

    @Test
    fun `a request that sends something, as SABR's do, is never moved`() {
        silent[first] = { SocketTimeoutException("failed to connect") }
        try {
            get(method = "POST").close()
            fail()
        } catch (_: SocketTimeoutException) {
        }
        assertEquals(listOf("POST $first"), asked)
    }

    @Test
    fun `nothing else is touched`() {
        val other = "https://music.youtube.com/youtubei/v1/player"
        silent["music.youtube.com"] = { SocketTimeoutException("x") }
        try {
            get(other).close()
            fail()
        } catch (_: SocketTimeoutException) {
        }
        assertEquals(listOf("GET music.youtube.com"), asked)
    }

    private fun code(path: String) = File("src/main/java/com/dd3boh/outertune/$path").readText()

    @Test
    fun `every client that fetches a song's bytes has it, before the range and before a fault made on purpose`() {
        val family = code("utils/StreamFamily.kt").substringAfter("fun streamClient(").substringBefore(".build()")
        assertTrue(family.indexOf("StreamNodes.interceptor") in 0 until family.indexOf("StreamRange.interceptor"))
        assertTrue(family.indexOf("StreamRange.interceptor") < family.indexOf("FaultInjection.interceptor"))
        val checks = code("utils/YTPlayerUtils.kt").substringAfter("private val httpClient = OkHttpClient.Builder()").substringBefore(".build()")
        assertTrue("the check's clients are made from it", checks.contains(".addInterceptor(StreamNodes.interceptor)"))
        val downloads = code("playback/DownloadUtil.kt").substringAfter("StreamFamily.Calls(").substringBefore(".build()")
        assertTrue(downloads.contains(".addInterceptor(StreamNodes.interceptor)"))
    }

    @Test
    fun `the faults made on purpose silence the address's own server, or every one`() {
        val own = Request.Builder().url(address).build()
        val other = Request.Builder().url("https://$second$path").build()
        assertTrue(FaultInjection.silent(own, FaultInjection.Mode.FIRST_NODE_SILENT))
        assertFalse(FaultInjection.silent(other, FaultInjection.Mode.FIRST_NODE_SILENT))
        assertTrue(FaultInjection.silent(other, FaultInjection.Mode.EVERY_NODE_SILENT))
        assertFalse(FaultInjection.silent(Request.Builder().url("https://music.youtube.com/").build(), FaultInjection.Mode.EVERY_NODE_SILENT))
    }
}
