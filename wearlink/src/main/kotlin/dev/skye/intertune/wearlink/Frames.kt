/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wearlink

/**
 * One unit on the stream: an encoded message and, for some messages, bytes of their own (a cover
 * now, a piece of a song later), kept apart so they are never copied through the message reader.
 */
class Frame(val message: ByteArray, val attachment: ByteArray? = null) {
    override fun equals(other: Any?): Boolean {
        if (other !is Frame || !other.message.contentEquals(message)) return false
        val ours = attachment
        val theirs = other.attachment
        return if (ours == null || theirs == null) ours == null && theirs == null else ours.contentEquals(theirs)
    }

    override fun hashCode(): Int = message.contentHashCode() * 31 + (attachment?.contentHashCode() ?: 0)
}

/**
 * A frame as the stream delivered it: its kind, and the bytes after the kind byte. A sealed frame
 * stays like this until [Link] has opened it; the other kinds are read with [Frames.decode].
 */
class RawFrame(val kind: Int, val body: ByteArray)

/**
 * How frames are laid on a stream of bytes, Bluetooth's or a socket's.
 *
 * A frame is a 4-byte length (big-endian) and then that many bytes: a kind byte, then for
 * [KIND_MESSAGE] the message, and for [KIND_WITH_ATTACHMENT] a 4-byte message length, the message
 * and the attachment. A [KIND_SEALED] frame holds one of those two, kind byte and all, sealed with
 * the session's key (see [Link]). A length over [MAX_LENGTH] closes the link, so a stream out of
 * step, or a peer that is not ours, cannot make the other side hold megabytes waiting for a frame
 * to end.
 */
object Frames {
    /** The most a frame may hold after its length: 64 KiB, room for a cover of 20 KB many times over. */
    const val MAX_LENGTH = 64 * 1024

    const val KIND_MESSAGE = 1
    const val KIND_WITH_ATTACHMENT = 2

    /** A frame of one of the two kinds above, kind byte and all, sealed: what a paired link sends once open. */
    const val KIND_SEALED = 3

    /**
     * The most a frame may hold after its length and before sealing: sealing adds a kind byte of
     * its own and a 16-byte tag, and the sealed frame must still fit in [MAX_LENGTH].
     */
    const val MAX_SEALED_INNER = MAX_LENGTH - 1 - Seal.TAG_BYTES

    fun encode(frame: Frame): ByteArray {
        val attachment = frame.attachment
        val length = 1 + if (attachment == null) frame.message.size else 4 + frame.message.size + attachment.size
        require(length <= MAX_LENGTH) { "a frame of $length bytes, over the $MAX_LENGTH a peer accepts" }
        val out = ByteArray(4 + length)
        putInt(out, 0, length)
        if (attachment == null) {
            out[4] = KIND_MESSAGE.toByte()
            frame.message.copyInto(out, 5)
        } else {
            out[4] = KIND_WITH_ATTACHMENT.toByte()
            putInt(out, 5, frame.message.size)
            frame.message.copyInto(out, 9)
            attachment.copyInto(out, 9 + frame.message.size)
        }
        return out
    }

    /**
     * The frame of [kind] whose bytes after the kind byte are [body] from [from] to [to]: what
     * [FrameReader] reads off the stream, and what [Link] finds inside a sealed frame.
     */
    fun decode(kind: Int, body: ByteArray, from: Int = 0, to: Int = body.size): Frame = when (kind) {
        KIND_MESSAGE -> Frame(body.copyOfRange(from, to))
        KIND_WITH_ATTACHMENT -> {
            val length = to - from
            if (length < 4) throw LinkException(LinkException.Reason.FRAME_TOO_SHORT, "an attachment frame of ${length + 1} bytes")
            val messageLength = getInt(body, from)
            if (messageLength < 0 || messageLength > length - 4) {
                throw LinkException(LinkException.Reason.FRAME_TOO_SHORT, "a message of $messageLength bytes in a frame of ${length + 1}")
            }
            val messageStart = from + 4
            Frame(body.copyOfRange(messageStart, messageStart + messageLength), body.copyOfRange(messageStart + messageLength, to))
        }
        else -> throw LinkException(LinkException.Reason.FRAME_KIND, "a frame of kind $kind")
    }

