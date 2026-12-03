/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.together

import java.io.File

/**
 * Whose the songs were in the queues that listening rooms left behind, so that once a room is over, someone else's songs
 * in its queue still teach this phone's recommendations nothing.
 *
 * In a room, [WhoAdded] knows whose each song is (his word of 23 Nov 2026), but it ends with the room, while the room's
 * queue plays on: for a guest nearly all of it the host's. Each of those songs then taught as this phone's own pick (found
 * by a tester on 29 Nov 2026). A song stays someone else's in the queue the room left, and only there: the same song
 * played from a search, the library or another queue teaches as ever.
 *
 * In a file of its own in the app's no-backup storage, as [RoomMemory]: the queue comes back after a restart, and a
 * restored backup's queues are not this phone's rooms'.
 */
class AfterRoom(private val file: File) {
    /** Each queue's id to the songs others put in it, the queue of the latest room last. Read on the first ask. */
    private val left: LinkedHashMap<Long, Set<String>> by lazy { read() }

    /**
     * The room whose queue is [queue] is over, stops here with the service, or is on and kept so far, for a process that
     * ends without a word (MusicService.keepRoomSongs): [theirs] are the songs others put in, [mine] this phone's own.
     * What was kept for the same queue before stays, unless this phone put the song in since.
     */
    @Synchronized
    fun over(queue: Long, theirs: Collection<String>, mine: Collection<String>) {
        val before = left.remove(queue).orEmpty()
        val songs = (before + theirs.filter(ID::matches)) - mine.toSet()
        if (songs.isNotEmpty()) left[queue] = songs.toList().takeLast(WhoAdded.KEPT).toSet()
        while (left.size > QUEUES) left.remove(left.keys.first())
        if (songs != before) write()
    }

    /** Whether someone else put [song] in [queue], the queue a room that is over left behind. */
    @Synchronized
    fun isTheirs(queue: Long?, song: String): Boolean = queue != null && left[queue]?.contains(song) == true

    private fun read() = LinkedHashMap<Long, Set<String>>().also { found ->
        runCatching {
            file.readLines().forEach { line ->
                val (queue, songs) = line.split('=', limit = 2).takeIf { it.size == 2 } ?: return@forEach
                found[queue.toLongOrNull() ?: return@forEach] = songs.split(' ').filter(ID::matches).toSet()
            }
        }
    }

    private fun write() {
        runCatching {
            val temp = File(file.absoluteFile.parentFile, file.name + ".tmp")
            temp.writeText(left.entries.joinToString("") { (queue, songs) -> "$queue=${songs.joinToString(" ")}\n" })
            if (!temp.renameTo(file)) {
                file.delete()
                temp.renameTo(file)
            }
        }
    }

    companion object {
        const val FILE = "rooms-left.txt"

        /** Queues kept, the oldest room's forgotten first. */
        const val QUEUES = 20

        /** A song's id as the player has it: no space or line break, which the file is cut at. */
        private val ID = Regex("[A-Za-z0-9_-]{1,64}")
    }
}
