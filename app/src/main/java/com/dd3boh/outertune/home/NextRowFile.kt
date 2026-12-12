/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.home

import com.dd3boh.outertune.constants.SimilarSource
import com.dd3boh.outertune.engine.BuiltRow
import com.dd3boh.outertune.engine.Card
import com.dd3boh.outertune.engine.Lane
import com.dd3boh.outertune.engine.Lean
import com.dd3boh.outertune.engine.LeanGaveWay
import com.dd3boh.outertune.engine.Weights
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.CRC32

/**
 * The next pull's row built ahead (NextRow), kept in a file so the first pull of the next visit can take it when the
 * process was let go in between (Unreleased.HOME_PIPELINE, 12 Dec 2026, his "make it FASTER": a new process's first pull
 * built its row cold, 31 s on the test emulator's debug app). It is taken by NextRow's own rules and no others: after the
 * very row on screen (the same cards in the same order, the same seeds: [followed]), under the same chip, lean,
 * Familiarity, Adventurousness, source and seeds turned down, from an input with the same stamp, in the same part of the
 * day and younger than three hours. Whose it is ([Saved.identity]: this app's version and install, its database schema)
 * and a checksum guard the rest. What the listener knew when it was built is not kept: whatever needs it reads it again.
 */
object NextRowFile {
    const val FILE = "next_row.bin"

    /** This layout; another one is never read. */
    const val FORMAT = 1
    private const val MAGIC = 0x4E525731

    /** A row built ahead with what it was built after, under and from, and when its input was read ([at]). */
    class Saved(
        val identity: String,
        val afterCards: List<String>,
        val afterSeeds: List<String>,
        val at: Long,
        val under: NextRow.Under,
        val stamp: NextRow.Stamp,
        val row: BuiltRow,
        val weights: Weights,
    )

    /** Whether [saved] was built after [standing]: the same cards in the same order, and the same seeds. */
    fun followed(saved: Saved, standing: BuiltRow?): Boolean =
        standing != null && saved.afterCards == standing.cards.map { it.songId } && saved.afterSeeds == standing.seeds

    fun encode(saved: Saved): ByteArray {
        val bytes = ByteArrayOutputStream(1 shl 14)
        DataOutputStream(bytes).use { out ->
            out.writeInt(MAGIC)
            out.writeInt(FORMAT)
            out.writeUTF(saved.identity)
            out.strings(saved.afterCards)
            out.strings(saved.afterSeeds)
            out.writeLong(saved.at)
            with(saved.under) {
                out.writeInt(chip); out.writeInt(lean.code); out.writeInt(familiarity); out.writeInt(dial); out.writeUTF(mode.name); out.strings(notSeeds.sorted())
            }
            with(saved.stamp) {
                out.writeInt(songs); out.writeInt(edges); out.writeInt(listens)
                out.writeBoolean(lastListen != null); lastListen?.let { l -> out.writeInt(l.size); l.forEach(out::writeLong) }
                out.writeInt(exclusions); out.writeInt(links); out.writeInt(bucket); out.writeInt(tzOffsetMin)
            }
            with(saved.row) {
                out.cards(cards)
                out.strings(seeds)
                out.cards(pool)
                out.writeInt(quotas.size)
                for ((lane, n) in quotas) { out.writeUTF(lane.name); out.writeInt(n) }
                out.optionalDouble(lastFmShare)
                out.writeInt(lean.code); out.writeInt(leanPlaced); out.writeInt(leadArtistCap); out.writeDouble(leadWeight)
                out.writeBoolean(gaveWay != null); gaveWay?.let { out.writeInt(it.lean.code); out.writeBoolean(it.nothing) }
                out.optionalDouble(mixShare)
            }
            val w = saved.weights.asMap()
            out.writeInt(w.size)
            for ((name, value) in w) { out.writeUTF(name); out.writeDouble(value) }
        }
        val body = bytes.toByteArray()
        val crc = CRC32().apply { update(body) }.value
        return body + ByteArray(8) { (crc ushr (56 - 8 * it)).toByte() }
    }

