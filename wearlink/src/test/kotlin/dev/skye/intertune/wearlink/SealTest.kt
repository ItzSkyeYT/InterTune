/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wearlink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Test
import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Sealed frames open once, in order, with the right key and direction, and not otherwise. */
class SealTest {

    private val key = ByteArray(32) { (it * 7 + 1).toByte() }
    private val otherKey = ByteArray(32) { (it * 11 + 3).toByte() }
    private val hello = Frame(byteArrayOf(1, 2, 3))
    private val cover = Frame(byteArrayOf(4, 5), ByteArray(20_000) { it.toByte() })

    private fun raw(bytes: ByteArray): RawFrame = FrameReader().readRaw(bytes).single()

    private fun opened(opener: Opener, bytes: ByteArray): Frame {
        val inner = opener.open(raw(bytes))
        return Frames.decode(inner[0].toInt(), inner, 1, inner.size)
    }

    private fun refused(block: () -> Unit) {
        try {
            block()
            fail("a frame opened that should not have")
        } catch (expected: GeneralSecurityException) {
        }
    }

    @Test
    fun `a sealed frame opens back into the frame it was`() {
        val sealer = Sealer(key, Seal.WATCH_TO_PHONE)
        val opener = Opener(key, Seal.WATCH_TO_PHONE)
        for (frame in listOf(hello, cover, Frame(ByteArray(0)))) {
            val sealed = sealer.seal(frame)
            assertEquals(Frames.KIND_SEALED, sealed[4].toInt())
            assertEquals(frame, opened(opener, sealed))
        }
    }

    @Test
    fun `nothing of the frame is left readable`() {
        val words = "Glass Harbour".toByteArray()
        val sealed = Sealer(key, Seal.PHONE_TO_WATCH).seal(Frame(words))
        assertFalse(String(sealed, Charsets.ISO_8859_1).contains("Glass"))
    }

    @Test
    fun `one bit changed and the frame no longer opens`() {
        val sealed = Sealer(key, Seal.WATCH_TO_PHONE).seal(cover)
        for (at in listOf(5, 6, sealed.size / 2, sealed.size - 1)) {
            val changed = sealed.copyOf().also { it[at] = (it[at].toInt() xor 0x10).toByte() }
            refused { opened(Opener(key, Seal.WATCH_TO_PHONE), changed) }
        }
    }

    @Test
    fun `a frame replayed does not open the second time`() {
        val sealer = Sealer(key, Seal.WATCH_TO_PHONE)
        val opener = Opener(key, Seal.WATCH_TO_PHONE)
        val first = sealer.seal(hello)
        opened(opener, first)
        refused { opened(opener, first) }
    }

    @Test
    fun `two frames swapped do not open`() {
        val sealer = Sealer(key, Seal.WATCH_TO_PHONE)
        val first = sealer.seal(hello)
        val second = sealer.seal(hello)
        refused { opened(Opener(key, Seal.WATCH_TO_PHONE), second) }
        // The first, in its place, still does.
        assertEquals(hello, opened(Opener(key, Seal.WATCH_TO_PHONE), first))
    }

    @Test
    fun `another key, or the other direction's nonce, does not open it`() {
        val sealed = Sealer(key, Seal.WATCH_TO_PHONE).seal(hello)
        refused { opened(Opener(otherKey, Seal.WATCH_TO_PHONE), sealed) }
        refused { opened(Opener(key, Seal.PHONE_TO_WATCH), sealed) }
    }

    @Test
    fun `each direction counts its own frames`() {
        val toPhone = Sealer(key, Seal.WATCH_TO_PHONE)
        val toWatch = Sealer(key, Seal.PHONE_TO_WATCH)
        val atPhone = Opener(key, Seal.WATCH_TO_PHONE)
        val atWatch = Opener(key, Seal.PHONE_TO_WATCH)
        // Interleaved as on a real link: neither count moves the other.
        assertEquals(hello, opened(atPhone, toPhone.seal(hello)))
        assertEquals(hello, opened(atWatch, toWatch.seal(hello)))
        assertEquals(hello, opened(atWatch, toWatch.seal(hello)))
        assertEquals(cover, opened(atPhone, toPhone.seal(cover)))
        // The same frame in the two directions is not the same bytes.
        assertFalse(Sealer(key, Seal.WATCH_TO_PHONE).seal(hello).contentEquals(Sealer(key, Seal.PHONE_TO_WATCH).seal(hello)))
    }

    @Test
    fun `the frame's length is part of what is checked`() {
        // Sealed by hand with the length in the associated data one more than the frame has: the
        // bytes are otherwise exactly what the sealer writes.
        val plain = Frames.encode(hello).copyOfRange(4, Frames.encode(hello).size)
        fun sealedWithLength(length: Int): ByteArray {
            val header = ByteArray(5).also { Frames.putInt(it, 0, length); it[4] = Frames.KIND_SEALED.toByte() }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, Seal.nonce(Seal.WATCH_TO_PHONE, 0)))
            cipher.updateAAD(header)
            val body = cipher.doFinal(plain)
            return ByteArray(5).also { Frames.putInt(it, 0, 1 + body.size); it[4] = Frames.KIND_SEALED.toByte() } + body
        }
        val honest = 1 + plain.size + Seal.TAG_BYTES
        assertEquals(hello, opened(Opener(key, Seal.WATCH_TO_PHONE), sealedWithLength(honest)))
        refused { opened(Opener(key, Seal.WATCH_TO_PHONE), sealedWithLength(honest + 1)) }
    }

    @Test
    fun `the largest frame that fits sealed is taken, and one byte more is not sealed`() {
        val largest = Frame(ByteArray(Frames.MAX_SEALED_INNER - 1))
        val sealed = Sealer(key, Seal.WATCH_TO_PHONE).seal(largest)
        assertEquals(4 + Frames.MAX_LENGTH, sealed.size)
        assertEquals(largest, opened(Opener(key, Seal.WATCH_TO_PHONE), sealed))
        try {
            Sealer(key, Seal.WATCH_TO_PHONE).seal(Frame(ByteArray(Frames.MAX_SEALED_INNER)))
            fail("sealed a frame that would not fit")
        } catch (expected: IllegalArgumentException) {
        }
    }
}
