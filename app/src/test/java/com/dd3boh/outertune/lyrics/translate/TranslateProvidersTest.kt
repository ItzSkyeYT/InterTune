/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics.translate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Translate lyrics: the providers offered, an address typed for Other, and a provider's list of models (TranslateProviders). */
class TranslateProvidersTest {

    @Test
    fun `the presets are the ones offered, at their OpenAI-compatible addresses, OpenRouter first`() {
        assertEquals(
            listOf(
                "openrouter" to "https://openrouter.ai/api/v1",
                "openai" to "https://api.openai.com/v1",
                "gemini" to "https://generativelanguage.googleapis.com/v1beta/openai",
                "groq" to "https://api.groq.com/openai/v1",
                "mistral" to "https://api.mistral.ai/v1",
                "deepseek" to "https://api.deepseek.com",
                "kilo" to "https://ai-gateway.kilo.ai/api/v1",
            ),
            TranslateProviders.PRESETS.map { it.id to it.address },
        )
        for (preset in TranslateProviders.PRESETS) {
            assertTrue(preset.keyPage, preset.keyPage.startsWith("https://"))
            assertFalse(preset.address, preset.address.endsWith("/"))
        }
        // OpenRouter's models answer without a key, so its key is checked where it says.
        assertEquals("https://openrouter.ai/api/v1/key", TranslateProviders.byId("openrouter")!!.keyCheck)
        assertEquals(listOf("openrouter"), TranslateProviders.PRESETS.filter { it.keyCheck != null }.map { it.id })
        assertEquals(listOf("gemini"), TranslateProviders.PRESETS.filter { it.badKeyIs400 }.map { it.id })
        // OpenRouter's errors page: 403 is its moderation flagging the words of one request.
        assertEquals(listOf("openrouter"), TranslateProviders.PRESETS.filter { it.flagsWith403 }.map { it.id })
        // Kilo alone needs no key, and is never the one picked when nothing is: the first is (LyricsTranslateProviderDialog).
        assertEquals(listOf("kilo"), TranslateProviders.PRESETS.filter { it.keyless }.map { it.id })
        assertFalse(TranslateProviders.PRESETS.first().keyless)
        assertNull(TranslateProviders.byId(TranslateProviders.OTHER))
    }

    @Test
    fun `Kilo's free models answer straight away, and the quick one is picked before the router that thinks`() {
        assertEquals(listOf("kilo"), TranslateProviders.PRESETS.filter { it.noThinking }.map { it.id })
        val kilo = TranslateProviders.byId("kilo")!!
        assertTrue(kilo.suggested.toString(), kilo.suggested.all { TranslateProviders.freeModel(it) })
        val listed = listOf("kilo-auto/free", "meta/muse-ember-1.1:free", "nvidia/nemotron-3.5-lightning:free")
        assertEquals("nvidia/nemotron-3.5-lightning:free", TranslateProviders.suggestedModel(kilo, listed))
        // Its list changes: without the quick ones, the router.
        assertEquals("kilo-auto/free", TranslateProviders.suggestedModel(kilo, listed.dropLast(1)))
    }

    @Test
    fun `after Connect a model is picked for you, the first suggested one the provider lists`() {
        for (preset in TranslateProviders.PRESETS) assertTrue(preset.id, preset.suggested.isNotEmpty())
        val openRouter = TranslateProviders.byId("openrouter")!!
        val listed = listOf("anthropic/claude-sonnet-4", "google/gemini-2.5-flash", "openai/gpt-4o-mini", "z-ai/glm-4.6")
        assertEquals("google/gemini-2.5-flash", TranslateProviders.suggestedModel(openRouter, listed))
        // None of them listed, or an address of the listener's: the pick is theirs.
        assertNull(TranslateProviders.suggestedModel(openRouter, listOf("anthropic/claude-sonnet-4")))
        assertNull(TranslateProviders.suggestedModel(null, listed))
        // Gemini's ids come without "models/" by then.
        val gemini = TranslateProviders.byId("gemini")!!
        assertEquals(
            "gemini-2.5-flash-lite",
            TranslateProviders.suggestedModel(gemini, TranslateProviders.modelsOf("""{"data":[{"id":"models/gemini-2.5-pro"},{"id":"models/gemini-2.5-flash-lite"}]}""")!!),
        )
        // Each suggestion is a model for chat, which the list would show.
        for (preset in TranslateProviders.PRESETS) for (model in preset.suggested) assertTrue(model, TranslateProviders.forChat(model))
    }

