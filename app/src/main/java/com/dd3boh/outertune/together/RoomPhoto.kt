/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

import java.io.ByteArrayOutputStream

/**
 * A room profile's photo, each way (Unreleased.ROOM_PROFILE; his condition of 20 Dec 2026: "sanitise the pictures sent and
 * received to prevent any possible security risks"). Everyone with a room's code can write in it, so every photo that comes
 * is taken as hostile, and one's own goes out made anew.
 *
 * What goes out: the photo the person chose with Android's photo picker, its size read before it is decoded, decoded at a
 * fraction of its size, stood as the camera held it, its middle square brought down to [SIDE] pixels and encoded again here
 * as a JPEG of about [AIM_BYTES], never over [MOST_BYTES] (RoomPictures.make): nothing of the file it came from goes, no
 * location, no camera, no hidden data. And it goes through [check] as every photo that comes in does.
 *
 * What comes in: one format alone, the one InterTune sends, a baseline JPEG. Refused before anything decodes it: more than
 * [MOST_BYTES]; anything that does not start as a JPEG does (PNG, WebP, GIF, HEIF, SVG, text); a header that says more than
 * [MOST_SIDE] pixels a side, or none (a bomb that would take the phone's memory as it decodes); a frame or a coding other
 * than baseline Huffman's; tables a decoder would choke on; anything cut short or out of order. What is taken is rebuilt from
 * the parts a decoder needs, the tables, the frame, the scan and its data: anything else (EXIF, colour profiles, comments,
 * bytes after its end) is left out. Then Android reads its size again and must find what this found, and decodes it at most
 * [MOST_SIDE] a side into a picture drawn again on a square of the app's own (RoomPictures.picture). Nothing of it is ever
 * written to the phone's storage, handed to another app, or logged: it lives in the room's memory, and goes with it. Any
 * failure is the colour and the letter, quietly.
 */
object RoomPhoto {
    /** The side of the square a photo is made at: a 48 dp circle at about three pixels a dp. */
    const val SIDE = 128

    /** What a photo is aimed at, and the most one can be, each way: a room's word carries it, sealed, to everyone in it. */
    const val AIM_BYTES = 6 * 1024
    const val MOST_BYTES = 16 * 1024

    /** The most pixels a side of a photo can say it has, each way: twice [SIDE], room for a later build's, never a bomb. */
    const val MOST_SIDE = 256

    /** The longest text a photo is read from in a word: [MOST_BYTES] in base64, before a byte of it is decoded. */
    const val MOST_TEXT = (MOST_BYTES + 2) / 3 * 4

    sealed interface Checked

    /** A photo that passed: [bytes] rebuilt from what a decoder needs, [width] by [height] as its frame says. */
    class Clean internal constructor(val bytes: ByteArray, val width: Int, val height: Int) : Checked

    /** Why a photo was not taken: said in the log by this name alone, never with anything of the photo. */
    enum class Refused : Checked { EMPTY, TOO_BIG, NOT_JPEG, TRUNCATED, MALFORMED, UNSUPPORTED, NO_SIZE, TOO_LARGE }

    /** [bytes] as a photo can be taken, rebuilt, or why not. Never throws, whatever the bytes. */
    fun check(bytes: ByteArray?): Checked {
        if (bytes == null || bytes.isEmpty()) return Refused.EMPTY
        if (bytes.size > MOST_BYTES) return Refused.TOO_BIG
        if (bytes.size < 3 || bytes.u(0) != 0xFF || bytes.u(1) != 0xD8 || bytes.u(2) != 0xFF) return Refused.NOT_JPEG
        return try {
            JpegReader(bytes).read()
        } catch (e: IndexOutOfBoundsException) {
            Refused.TRUNCATED
        }
    }

    /**
     * The mark of a photo in a room, said in the Here in its place (TogetherMessage.Here.photo): the others know whether
     * theirs is the one said, and ask for it when not. Of the room's [tag] too, so the same photo has another mark in
     * another room.
     */
    fun mark(tag: String, bytes: ByteArray): String = Secp256k1.sha256(tag.toByteArray() + bytes).toHex().take(MARK_LENGTH)

    /** Whether [text] is a mark as [mark] makes them: anything else in a word is no mark. */
    fun isMark(text: String?): Boolean = text != null && text.length == MARK_LENGTH && text.all { it in '0'..'9' || it in 'a'..'f' }

