/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import com.dd3boh.outertune.constants.SimilarSource
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.util.zip.CRC32
import java.util.zip.CheckedOutputStream

/**
 * The engine's kept input (EngineInputKeeper) and the listen log it was read through, in a file, so a new process goes on
 * from them instead of reading the library whole (12 Dec 2026, his "make it FASTER": on the test emulator's debug app the
 * whole read at a new process took 7 to 9 s of the processor, and a pull made as Home opened waited behind it;
 * experiments/features/speed-1203/RESULTS-home-cold.md).
 *
 * Nothing in it is trusted blindly. It is the keeper's own state, so the next build brings it up to date by the keeper's
 * own marks and rules, as it brings up to date what it kept in memory: the songs written since, every song liked, saved
 * or downloaded, the lists of the seeds with an edge written since, the listens through the restored log (which asks the
 * database for its mark first and reads whole when a row it read has changed), the songs played since read again, the
 * small parts read whole. It is dropped, and the library read whole as before, wherever the keeper reads whole (another
 * source of similar songs, the files' twins changed, a catch-up, a mark gone back) and also:
 * - when it is not this app's ([Snap.identity]: its version and install, its database schema, the database file itself,
 *   which a backup put back replaces), nor this format, or does not read back as written (its checksum);
 * - when its whole read is [EngineInputKeeper.MAX_AGE_MS] old or more, or in the future (a clock set back): what a kept
 *   input may miss (a list emptied, a song deleted, a song changed in place without a play) comes back every six hours,
 *   across processes as within one.
 * EngineInputSnapshotTest holds the input it gives, brought up to date, to a whole read of the same database.
 *
 * Each song's base title goes with it, so a new process's first build works none out again (a regex pass over every
 * title). Strings are kept once in a table and read back as one object each, so the edges share their songs' ids.
 */
object EngineInputSnapshot {
    const val FILE = "engine_input.bin"

    /** This layout; another one is never read. */
    const val FORMAT = 1
    private const val MAGIC = 0x49544531

    /** What a snapshot holds: whose it is, the keeper's state, and the listen log as the keeper's listens were read. */
    class Snap(val identity: String, val keeper: EngineInputKeeper.State, val log: ListenLog.State)

    /** [snap] as written to its file, for the tests. */
    fun encode(snap: Snap): ByteArray = ByteArrayOutputStream(1 shl 20).also { writeTo(snap, it) }.toByteArray()

