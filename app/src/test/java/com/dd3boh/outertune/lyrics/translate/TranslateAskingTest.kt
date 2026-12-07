/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics.translate

import com.dd3boh.outertune.lyrics.translate.TranslateAsking.Companion.DWELL_MS
import com.dd3boh.outertune.lyrics.translate.TranslateAsking.Companion.WAIT_MS
import com.dd3boh.outertune.lyrics.translate.TranslateAsking.Step
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Translate lyrics: when the provider is asked for the lyrics on screen, and what a failure holds back
 * (TranslateAsking, which LyricsTranslating follows). One song the model will not translate never stops the next;
 * a key or a model turned down stops every song, with its note on each, until a Save or Retry.
 */
class TranslateAskingTest {

    private val setup = TranslateSetup(
        provider = "openrouter",
        address = "https://openrouter.ai/api/v1",
        model = "some/model",
        language = "fr",
        keyVersion = 1,
    )

    /** Three songs' lyrics, as LyricsTranslation.cacheKey names them. */
    private val first = "a".repeat(64)
    private val second = "b".repeat(64)
    private val third = "c".repeat(64)

    /** Long on screen, online, nothing under way: what is left decides. */
    private fun TranslateAsking.step(
        lyrics: String,
        using: TranslateSetup = setup,
        now: Long = 100_000L,
        seen: Boolean = true,
        online: Boolean = true,
        busy: Boolean = false,
        seenSince: Long = 0L,
        again: Boolean = false,
    ) = next(lyrics, using, seen, online, busy, now, seenSince, again)

    @Test
    fun `lyrics are asked for once they have stayed on screen a moment, so a skip through songs sends none`() {
        val rules = TranslateAsking()
        assertEquals(Step.Wait(DWELL_MS, null), rules.step(first, now = 5_000L, seenSince = 5_000L))
        assertEquals(Step.Wait(DWELL_MS - 1_000L, null), rules.step(first, now = 6_000L, seenSince = 5_000L))
        assertEquals(Step.Ask, rules.step(first, now = 5_000L + DWELL_MS, seenSince = 5_000L))
        // Retry and Translate again do not wait for it.
        assertEquals(Step.Ask, rules.step(first, now = 5_000L, seenSince = 5_000L, again = true))
    }

    @Test
    fun `nothing is asked while the lyrics are not seen, or with nothing to ask with`() {
        val rules = TranslateAsking()
        assertEquals(Step.Idle, rules.step(first, seen = false))
        assertEquals(Step.Idle, rules.step(first, using = setup.copy(model = "")))
        assertEquals(Step.Idle, rules.step(first, using = setup.copy(address = "")))
    }

    @Test
    fun `with no connection nothing is sent, and the quiet line says why until it is back`() {
        val rules = TranslateAsking()
        assertEquals(Step.Held(TranslateFailure.OFFLINE), rules.step(first, online = false))
        assertEquals(Step.Held(TranslateFailure.OFFLINE), rules.step(second, online = false))
        assertEquals(Step.Held(TranslateFailure.OFFLINE), rules.step(first, online = false, again = true))
        assertEquals(Step.Ask, rules.step(first))
    }

    @Test
    fun `one request at a time, the next lyrics waiting for the one under way`() {
        val rules = TranslateAsking()
        assertEquals(Step.Behind, rules.step(second, busy = true))
        assertEquals(Step.Behind, rules.step(second, busy = true, again = true))
        assertEquals(Step.Ask, rules.step(second, busy = false))
    }

    @Test
    fun `lyrics a model or a filter turned down fail alone, the next song asked as usual, and they wait for Retry`() {
        val rules = TranslateAsking()
        rules.failed(first, setup, TranslateFailure.SONG, now = 100_000L)
        assertEquals(Step.Ask, rules.step(second))
        assertEquals(Step.Ask, rules.step(third))
        // Not asked again by themselves: the model would only turn them down again, and the listener pays for it.
        assertEquals(Step.Held(TranslateFailure.SONG), rules.step(first))
        assertEquals(Step.Held(TranslateFailure.SONG), rules.step(first, now = 10_000_000L))
        // Retry.
        rules.lift(first)
        assertEquals(Step.Ask, rules.step(first, again = true))
        // Another model asks them again.
        rules.failed(first, setup, TranslateFailure.SONG, now = 100_000L)
        assertEquals(Step.Ask, rules.step(first, using = setup.copy(model = "another/model")))
    }