    const val MARK_LENGTH = 16

    /**
     * The largest power of two to divide a [width] by [height] picture by, as BitmapFactory's inSampleSize, that leaves its
     * shorter side at least [side]: a big photo is never decoded whole, and a small one never smaller than it is needed.
     */
    fun sampleFor(width: Int, height: Int, side: Int): Int {
        val shorter = minOf(width, height)
        if (shorter <= 0 || side <= 0) return 1
        var n = 1
        while (n < 1 shl 12 && shorter / (n * 2) >= side) n *= 2
        return n
    }
}

private fun ByteArray.u(at: Int): Int = this[at].toInt() and 0xFF

/**
 * Reads a JPEG the way [RoomPhoto.check] takes one: baseline only, every segment's length inside the file, and out comes
 * the start, the tables, the frame, each scan with its data, and the end, nothing else.
 */
private class JpegReader(private val b: ByteArray) {
    private val out = ByteArrayOutputStream(b.size)
    private var pos = 2
    private var width = 0
    private var height = 0
    private var ids: IntArray? = null
    private var scans = 0
    private var segments = 0

    fun read(): RoomPhoto.Checked {
        out.write(0xFF)
        out.write(0xD8)
        while (true) {
            if (++segments > MOST_SEGMENTS) return RoomPhoto.Refused.MALFORMED
            // A marker: 0xFF, perhaps more of them as fill, then its code.
            if (pos >= b.size) return RoomPhoto.Refused.TRUNCATED
            if (b.u(pos) != 0xFF) return RoomPhoto.Refused.MALFORMED
            while (pos < b.size && b.u(pos) == 0xFF) pos++
            if (pos >= b.size) return RoomPhoto.Refused.TRUNCATED
            val code = b.u(pos++)
            when (code) {
                EOI -> {
                    if (ids == null || scans == 0) return RoomPhoto.Refused.MALFORMED
                    out.write(0xFF)
                    out.write(EOI)
                    // What came after the end, if anything, stays out.
                    return RoomPhoto.Clean(out.toByteArray(), width, height)
                }
                // Stuffing, TEM, a restart marker outside a scan, a second start.
                0x00, 0x01, in 0xD0..0xD8 -> return RoomPhoto.Refused.MALFORMED
            }
            if (pos + 2 > b.size) return RoomPhoto.Refused.TRUNCATED
            val length = (b.u(pos) shl 8) or b.u(pos + 1)
            if (length < 2) return RoomPhoto.Refused.MALFORMED
            val end = pos + length
            if (end > b.size) return RoomPhoto.Refused.TRUNCATED
            val body = pos + 2
            when (code) {
                // Application data (EXIF, JFIF, ICC profiles, XMP...) and comments: left out.
                in 0xE0..0xEF, COM -> Unit
                DQT -> if (quantTables(body, end)) copy(code, pos, end) else return RoomPhoto.Refused.MALFORMED
                DHT -> if (huffmanTables(body, end)) copy(code, pos, end) else return RoomPhoto.Refused.MALFORMED
                DRI -> if (length == 4) copy(code, pos, end) else return RoomPhoto.Refused.MALFORMED
                SOF0 -> {
                    frame(body, end)?.let { return it }
                    copy(code, pos, end)
                }
                SOS -> {
                    scanHeader(body, end)?.let { return it }
                    copy(code, pos, end)
                    pos = end
                    // The scan's data runs to the next marker: 0xFF then anything but a stuffed 0, a restart marker or fill.
                    val from = pos
                    while (true) {
                        if (pos >= b.size) return RoomPhoto.Refused.TRUNCATED
                        if (b.u(pos) == 0xFF) {
                            if (pos + 1 >= b.size) return RoomPhoto.Refused.TRUNCATED
                            val next = b.u(pos + 1)
                            if (next == 0x00 || next in 0xD0..0xD7) {
                                pos += 2
                                continue
                            }
                            if (next != 0xFF) break
                        }
                        pos++
                    }
                    // Fill before the marker is no data: left out with it.
                    var stop = pos
                    while (stop > from && b.u(stop - 1) == 0xFF) stop--
                    out.write(b, from, stop - from)
                    if (++scans > MOST_SCANS) return RoomPhoto.Refused.MALFORMED
                    continue
                }
                // Every other frame (progressive, lossless, hierarchical), arithmetic coding and its tables, the rest of
                // what a baseline photo never has.
                in 0xC1..0xCF, in 0xDC..0xDF, in 0xF0..0xFD -> return RoomPhoto.Refused.UNSUPPORTED
                else -> return RoomPhoto.Refused.MALFORMED
            }
            pos = end
        }
    }