    @Test
    fun `an address typed for Other loses its spaces, its last slash and a pasted chat completions`() {
        fun ok(url: String) = TranslateProviders.Address.Ok(url)
        assertEquals(ok("https://llm.example.com/v1"), TranslateProviders.tidy("https://llm.example.com/v1"))
        assertEquals(ok("https://llm.example.com/v1"), TranslateProviders.tidy("  https://llm.example.com/v1/  "))
        assertEquals(ok("https://llm.example.com/v1"), TranslateProviders.tidy("https://llm.example.com/v1/chat/completions"))
        assertEquals(ok("https://llm.example.com/v1"), TranslateProviders.tidy("https://llm.example.com/v1/models/"))
        assertEquals(ok("https://llm.example.com:8443/openai/v1"), TranslateProviders.tidy("HTTPS://llm.example.com:8443/openai/v1"))
    }

    @Test
    fun `plain http is refused, as it is in the whole app, and so is an address with no place`() {
        assertEquals(TranslateProviders.Address.NotHttps, TranslateProviders.tidy("http://192.168.1.20:11434/v1"))
        assertEquals(TranslateProviders.Address.NotHttps, TranslateProviders.tidy("llm.example.com/v1"))
        assertEquals(TranslateProviders.Address.Invalid, TranslateProviders.tidy("https://"))
        assertEquals(TranslateProviders.Address.Invalid, TranslateProviders.tidy("https://llm example.com/v1"))
    }

    @Test
    fun `a request goes to the preset's address, or to Other's when it is one`() {
        assertEquals("https://api.openai.com/v1", TranslateProviders.addressOf("openai", "https://ignored.example.com"))
        assertEquals("https://llm.example.com/v1", TranslateProviders.addressOf(TranslateProviders.OTHER, "https://llm.example.com/v1/"))
        assertNull(TranslateProviders.addressOf(TranslateProviders.OTHER, "http://llm.example.com/v1"))
        assertNull(TranslateProviders.addressOf("gone", ""))
    }

    @Test
    fun `the models listed are the ones that answer a chat, sorted, without Google's models prefix`() {
        val openAi = """{"object":"list","data":[{"id":"gpt-4o-mini","object":"model"},{"id":"text-embedding-3-small"},
            {"id":"whisper-1"},{"id":"tts-1-hd"},{"id":"dall-e-3"},{"id":"omni-moderation-latest"},{"id":"gpt-image-1"},
            {"id":"gpt-4o-realtime-preview"},{"id":"gpt-4o-transcribe"},{"id":"gpt-4.1"},{"id":"chatgpt-4o-latest"}]}"""
        assertEquals(listOf("chatgpt-4o-latest", "gpt-4.1", "gpt-4o-mini"), TranslateProviders.modelsOf(openAi))
        val gemini = """{"object":"list","data":[{"id":"models/gemini-2.5-flash"},{"id":"models/text-embedding-004"},
            {"id":"models/gemini-2.5-pro"},{"id":"models/imagen-4.0-generate-001"}]}"""
        assertEquals(listOf("gemini-2.5-flash", "gemini-2.5-pro"), TranslateProviders.modelsOf(gemini))
        // Some servers answer with the bare list.
        assertEquals(listOf("a-model", "B-model"), TranslateProviders.modelsOf("""[{"id":"B-model"},{"id":"a-model"},{"id":"a-model"}]"""))
        assertEquals(emptyList<String>(), TranslateProviders.modelsOf("""{"data":[]}"""))
        assertNull(TranslateProviders.modelsOf("""{"error":"nope"}"""))
        assertNull(TranslateProviders.modelsOf("<html>"))
    }

    @Test
    fun `the row says the provider and the model, a host for an address of the listener's`() {
        assertEquals("OpenRouter · some/model", TranslateProviders.line("openrouter", "", "some/model"))
        assertEquals("llm.example.com · m", TranslateProviders.line(TranslateProviders.OTHER, "https://llm.example.com/v1", "m"))
    }
}
