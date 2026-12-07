/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics.translate

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Translate lyrics: why a translation did not come, told by the answer's status alone (TranslateFailure), and the one
 * line a failure leaves in the log, which says nothing but the call, the kind and the status.
 */
class LyricsTranslationFailureTest {

    @Test
    fun `a key turned down, a wrong model or address, a limit and the provider's own trouble are told apart`() {
        for (status in listOf(401, 403)) assertEquals("$status", TranslateFailure.KEY, TranslateFailure.of(status))
        for (status in listOf(400, 404, 405, 413, 422)) assertEquals("$status", TranslateFailure.SETUP, TranslateFailure.of(status))
        for (status in listOf(402, 429)) assertEquals("$status", TranslateFailure.LIMIT, TranslateFailure.of(status))
        for (status in listOf(500, 502, 503, 504, 529)) assertEquals("$status", TranslateFailure.PROVIDER, TranslateFailure.of(status))
        assertEquals(TranslateFailure.OFFLINE, TranslateFailure.of(408))
    }

    @Test
    fun `Google turns a key down with 400, the others with 401`() {
        val gemini = TranslateProviders.byId("gemini")!!
        assertEquals(TranslateFailure.KEY, TranslateFailure.of(400, gemini))
        assertEquals(TranslateFailure.KEY, TranslateFailure.of(401, gemini))
        assertEquals(TranslateFailure.SETUP, TranslateFailure.of(400, TranslateProviders.byId("openai")))
        assertEquals(TranslateFailure.SETUP, TranslateFailure.of(400, null))
    }

    @Test
    fun `a failure's log line is the call, the kind and the status, nothing more`() {
        assertEquals("Translation failed: KEY (401)", TranslateClient.logLine("Translation", TranslateFailure.KEY, 401))
        assertEquals("Models failed: OFFLINE", TranslateClient.logLine("Models", TranslateFailure.OFFLINE, null))
    }
}