    private fun copy(code: Int, from: Int, end: Int) {
        out.write(0xFF)
        out.write(code)
        out.write(b, from, end - from)
    }

    /** A baseline frame, once: 8 bits, one or three components sampled one or two to one, a size inside [RoomPhoto.MOST_SIDE]. */
    private fun frame(body: Int, end: Int): RoomPhoto.Refused? {
        if (ids != null) return RoomPhoto.Refused.MALFORMED
        if (end - body < 6) return RoomPhoto.Refused.MALFORMED
        val precision = b.u(body)
        val h = (b.u(body + 1) shl 8) or b.u(body + 2)
        val w = (b.u(body + 3) shl 8) or b.u(body + 4)
        val n = b.u(body + 5)
        if (precision != 8) return RoomPhoto.Refused.UNSUPPORTED
        if (n != 1 && n != 3) return RoomPhoto.Refused.UNSUPPORTED
        if (end - body != 6 + 3 * n) return RoomPhoto.Refused.MALFORMED
        if (h == 0 || w == 0) return RoomPhoto.Refused.NO_SIZE
        if (h > RoomPhoto.MOST_SIDE || w > RoomPhoto.MOST_SIDE) return RoomPhoto.Refused.TOO_LARGE
        val seen = IntArray(n)
        for (i in 0 until n) {
            val at = body + 6 + 3 * i
            val id = b.u(at)
            val horizontal = b.u(at + 1) shr 4
            val vertical = b.u(at + 1) and 0x0F
            val table = b.u(at + 2)
            if (horizontal !in 1..2 || vertical !in 1..2 || table > 3) return RoomPhoto.Refused.UNSUPPORTED
            if ((0 until i).any { seen[it] == id }) return RoomPhoto.Refused.MALFORMED
            seen[i] = id
        }
        width = w
        height = h
        ids = seen
        return null
    }

    /** A baseline scan of the frame's own components, each with tables 0 or 1, the whole of each block at once. */
    private fun scanHeader(body: Int, end: Int): RoomPhoto.Refused? {
        val frame = ids ?: return RoomPhoto.Refused.MALFORMED
        val n = b.u(body)
        if (n < 1 || n > frame.size || end - body != 4 + 2 * n) return RoomPhoto.Refused.MALFORMED
        val seen = IntArray(n)
        for (i in 0 until n) {
            val id = b.u(body + 1 + 2 * i)
            val tables = b.u(body + 2 + 2 * i)
            if (id !in frame || (0 until i).any { seen[it] == id }) return RoomPhoto.Refused.MALFORMED
            if (tables shr 4 > 1 || tables and 0x0F > 1) return RoomPhoto.Refused.UNSUPPORTED
            seen[i] = id
        }
        if (b.u(end - 3) != 0 || b.u(end - 2) != 63 || b.u(end - 1) != 0) return RoomPhoto.Refused.UNSUPPORTED
        return null
    }

    /** One to four 8-bit quantisation tables, 0 to 3, filling the segment exactly. */
    private fun quantTables(body: Int, end: Int): Boolean {
        var p = body
        var count = 0
        while (p < end) {
            val kind = b.u(p)
            if (kind shr 4 != 0 || kind and 0x0F > 3) return false
            p += 1 + 64
            if (p > end || ++count > 4) return false
        }
        return count > 0
    }

    /**
     * One to four Huffman tables, DC or AC, 0 or 1, filling the segment exactly: codes that fit in sixteen bits as a prefix
     * code can (a table that claims more is what a decoder could run off its end with), at most 256 symbols, and a DC table's
     * symbols the sizes an 8-bit photo has.
     */
    private fun huffmanTables(body: Int, end: Int): Boolean {
        var p = body
        var count = 0
        while (p < end) {
            if (p + 17 > end) return false
            val kind = b.u(p)
            val ac = kind shr 4
            if (ac > 1 || kind and 0x0F > 1) return false
            var total = 0
            var room = 1L
            for (length in 1..16) {
                val codes = b.u(p + length)
                total += codes
                room = room * 2 - codes
                if (room < 0) return false
            }
            if (total == 0 || total > 256 || p + 17 + total > end) return false
            if (ac == 0 && (0 until total).any { b.u(p + 17 + it) > 11 }) return false
            p += 17 + total
            if (++count > 4) return false
        }
        return count > 0
    }

