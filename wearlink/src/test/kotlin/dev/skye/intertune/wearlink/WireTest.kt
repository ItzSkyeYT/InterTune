/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wearlink

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class WireTest {

    private fun malformed(bytes: ByteArray) {
        try {
            Fields(bytes)
            fail("read ${bytes.toList()} without complaint")
        } catch (e: LinkException) {
            assertEquals(LinkException.Reason.MALFORMED, e.reason)
        }
    }

    @Test
    fun `numbers round trip at the edges of each byte length`() {
        val values = listOf(0L, 1L, 127L, 128L, 300L, 16_383L, 16_384L, Int.MAX_VALUE.toLong(), Long.MAX_VALUE, -1L, Long.MIN_VALUE)
        for (value in values) {
            val w = WireWriter()
            w.varint(value)
            val r = WireReader(w.toByteArray())
            assertEquals(value, r.varint())
            assertFalse(r.hasMore)
        }
    }

    @Test
    fun `the wire is protobuf's, byte for byte`() {
        // Protobuf's own documentation example: field 1, varint 150 is 08 96 01.
        val w = WireWriter()
        w.int(1, 150)
        assertArrayEquals(byteArrayOf(0x08, 0x96.toByte(), 0x01), w.toByteArray())
        // And field 2, the string "testing", is 12 07 then the letters.
        val s = WireWriter()
        s.string(2, "testing")
        assertArrayEquals(byteArrayOf(0x12, 0x07) + "testing".toByteArray(), s.toByteArray())
    }

    @Test
    fun `small negative numbers stay small when signed`() {
        for (value in listOf(0, -1, 1, -2, 2, -64, 63, Int.MIN_VALUE, Int.MAX_VALUE)) {
            assertEquals(value, Wire.unzigzag(Wire.zigzag(value)))
        }
        assertEquals(1L, Wire.zigzag(-1))
        assertEquals(2L, Wire.zigzag(1))
        val w = WireWriter()
        w.signed(2, -3)
        // Tag and one byte, where -3 written plainly would take ten.
        assertEquals(2, w.toByteArray().size)
        assertEquals(-3, Fields(w.toByteArray()).signed(2))
    }

    @Test
    fun `defaults are not written, and read back as defaults`() {
        val w = WireWriter()
        w.int(2, 0)
        w.long(3, 0)
        w.bool(4, false)
        w.string(5, "")
        w.bytes(6, ByteArray(0))
        assertEquals(0, w.toByteArray().size)
        val f = Fields(ByteArray(0))
        assertEquals(0, f.int(2))
        assertEquals(false, f.bool(4))
        assertEquals("", f.string(5))
        assertNull(f.message(7))
        assertTrue(f.messages(7).isEmpty())
    }

    @Test
    fun `text is utf-8, accents and all`() {
        val text = "Démarrer la radio · Sélection rapide 🎧"
        val w = WireWriter()
        w.string(3, text)
        assertEquals(text, Fields(w.toByteArray()).string(3))
    }

    @Test
    fun `colours keep all 32 bits`() {
        val w = WireWriter()
        w.bits(1, 0xFF78D6CF.toInt())
        // Five bytes of varint plus the tag, rather than the ten a negative int would take.
        assertEquals(6, w.toByteArray().size)
        assertEquals(0xFF78D6CF.toInt(), Fields(w.toByteArray()).bits(1))
    }

    @Test
    fun `a field that comes twice counts the last time, and a list keeps every one`() {
        val w = WireWriter()
        w.int(2, 5)
        w.int(2, 9)
        w.string(3, "a")
        w.string(3, "b")
        val f = Fields(w.toByteArray())
        assertEquals(9, f.int(2))
        assertEquals("b", f.string(3))
    }

    @Test
    fun `a field read with the wrong getter gives its default`() {
        val w = WireWriter()
        w.string(2, "not a number")
        val f = Fields(w.toByteArray())
        assertEquals(0, f.int(2))
        assertEquals("not a number", f.string(2))
    }

    @Test
    fun `bytes that are not a message are refused`() {
        // A number whose last byte is missing.
        malformed(byteArrayOf(0x10, 0x96.toByte()))
        // A number of eleven bytes.
        malformed(byteArrayOf(0x10) + ByteArray(10) { 0x80.toByte() } + byteArrayOf(0x01))
        // A length that runs past the end.
        malformed(byteArrayOf(0x12, 0x05, 0x61))
        // Field number zero.
        malformed(byteArrayOf(0x00, 0x01))
        // Wire type 5 (a fixed 32 bits), which this link never writes.
        malformed(byteArrayOf(0x15, 0x00, 0x00, 0x00, 0x00))
    }
}