    /**
     * [snap] written to [sink]: its body, then the body's checksum. Straight to [sink], never whole in memory: a large
     * library's snapshot is a few megabytes, written in the background beside the app's work.
     */
    private fun writeTo(snap: Snap, sink: OutputStream) {
        val k = snap.keeper
        val strings = HashMap<String, Int>()
        val table = ArrayList<String>()
        fun ref(s: String): Int = strings.getOrPut(s) { table.add(s); table.size - 1 }
        fun refOrNone(s: String?): Int = if (s == null) -1 else ref(s)
        // The references first, so the table can be written ahead of what points into it.
        val songs = k.songs.values.toList()
        val songRefs = IntArray(songs.size * 5)
        for ((i, s) in songs.withIndex()) {
            songRefs[i * 5] = ref(s.id); songRefs[i * 5 + 1] = ref(s.title); songRefs[i * 5 + 2] = refOrNone(s.artistId)
            songRefs[i * 5 + 3] = refOrNone(s.artistName); songRefs[i * 5 + 4] = if (s.baseKnown) ref(s.baseTitle) else -1
        }
        val edgeRefs = IntArray(k.edges.size * 2)
        for ((i, e) in k.edges.withIndex()) { edgeRefs[i * 2] = ref(e.seedId); edgeRefs[i * 2 + 1] = ref(e.songId) }
        val flagged = k.flagged.map(::ref)
        val gone = k.gone.map(::ref)
        val twins = k.twins.flatMap { listOf(ref(it.fileId), ref(it.youtubeId)) }
        val files = k.files.entries.flatMap { listOf(ref(it.key), ref(it.value)) }
        val listenSongs = snap.log.rows.map { ref(it.songId) }

        val buffered = BufferedOutputStream(sink, 1 shl 16)
        val checked = CheckedOutputStream(buffered, CRC32())
        val out = DataOutputStream(checked)
        run {
            out.writeInt(MAGIC)
            out.writeInt(FORMAT)
            out.writeString(snap.identity)
            out.writeString(k.key.mode.name)
            out.writeBoolean(k.key.twins)
            out.writeLong(k.readAt); out.writeLong(k.songMark); out.writeLong(k.edgeMark); out.writeLong(k.listenMark)
            out.writeInt(table.size)
            for (s in table) out.writeString(s)
            out.writeInt(songs.size)
            for ((i, s) in songs.withIndex()) {
                for (j in 0 until 5) out.writeInt(songRefs[i * 5 + j])
                var flags = 0
                if (s.liked) flags = flags or 1
                if (s.likedAt != null) flags = flags or 2
                if (s.inLibrary) flags = flags or 4
                if (s.isLocal) flags = flags or 8
                if (s.playable) flags = flags or 16
                if (s.downloaded) flags = flags or 32
                out.writeByte(flags)
                s.likedAt?.let { out.writeLong(it) }
            }
            out.writeInt(k.edges.size)
            for ((i, e) in k.edges.withIndex()) { out.writeInt(edgeRefs[i * 2]); out.writeInt(edgeRefs[i * 2 + 1]); out.writeInt(e.sources) }
            out.writeInts(flagged)
            out.writeInts(gone)
            out.writeInts(twins)
            out.writeInts(files)
            val log = snap.log
            out.writeLong(log.top)
            out.writeInt(log.open.size)
            for (id in log.open) out.writeLong(id)
            out.writeBoolean(log.settled != null)
            log.settled?.let { out.writeLong(it.count); out.writeLong(it.sumA); out.writeLong(it.sumB) }
            out.writeInt(log.rows.size)
            for ((i, l) in log.rows.withIndex()) {
                out.writeInt(listenSongs[i])
                out.writeLong(l.startedAt); out.writeLong(l.endedAt); out.writeLong(l.playedMs); out.writeLong(l.durationMs)
                out.writeInt(l.endReason); out.writeInt(l.origin); out.writeInt(l.autoplayDepth); out.writeLong(l.sessionId)
                out.writeInt(l.tzOffsetMin); out.writeBoolean(l.learn); out.writeLong(l.runId); out.writeLong(l.queueId)
                out.writeBoolean(l.impressionId != null); l.impressionId?.let { out.writeLong(it) }
                out.writeInt(l.contextChip); out.writeLong(l.id)
                out.writeBoolean(l.continuesListenId != null); l.continuesListenId?.let { out.writeLong(it) }
            }
        }
        out.flush()
        // The checksum of all that came before it, written past the checksummed stream.
        DataOutputStream(buffered).apply { writeLong(checked.checksum.value); flush() }
    }