    companion object {
        const val SOF0 = 0xC0
        const val DHT = 0xC4
        const val EOI = 0xD9
        const val SOS = 0xDA
        const val DQT = 0xDB
        const val DRI = 0xDD
        const val COM = 0xFE

        /** More than a photo of the app's has by far: a file of thousands of tiny segments is no photo. */
        const val MOST_SEGMENTS = 64

        /** A baseline photo of three components has three scans at most. */
        const val MOST_SCANS = 3
    }
}

/**
 * When this phone sends its photo in a room (Unreleased.ROOM_PROFILE): once as it joins ([joined]), once for each newcomer
 * after it whose Here says it reads them ([newcomer]), at once when it changes, and to whoever asks for it, not having it
 * ([asked]). Several at once go as one: a newcomer's waits [NEWCOMER_WAIT_MS], so that its relays are up and others coming
 * with it are in it, and the one as this phone joins waits [JOIN_WAIT_MS] for the others there to be heard, each for the
 * first time, every one of whom it reaches. Never more often than every [GAP_MS], nor more than [MOST_IN_WINDOW] in
 * [WINDOW_MS], whatever anyone does: a stranger with the code coming in again and again under new keys, or asking for it
 * over and over, can't make this phone spend its data. Main thread.
 */
internal class PhotoOut {
    private var dueAt: Long? = null
    private var wide = false
    private var joinedOnce = false
    private val sent = ArrayDeque<Long>()
    private val askers = HashMap<String, Long>()

    /** Someone who was in the room before this phone, and reads photos, is heard for the first time at [now]: once a room. */
    fun joined(now: Long) {
        if (joinedOnce) return
        joinedOnce = true
        want(now + JOIN_WAIT_MS)
    }

    /** Someone who reads photos has come into the room at [now], after this phone. */
    fun newcomer(now: Long) = want(now + NEWCOMER_WAIT_MS)

    /** The photo changed, or there is one now, at [now]. */
    fun changed(now: Long) = want(now)

    /**
     * The phone with key [by] asked for this phone's photo at [now], not having it: answered once in [ASK_EVERY_MS] from each,
     * to every relay ([wide]), as the few the photo goes to otherwise may be none of that phone's.
     */
    fun asked(by: String, now: Long): Boolean {
        val last = askers[by]
        if (last != null && now - last in 0 until ASK_EVERY_MS) return false
        if (askers.size >= MOST_ASKERS) askers.entries.removeIf { now - it.value !in 0 until ASK_EVERY_MS }
        if (askers.size >= MOST_ASKERS) return false
        askers[by] = now
        want(now + ASK_WAIT_MS)
        wide = true
        return true
    }

    private fun want(at: Long) {
        dueAt = dueAt?.let { minOf(it, at) } ?: at
    }

    /** Whether the photo goes now: it is wanted, its time has come and the limits allow it. */
    fun due(now: Long): Boolean {
        val at = dueAt ?: return false
        if (now < at) return false
        // A time ahead of now is from a clock set back, and would hold the photo back that long.
        sent.removeAll { it > now || now - it >= WINDOW_MS }
        val last = sent.lastOrNull()
        if (last != null && now - last < GAP_MS) return false
        return sent.size < MOST_IN_WINDOW
    }

    /** Whether the one going now goes to every relay rather than the few that carry the room best. */
    val toEveryRelay: Boolean get() = wide

    /** It went at [now]. */
    fun sent(now: Long) {
        dueAt = null
        wide = false
        sent.addLast(now)
    }

    /** Nobody is waiting for it: no photo any more. */
    fun nothing() {
        dueAt = null
        wide = false
    }

    companion object {
        const val NEWCOMER_WAIT_MS = 1_500L
        const val JOIN_WAIT_MS = 3_000L
        const val ASK_WAIT_MS = 300L
        const val ASK_EVERY_MS = 30_000L
        const val GAP_MS = 5_000L
        const val WINDOW_MS = 10 * 60_000L
        const val MOST_IN_WINDOW = 12
        private const val MOST_ASKERS = 64
    }
}
