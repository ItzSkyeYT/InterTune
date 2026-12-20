/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream

/**
 * What a native crash's tombstone says that helps a report, read from Android's own record of it ([NativeCrash]). From
 * Android 12 the record hands the tombstone over in protobuf, as Android's debuggerd writes it (tombstone.proto in AOSP's
 * system/core/debuggerd/proto, a copy in experiments/features/native-crash/aosp).
 *
 * Only these are read: the signal, the abort message, the first cause, the build fingerprint, the process's uptime, the
 * width of an address, and the crashing thread's name and frames. Everything else is skipped as it comes and never kept:
 * the registers, the memory dumps, the memory maps, the open files, the log buffers and the other threads hold the songs,
 * the files and whatever the process had in memory.
 */
class Tombstone(
    /** How many bytes an address takes, 4 or 8: the frames' pc are written that wide, as debuggerd writes them. */
    val pointerBytes: Int,
    val fingerprint: String?,
    val uptimeSeconds: Int?,
    val signal: Signal?,
    val abortMessage: String?,
    val cause: String?,
    val threadName: String?,
    /** The crashing thread's frames, the first [MOST_FRAMES] of them. */
    val frames: List<Frame>,
    /** How many frames that thread had in all. */
    val frameCount: Int,
) {
    class Signal(
        val number: Int,
        val name: String,
        val code: Int,
        val codeName: String,
        /** Another process sent it (a kill): its pid and uid, as debuggerd writes them. */
        val senderPid: Int?,
        val senderUid: Int?,
        val faultAddress: Long?,
    )

    class Frame(
        val relPc: Long,
        val function: String?,
        val functionOffset: Long,
        val file: String,
        val buildId: String?,
    )

    companion object {
        /** Frames read from the crashing thread at most; the rest are only counted. */
        const val MOST_FRAMES = 512

        /** One field read into memory at most: a thread with its frames is a few kilobytes. */
        private const val MOST_FIELD = 4 shl 20

        /** What is read or skipped of the whole record at most. */
        private const val MOST_READ = 64L shl 20

        /** A text kept at most (an abort message can hold a trace of its own). */
        private const val MOST_TEXT = 64 shl 10

        private const val ARM64 = 1
        private const val X86_64 = 3
        private const val RISCV64 = 4

        /**
         * The tombstone in [input], or null when nothing in it could be read. A record cut short or damaged gives what came
         * before the damage. Never throws.
         */
        fun read(input: InputStream): Tombstone? {
            var arch = 0
            var fingerprint: String? = null
            var tid: Int? = null
            var uptime: Int? = null
            var signal: Signal? = null
            var abort: String? = null
            var cause: String? = null
            // The threads by their id: once the crashing one's id is known, the others are skipped unread.
            val threads = LinkedHashMap<Int, ByteArray>()
            // Cut short or damaged: what was read before stands.
            ProtoReader(input, MOST_READ).each { r ->
                when (r.field) {
                    1 -> r.longOrSkip()?.let { arch = it.toInt() }
                    2 -> r.stringOrSkip(MOST_TEXT)?.let { fingerprint = it }
                    6 -> r.longOrSkip()?.let { tid = it.toInt() }
                    10 -> r.messageOrSkip(MOST_FIELD)?.let { signal = readSignal(it) }
                    14 -> r.stringOrSkip(MOST_TEXT)?.let { abort = it }
                    15 -> r.messageOrSkip(MOST_FIELD)?.let { if (cause == null) cause = readCause(it) }
                    16 -> r.bytesOrSkip(MOST_FIELD)?.let { entry -> threadEntry(entry, tid)?.let { (id, value) -> threads[id] = value } }
                    20 -> r.longOrSkip()?.let { uptime = it.toInt() }
                    else -> r.skip()
                }
            }
            val crashing = (tid?.let { threads[it] } ?: threads.values.singleOrNull())?.let { readThread(it) }
            val sig = signal
            if (sig == null && crashing == null && fingerprint == null && abort == null) return null
            return Tombstone(
                pointerBytes = if (arch == ARM64 || arch == X86_64 || arch == RISCV64) 8 else 4,
                fingerprint = fingerprint?.takeIf { it.isNotBlank() },
                uptimeSeconds = uptime,
                signal = sig,
                abortMessage = abort?.takeIf { it.isNotBlank() },
                cause = cause?.takeIf { it.isNotBlank() },
                threadName = crashing?.name?.takeIf { it.isNotBlank() },
                frames = crashing?.frames.orEmpty(),
                frameCount = crashing?.count ?: 0,
            )
        }

        /** A map entry of the threads, as its id and its value's bytes: null for another thread than [tid] when that is known. */
        private fun threadEntry(entry: ByteArray, tid: Int?): Pair<Int, ByteArray>? {
            var key: Int? = null
            var value: ByteArray? = null
            ProtoReader.of(entry).each { r ->
                when (r.field) {
                    1 -> r.longOrSkip()?.let { key = it.toInt() }
                    2 -> value = r.bytesOrSkip(MOST_FIELD)
                    else -> r.skip()
                }
            }
            val id = key ?: return null
            if (tid != null && id != tid) return null
            return value?.let { id to it }
        }

        private class CrashingThread(val name: String?, val frames: List<Frame>, val count: Int)

        /** A thread's name and frames. Its registers (3) and memory dumps (5) are skipped, never read. */
        private fun readThread(bytes: ByteArray): CrashingThread {
            var name: String? = null
            val frames = ArrayList<Frame>()
            var count = 0
            ProtoReader.of(bytes).each { r ->
                when (r.field) {
                    2 -> r.stringOrSkip(MOST_TEXT)?.let { name = it }
                    4 -> {
                        count++
                        if (frames.size < MOST_FRAMES) r.messageOrSkip(MOST_FIELD)?.let { frames += readFrame(it) } else r.skip()
                    }
                    else -> r.skip()
                }
            }
            return CrashingThread(name, frames, count)
        }

        /** A frame: where it is in its file, the function and the file, and the file's BuildId. Its pc and sp are not kept. */
        private fun readFrame(r: ProtoReader): Frame {
            var relPc = 0L
            var function: String? = null
            var offset = 0L
            var file = ""
            var buildId: String? = null
            r.each {
                when (it.field) {
                    1 -> it.longOrSkip()?.let { pc -> relPc = pc }
                    4 -> function = it.stringOrSkip(MOST_TEXT)
                    5 -> it.longOrSkip()?.let { at -> offset = at }
                    6 -> it.stringOrSkip(MOST_TEXT)?.let { name -> file = name }
                    8 -> buildId = it.stringOrSkip(MOST_TEXT)
                    else -> it.skip()
                }
            }
            return Frame(relPc, function?.takeIf { it.isNotEmpty() }, offset, file, buildId?.takeIf { it.isNotEmpty() })
        }

        /** The signal. What it holds of the memory beside the fault (10) is skipped. */
        private fun readSignal(r: ProtoReader): Signal {
            var number = 0
            var name = ""
            var code = 0
            var codeName = ""
            var hasSender = false
            var senderUid = 0
            var senderPid = 0
            var hasFault = false
            var fault = 0L
            r.each {
                when (it.field) {
                    1 -> it.longOrSkip()?.let { v -> number = v.toInt() }
                    2 -> it.stringOrSkip(MOST_TEXT)?.let { v -> name = v }
                    3 -> it.longOrSkip()?.let { v -> code = v.toInt() }
                    4 -> it.stringOrSkip(MOST_TEXT)?.let { v -> codeName = v }
                    5 -> it.longOrSkip()?.let { v -> hasSender = v != 0L }
                    6 -> it.longOrSkip()?.let { v -> senderUid = v.toInt() }
                    7 -> it.longOrSkip()?.let { v -> senderPid = v.toInt() }
                    8 -> it.longOrSkip()?.let { v -> hasFault = v != 0L }
                    9 -> it.longOrSkip()?.let { v -> fault = v }
                    else -> it.skip()
                }
            }
            return Signal(
                number, name, code, codeName,
                senderPid = senderPid.takeIf { hasSender }, senderUid = senderUid.takeIf { hasSender },
                faultAddress = fault.takeIf { hasFault },
            )
        }

        /** The cause's own words. A memory error's details (2) are skipped: its allocation's frames are another story. */
        private fun readCause(r: ProtoReader): String? {
            var words: String? = null
            r.each { if (it.field == 1) words = it.stringOrSkip(MOST_TEXT) else it.skip() }
            return words
        }
    }
}

