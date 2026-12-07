/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics.translate

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Translate lyrics: why a translation did not come, told by the answer's status alone (TranslateFailure), Connect's
 * calls and a translation apart, and the one line a failure leaves in the log, which says nothing but the call, the
 * kind and the status.
 */
class LyricsTranslationFailureTest {

    private val openRouter = TranslateProviders.byId("openrouter")!!
    private val openAi = TranslateProviders.byId("openai")!!
    private val gemini = TranslateProviders.byId("gemini")!!

    @Test
    fun `at Connect a key turned down, a wrong model or address, a limit and the provider's own trouble are told apart`() {
        for (status in listOf(401, 403)) assertEquals("$status", TranslateFailure.KEY, TranslateFailure.ofConnect(status))
        for (status in listOf(400, 404, 405, 413, 422)) assertEquals("$status", TranslateFailure.SETUP, TranslateFailure.ofConnect(status))
        for (status in listOf(402, 429)) assertEquals("$status", TranslateFailure.LIMIT, TranslateFailure.ofConnect(status))
        for (status in listOf(500, 502, 503, 504, 529)) assertEquals("$status", TranslateFailure.PROVIDER, TranslateFailure.ofConnect(status))
        assertEquals(TranslateFailure.OFFLINE, TranslateFailure.ofConnect(408))
    }

    @Test
    fun `Google turns a key down with 400 at Connect, the others with 401`() {
        assertEquals(TranslateFailure.KEY, TranslateFailure.ofConnect(400, gemini))
        assertEquals(TranslateFailure.KEY, TranslateFailure.ofConnect(401, gemini))
        assertEquals(TranslateFailure.SETUP, TranslateFailure.ofConnect(400, openAi))
        assertEquals(TranslateFailure.SETUP, TranslateFailure.ofConnect(400, null))
    }

    @Test
    fun `to a translation only 401 is the key, as Connect took it, so Google's 400 is the model's`() {
        for (provider in listOf(null, openAi, gemini, openRouter)) {
            assertEquals("$provider", TranslateFailure.KEY, TranslateFailure.ofTranslation(401, provider))
            // A Gemma model of Gemini's own list that takes no system message says 400, and so does a location
            // Google does not serve: neither is the key Connect has just taken.
            for (status in listOf(400, 404, 422)) assertEquals("$provider $status", TranslateFailure.SETUP, TranslateFailure.ofTranslation(status, provider))
        }
    }

    @Test
    fun `OpenRouter's 403 is its moderation flagging these lyrics, the others' is the key`() {
        assertEquals(TranslateFailure.SONG, TranslateFailure.ofTranslation(403, openRouter))
        assertEquals(TranslateFailure.KEY, TranslateFailure.ofTranslation(403, openAi))
        assertEquals(TranslateFailure.KEY, TranslateFailure.ofTranslation(403, gemini))
        assertEquals(TranslateFailure.KEY, TranslateFailure.ofTranslation(403, null))
        // At Connect, a 403 from OpenRouter's key check is still the key.
        assertEquals(TranslateFailure.KEY, TranslateFailure.ofConnect(403, openRouter))
    }

    @Test
    fun `to a translation, any other refusal is these lyrics' alone, and the rest is as at Connect`() {
        // Too long for this provider, or a refusal of its own: the next song is asked as usual.
        for (status in listOf(405, 409, 413, 451)) assertEquals("$status", TranslateFailure.SONG, TranslateFailure.ofTranslation(status, openAi))
        for (status in listOf(402, 429)) assertEquals("$status", TranslateFailure.LIMIT, TranslateFailure.ofTranslation(status, openRouter))
        for (status in listOf(500, 502, 503)) assertEquals("$status", TranslateFailure.PROVIDER, TranslateFailure.ofTranslation(status, openRouter))
        assertEquals(TranslateFailure.OFFLINE, TranslateFailure.ofTranslation(408, null))
    }

    @Test
    fun `a failure's log line is the call, the kind and the status, nothing more`() {
        assertEquals("Translation failed: KEY (401)", TranslateClient.logLine("Translation", TranslateFailure.KEY, 401))
        assertEquals("Models failed: OFFLINE", TranslateClient.logLine("Models", TranslateFailure.OFFLINE, null))
        assertEquals("Translation failed: SONG (200)", TranslateClient.logLine("Translation", TranslateFailure.SONG, 200))
    }
}
