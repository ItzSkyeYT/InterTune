/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics.translate

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.akanework.gramophone.logic.utils.SemanticLyrics
import org.akanework.gramophone.logic.utils.SemanticLyrics.LyricLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Translate lyrics: what is asked of the provider (LyricsTranslation). Each line is asked once, numbered, and nothing
 * goes but the model and the messages; the key is never in the body. Every line is invented.
 */
class LyricsTranslationAskTest {

    private fun line(text: String, at: Long, translated: Boolean = false) =
        LyricLine(text, at.toULong(), (at + 1000).toULong(), null, null, translated)

    @Test
    fun `each line is asked once, trimmed, in order, a text over two lines a line each`() {
        val sung = listOf("  Hoshi ga furu  ", "Kimi to aruku\nYoru no michi", "Hoshi ga furu", "Kimi to aruku")
        assertEquals(listOf("Hoshi ga furu", "Kimi to aruku", "Yoru no michi"), LyricsTranslation.linesToAsk(sung))
    }

    @Test
    fun `a line with no letters is not asked`() {
        val sung = listOf("♪", "...", "", "   ", "1 2 3 4", "(♪ ♪)", "La la la", "!!!")
        assertEquals(listOf("La la la"), LyricsTranslation.linesToAsk(sung))
    }

    @Test
    fun `the sung lines leave out a translation that came in the file, and lyrics not found have none`() {
        val synced = SemanticLyrics.SyncedLyrics(
            listOf(
                line("星が降る夜に", 0),
                line("On a night of falling stars", 0, translated = true),
                line("君と歩く", 2000),
            )
        )
        assertEquals(listOf("星が降る夜に", "君と歩く"), LyricsTranslation.sung(synced))
        val plain = SemanticLyrics.UnsyncedLyrics(listOf("Première ligne" to null, "Deuxième ligne" to null))
        assertEquals(listOf("Première ligne", "Deuxième ligne"), LyricsTranslation.sung(plain))
        assertTrue(LyricsTranslation.sung(null).isEmpty())
        assertTrue(LyricsTranslation.sung(com.dd3boh.outertune.db.entities.LyricsEntity.uninitializedLyric).isEmpty())
    }

    @Test
    fun `the body is the model and the messages, the lines numbered with the song, and never a key`() {
        val body = LyricsTranslation.body("some/model", listOf("Hoshi ga furu", "Kimi to aruku"), "French", "Starfall", "Aoi")
        val json = Json.parseToJsonElement(body) as JsonObject
        assertEquals(setOf("model", "messages"), json.keys)
        assertEquals("some/model", json["model"]!!.jsonPrimitive.content)
        val messages = json["messages"] as JsonArray
        assertEquals(listOf("system", "user"), messages.map { (it as JsonObject)["role"]!!.jsonPrimitive.content })
        val system = (messages[0] as JsonObject)["content"]!!.jsonPrimitive.content
        val user = (messages[1] as JsonObject)["content"]!!.jsonPrimitive.content
        assertTrue(system, "French" in system)
        assertEquals("Song: \"Starfall\" by Aoi\n\n1: Hoshi ga furu\n2: Kimi to aruku", user)
        for (word in listOf("Bearer", "Authorization", "temperature", "max_tokens", "key")) assertFalse(word, word in body)
    }

    @Test
    fun `a provider whose models are to answer straight away is told so, and its model isn't given leave to hand lines back`() {
        val body = LyricsTranslation.body("quick/model", listOf("Uno", "Dos"), "French", null, null, noThinking = true)
        val json = Json.parseToJsonElement(body) as JsonObject
        assertEquals(setOf("model", "reasoning", "messages"), json.keys)
        assertEquals("""{"enabled":false}""", json["reasoning"].toString())
        fun system(body: String) = (((Json.parseToJsonElement(body) as JsonObject)["messages"] as JsonArray)[0] as JsonObject)["content"]!!.jsonPrimitive.content
        val asked = system(body)
        assertFalse(asked, "comes back as it is" in asked)
        assertTrue(asked, "into French" in asked && "Write nothing else" in asked)
        // The others think, or not, as they always did, and are told about a line already in the language.
        assertTrue("comes back as it is" in system(LyricsTranslation.body("m", listOf("Uno"), "French", null, null)))
    }

    @Test
    fun `without a title the lines go alone`() {
        val body = LyricsTranslation.body("m", listOf("Uno"), "English", null, "Someone")
        val user = ((Json.parseToJsonElement(body) as JsonObject)["messages"] as JsonArray)[1] as JsonObject
        assertEquals("1: Uno", user["content"]!!.jsonPrimitive.content)
    }

    @Test
    fun `languages are named in English, the ones a tag leaves open spelled out`() {
        assertEquals("French", LyricsTranslation.languageName("fr"))
        assertEquals("German", LyricsTranslation.languageName("de"))
        assertEquals("Japanese", LyricsTranslation.languageName("ja"))
        assertEquals("Simplified Chinese", LyricsTranslation.languageName("zh-CN"))
        assertEquals("Traditional Chinese", LyricsTranslation.languageName("zh-TW"))
        assertEquals("Brazilian Portuguese", LyricsTranslation.languageName("pt-BR"))
        assertEquals("Indonesian", LyricsTranslation.languageName("in"))
        assertEquals("Hebrew", LyricsTranslation.languageName("iw"))
    }

    @Test
    fun `Translate to offers App language's list with each language once, and the app's own reads the same`() {
        val tags = listOf("en", "en-CA", "es", "es-US", "bn", "bn-IN", "pt", "pt-BR", "zh-CN", "zh-TW", "fr")
        assertEquals(listOf("en", "es", "bn", "pt", "pt-BR", "zh-CN", "zh-TW", "fr"), LyricsTranslation.choices(tags))
        assertEquals("en", LyricsTranslation.forApp("en-CA"))
        assertEquals("es", LyricsTranslation.forApp("es-US"))
        assertEquals("fr", LyricsTranslation.forApp("fr"))
        assertEquals("pt-BR", LyricsTranslation.forApp("pt-BR"))
        // The app in English where it has none of the phone's languages.
        assertEquals("en", LyricsTranslation.forApp(null))
    }

    @Test
    fun `a long song goes in a few requests of a hundred lines`() {
        val lines = (1..250).map { "Line number $it" }
        val asks = LyricsTranslation.asks(lines)
        assertEquals(listOf(100, 100, 50), asks.map { it.size })
        assertEquals(lines, asks.flatten())
    }

    @Test
    fun `a translation is kept by its lines and language, not by the song`() {
        val lines = listOf("Hoshi ga furu", "Kimi to aruku")
        val key = LyricsTranslation.cacheKey(lines, "fr")
        assertTrue(key, Regex("[0-9a-f]{64}").matches(key))
        assertEquals(key, LyricsTranslation.cacheKey(lines.toList(), "fr"))
        assertNotEquals(key, LyricsTranslation.cacheKey(lines, "de"))
        assertNotEquals(key, LyricsTranslation.cacheKey(lines + "Yoru no michi", "fr"))
        // Two lines are never read as one.
        assertNotEquals(LyricsTranslation.cacheKey(listOf("ab", "c"), "fr"), LyricsTranslation.cacheKey(listOf("a", "bc"), "fr"))
    }
}
