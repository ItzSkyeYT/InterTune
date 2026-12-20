/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.engine

import android.content.Context
import android.util.Log
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.recs.together.ListsBytes
import com.dd3boh.outertune.recs.together.PhoneIndex
import com.dd3boh.outertune.recs.together.PhoneSong
import com.dd3boh.outertune.recs.together.TogetherCandidates
import com.dd3boh.outertune.recs.together.TogetherLists
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/**
 * The file of "played together" lists this version reads (Unreleased.PLAYED_TOGETHER; experiments/features/recs-model/
 * DESIGN-APP.md), pinned: where it is published, its size and SHA-256 as downloaded (gzip) and as kept (unpacked). His
 * picks of 20 Dec 2026: the 200,000 songs with the most listeners, 20 neighbours each, their names; about 15 MB. A new
 * file is a new tag of the data-only release, never the same name replaced, and a new version of the app pins it.
 *
 * NOT PUBLISHED YET: the release waits for his go. The file these numbers are of is kept in
 * experiments/features/recs-model/release/together-lists-1/ (SHA256SUMS beside it).
 */
object PlayedTogetherFile {
    const val TAG = "together-lists-1"
    const val NAME = "together-200k-20-1.itpt"
    const val URL = "https://github.com/ItzSkyeYT/InterTune/releases/download/$TAG/$NAME.gz"
    const val GZ_BYTES = 14_824_784L
    const val GZ_SHA256 = "3a61f7fd5e02ea5ba932f7c7a5f12f55e064009e9b669db1844923185d3bdf6c"
    const val BYTES = 19_939_974L
    const val SHA256 = "474346293b3d91012861a1f62c4db3bc8d1b7b2598a3e00f380736a41f381664"

    /** In the app's own files, out of backups: it can be fetched again, and 20 MB would blow the backup quota. */
    fun dir(context: Context): File = File(context.noBackupFilesDir, "together")

    fun file(context: Context): File = File(dir(context), NAME)
}

/** A lists file mapped from disk, read where it lies: the reads are the buffer's own, absolute, so any thread may read. */
class MappedListsBytes(private val buffer: ByteBuffer) : ListsBytes {
    override val size: Long get() = buffer.capacity().toLong()
    override fun byte(at: Long): Int = buffer.get(at.toInt()).toInt() and 0xFF
    override fun long(at: Long): Long = buffer.getLong(at.toInt())
    override fun int(at: Long): Int = buffer.getInt(at.toInt())
    override fun bytes(at: Long, length: Int): ByteArray {
        val out = ByteArray(length)
        for (i in 0 until length) out[i] = buffer.get(at.toInt() + i)
        return out
    }

    companion object {
        /** [file] mapped, little-endian, or null when it cannot be (gone, unreadable, over 2 GB). */
        fun map(file: File): MappedListsBytes? = runCatching {
            RandomAccessFile(file, "r").use { raf ->
                if (raf.length() > Int.MAX_VALUE) return null
                MappedListsBytes(raf.channel.map(FileChannel.MapMode.READ_ONLY, 0, raf.length()).order(ByteOrder.LITTLE_ENDIAN))
            }
        }.getOrNull()
    }
}

/**
 * The lists as edges of the engine's input: for each seed (a song with a related list in the input), its neighbours in
 * the file that the phone's song table holds, by TogetherKey ([PhoneIndex]), as edges with [Provenance.TOGETHER], beside
 * the seed's own. An edge the seed's list already has gains the bit; the others follow the seed's edges, in the lists'
 * order, so YouTube's list keeps its order and every (seed, song) pair stays one edge, as RelatedSql gives them.
 *
 * The index is built once from the song table (tens of thousands of titles: about a second on a phone) and grows with
 * the songs written since; a whole read of the input builds it again. One caller at a time (the engine input's lock).
 */
class PlayedTogetherEdges(val lists: TogetherLists) {
    private var index: PhoneIndex? = null
    private val songs = HashMap<String, PhoneSong>()
    private val lock = Any()