    /** The row in [bytes] when it is this format, [identity]'s, and reads back as written; null otherwise. */
    fun decode(bytes: ByteArray, identity: String): Saved? = runCatching {
        if (bytes.size < 16) return null
        val crc = CRC32().apply { update(bytes, 0, bytes.size - 8) }.value
        var stored = 0L
        for (i in 0 until 8) stored = (stored shl 8) or (bytes[bytes.size - 8 + i].toLong() and 0xff)
        if (stored != crc) return null
        val input = DataInputStream(bytes.inputStream(0, bytes.size - 8))
        with(input) {
            if (readInt() != MAGIC || readInt() != FORMAT) return null
            if (readUTF() != identity) return null
            val afterCards = strings(); val afterSeeds = strings(); val at = readLong()
            val under = NextRow.Under(readInt(), Lean.ofCode(readInt()), readInt(), readInt(), SimilarSource.valueOf(readUTF()), strings().toSet())
            val stamp = NextRow.Stamp(
                readInt(), readInt(), readInt(), if (readBoolean()) List(readInt()) { readLong() } else null, readInt(), readInt(), readInt(), readInt(),
            )
            val cards = cards(); val seeds = strings(); val pool = cards()
            val quotas = LinkedHashMap<Lane, Int>().apply { repeat(readInt()) { put(Lane.valueOf(readUTF()), readInt()) } }
            val lastFmShare = optionalDouble()
            val row = BuiltRow(
                cards, seeds, pool, quotas, lastFmShare,
                lean = Lean.ofCode(readInt()), leanPlaced = readInt(), leadArtistCap = readInt(), leadWeight = readDouble(),
                gaveWay = if (readBoolean()) LeanGaveWay(Lean.ofCode(readInt()), readBoolean()) else null,
                mixShare = optionalDouble(),
            )
            val weights = Weights(LinkedHashMap<String, Double>().apply { repeat(readInt()) { put(readUTF(), readDouble()) } })
            if (available() != 0) return null
            Saved(identity, afterCards, afterSeeds, at, under, stamp, row, weights)
        }
    }.getOrNull()

    /** [saved] into [dir], whole or not at all. */
    fun write(dir: File, saved: Saved) {
        val bytes = encode(saved)
        dir.mkdirs()
        val tmp = File(dir, "$FILE.tmp")
        FileOutputStream(tmp).use { it.write(bytes) }
        if (!tmp.renameTo(File(dir, FILE))) { tmp.delete(); error("next row not put in place") }
    }

    /** The row kept in [dir], when there is one of [identity]'s that reads back; null otherwise. */
    fun read(dir: File, identity: String): Saved? {
        val file = File(dir, FILE)
        if (!file.isFile) return null
        return decode(file.readBytes(), identity)
    }

    fun delete(dir: File) {
        File(dir, FILE).delete()
        File(dir, "$FILE.tmp").delete()
    }

    private fun DataOutputStream.strings(values: Collection<String>) {
        writeInt(values.size)
        for (v in values) writeUTF(v)
    }

    private fun DataInputStream.strings(): List<String> = List(readInt()) { readUTF() }

    private fun DataOutputStream.optionalDouble(v: Double?) {
        writeBoolean(v != null)
        if (v != null) writeDouble(v)
    }

    private fun DataInputStream.optionalDouble(): Double? = if (readBoolean()) readDouble() else null

    private fun DataOutputStream.cards(cards: List<Card>) {
        writeInt(cards.size)
        for (c in cards) {
            writeUTF(c.songId); writeUTF(c.lane.name); writeDouble(c.z); writeDouble(c.p)
            writeInt(c.features.size); for (f in c.features) writeDouble(f)
            strings(c.reasons)
            writeBoolean(c.seedId != null); c.seedId?.let { writeUTF(it) }
            writeBoolean(c.sampled); writeInt(c.sources); writeInt(c.origins)
        }
    }

    private fun DataInputStream.cards(): List<Card> = List(readInt()) {
        Card(
            songId = readUTF(), lane = Lane.valueOf(readUTF()), z = readDouble(), p = readDouble(),
            features = DoubleArray(readInt()) { readDouble() }, reasons = strings(),
            seedId = if (readBoolean()) readUTF() else null, sampled = readBoolean(), sources = readInt(), origins = readInt(),
        )
    }
}