    internal fun putInt(out: ByteArray, at: Int, value: Int) {
        out[at] = (value ushr 24).toByte()
        out[at + 1] = (value ushr 16).toByte()
        out[at + 2] = (value ushr 8).toByte()
        out[at + 3] = value.toByte()
    }

    internal fun getInt(bytes: ByteArray, at: Int): Int =
        ((bytes[at].toInt() and 0xFF) shl 24) or ((bytes[at + 1].toInt() and 0xFF) shl 16) or
            ((bytes[at + 2].toInt() and 0xFF) shl 8) or (bytes[at + 3].toInt() and 0xFF)
}

/**
 * Turns bytes, in whatever pieces the stream delivers them, back into frames. After it throws, the
 * stream is out of step for good: the link closes and a new connection gets a new reader.
 */
class FrameReader {
    private var buffer = ByteArray(1024)
    private var start = 0
    private var end = 0
    private var broken = false

    /**
     * Takes the bytes that arrived and returns the frames they complete, in order. For a stream
     * that is never sealed: a sealed frame is refused here, since only [Link] holds the keys.
     */
    fun read(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size - offset): List<Frame> =
        guarded { readRaw(bytes, offset, length).map { Frames.decode(it.kind, it.body) } }

    /** Takes the bytes that arrived and returns the frames they complete, in order, each as it came. */
    fun readRaw(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size - offset): List<RawFrame> = guarded {
        check(!broken) { "the stream already failed" }
        append(bytes, offset, length)
        val frames = ArrayList<RawFrame>(1)
        while (true) frames += next() ?: break
        if (start == end) {
            start = 0
            end = 0
        }
        frames
    }

    /** Called when the stream ends: fine between frames, a cut-off frame inside one. */
    fun end() {
        if (end > start) {
            broken = true
            throw LinkException(LinkException.Reason.FRAME_CUT_OFF, "the stream ended ${end - start} bytes into a frame")
        }
    }

    private inline fun <T> guarded(block: () -> T): T = try {
        block()
    } catch (e: LinkException) {
        broken = true
        throw e
    }

    private fun next(): RawFrame? {
        if (end - start < 4) return null
        val length = Frames.getInt(buffer, start)
        // Checked as soon as the length is in, not once the frame is: a wrong length should not
        // first make this side wait for, and keep, up to 2 GB.
        if (length < 0 || length > Frames.MAX_LENGTH) {
            throw LinkException(LinkException.Reason.FRAME_TOO_LONG, "a frame of ${length.toUInt()} bytes")
        }
        if (length < 1) throw LinkException(LinkException.Reason.FRAME_TOO_SHORT, "a frame with no kind")
        // The kind is known as soon as its byte is in, so a peer that is not ours is refused at once.
        if (end - start >= 5) {
            val kind = buffer[start + 4].toInt()
            if (kind != Frames.KIND_MESSAGE && kind != Frames.KIND_WITH_ATTACHMENT && kind != Frames.KIND_SEALED) {
                throw LinkException(LinkException.Reason.FRAME_KIND, "a frame of kind $kind")
            }
        }
        if (end - start < 4 + length) return null
        val body = start + 4
        val frame = RawFrame(buffer[body].toInt(), buffer.copyOfRange(body + 1, body + length))
        start += 4 + length
        return frame
    }

    private fun append(bytes: ByteArray, offset: Int, length: Int) {
        if (end + length > buffer.size) {
            val kept = end - start
            // Grows by doubling, so bytes fed in one at a time still cost a copy each only now and then.
            val target = if (kept + length <= buffer.size) buffer else ByteArray(maxOf(buffer.size * 2, kept + length))
            buffer.copyInto(target, 0, start, end)
            buffer = target
            start = 0
            end = kept
        }
        bytes.copyInto(buffer, end, offset, offset + length)
        end += length
    }
}
