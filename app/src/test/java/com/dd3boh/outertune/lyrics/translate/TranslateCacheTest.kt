/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.lyrics.translate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Translate lyrics: the translations kept on the phone, a small file for each lyrics and language (TranslateCache). */
class TranslateCacheTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val lines = listOf("星が降る夜に", "Kimi to aruku")
    private val kept = TranslateCache.Kept("some/model", mapOf("星が降る夜に" to "Une nuit d'étoiles filantes", "Kimi to aruku" to "Je marche \"avec\" toi"))

    @Test
    fun `a translation comes back as it was kept, under the same lines and language`() {
        val cache = TranslateCache(File(folder.root, "lyrics-translations"))
        cache.write(LyricsTranslation.cacheKey(lines, "fr"), kept)
        assertEquals(kept, cache.read(LyricsTranslation.cacheKey(lines, "fr")))
        // Read again by a cache made anew, as after the app starts again.
        assertEquals(kept, TranslateCache(File(folder.root, "lyrics-translations")).read(LyricsTranslation.cacheKey(lines.toList(), "fr")))
    }

    @Test
    fun `another language or other lines are another translation`() {
        val cache = TranslateCache(folder.root)
        cache.write(LyricsTranslation.cacheKey(lines, "fr"), kept)
        assertNull(cache.read(LyricsTranslation.cacheKey(lines, "de")))
        assertNull(cache.read(LyricsTranslation.cacheKey(lines + "Yoru no michi", "fr")))
    }

    @Test
    fun `a file that cannot be read is no translation`() {
        val cache = TranslateCache(folder.root)
        val key = LyricsTranslation.cacheKey(lines, "fr")
        File(folder.root, "$key.json").writeText("{\"model\": \"x\", \"lines\": [")
        assertNull(cache.read(key))
        File(folder.root, "$key.json").writeText("{\"model\": \"x\"}")
        assertNull(cache.read(key))
    }

    @Test
    fun `a translation kept again replaces the last, and forget takes it away`() {
        val cache = TranslateCache(folder.root)
        val key = LyricsTranslation.cacheKey(lines, "fr")
        cache.write(key, kept)
        val again = TranslateCache.Kept("other/model", mapOf("Kimi to aruku" to "Avec toi"))
        cache.write(key, again)
        assertEquals(again, cache.read(key))
        assertEquals(listOf("$key.json"), folder.root.list()!!.toList())
        cache.forget(key)
        assertNull(cache.read(key))
    }

    @Test
    fun `only a cache key names a file`() {
        val cache = TranslateCache(File(folder.root, "inside"))
        cache.write("../outside", kept)
        assertFalse(File(folder.root, "outside.json").exists())
        assertNull(cache.read("../outside"))
    }
}
