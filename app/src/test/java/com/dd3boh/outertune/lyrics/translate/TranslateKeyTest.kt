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
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Translate lyrics: the provider's key, sealed in a file of its own (TranslateKey). The phone's keystore is played by
 * [Seal], which turns the bytes round and marks them, so a test can tell sealed from plain.
 */
class TranslateKeyTest {

    @get:Rule
    val folder = TemporaryFolder()

    /** [opens] false is a key that never opens here; [fails] a keystore that fails this time. */
    private class Seal(private val seals: Boolean = true, private val opens: Boolean = true, private val fails: Boolean = false) : KeySeal {
        override fun seal(plain: ByteArray): ByteArray? = if (seals) MARK + plain.map { (it.toInt() xor 0x5A).toByte() } else null

        override fun open(sealed: ByteArray): KeySeal.Opened {
            if (fails) return KeySeal.Opened.NotNow
            if (!opens || sealed.size < MARK.size || !sealed.copyOfRange(0, MARK.size).contentEquals(MARK)) return KeySeal.Opened.Never
            return KeySeal.Opened.Key(sealed.copyOfRange(MARK.size, sealed.size).map { (it.toInt() xor 0x5A).toByte() }.toByteArray())
        }

        companion object {
            val MARK = "SEALED".toByteArray()
        }
    }

    private val typed = "sk-or-v1-0123456789abcdef"

    @Test
    fun `a key kept opens again, trimmed, and says it is set`() {
        val file = File(folder.root, "lyrics-translate.key")
        val key = TranslateKey(file, Seal())
        assertFalse(key.set.value)
        assertNull(key.open())
        assertTrue(key.put("  $typed\n"))
        assertTrue(key.set.value)
        assertEquals(typed, key.open())
        // Made anew, as after the app starts again.
        val again = TranslateKey(file, Seal())
        assertTrue(again.set.value)
        assertEquals(typed, again.open())
    }

    @Test
    fun `the file never holds the key as it was typed`() {
        val file = File(folder.root, "lyrics-translate.key")
        TranslateKey(file, Seal()).put(typed)
        val bytes = file.readBytes()
        assertFalse(String(bytes, Charsets.ISO_8859_1).contains(typed))
        assertFalse(String(bytes, Charsets.UTF_8).contains("sk-"))
    }

    @Test
    fun `a key that can no longer be opened is no key, and is deleted`() {
        val file = File(folder.root, "lyrics-translate.key")
        TranslateKey(file, Seal()).put(typed)
        // Restored on another phone, or a keystore reset: the seal cannot open it.
        val elsewhere = TranslateKey(file, Seal(opens = false))
        assertTrue(elsewhere.set.value)
        assertNull(elsewhere.open())
        assertFalse(file.exists())
        assertFalse(elsewhere.set.value)
    }

    @Test
    fun `a keystore that fails this time leaves the key, which opens the next time`() {
        val file = File(folder.root, "lyrics-translate.key")
        TranslateKey(file, Seal()).put(typed)
        val failing = TranslateKey(file, Seal(fails = true))
        assertNull(failing.open())
        assertTrue(file.exists())
        assertTrue(failing.set.value)
        // A seal that throws is a failure this time too, not a key gone.
        val throwing = TranslateKey(file, object : KeySeal {
            override fun seal(plain: ByteArray): ByteArray? = null
            override fun open(sealed: ByteArray): KeySeal.Opened = error("keystore busy")
        })
        assertNull(throwing.open())
        assertTrue(file.exists())
        assertEquals(typed, TranslateKey(file, Seal()).open())
    }

    @Test
    fun `a phone that cannot seal keeps nothing, never the key in the clear`() {
        val file = File(folder.root, "lyrics-translate.key")
        val key = TranslateKey(file, Seal(seals = false))
        assertFalse(key.put(typed))
        assertFalse(file.exists())
        assertFalse(key.set.value)
        assertFalse(key.put("   "))
    }

    @Test
    fun `Remove takes the key off the phone, and each change of the key is counted`() {
        val file = File(folder.root, "lyrics-translate.key")
        val key = TranslateKey(file, Seal())
        val before = key.version.value
        key.put(typed)
        assertEquals(before + 1, key.version.value)
        key.put("sk-another")
        assertEquals(before + 2, key.version.value)
        key.clear()
        assertFalse(file.exists())
        assertFalse(key.set.value)
        assertNull(key.open())
        assertEquals(before + 3, key.version.value)
    }
}
