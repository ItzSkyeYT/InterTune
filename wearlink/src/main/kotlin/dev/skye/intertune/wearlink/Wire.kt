/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wearlink

import java.io.ByteArrayOutputStream

/**
 * Why the link stopped reading: bytes that do not make a frame or a message. The link closes on
 * any of these, since after one the stream can no longer be trusted to be in step.
 */
class LinkException(val reason: Reason, detail: String) : Exception(detail) {
    enum class Reason {
        /** A frame's length is over [Frames.MAX_LENGTH]. */
        FRAME_TOO_LONG,

        /** A frame too short to hold what its kind says it holds. */
        FRAME_TOO_SHORT,

        /** The stream ended in the middle of a frame. */
        FRAME_CUT_OFF,

        /** A frame of a kind this version does not know. */
        FRAME_KIND,

        /** A message whose numbers or lengths run past its end, or a field number of zero. */
        MALFORMED,
    }
}

/**
 * The two parts of protobuf's wire format this link uses: a varint, or a length and then that many
 * bytes. Written by hand because the messages are few and small, and a serialisation library would
 * be the only thing this module depends on.
 *
 * A field is a tag (its number shifted left by three, the wire type in the low bits) and then its
 * value. Values equal to their default are not written at all, so a missing field reads as its
 * default, and a reader skips any field number it does not know. Together those let a newer side
 * add a field without an older side failing on it.
 */
internal object Wire {
    const val VARINT = 0
    const val LENGTH = 2

    /** Zigzag, so a small negative number stays small on the wire (protobuf's sint32). */
    fun zigzag(value: Int): Long = ((value shl 1) xor (value shr 31)).toLong() and 0xFFFF_FFFFL

    fun unzigzag(value: Long): Int {
        val n = value.toInt()
        return (n ushr 1) xor -(n and 1)
    }
}

internal class WireWriter {
    private val out = ByteArrayOutputStream()

    /** A bare varint, with no tag: how a message starts with its type number. */
    fun varint(value: Long) {
        var rest = value
        while (rest and 0x7FL.inv() != 0L) {
            out.write(((rest and 0x7F) or 0x80).toInt())
            rest = rest ushr 7
        }
        out.write(rest.toInt())
    }

    private fun tag(field: Int, wireType: Int) {
        require(field in 1..MAX_FIELD) { "field number $field" }
        varint((field.toLong() shl 3) or wireType.toLong())
    }

    fun long(field: Int, value: Long) {
        if (value == 0L) return
        tag(field, Wire.VARINT)
        varint(value)
    }

    fun int(field: Int, value: Int) = long(field, value.toLong())

    /** For a number that can be negative, such as a step of the volume down. */
    fun signed(field: Int, value: Int) = long(field, Wire.zigzag(value))

    /** For a number that is 32 bits of data rather than a count, such as a colour. */
    fun bits(field: Int, value: Int) = long(field, value.toLong() and 0xFFFF_FFFFL)

    fun bool(field: Int, value: Boolean) = long(field, if (value) 1L else 0L)

    fun bytes(field: Int, value: ByteArray) {
        if (value.isEmpty()) return
        lengthDelimited(field, value)
    }

    fun string(field: Int, value: String) = bytes(field, value.encodeToByteArray())

    /**
     * A message inside this one. Written even when every field in it is at its default, because
     * its presence can carry meaning (a song that is there but untitled is not "no song").
     */
    fun message(field: Int, write: WireWriter.() -> Unit) {
        lengthDelimited(field, WireWriter().apply(write).toByteArray())
    }

    private fun lengthDelimited(field: Int, value: ByteArray) {
        tag(field, Wire.LENGTH)
        varint(value.size.toLong())
        out.write(value)
    }

    fun toByteArray(): ByteArray = out.toByteArray()

    companion object {
        /** Protobuf's own limit; ours stay far below it. */
        const val MAX_FIELD = (1 shl 29) - 1
    }
}

internal class WireReader(private val bytes: ByteArray, start: Int = 0, private val end: Int = bytes.size) {
    var position = start
        private set

    val hasMore: Boolean get() = position < end

    fun varint(): Long {
        var result = 0L
        var shift = 0
        while (shift < 64) {
            if (position >= end) throw malformed("a number runs past the end")
            val b = bytes[position++].toInt() and 0xFF
            result = result or ((b and 0x7F).toLong() shl shift)
            if (b and 0x80 == 0) return result
            shift += 7
        }
        throw malformed("a number longer than ten bytes")
    }

    fun lengthDelimited(): ByteArray {
        val length = varint()
        if (length < 0 || length > end - position) throw malformed("a length runs past the end")
        val value = bytes.copyOfRange(position, position + length.toInt())
        position += length.toInt()
        return value
    }
}

internal fun malformed(detail: String) = LinkException(LinkException.Reason.MALFORMED, detail)

/**
 * The fields of one message, read in full before any is used. A field read with the wrong getter,
 * or one that is absent, gives the default; a field number nobody asks for is simply never read.
 * When a field comes more than once, the last one counts for a single value, as in protobuf.
 */
internal class Fields(bytes: ByteArray, start: Int = 0) {
    private val varints = HashMap<Int, Long>()
    private val lengths = HashMap<Int, MutableList<ByteArray>>()

    init {
        val reader = WireReader(bytes, start)
        while (reader.hasMore) {
            val tag = reader.varint()
            val field = tag ushr 3
            if (field < 1 || field > WireWriter.MAX_FIELD) throw malformed("field number $field")
            when (val wireType = (tag and 7).toInt()) {
                Wire.VARINT -> varints[field.toInt()] = reader.varint()
                Wire.LENGTH -> lengths.getOrPut(field.toInt()) { ArrayList(1) }.add(reader.lengthDelimited())
                // This link only ever writes these two, so any other type means the bytes are not a
                // message of ours, rather than a field to skip.
                else -> throw malformed("wire type $wireType")
            }
        }
    }

    fun long(field: Int): Long = varints[field] ?: 0L
    fun int(field: Int): Int = long(field).toInt()
    fun signed(field: Int): Int = Wire.unzigzag(long(field))
    fun bits(field: Int): Int = long(field).toInt()
    fun bool(field: Int): Boolean = long(field) != 0L
    fun bytes(field: Int): ByteArray = lengths[field]?.last() ?: ByteArray(0)
    fun string(field: Int): String = bytes(field).decodeToString()
    fun message(field: Int): Fields? = lengths[field]?.last()?.let { Fields(it) }
    fun messages(field: Int): List<Fields> = lengths[field].orEmpty().map { Fields(it) }
}
