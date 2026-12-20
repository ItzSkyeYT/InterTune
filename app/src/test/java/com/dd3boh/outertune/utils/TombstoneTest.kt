/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import com.dd3boh.outertune.utils.TombstoneFixture.ART
import com.dd3boh.outertune.utils.TombstoneFixture.ART_ID
import com.dd3boh.outertune.utils.TombstoneFixture.F
import com.dd3boh.outertune.utils.TombstoneFixture.FINGERPRINT
import com.dd3boh.outertune.utils.TombstoneFixture.segv
import com.dd3boh.outertune.utils.TombstoneFixture.tombstone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream

/** Android's tombstone read as NativeCrash reads it: what helps, and nothing else, whatever shape the record is in. */
class TombstoneTest {
    private fun read(bytes: ByteArray) = Tombstone.read(ByteArrayInputStream(bytes))

    @Test
    fun `the signal, the crashing thread and its frames are read`() {
        val t = read(tombstone())!!
        assertEquals(8, t.pointerBytes)
        assertEquals(FINGERPRINT, t.fingerprint)
        assertEquals(12, t.uptimeSeconds)
        val s = t.signal!!
        assertEquals(11, s.number)
        assertEquals("SIGSEGV", s.name)
        assertEquals(2, s.code)
        assertEquals("SEGV_ACCERR", s.codeName)
        assertEquals(0x70ca16994700L, s.faultAddress)
        assertNull(s.senderPid)
        // The crashing thread, not the main one written before it.
        assertEquals("DefaultDispatch", t.threadName)
        assertEquals(81, t.frames.size)
        assertEquals(81, t.frameCount)
        val top = t.frames[0]
        assertEquals(0x2365d9L, top.relPc)
        assertEquals(ART, top.file)
        assertEquals("void art::interpreter::ExecuteSwitchImplCpp<false>(art::interpreter::SwitchImplContext*)", top.function)
        assertEquals(21705L, top.functionOffset)
        assertEquals(ART_ID, top.buildId)
        assertNull(t.abortMessage)
        assertNull(t.cause)
    }

    @Test
    fun `the abort message and the first cause are read`() {
        val t = read(tombstone(abort = "Check failed: x != nullptr", cause = "null pointer dereference"))!!
        assertEquals("Check failed: x != nullptr", t.abortMessage)
        assertEquals("null pointer dereference", t.cause)
    }

    @Test
    fun `a signal sent by another process names it, and a negative code reads as one`() {
        val t = read(tombstone {
            varint(1, 6); string(2, "SIGABRT"); varint(3, -6); string(4, "SI_TKILL")
            varint(5, 1); varint(6, 2000); varint(7, 4321)
        })!!
        val s = t.signal!!
        assertEquals(-6, s.code)
        assertEquals(4321, s.senderPid)
        assertEquals(2000, s.senderUid)
        assertNull(s.faultAddress)
    }

    @Test
    fun `an address is 4 bytes on 32-bit Android, whose arch proto3 leaves out`() {
        assertEquals(4, read(tombstone(arch = null))!!.pointerBytes)
        assertEquals(4, read(tombstone(arch = 2))!!.pointerBytes)
        assertEquals(8, read(tombstone(arch = 1))!!.pointerBytes)
    }

    @Test
    fun `the crashing thread is found when its id comes after the threads too`() {
        val bytes = ProtoWriter().apply {
            message(10) { segv() }
            message(16) { varint(1, 7); message(2) { varint(1, 7); string(2, "other") } }
            message(16) { varint(1, 9); message(2) { varint(1, 9); string(2, "RenderThread"); message(4) { varint(1, 0x10); string(6, "/system/lib64/libhwui.so") } } }
            varint(6, 9)
        }.toByteArray()
        val t = read(bytes)!!
        assertEquals("RenderThread", t.threadName)
        assertEquals("/system/lib64/libhwui.so", t.frames.single().file)
    }

    @Test
    fun `fields it does not know, of every kind and at every level, are skipped`() {
        val bytes = ProtoWriter().apply {
            fixed64(99, -1L)
            fixed32(98, 7)
            varint(97, 123456789L)
            string(96, "from a newer Android")
            message(10) {
                segv()
                fixed64(50, 1)
                string(51, "more")
            }
            varint(6, 3)
            message(16) {
                varint(1, 3)
                fixed32(9, 1)
                message(2) {
                    string(2, "worker")
                    fixed64(40, 5)
                    message(4) { varint(1, 0x42); fixed32(30, 1); string(6, "libfoo.so"); fixed64(31, 2); string(4, "foo") }
                }
            }
        }.toByteArray()
        val t = read(bytes)!!
        assertEquals("SIGSEGV", t.signal!!.name)
        assertEquals("worker", t.threadName)
        val f = t.frames.single()
        assertEquals(0x42L, f.relPc)
        assertEquals("libfoo.so", f.file)
        assertEquals("foo", f.function)
    }

    @Test
    fun `a record cut short keeps what came before the cut`() {
        val whole = tombstone()
        // Cut inside the crashing thread's entry: the signal and the fingerprint before it stand.
        val cut = whole.copyOf(whole.size / 2)
        val t = read(cut)!!
        assertEquals(FINGERPRINT, t.fingerprint)
        assertEquals("SIGSEGV", t.signal!!.name)
    }

    @Test
    fun `a damaged length asks for no gigabytes and keeps what came before`() {
        val bytes = ProtoWriter().apply { string(2, FINGERPRINT); message(10) { segv() } }.toByteArray() +
            // Field 16, a length of about 2 GB, and nothing after it.
            byteArrayOf(0x82.toByte(), 0x01, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x07)
        val t = read(bytes)!!
        assertEquals("SIGSEGV", t.signal!!.name)
        assertTrue(t.frames.isEmpty())
    }

    @Test
    fun `nothing readable gives no tombstone, and never an exception`() {
        assertNull(read(ByteArray(0)))
        assertNull(read(byteArrayOf(0, 0, 0, 0)))
        assertNull(read("not a tombstone at all, only words".toByteArray().map { (it.toInt() or 0x80).toByte() }.toByteArray()))
        // A stream that fails as it is read.
        val failing = object : InputStream() {
            override fun read(): Int = throw java.io.IOException("gone")
        }
        assertNull(Tombstone.read(failing))
    }

    @Test
    fun `a thread of thousands of frames keeps the first ones and counts them all`() {
        val many = (0 until 600).map { F(it.toLong(), "/system/lib64/libfoo.so", "recurse", it.toLong()) }
        val t = read(tombstone(frames = many))!!
        assertEquals(Tombstone.MOST_FRAMES, t.frames.size)
        assertEquals(600, t.frameCount)
        assertEquals(0L, t.frames.first().relPc)
    }
}