/**
 * Just enough of protobuf's wire format to read a tombstone: a field's number and kind, varints, and the length of a
 * field that holds bytes, a text or a message; anything else is skipped by its length. At most [budget] bytes are read
 * or skipped, so a damaged length cannot make it read for ever or ask for gigabytes.
 */
internal class ProtoReader(input: InputStream, private var budget: Long = Long.MAX_VALUE) {
    private val input: InputStream = if (input is ByteArrayInputStream || input is BufferedInputStream) input else BufferedInputStream(input, 16 shl 10)

    var field = 0
        private set
    var wire = 0
        private set

    /** On to the next field: false at the end of the input. */
    fun next(): Boolean {
        val first = byteOrEnd()
        if (first < 0) return false
        val tag = varint(first)
        field = (tag ushr 3).toInt()
        wire = (tag and 7).toInt()
        if (field <= 0) throw IOException("not a field: $tag")
        return true
    }

    /** A varint's value, or null and the field skipped when it holds something else. */
    fun longOrSkip(): Long? {
        if (wire != VARINT) {
            skip()
            return null
        }
        return varint(byte())
    }

    /** The bytes of a field that holds them, or null and the field skipped when it holds something else or more than [most]. */
    fun bytesOrSkip(most: Int): ByteArray? {
        if (wire != LENGTH) {
            skip()
            return null
        }
        val length = length()
        if (length > most) {
            skipBytes(length)
            return null
        }
        return readBytes(length.toInt())
    }