    /** Built again from [rows], every song of the table: at a whole read. */
    fun reset(rows: Collection<SongRow>) = synchronized(lock) {
        songs.clear()
        index = PhoneIndex().also { add(it, rows) }
    }

    /** [rows] added, the songs written since: nothing until the index is built. */
    fun add(rows: Collection<SongRow>) = synchronized(lock) { index?.let { add(it, rows) } }

    /** Built from [read] when it has not been yet (a kept input restored from a snapshot reads its edges before its songs). */
    fun ensure(read: () -> Collection<SongRow>) = synchronized(lock) { if (index == null) reset(read()) }

    /** Files on the phone too: a neighbour the listener has as a file is that file (local listeners first, his rule). */
    private fun add(into: PhoneIndex, rows: Collection<SongRow>) {
        val phone = rows.map { PhoneSong(it.id, it.title, it.artistName) }
        for (s in phone) songs[s.id] = s
        into.add(phone)
    }

    /** [edges] with each seed's neighbours on the phone added, as the class says; [edges] as they are with no index. */
    fun merge(edges: List<Edge>): List<Edge> = synchronized(lock) {
        val index = index ?: return edges
        val bySeed = LinkedHashMap<String, MutableList<Edge>>()
        for (e in edges) bySeed.getOrPut(e.seedId) { ArrayList() }.add(e)
        val out = ArrayList<Edge>(edges.size + edges.size / 2)
        val seedSongs = bySeed.keys.mapNotNull { songs[it] }
        val together = TogetherCandidates.lists(lists, index, seedSongs).associate { it.seedId to it.songIds }
        for ((seed, list) in bySeed) {
            val neighbours = together[seed]
            if (neighbours.isNullOrEmpty()) {
                out += list
                continue
            }
            val named = neighbours.toHashSet()
            for (e in list) out += if (e.songId in named) e.copy(sources = e.sources or Provenance.TOGETHER) else e
            val had = list.mapTo(HashSet()) { it.songId }
            for (id in neighbours) if (id !in had && id != seed) out += Edge(seed, id, Provenance.TOGETHER)
        }
        return out
    }
}

/**
 * The downloaded file, opened once and kept: the engine's input reads its edges through [edges]. [changes] counts the
 * times the file came or went, so Home reads its kept input again whole when it does.
 */
object PlayedTogether {
    private const val TAG = "PlayedTogether"

    /** Whether this build has the lists at all: the flag, with the 0.14 engine. */
    fun on(): Boolean = Unreleased.PLAYED_TOGETHER && Unreleased.NEW_ENGINE

    /** Whether the file is in place: its pinned size (the download checked its SHA-256 before it put it there). */
    fun ready(context: Context): Boolean = on() && PlayedTogetherFile.file(context).length() == PlayedTogetherFile.BYTES

    private val _changes = MutableStateFlow(0)
    val changes: StateFlow<Int> = _changes

    @Volatile private var opened: Pair<Long, PlayedTogetherEdges>? = null

    /** The lists' edges, opened at the first ask; null without the flag or the file, or with a file that does not read. */
    fun edges(context: Context): PlayedTogetherEdges? {
        if (!on()) return null
        val file = PlayedTogetherFile.file(context)
        val stamp = file.lastModified()
        if (!ready(context)) return null
        opened?.takeIf { it.first == stamp }?.let { return it.second }
        synchronized(this) {
            opened?.takeIf { it.first == stamp }?.let { return it.second }
            val lists = MappedListsBytes.map(file)?.let { TogetherLists.open(it) }
            if (lists == null) {
                Log.w(TAG, "The played-together file did not read; it is set aside")
                return null
            }
            return PlayedTogetherEdges(lists).also { opened = stamp to it }
        }
    }

    /** The file just put in place by the download: read from the next build on. */
    fun arrived() {
        opened = null
        _changes.value++
    }

    /** Remove, from Settings: the file and any part of a download, gone; no edge from the next build on. */
    fun remove(context: Context) {
        opened = null
        PlayedTogetherFile.dir(context).listFiles()?.forEach { it.delete() }
        _changes.value++
    }
}
