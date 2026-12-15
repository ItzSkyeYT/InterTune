/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback.downloadManager

import android.util.Log
import java.io.File

/**
 * The downloads that still owe a move into the download folder, kept in [file] so that they are moved at the next start
 * (#453). A download is made inside the app first and moves once it is done, or once the player lets it go when it was
 * playing (HeldWhilePlaying); both waits lived in memory only, and an app closed meanwhile, a song downloaded while it
 * played most of all, left the song inside the app for good. In the folder's Settings it said "1 song is still inside the
 * app", and the new songs never showed in the person's storage.
 *
 * Thread-safe. A file that can't be read is an empty list: the worst is a song that stays inside the app, as before.
 */
class OwedMoves(private val file: File) {
    private val ids = LinkedHashSet<String>(read())

    /** Every song owed a move now. */
    @Synchronized
    fun all(): Set<String> = ids.toSet()

    /** [id]'s download is done: it owes a move. */
    @Synchronized
    fun owe(id: String) {
        if (ids.add(id)) write()
    }

    /** These songs owe nothing any more: moved, removed, or gone from the downloads. */
    @Synchronized
    fun settled(done: Collection<String>) {
        if (ids.removeAll(done.toSet())) write()
    }

    private fun read(): List<String> = runCatching { if (file.exists()) file.readLines() else emptyList() }
        .getOrElse { emptyList() }
        .map { it.trim() }
        .filter { it.isNotEmpty() && it.length <= MOST_ID && it.none(Char::isWhitespace) }

    /** Written whole beside it, then put in its place: an app ended halfway leaves the list it had. */
    private fun write() {
        runCatching {
            val next = File(file.parentFile, file.name + ".new")
            next.writeText(ids.joinToString("\n"))
            if (!next.renameTo(file)) {
                file.delete()
                check(next.renameTo(file)) { "could not put the list in place" }
            }
        }.onFailure { runCatching { Log.w("DownloadUtil", "Could not keep the downloads owed a move", it) } }
    }

    private companion object {
        const val MOST_ID = 200
    }
}
