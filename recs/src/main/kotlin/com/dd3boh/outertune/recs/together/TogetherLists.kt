/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.recs.together

/**
 * The bytes of a lists file, read where they lie. The app maps the file, so the lists never sit on the heap (a 100,000
 * song file is about 6 MB); a test holds them in an array ([ArrayBytes]). [long] and [int] are there to be overridden by
 * a reader that has them whole; their defaults put them together from [byte], little-endian, as the file stores them.
 */
interface ListsBytes {
    val size: Long

    /** The byte at [at], 0 to 255. */
    fun byte(at: Long): Int

    fun long(at: Long): Long {
        var v = 0L
        for (i in 7 downTo 0) v = (v shl 8) or byte(at + i).toLong()
        return v
    }

    fun int(at: Long): Int {
        var v = 0
        for (i in 3 downTo 0) v = (v shl 8) or byte(at + i)
        return v
    }

    /** [length] bytes from [at]. */
    fun bytes(at: Long, length: Int): ByteArray = ByteArray(length) { byte(at + it).toByte() }
}

/** A lists file held in memory: for the tests, and for a file small enough to read whole. */
class ArrayBytes(private val a: ByteArray) : ListsBytes {
    override val size: Long get() = a.size.toLong()
    override fun byte(at: Long): Int = a[at.toInt()].toInt() and 0xFF
    override fun bytes(at: Long, length: Int): ByteArray = a.copyOfRange(at.toInt(), at.toInt() + length)
}

/**
 * The "played together" lists (experiments/features/recs-model/DESIGN-APP.md): for each of the songs ListenBrainz's
 * listeners played most in the weeks the file was made from, the songs they played right before or after it, strongest
 * first. Made by experiments/features/recs-model/export_lists.py from public listening data (CC0); nothing in it is
 * anyone's, and reading it sends nothing anywhere.
 *
 * The format, ITPT version 1, little-endian (export_lists.py says it field by field): a 64 byte header; each row's key
 * hash ([TogetherKey.hash]), ascending as signed numbers, so a row is its place in that order and is found by a binary
 * search; each row's neighbours as rows, [neighboursPerRow] of them, all ones where a list ends; their weights, one byte
 * each, if the file has them; and the rows' names, "artist\u001Ftitle", if it has them, for asking YouTube for a song the
 * phone has never seen.
 *
 * [open] refuses a file it cannot read whole (another format, keys made by other rules, sections out of the file), so a
 * bad download is a missing source, never a wrong one.
 */
class TogetherLists private constructor(
    private val b: ListsBytes,
    val rows: Int,
    val neighboursPerRow: Int,
    private val indexBytes: Int,
    val weightBits: Int,
    /** The first and last day of the listening the lists were made from, as yyyymmdd. */
    val firstDay: Int,
    val lastDay: Int,
    private val keysAt: Long,
    private val listsAt: Long,
    private val weightsAt: Long,
    private val namesAt: Long,
) {
    val hasNames: Boolean get() = namesAt > 0
    private val none = (1 shl (8 * indexBytes)) - 1

    /** The row of [hash], or -1 when the file has no such song. */
    fun rowOf(hash: Long): Int {
        var lo = 0
        var hi = rows - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val h = b.long(keysAt + 8L * mid)
            when {
                h < hash -> lo = mid + 1
                h > hash -> hi = mid - 1
                else -> return mid
            }
        }
        return -1
    }

    /** The row of the first of [keys] the file has, or -1. */
    fun rowOf(keys: List<String>): Int {
        for (k in keys) rowOf(TogetherKey.hash(k)).let { if (it >= 0) return it }
        return -1
    }

    fun hashOf(row: Int): Long = b.long(keysAt + 8L * row)

    /** [row]'s neighbours, as rows, strongest first. */
    fun neighbours(row: Int): IntArray {
        val out = IntArray(neighboursPerRow)
        var n = 0
        val at = listsAt + row.toLong() * neighboursPerRow * indexBytes
        for (j in 0 until neighboursPerRow) {
            val p = at + j.toLong() * indexBytes
            var v = 0
            for (i in indexBytes - 1 downTo 0) v = (v shl 8) or b.byte(p + i)
            if (v == none) break
            out[n++] = v
        }
        return out.copyOf(n)
    }

    /** The weights of [row]'s neighbours, in [neighbours]' order, 1 to 255; empty when the file has none. */
    fun weights(row: Int): IntArray {
        if (weightBits == 0) return IntArray(0)
        val at = weightsAt + row.toLong() * neighboursPerRow
        val out = IntArray(neighboursPerRow)
        var n = 0
        for (j in 0 until neighboursPerRow) {
            val w = b.byte(at + j)
            if (w == 0) break
            out[n++] = w
        }
        return out.copyOf(n)
    }

    /** The artist and title ListenBrainz's listeners most often gave [row]'s song, or null when the file has no names. */
    fun name(row: Int): Pair<String, String>? {
        if (!hasNames) return null
        val table = namesAt
        val data = table + 4L * (rows + 1)
        val from = b.int(table + 4L * row).toLong() and 0xFFFFFFFFL
        val to = b.int(table + 4L * (row + 1)).toLong() and 0xFFFFFFFFL
        val text = b.bytes(data + from, (to - from).toInt()).decodeToString()
        val cut = text.indexOf('\u001F')
        return if (cut < 0) null else text.substring(0, cut) to text.substring(cut + 1)
    }

    companion object {
        const val FORMAT = 1
        private const val HEADER = 64

        /** The lists in [b], or null when they are not a file this version reads whole. */
        fun open(b: ListsBytes): TogetherLists? {
            if (b.size < HEADER) return null
            if (b.byte(0) != 'I'.code || b.byte(1) != 'T'.code || b.byte(2) != 'P'.code || b.byte(3) != 'T'.code) return null
            val format = b.byte(4) or (b.byte(5) shl 8)
            val keyVersion = b.byte(6) or (b.byte(7) shl 8)
            if (format != FORMAT || keyVersion != TogetherKey.VERSION) return null
            val rows = b.int(8)
            val k = b.byte(12) or (b.byte(13) shl 8)
            val indexBytes = b.byte(14)
            val weightBits = b.byte(15)
            val flags = b.int(24)
            val keysAt = b.long(32)
            val listsAt = b.long(40)
            val weightsAt = b.long(48)
            val namesAt = b.long(56)
            if (rows <= 0 || k <= 0 || indexBytes !in 2..3 || weightBits !in setOf(0, 8)) return null
            if (rows.toLong() >= (1L shl (8 * indexBytes)) - 1) return null
            val keysEnd = keysAt + 8L * rows
            val listsEnd = listsAt + rows.toLong() * k * indexBytes
            if (keysAt < HEADER || keysEnd > listsAt || listsEnd > b.size) return null
            if (weightBits == 8 && (weightsAt < listsEnd || weightsAt + rows.toLong() * k > b.size)) return null
            if (weightBits == 0 && weightsAt != 0L) return null
            val names = flags and 1 != 0
            if (names) {
                val tableEnd = namesAt + 4L * (rows + 1)
                if (namesAt < listsEnd || tableEnd > b.size) return null
                val last = b.int(namesAt + 4L * rows).toLong() and 0xFFFFFFFFL
                if (tableEnd + last > b.size) return null
            } else if (namesAt != 0L) return null
            return TogetherLists(b, rows, k, indexBytes, weightBits, b.int(16), b.int(20), keysAt, listsAt,
                if (weightBits == 8) weightsAt else 0L, if (names) namesAt else 0L)
        }
    }
}
