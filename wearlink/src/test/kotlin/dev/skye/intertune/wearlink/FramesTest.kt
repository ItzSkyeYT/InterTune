/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wearlink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class FramesTest {

    private val small = Frame(byteArrayOf(1, 2, 3))
    private val withCover = Frame(byteArrayOf(4, 5), ByteArray(300) { it.toByte() })

    private fun header(length: Int, kind: Int? = null): ByteArray {
        val out = ByteArray(4)
        Frames.putInt(out, 0, length)
        return if (kind == null) out else out + kind.toByte()
    }

    private fun refused(reason: LinkException.Reason, block: () -> Unit) {
        try {
            block()
            fail("expected $reason")
        } catch (e: LinkException) {
            assertEquals(reason, e.reason)
        }
    }

    @Test
    fun `both kinds of frame come back as they went`() {
        for (frame in listOf(small, withCover, Frame(ByteArray(0)), Frame(ByteArray(0), ByteArray(0)))) {
            assertEquals(listOf(frame), FrameReader().read(Frames.encode(frame)))
        }
    }

    @Test
    fun `a frame is its length, its kind and its message`() {
        val bytes = Frames.encode(small)
        assertEquals(listOf<Byte>(0, 0, 0, 4, 1, 1, 2, 3), bytes.toList())
    }

    @Test
    fun `frames arriving a byte at a time still come out whole`() {
        val stream = Frames.encode(small) + Frames.encode(withCover) + Frames.encode(small)
        val reader = FrameReader()
        val out = ArrayList<Frame>()
        for (b in stream) out += reader.read(byteArrayOf(b))
        assertEquals(listOf(small, withCover, small), out)
        reader.end()
    }

    @Test
    fun `several frames in one read, and one frame over two`() {
        val stream = Frames.encode(small) + Frames.encode(withCover)
        val reader = FrameReader()
        val cut = stream.size - 100
        assertEquals(listOf(small), reader.read(stream, 0, cut))
        assertEquals(listOf(withCover), reader.read(stream, cut, stream.size - cut))
    }

    @Test
    fun `a frame of the largest size is taken`() {
        val largest = Frame(ByteArray(Frames.MAX_LENGTH - 1))
        val bytes = Frames.encode(largest)
        assertEquals(4 + Frames.MAX_LENGTH, bytes.size)
        assertEquals(listOf(largest), FrameReader().read(bytes))
    }

    @Test
    fun `a frame too long is refused as soon as its length is in`() {
        refused(LinkException.Reason.FRAME_TOO_LONG) { FrameReader().read(header(Frames.MAX_LENGTH + 1)) }
        // A length with its top bit set, as from a stream out of step, is not read as negative.
        refused(LinkException.Reason.FRAME_TOO_LONG) { FrameReader().read(byteArrayOf(0x80.toByte(), 0, 0, 1)) }
    }

    @Test
    fun `a frame too short for what it says it holds is refused`() {
        refused(LinkException.Reason.FRAME_TOO_SHORT) { FrameReader().read(header(0)) }
        // An attachment frame with no room for its message length.
        refused(LinkException.Reason.FRAME_TOO_SHORT) { FrameReader().read(header(3, Frames.KIND_WITH_ATTACHMENT) + byteArrayOf(0, 0)) }
        // An attachment frame whose message would run past its end.
        refused(LinkException.Reason.FRAME_TOO_SHORT) {
            val body = ByteArray(4).also { Frames.putInt(it, 0, 10) } + byteArrayOf(1, 2)
            FrameReader().read(header(1 + body.size, Frames.KIND_WITH_ATTACHMENT) + body)
        }
    }

    @Test
    fun `a frame of an unknown kind is refused, as soon as its kind byte is in`() {
        refused(LinkException.Reason.FRAME_KIND) { FrameReader().read(header(2, 9) + byteArrayOf(9)) }
        // Only the length and the kind have come: the rest of the frame is not waited for.
        refused(LinkException.Reason.FRAME_KIND) { FrameReader().readRaw(header(60_000, 0)) }
    }

    @Test
    fun `a sealed frame comes out as it came, for the link to open, and a plain reader refuses it`() {
        val sealed = header(5, Frames.KIND_SEALED) + byteArrayOf(1, 2, 3, 4)
        val raw = FrameReader().readRaw(sealed).single()
        assertEquals(Frames.KIND_SEALED, raw.kind)
        assertEquals(listOf<Byte>(1, 2, 3, 4), raw.body.toList())
        refused(LinkException.Reason.FRAME_KIND) { FrameReader().read(sealed) }
    }

    @Test
    fun `a frame read raw decodes to the same frame`() {
        for (frame in listOf(small, withCover)) {
            val raw = FrameReader().readRaw(Frames.encode(frame)).single()
            assertEquals(frame, Frames.decode(raw.kind, raw.body))
        }
    }

    @Test
    fun `a stream cut off inside a frame is refused, and one ended between frames is not`() {
        val bytes = Frames.encode(withCover)
        val reader = FrameReader()
        assertTrue(reader.read(bytes, 0, bytes.size / 2).isEmpty())
        refused(LinkException.Reason.FRAME_CUT_OFF) { reader.end() }

        val clean = FrameReader()
        clean.read(bytes)
        clean.end()
    }

    @Test
    fun `after a bad frame the reader takes nothing more`() {
        val reader = FrameReader()
        refused(LinkException.Reason.FRAME_TOO_SHORT) { reader.read(header(0)) }
        try {
            reader.read(Frames.encode(small))
            fail("read on after a bad frame")
        } catch (expected: IllegalStateException) {
        }
    }

    @Test
    fun `a frame over the limit is never written`() {
        try {
            Frames.encode(Frame(ByteArray(Frames.MAX_LENGTH)))
            fail("wrote a frame over the limit")
        } catch (expected: IllegalArgumentException) {
        }
    }
}