    /** The snapshot in [bytes] when it is this format, [identity]'s, and reads back as written; null otherwise. */
    fun decode(bytes: ByteArray, identity: String): Snap? = runCatching {
        if (bytes.size < 16) return null
        val crc = CRC32().apply { update(bytes, 0, bytes.size - 8) }.value
        val b = ByteBuffer.wrap(bytes)
        if (b.getLong(bytes.size - 8) != crc) return null
        if (b.int != MAGIC || b.int != FORMAT) return null
        if (b.string(bytes) != identity) return null
        val key = EngineInputKeeper.Key(SimilarSource.valueOf(b.string(bytes)), b.get() != 0.toByte())
        val readAt = b.long; val songMark = b.long; val edgeMark = b.long; val listenMark = b.long
        val table = Array(b.int) { b.string(bytes) }
        fun at(i: Int): String? = if (i < 0) null else table[i]
        val n = b.int
        val songs = HashMap<String, SongRow>(n * 4 / 3 + 1)
        for (i in 0 until n) {
            val id = table[b.int]; val title = table[b.int]; val artistId = at(b.int); val artistName = at(b.int); val base = at(b.int)
            val flags = b.get().toInt()
            val likedAt = if (flags and 2 != 0) b.long else null
            val row = SongRow(id, title, artistId, artistName, flags and 1 != 0, likedAt, flags and 4 != 0, flags and 8 != 0, flags and 16 != 0, flags and 32 != 0)
            songs[id] = if (base != null) row.withBase(base) else row
        }
        val ne = b.int
        val edges = ArrayList<Edge>(ne)
        for (i in 0 until ne) edges += Edge(table[b.int], table[b.int], b.int)
        val flagged = b.ints().mapTo(HashSet()) { table[it] }
        val gone = b.ints().mapTo(HashSet()) { table[it] }
        val twinRefs = b.ints()
        val twins = (0 until twinRefs.size / 2).map { LocalTwins.Twin(table[twinRefs[2 * it]], table[twinRefs[2 * it + 1]]) }
        val fileRefs = b.ints()
        val files = HashMap<String, String>().apply { for (i in 0 until fileRefs.size / 2) put(table[fileRefs[2 * i]], table[fileRefs[2 * i + 1]]) }
        val top = b.long
        val open = HashSet<Long>().apply { repeat(b.int) { add(b.long) } }
        val settled = if (b.get() != 0.toByte()) ListenLog.Mark(b.long, b.long, b.long) else null
        val rows = ArrayList<ListenRow>()
        repeat(b.int) {
            rows += ListenRow(
                songId = table[b.int], startedAt = b.long, endedAt = b.long, playedMs = b.long, durationMs = b.long,
                endReason = b.int, origin = b.int, autoplayDepth = b.int, sessionId = b.long, tzOffsetMin = b.int,
                learn = b.get() != 0.toByte(), runId = b.long, queueId = b.long, impressionId = if (b.get() != 0.toByte()) b.long else null,
                contextChip = b.int, id = b.long, continuesListenId = if (b.get() != 0.toByte()) b.long else null,
            )
        }
        if (b.position() != bytes.size - 8) return null
        Snap(identity, EngineInputKeeper.State(key, readAt, songs, edges, songMark, edgeMark, flagged, gone, twins, files, listenMark),
            ListenLog.State(rows, top, open, settled))
    }.getOrNull()

    /** [snap] into [dir], whole or not at all: written beside it, then put in its place. Its size in bytes. */
    fun write(dir: File, snap: Snap): Long {
        dir.mkdirs()
        val tmp = File(dir, "$FILE.tmp")
        FileOutputStream(tmp).use { writeTo(snap, it) }
        if (!tmp.renameTo(File(dir, FILE))) { tmp.delete(); error("snapshot not put in place") }
        return File(dir, FILE).length()
    }

    /** The snapshot in [dir] when there is one of [identity]'s that reads back; null otherwise. */
    fun read(dir: File, identity: String): Snap? {
        val file = File(dir, FILE)
        if (!file.isFile) return null
        return decode(file.readBytes(), identity)
    }

    fun delete(dir: File) {
        File(dir, FILE).delete()
        File(dir, "$FILE.tmp").delete()
    }

    /** Whether a snapshot whose whole read was at [readAt] may stand in for one at [now]: younger than the keeper's six hours. */
    fun young(readAt: Long, now: Long, maxAgeMs: Long = EngineInputKeeper.MAX_AGE_MS): Boolean = now - readAt in 0 until maxAgeMs

    private fun DataOutputStream.writeString(s: String) {
        val b = s.toByteArray(Charsets.UTF_8)
        writeInt(b.size)
        write(b)
    }

    private fun DataOutputStream.writeInts(values: List<Int>) {
        writeInt(values.size)
        for (v in values) writeInt(v)
    }

    private fun ByteBuffer.string(array: ByteArray): String {
        val n = int
        val s = String(array, position(), n, Charsets.UTF_8)
        position(position() + n)
        return s
    }

    private fun ByteBuffer.ints(): IntArray = IntArray(int) { int }
}
