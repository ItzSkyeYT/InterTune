/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.discord

import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Covers on the profile (DiscordCovers), over a network of the test's own: an OkHttpClient whose only interceptor answers
 * as Discord would, so nothing leaves the machine.
 */
class DiscordCoversTest {

    private val cover = "https://lh3.googleusercontent.com/abc=w544-h544-l90-rj"

    /** Discord, as far as the test needs it: every request it is asked, and what it answers. */
    private class FakeDiscord(var answer: (Request) -> Response) : Interceptor {
        val asked = mutableListOf<Request>()
        val bodies = mutableListOf<String>()
        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            asked += request
            bodies += Buffer().also { request.body?.writeTo(it) }.readUtf8()
            return answer(request)
        }
    }

    private fun reply(request: Request, code: Int, body: String, vararg headers: Pair<String, String>): Response =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("answer")
            .body(body.toResponseBody("application/json".toMediaType()))
            .apply { headers.forEach { (name, value) -> header(name, value) } }
            .build()

    private fun keyFor(address: String) = """[{"url":"$address","external_asset_path":"external/abc/https/lh3.googleusercontent.com/abc"}]"""

    @Test
    fun `only https covers are asked for, with InterTune's application, and one that has its key never again`() {
        val discord = FakeDiscord { reply(it, 200, keyFor(cover)) }
        var now = 0L
        val covers = DiscordCovers(OkHttpClient.Builder().addInterceptor(discord).build(), applicationId = "123", clock = { now })
        for (notHttps in listOf("http://lh3.googleusercontent.com/abc", "file:///storage/emulated/0/Music/cover.jpg", "content://media/external/audio/albumart/1", "LA0123", "")) {
            assertNull(notHttps, covers.fetch(notHttps, "T0K3N"))
        }
        assertEquals(0, discord.asked.size)

        val key = covers.fetch(cover, "T0K3N")
        assertEquals("mp:external/abc/https/lh3.googleusercontent.com/abc", key)
        assertEquals(key, covers.cached(cover))
        val asked = discord.asked.single()
        assertEquals("POST", asked.method)
        assertEquals("https://discord.com/api/v9/applications/123/external-assets", asked.url.toString())
        assertEquals("T0K3N", asked.header("Authorization"))
        assertEquals(DiscordApp.USER_AGENT, asked.header("User-Agent"))
        assertEquals("""{"urls":["$cover"]}""", discord.bodies.single())

        now += 60_000
        assertEquals(key, covers.fetch(cover, "T0K3N"))
        assertEquals("asked again for a cover it has", 1, discord.asked.size)

        // Without InterTune's application nothing is asked at all.
        val none = FakeDiscord { reply(it, 200, keyFor(cover)) }
        val withoutApp = DiscordCovers(OkHttpClient.Builder().addInterceptor(none).build(), applicationId = "", clock = { now })
        assertNull(withoutApp.fetch(cover, "T0K3N"))
        assertEquals(0, none.asked.size)
    }

    @Test
    fun `the sign-in goes to Discord's API alone`() {
        val discord = FakeDiscord { reply(it, 200, keyFor(it.url.toString())) }
        val covers = DiscordCovers(OkHttpClient.Builder().addInterceptor(discord).build(), applicationId = "123", clock = { 0L })
        for (i in 0 until 5) covers.fetch("https://i.ytimg.com/vi/video$i/hqdefault.jpg", "T0K3N")
        assertEquals(5, discord.asked.size)
        for (request in discord.asked) {
            assertTrue("${request.url}", request.url.isHttps && request.url.host == "discord.com" && request.url.encodedPath.startsWith("/api/"))
        }
        assertTrue(DiscordApp.isApi("https://discord.com/api/v9/users/@me"))
        for (other in listOf("http://discord.com/api/v9/users/@me", "https://discord.com.evil.example/api/", "https://cdn.discordapp.com/api/", "https://discord.com/login")) {
            assertTrue(other, !DiscordApp.isApi(other))
        }
    }

    @Test
    fun `too many is waited out as Discord says, any other refusal for half an hour`() {
        var now = 1_000_000L
        var code = 429
        val discord = FakeDiscord {
            when (code) {
                429 -> reply(it, 429, """{"message":"You are being rate limited.","retry_after":2.5}""", "Retry-After" to "2")
                else -> reply(it, code, """{"message":"no"}""")
            }
        }
        val covers = DiscordCovers(OkHttpClient.Builder().addInterceptor(discord).build(), applicationId = "123", clock = { now })
        assertNull(covers.fetch(cover, "T0K3N"))
        now += 1_999
        assertNull(covers.fetch(cover, "T0K3N"))
        assertEquals("asked during the wait", 1, discord.asked.size)
        now += 1
        code = 403
        assertNull(covers.fetch(cover, "T0K3N"))
        assertEquals(2, discord.asked.size)
        now += DiscordCovers.REFUSED_WAIT_MS - 1
        assertNull(covers.fetch("https://i.ytimg.com/vi/other/hqdefault.jpg", "T0K3N"))
        assertEquals("asked during the half hour", 2, discord.asked.size)
        now += 1
        code = 200
        discord.answer = { reply(it, 200, keyFor(cover)) }
        assertEquals("mp:external/abc/https/lh3.googleusercontent.com/abc", covers.fetch(cover, "T0K3N"))
        assertEquals(3, discord.asked.size)

        // A 429 that says its wait in its body alone.
        var later = 0L
        val bodyOnly = FakeDiscord { reply(it, 429, """{"retry_after":4.0}""") }
        val slow = DiscordCovers(OkHttpClient.Builder().addInterceptor(bodyOnly).build(), applicationId = "123", clock = { later })
        assertNull(slow.fetch(cover, "T0K3N"))
        later += 3_999
        assertNull(slow.fetch(cover, "T0K3N"))
        assertEquals(1, bodyOnly.asked.size)
        later += 1
        assertNull(slow.fetch(cover, "T0K3N"))
        assertEquals(2, bodyOnly.asked.size)
    }

    @Test
    fun `a server's trouble is no wait, and an answer without a key is none`() {
        var answer = 500
        val discord = FakeDiscord { reply(it, answer, if (answer == 200) """[{"url":"$cover"}]""" else "oops") }
        val covers = DiscordCovers(OkHttpClient.Builder().addInterceptor(discord).build(), applicationId = "123", clock = { 0L })
        assertNull(covers.fetch(cover, "T0K3N"))
        assertNull(covers.fetch(cover, "T0K3N"))
        assertEquals(2, discord.asked.size)
        answer = 200
        assertNull(covers.fetch(cover, "T0K3N"))
        assertNull(covers.cached(cover))
        assertNull(DiscordCovers.keyOf("""[{"url":"$cover","external_asset_path":"has space"}]""", cover))
        assertNull(DiscordCovers.keyOf("""{"url":"x"}""", cover))
        assertNull(DiscordCovers.keyOf(null, cover))
        assertEquals("mp:external/x", DiscordCovers.keyOf("""[{"url":"other","external_asset_path":"external/y"},{"url":"$cover","external_asset_path":"external/x"}]""", cover))
    }

    @Test
    fun `the last 128 keys are kept`() {
        val discord = FakeDiscord { reply(it, 200, """[{"url":"x","external_asset_path":"external/${it.url.encodedPath.length}"}]""") }
        val covers = DiscordCovers(OkHttpClient.Builder().addInterceptor(discord).build(), applicationId = "123", clock = { 0L })
        val addresses = (0 until DiscordCovers.KEPT + 1).map { "https://i.ytimg.com/vi/v$it/hqdefault.jpg" }
        for (address in addresses) covers.fetch(address, "T0K3N")
        assertNull("the oldest was kept", covers.cached(addresses.first()))
        assertTrue(covers.cached(addresses.last()) != null)
    }

    private val artList = """[{"id":"1001","type":1,"name":"intertune"},{"id":"1002","type":1,"name":"paused"}]"""

    @Test
    fun `the application's pictures are known by Discord's numbers, asked once of the list anyone may read, with no sign-in`() {
        val discord = FakeDiscord { reply(it, 200, artList) }
        val covers = DiscordCovers(OkHttpClient.Builder().addInterceptor(discord).build(), applicationId = "123", clock = { 0L })
        assertNull("nothing before the list came", covers.art(DiscordApp.PAUSED_ASSET))
        assertTrue(covers.fetchArt())
        assertEquals(listOf("1001", "1002"), listOf(covers.art(DiscordApp.LOGO_ASSET), covers.art(DiscordApp.PAUSED_ASSET)))
        assertNull(covers.art("something else"))
        val asked = discord.asked.single()
        assertEquals("GET", asked.method)
        assertEquals("https://discord.com/api/v9/oauth2/applications/123/assets", asked.url.toString())
        assertNull("no sign-in goes with it", asked.header("Authorization"))
        assertTrue("known: never asked again", covers.fetchArt())
        assertEquals(1, discord.asked.size)
        // An entry without a name or with a number that isn't one is left out.
        assertEquals(mapOf("b" to "7"), DiscordCovers.artOf("""[{"id":"x1","name":"a"},{"id":"5","name":" "},{"id":"7","name":"b"},3]"""))
        assertNull(DiscordCovers.artOf("""{"message":"Unknown Application"}"""))
    }

    @Test
    fun `an odd or refused answer for the pictures is waited out, and without the application nothing is asked`() {
        val discord = FakeDiscord { reply(it, 200, """{"message":"Unknown Application"}""") }
        var now = 0L
        val covers = DiscordCovers(OkHttpClient.Builder().addInterceptor(discord).build(), applicationId = "123", clock = { now })
        assertFalse(covers.fetchArt())
        assertFalse("asked again only after half an hour", covers.fetchArt())
        assertEquals(1, discord.asked.size)
        now += DiscordCovers.REFUSED_WAIT_MS
        discord.answer = { reply(it, 429, "{}", "Retry-After" to "2") }
        assertFalse(covers.fetchArt())
        assertEquals(2, discord.asked.size)
        now += 1_999
        assertFalse(covers.fetchArt())
        assertEquals("waits as long as Discord says", 2, discord.asked.size)
        now += 1
        discord.answer = { reply(it, 200, artList) }
        assertTrue(covers.fetchArt())
        assertEquals("1002", covers.art(DiscordApp.PAUSED_ASSET))

        val none = FakeDiscord { reply(it, 200, artList) }
        assertFalse(DiscordCovers(OkHttpClient.Builder().addInterceptor(none).build(), applicationId = "", clock = { 0L }).fetchArt())
        assertTrue(none.asked.isEmpty())
    }
}