    fun stringOrSkip(most: Int): String? = bytesOrSkip(most)?.toString(Charsets.UTF_8)

    fun messageOrSkip(most: Int): ProtoReader? = bytesOrSkip(most)?.let(::of)

    /** Past the field just read. Groups, which proto3 never writes, are taken for damage. */
    fun skip() {
        when (wire) {
            VARINT -> varint(byte())
            FIXED64 -> skipBytes(8)
            LENGTH -> skipBytes(length())
            FIXED32 -> skipBytes(4)
            else -> throw IOException("wire type $wire")
        }
    }

    private fun length(): Long {
        val length = varint(byte())
        if (length < 0 || length > budget) throw IOException("length $length")
        return length
    }

    private fun varint(first: Int): Long {
        var value = (first and 0x7F).toLong()
        var b = first
        var shift = 7
        while (b and 0x80 != 0) {
            if (shift > 63) throw IOException("varint too long")
            b = byte()
            value = value or ((b and 0x7F).toLong() shl shift)
            shift += 7
        }
        return value
    }

    private fun byteOrEnd(): Int {
        val b = input.read()
        if (b >= 0) spend(1)
        return b
    }

    private fun byte(): Int {
        val b = byteOrEnd()
        if (b < 0) throw EOFException()
        return b
    }

    private fun readBytes(count: Int): ByteArray {
        spend(count.toLong())
        val out = ByteArray(count)
        var at = 0
        while (at < count) {
            val n = input.read(out, at, count - at)
            if (n < 0) throw EOFException()
            at += n
        }
        return out
    }

    private fun skipBytes(count: Long) {
        spend(count)
        var left = count
        while (left > 0) {
            val n = input.skip(left)
            if (n > 0) {
                left -= n
            } else {
                // skip may move nothing before the end: one byte read says whether the input is over.
                if (input.read() < 0) throw EOFException()
                left--
            }
        }
    }

    private fun spend(count: Long) {
        budget -= count
        if (budget < 0) throw IOException("past the bytes allowed")
    }

    /** Each field in turn, until the end or the first damage: what came before it stands. */
    inline fun each(block: (ProtoReader) -> Unit) {
        try {
            while (next()) block(this)
        } catch (_: IOException) {
        } catch (_: RuntimeException) {
        }
    }

    companion object {
        /** A message held in memory: no length in it can reach past its end. */
        fun of(bytes: ByteArray) = ProtoReader(ByteArrayInputStream(bytes), bytes.size.toLong())

        private const val VARINT = 0
        private const val FIXED64 = 1
        private const val LENGTH = 2
        private const val FIXED32 = 5
    }
}
