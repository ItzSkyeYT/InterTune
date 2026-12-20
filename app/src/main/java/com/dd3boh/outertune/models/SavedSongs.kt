/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.models

/**
 * A saved queue's songs, read from the database the first time something asks for them. Until then it holds what the
 * list of queues shows of them, how many there are and how long they last, as saved ([savedSize], [savedDuration]).
 *
 * The board used to read every saved queue whole as the app started: 19 queues of 2,000 songs were 12.4 MB of a phone's
 * 128 MB, and that phone ran out (#493, #494, #495). QueueDao.readQueue now reads whole only the queue playing and the
 * small ones, and hands the others one of these.
 *
 * Once read, it is the list itself, every call going to the songs read, and it stays read for as long as the queue
 * does: songs read a second time would be other objects, and what takes a song out of a queue by the very object (Play
 * next kept for a start, a room's songs put back) would no longer find it. Read once: [read] runs inside [lane], which
 * runs one read at a time (QueueBoard.readOnLane, the queue saves' own lane), so a second caller waiting there finds
 * the songs read and reads nothing. Without a lane, under this list's own lock.
 *
 * Everything asked of it reads but what says it holds songs not read yet: [isEmpty] reads too, since a count saved
 * can be more than the songs left (a song deleted from the library takes its queue rows with it). equals, hashCode and
 * toString of a list not read yet stand for this list alone and read nothing (MultiQueueObject.equals compares queues
 * the same way). [clear] makes it a list read and empty without reading, for a queue whose songs are replaced whole.
 */
class SavedSongs(
    /** How many songs the queue held when it was saved. */
    val savedSize: Int,
    /** How long they last together, in seconds, the same way. */
    val savedDuration: Int,
    private val lane: ((() -> Unit) -> Unit)? = null,
    private val read: () -> List<MediaMetadata>,
) : MutableList<MediaMetadata>, RandomAccess {

    @Volatile
    private var songs: ArrayList<MediaMetadata>? = null

    /** Whether the songs have been read, or replaced whole: from then on this is the list itself. */
    val isRead: Boolean get() = songs != null

    /** The songs when they have been read, null when not. Reads nothing. */
    fun readOrNull(): List<MediaMetadata>? = songs

    /** The songs read now when they are not yet, on this thread, through the lane. */
    fun readNow() {
        songs()
    }

    private fun songs(): ArrayList<MediaMetadata> {
        songs?.let { return it }
        // Read outside the lock, kept under it: a list replaced whole meanwhile ([clear]) is not put back.
        val readHere = {
            if (songs == null) {
                val got = ArrayList(read())
                synchronized(this) { if (songs == null) songs = got }
            }
        }
        if (lane != null) lane.invoke(readHere) else synchronized(this) { readHere() }
        return songs ?: error("The saved queue's songs were not read")
    }

    override val size: Int get() = songs().size
    override fun isEmpty(): Boolean = songs().isEmpty()
    override fun contains(element: MediaMetadata): Boolean = songs().contains(element)
    override fun containsAll(elements: Collection<MediaMetadata>): Boolean = songs().containsAll(elements)
    override fun get(index: Int): MediaMetadata = songs()[index]
    override fun indexOf(element: MediaMetadata): Int = songs().indexOf(element)
    override fun lastIndexOf(element: MediaMetadata): Int = songs().lastIndexOf(element)
    override fun iterator(): MutableIterator<MediaMetadata> = songs().iterator()
    override fun listIterator(): MutableListIterator<MediaMetadata> = songs().listIterator()
    override fun listIterator(index: Int): MutableListIterator<MediaMetadata> = songs().listIterator(index)
    override fun subList(fromIndex: Int, toIndex: Int): MutableList<MediaMetadata> = songs().subList(fromIndex, toIndex)
    override fun add(element: MediaMetadata): Boolean = songs().add(element)
    override fun add(index: Int, element: MediaMetadata) = songs().add(index, element)
    override fun addAll(elements: Collection<MediaMetadata>): Boolean = songs().addAll(elements)
    override fun addAll(index: Int, elements: Collection<MediaMetadata>): Boolean = songs().addAll(index, elements)
    override fun remove(element: MediaMetadata): Boolean = songs().remove(element)
    override fun removeAll(elements: Collection<MediaMetadata>): Boolean = songs().removeAll(elements)
    override fun retainAll(elements: Collection<MediaMetadata>): Boolean = songs().retainAll(elements)
    override fun removeAt(index: Int): MediaMetadata = songs().removeAt(index)
    override fun set(index: Int, element: MediaMetadata): MediaMetadata = songs().set(index, element)

    override fun clear() {
        synchronized(this) {
            val read = songs
            if (read != null) read.clear() else songs = ArrayList()
        }
    }

    override fun equals(other: Any?): Boolean {
        if (other === this) return true
        val mine = songs ?: return false
        if (other is SavedSongs) return other.songs?.let { mine == it } ?: false
        return mine == other
    }

    override fun hashCode(): Int = songs?.hashCode() ?: System.identityHashCode(this)

    override fun toString(): String = songs?.toString() ?: "SavedSongs($savedSize songs, not read)"
}
