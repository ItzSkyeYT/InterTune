/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics.translate

import kotlinx.coroutines.runBlocking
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
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.Collections

/**
 * Translate lyrics: the provider's calls (TranslateClient), with an interceptor standing in for the provider, so no
 * request leaves the test. The key goes in the Authorization header and nowhere else, and a provider's words never
 * reach what the app is told.
 */
class TranslateClientTest {

    /** The provider: answers each request with what [answer] says for it, and keeps every request it was sent. */
    private class Provider(private val answer: (Request) -> Pair<Int, String>) : Interceptor {
        val asked: MutableList<Request> = Collections.synchronizedList(mutableListOf())

        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            asked += request
            val (code, body) = answer(request)
            return Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("x")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }
    }

    private fun client(provider: Interceptor) = TranslateClient(OkHttpClient.Builder().addInterceptor(provider).build())

    private val key = "sk-test-0123456789"
    private val chat = """{"choices":[{"message":{"role":"assistant","content":"1: Bonjour"}}]}"""

    private fun bodyOf(request: Request): String = Buffer().also { request.body!!.writeTo(it) }.readUtf8()

    @Test
    fun `a translation is posted to chat completions with the key in its header alone`() = runBlocking {
        val provider = Provider { 200 to chat }
        val body = LyricsTranslation.body("some/model", listOf("Hello"), "French", "Song", "Someone")
        val answer = client(provider).translate("https://llm.example.com/v1", key, body, null)
        assertEquals(TranslateClient.Answer.Ok("1: Bonjour"), answer)
        val sent = provider.asked.single()
        assertEquals("POST", sent.method)
        assertEquals("https://llm.example.com/v1/chat/completions", sent.url.toString())
        assertEquals("Bearer $key", sent.header("Authorization"))
        assertEquals(body, bodyOf(sent))
        assertFalse(key in bodyOf(sent))
        assertFalse(key in sent.url.toString())
        // No other header of the app's own: the body says it is JSON.
        assertEquals(setOf("Authorization"), sent.headers.names())
        assertEquals("application/json; charset=utf-8", sent.body!!.contentType().toString())
    }

    @Test
    fun `Kilo is asked with no key at all, and only its free models are offered`() = runBlocking {
        val kilo = TranslateProviders.byId("kilo")!!
        val provider = Provider { request ->
            200 to if (request.url.encodedPath.endsWith("/models")) {
                """{"data":[{"id":"anthropic/claude-sonnet-4.6"},{"id":"kilo-auto/free"},{"id":"kilo-auto/frontier"},{"id":"meta/muse-ember-1.1:free"}]}"""
            } else chat
        }
        val listed = client(provider).models(kilo.address, TranslateProviders.NO_KEY, kilo)
        assertEquals(TranslateClient.Answer.Ok(listOf("kilo-auto/free", "meta/muse-ember-1.1:free")), listed)
        assertEquals("kilo-auto/free", TranslateProviders.suggestedModel(kilo, listOf("kilo-auto/free", "meta/muse-ember-1.1:free")))
        val body = LyricsTranslation.body("kilo-auto/free", listOf("Hello"), "French", "Song", "Someone")
        assertEquals(TranslateClient.Answer.Ok("1: Bonjour"), client(provider).translate(kilo.address, TranslateProviders.NO_KEY, body, kilo))
        // The words kept in the key's place are never sent as one.
        assertEquals(2, provider.asked.size)
        for (request in provider.asked) assertEquals(null, request.header("Authorization"))
        // A model that is free no more asks for a sign-in: another model is what helps, and there is no key to blame.
        val paid = client(Provider { 401 to """{"error":{"code":"PAID_MODEL_AUTH_REQUIRED","message":"You need to sign in to use this model."}}""" })
        assertEquals(TranslateClient.Answer.Failed(TranslateFailure.SETUP, 401), paid.translate(kilo.address, TranslateProviders.NO_KEY, body, kilo))
        assertEquals(TranslateClient.Answer.Failed(TranslateFailure.PROVIDER, 401), paid.models(kilo.address, TranslateProviders.NO_KEY, kilo))
    }

    @Test
    fun `a key turned down is said by its status, and the provider's words, which repeat the key, go nowhere`() = runBlocking {
        val provider = Provider { 401 to """{"error":{"message":"Incorrect API key provided: sk-test-****6789."}}""" }
        val answer = client(provider).translate("https://api.openai.com/v1", key, "{}", TranslateProviders.byId("openai"))
        assertEquals(TranslateClient.Answer.Failed(TranslateFailure.KEY, 401), answer)
        assertFalse(answer.toString().contains("sk-"))
        assertFalse(answer.toString().contains("Incorrect"))
    }

    @Test
    fun `no answer at all is a connection, and an answer with nothing written these lyrics turned down`() = runBlocking {
        val offline = client(Interceptor { throw IOException("no route") })
        assertEquals(TranslateClient.Answer.Failed(TranslateFailure.OFFLINE, null), offline.translate("https://llm.example.com/v1", key, "{}", null))
        val empty = client(Provider { 200 to """{"choices":[]}""" })
        assertEquals(TranslateClient.Answer.Failed(TranslateFailure.SONG, 200), empty.translate("https://llm.example.com/v1", key, "{}", null))
        val refused = client(Provider { 200 to """{"choices":[{"message":{"content":null,"refusal":"No."},"finish_reason":"stop"}]}""" })
        assertEquals(TranslateClient.Answer.Failed(TranslateFailure.SONG, 200), refused.translate("https://api.openai.com/v1", key, "{}", TranslateProviders.byId("openai")))
        val filtered = client(Provider { 200 to """{"choices":[{"message":{"content":""},"finish_reason":"content_filter"}]}""" })
        assertEquals(TranslateClient.Answer.Failed(TranslateFailure.SONG, 200), filtered.translate("https://llm.example.com/v1", key, "{}", null))
        val busy = client(Provider { 429 to "slow down" })
        assertEquals(TranslateClient.Answer.Failed(TranslateFailure.LIMIT, 429), busy.translate("https://llm.example.com/v1", key, "{}", null))
    }

    @Test
    fun `OpenRouter's moderation is these lyrics', and Google's 400 is the key at Connect but the model in a translation`() = runBlocking {
        val openRouter = TranslateProviders.byId("openrouter")!!
        val flagged = client(Provider { 403 to """{"error":{"code":403,"message":"Input flagged"}}""" })
        assertEquals(TranslateClient.Answer.Failed(TranslateFailure.SONG, 403), flagged.translate(openRouter.address, key, "{}", openRouter))
        // Its key check saying 403 is the key's, at Connect.
        assertEquals(TranslateClient.Answer.Failed(TranslateFailure.KEY, 403), flagged.models(openRouter.address, key, openRouter))

        val gemini = TranslateProviders.byId("gemini")!!
        val google = client(Provider { 400 to """[{"error":{"code":400,"status":"INVALID_ARGUMENT"}}]""" })
        assertEquals(TranslateClient.Answer.Failed(TranslateFailure.KEY, 400), google.models(gemini.address, key, gemini))
        assertEquals(TranslateClient.Answer.Failed(TranslateFailure.SETUP, 400), google.translate(gemini.address, key, "{}", gemini))
    }

    @Test
    fun `connecting asks for the models with the key, and lists the ones for chat`() = runBlocking {
        val provider = Provider { 200 to """{"data":[{"id":"gpt-4o-mini"},{"id":"whisper-1"}]}""" }
        val answer = client(provider).models("https://api.openai.com/v1", key, TranslateProviders.byId("openai"))
        assertEquals(TranslateClient.Answer.Ok(listOf("gpt-4o-mini")), answer)
        val sent = provider.asked.single()
        assertEquals("GET", sent.method)
        assertEquals("https://api.openai.com/v1/models", sent.url.toString())
        assertEquals("Bearer $key", sent.header("Authorization"))
    }

    @Test
    fun `OpenRouter's key is checked where it says, and its models are not asked for with a key it turned down`() = runBlocking {
        val refused = Provider { 401 to """{"error":{"message":"No auth credentials found"}}""" }
        val openRouter = TranslateProviders.byId("openrouter")!!
        assertEquals(
            TranslateClient.Answer.Failed(TranslateFailure.KEY, 401),
            client(refused).models(openRouter.address, key, openRouter),
        )
        assertEquals(listOf("https://openrouter.ai/api/v1/key"), refused.asked.map { it.url.toString() })

        val taken = Provider { request ->
            if (request.url.encodedPath.endsWith("/key")) 200 to """{"data":{"label":"x"}}"""
            else 200 to """{"data":[{"id":"some/model"}]}"""
        }
        assertEquals(TranslateClient.Answer.Ok(listOf("some/model")), client(taken).models(openRouter.address, key, openRouter))
        assertEquals(
            listOf("https://openrouter.ai/api/v1/key", "https://openrouter.ai/api/v1/models"),
            taken.asked.map { it.url.toString() },
        )
    }

    @Test
    fun `an address of the listener's that lists no models is let through, to type the model's name`() = runBlocking {
        val none = client(Provider { 404 to "not here" })
        assertEquals(TranslateClient.Answer.Ok(null), none.models("https://llm.example.com/v1", key, null))
        val odd = client(Provider { 200 to "<html>" })
        assertEquals(TranslateClient.Answer.Ok(null), odd.models("https://llm.example.com/v1", key, null))
        // A preset always lists them: no list from one is something wrong.
        val preset = client(Provider { 404 to "not here" })
        assertTrue(preset.models("https://api.openai.com/v1", key, TranslateProviders.byId("openai")) is TranslateClient.Answer.Failed)
    }

    /** A body that notes the thread it is closed on. */
    private class NotedBody(private val text: String, private val closedOn: MutableList<Thread>) : okhttp3.ResponseBody() {
        private val content = Buffer().writeUtf8(text)
        override fun contentType() = "application/json".toMediaType()
        override fun contentLength() = text.length.toLong()
        override fun source(): okio.BufferedSource = content
        override fun close() {
            closedOn += Thread.currentThread()
            super.close()
        }
    }

    @Test
    fun `an answer is read and closed off the caller's thread, a refusal's too (#475, #476)`() = runBlocking {
        // The caller is the main thread in the app: a refusal's body closed unread there made OkHttp drain the socket on
        // it, and Android closed the app with NetworkOnMainThreadException.
        for ((code, text) in listOf(200 to chat, 401 to """{"error":{"message":"no"}}""", 404 to "{}")) {
            val closedOn: MutableList<Thread> = Collections.synchronizedList(mutableListOf())
            val provider = Interceptor { chain ->
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("x")
                    .body(NotedBody(text, closedOn)).build()
            }
            val caller = Thread.currentThread()
            client(provider).translate("https://api.openai.com/v1", key, "{}", TranslateProviders.byId("openai"))
            client(provider).models("https://api.openai.com/v1", key, TranslateProviders.byId("openai"))
            assertTrue("$code: closed at all ($closedOn)", closedOn.isNotEmpty())
            assertTrue("$code: closed on the caller's thread", closedOn.none { it == caller })
        }
    }
}