    @Test
    fun `a key or a model turned down holds every song back, with its note on each`() {
        for (kind in listOf(TranslateFailure.KEY, TranslateFailure.SETUP)) {
            val rules = TranslateAsking()
            rules.failed(first, setup, kind, now = 100_000L)
            for (lyrics in listOf(first, second, third)) assertEquals("$kind", Step.Held(kind), rules.step(lyrics))
            // Not seen or offline, the stop is still what is said.
            assertEquals("$kind", Step.Held(kind), rules.step(second, seen = false))
            assertEquals("$kind", Step.Held(kind), rules.step(second, online = false))
        }
    }

    @Test
    fun `the stop lifts with another setup, a Save in AI provider, or Retry`() {
        val rules = TranslateAsking()
        rules.failed(first, setup, TranslateFailure.KEY, now = 100_000L)
        // A new key, another model, another language.
        assertEquals(Step.Ask, rules.step(second, using = setup.copy(keyVersion = 2)))
        assertEquals(Step.Ask, rules.step(second, using = setup.copy(model = "another/model")))
        assertEquals(Step.Ask, rules.step(second, using = setup.copy(language = "de")))
        // The same key and model saved again.
        assertEquals(Step.Ask, rules.step(second, using = setup.copy(saves = 1)))
        assertEquals(Step.Held(TranslateFailure.KEY), rules.step(second))
        // Retry, on any song it held.
        rules.lift(second)
        assertEquals(Step.Ask, rules.step(second, again = true))
        assertEquals(Step.Ask, rules.step(third))
    }

    @Test
    fun `a limit holds the asking a minute, its note meanwhile, and Retry goes past it`() {
        val rules = TranslateAsking()
        rules.failed(first, setup, TranslateFailure.LIMIT, now = 100_000L)
        assertEquals(Step.Wait(WAIT_MS - 1_000L, TranslateFailure.LIMIT), rules.step(second, now = 101_000L))
        assertEquals(Step.Ask, rules.step(second, now = 100_000L + WAIT_MS))
        // Another setup is not held by it.
        assertEquals(Step.Ask, rules.step(second, using = setup.copy(model = "another/model"), now = 101_000L))
        rules.lift(second)
        assertEquals(Step.Ask, rules.step(second, now = 101_000L, again = true))
        // A translation that came ends it too.
        rules.failed(first, setup, TranslateFailure.LIMIT, now = 200_000L)
        rules.answered(setup)
        assertEquals(Step.Ask, rules.step(second, now = 201_000L))
    }

    @Test
    fun `no answer, or the provider's own trouble, hold nothing back`() {
        for (kind in listOf(TranslateFailure.OFFLINE, TranslateFailure.PROVIDER)) {
            val rules = TranslateAsking()
            rules.failed(first, setup, kind, now = 100_000L)
            assertEquals("$kind", Step.Ask, rules.step(first))
            assertEquals("$kind", Step.Ask, rules.step(second))
        }
    }

    @Test
    fun `what the provider answers is what the rules hear, and one song turned down by OpenRouter stops nothing`() {
        val rules = TranslateAsking()
        val openRouter = TranslateProviders.byId("openrouter")!!
        rules.failed(first, setup, TranslateFailure.ofTranslation(403, openRouter), now = 100_000L)
        assertEquals(Step.Ask, rules.step(second))
        // A 401 is the key's, and stops them all.
        rules.failed(second, setup, TranslateFailure.ofTranslation(401, openRouter), now = 100_000L)
        assertEquals(Step.Held(TranslateFailure.KEY), rules.step(third))
    }
}
