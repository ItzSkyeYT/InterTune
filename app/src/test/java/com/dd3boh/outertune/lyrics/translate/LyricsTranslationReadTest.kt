/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics.translate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Translate lyrics: the provider's answer read back by its numbers (LyricsTranslation.read), whatever a model writes
 * around them. Every line is invented.
 */
class LyricsTranslationReadTest {

    private val asked = listOf("Hoshi ga furu", "Kimi to aruku", "Yoru no michi", "La la la")

    @Test
    fun `numbers with a colon, a full stop or a bracket all map back, past a preamble and a code block`() {
        val answer = """
            Here is the translation:
            ```
            1: Les étoiles tombent
            2. Je marche avec toi
            3) Le chemin de nuit
            ```
        """.trimIndent()
        assertEquals(
            mapOf("Hoshi ga furu" to "Les étoiles tombent", "Kimi to aruku" to "Je marche avec toi", "Yoru no michi" to "Le chemin de nuit"),
            LyricsTranslation.read(answer, asked),
        )
    }

    @Test
    fun `a line given back as it was gets nothing, whatever its case and punctuation`() {
        val answer = "1: Les étoiles tombent\n2: Je marche avec toi\n3: Le chemin de nuit\n4: La, la, la!"
        val read = LyricsTranslation.read(answer, asked)!!
        assertEquals(setOf("Hoshi ga furu", "Kimi to aruku", "Yoru no michi"), read.keys)
    }

    @Test
    fun `a number left out leaves its line bare, and one past the lines or said twice is ignored`() {
        val answer = "1: Les étoiles tombent\n3: Le chemin de nuit\n3: Encore\n4: Tra la la\n9: Rien"
        assertEquals(
            mapOf("Hoshi ga furu" to "Les étoiles tombent", "Yoru no michi" to "Le chemin de nuit", "La la la" to "Tra la la"),
            LyricsTranslation.read(answer, asked),
        )
    }

    @Test
    fun `under half the lines answered is a model that did not do what it was asked`() {
        assertNull(LyricsTranslation.read("1: Les étoiles tombent", asked))
        assertNull(LyricsTranslation.read("Sorry, I can't help with that.", asked))
        // Half is enough.
        assertEquals(2, LyricsTranslation.read("1: Les étoiles tombent\n2: Je marche avec toi", asked)?.size)
    }

    @Test
    fun `bold numbers, a full width colon, quotation marks and a model's thinking are read past`() {
        val answer = "<think>The user wants French.\n1: not this</think>\n**1:** \"Les étoiles tombent\"\n2：Je marche avec toi\n- 3: Le chemin de nuit"
        assertEquals(
            mapOf("Hoshi ga furu" to "Les étoiles tombent", "Kimi to aruku" to "Je marche avec toi", "Yoru no michi" to "Le chemin de nuit"),
            LyricsTranslation.read(answer, asked),
        )
    }

    @Test
    fun `the line written again before its translation, with an arrow between, is left out`() {
        val lines = listOf("Canta y no llores", "A -> B", "Uno")
        assertEquals(
            mapOf("Canta y no llores" to "Chante et ne pleure pas", "A -> B" to "De A à B", "Uno" to "Un → deux"),
            LyricsTranslation.read("1: canta y no llores → Chante et ne pleure pas\n2: De A à B\n3: Un → deux", lines),
        )
        // The line, an arrow and the line again is the line given back as it was.
        assertEquals(mapOf("Uno" to "Un"), LyricsTranslation.read("1: Canta y no llores => Canta y no llores\n3: Uno -> Un", lines))
    }

    @Test
    fun `quotation marks the line had are kept`() {
        val quoted = listOf("\"Hello\" she said", "Bye")
        assertEquals(mapOf("\"Hello\" she said" to "\"Salut\" dit-elle"), LyricsTranslation.read("1: \"Salut\" dit-elle\n2: Bye", quoted))
    }

    @Test
    fun `what the model wrote is read from the chat answer, in one piece or in parts`() {
        val answer = """{"id":"x","choices":[{"index":0,"message":{"role":"assistant","content":"1: Bonjour"},"finish_reason":"stop"}]}"""
        assertEquals("1: Bonjour", LyricsTranslation.contentOf(answer))
        val parts = """{"choices":[{"message":{"content":[{"type":"text","text":"1: Bon"},{"type":"text","text":"jour"}]}}]}"""
        assertEquals("1: Bonjour", LyricsTranslation.contentOf(parts))
        assertNull(LyricsTranslation.contentOf("""{"choices":[]}"""))
        assertNull(LyricsTranslation.contentOf("""{"error":{"message":"nope"}}"""))
        assertNull(LyricsTranslation.contentOf("not json"))
    }

    @Test
    fun `a model that turns the words down, or a filter that stops them, wrote nothing to read`() {
        // OpenAI's refusal: no content, the refusal beside it.
        val refused = """{"choices":[{"message":{"role":"assistant","content":null,"refusal":"I can't help with that."},"finish_reason":"stop"}]}"""
        assertNull(LyricsTranslation.contentOf(refused))
        // A content filter: finish_reason content_filter, and nothing or blanks written.
        val filtered = """{"choices":[{"message":{"role":"assistant","content":""},"finish_reason":"content_filter"}]}"""
        assertNull(LyricsTranslation.contentOf(filtered))
        val blank = """{"choices":[{"message":{"role":"assistant","content":"  \n "},"finish_reason":"content_filter"}]}"""
        assertNull(LyricsTranslation.contentOf(blank))
        val noParts = """{"choices":[{"message":{"content":[{"type":"text","text":""}]}}]}"""
        assertNull(LyricsTranslation.contentOf(noParts))
        // No message at all.
        assertNull(LyricsTranslation.contentOf("""{"choices":[{"finish_reason":"content_filter"}]}"""))
    }

    @Test
    fun `a refusal written as words answers none of the lines, and is not used`() {
        assertNull(LyricsTranslation.read("I'm sorry, but I can't provide the lyrics of this song.", asked))
        // A filter that stopped the answer half way: under half the lines.
        assertNull(LyricsTranslation.read("1: Les étoiles tombent", asked))
    }

    @Test
    fun `a line's translations go under it, a line each, and a line with none adds nothing`() {
        val translated = mapOf("Hoshi ga furu" to "Les étoiles tombent", "Yoru no michi" to "Le chemin de nuit")
        assertEquals(listOf("Les étoiles tombent"), LyricsTranslation.under(" Hoshi ga furu ", translated))
        assertEquals(listOf("Les étoiles tombent", "Le chemin de nuit"), LyricsTranslation.under("Hoshi ga furu\nLa la la\nYoru no michi", translated))
        assertNull(LyricsTranslation.under("La la la", translated))
        assertNull(LyricsTranslation.under("Hoshi ga furu", emptyMap()))
    }
}
