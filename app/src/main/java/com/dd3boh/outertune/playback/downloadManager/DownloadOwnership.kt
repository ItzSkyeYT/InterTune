/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback.downloadManager

import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Which files in a download folder InterTune may ever delete (#348, 3 Dec 2026: "The app deleted the entire contents of my
 * music folder on my SD card"). The app takes many files for a song's download that it never wrote: an id in the name,
 * as yt-dlp names its files ("Title [id].mp3"), the link yt-dlp keeps in the tags, a recorded path, a file found under
 * the download's name. Remove download used to delete whatever it took. Now a file goes only when the app wrote it:
 * recorded as it was written ([WrittenFiles]), or under the old downloads' own name, "Title [id].mka", which only the
 * app writes. Anything else is the person's, and stays whatever is asked. No Android in here, so it is tested on the JVM.
 */
object DownloadOwnership {
    /** Whether [name] is the app's own download name for [mediaId]: "<title> [<id>].mka", numbered by the folder or not. */
    fun isOwnDownloadName(name: String, mediaId: String): Boolean =
        Regex("""\[${Regex.escape(mediaId)}]( \(\d+\))?\.mka$""", RegexOption.IGNORE_CASE).containsMatchIn(name)

    /**
     * Whether the file called [name], with the document id [documentId], may be deleted as [mediaId]'s download: the app
     * wrote it ([written] knows its document id), or it has the app's own download name. A file with neither stays.
     */
    fun mayDelete(name: String?, mediaId: String, documentId: String?, written: (String) -> Boolean): Boolean =
        (name != null && isOwnDownloadName(name, mediaId)) || (documentId != null && written(documentId))
}

/**
 * The document ids of the files the app wrote into a download folder, kept in [file] across the app's runs: a line "+id"
 * when a file is written, "-id" when it is deleted, read back in order. Rewritten short once removals fill it. With no
 * [file] (a test with nothing behind it) it keeps them in memory only. Kept in the app's no-backup folder, since document
 * ids belong to this phone's folders. Lost (the app's data cleared), the app no longer deletes the files it wrote before,
 * which is the safe way to be wrong.
 */
class WrittenFiles(private val file: File?) {
    private val ids = ConcurrentHashMap.newKeySet<String>()
    private var lines = 0

    init {
        load()
    }

    operator fun contains(id: String): Boolean = id in ids

    @Synchronized
    fun add(id: String) {
        if (ids.add(id)) append("+$id")
    }

    @Synchronized
    fun remove(id: String) {
        if (ids.remove(id)) {
            append("-$id")
            // Mostly removals by now: written again with what is left.
            if (lines > COMPACT_AT && lines > ids.size * 2) compact()
        }
    }

    private fun load() {
        val f = file ?: return
        val read = runCatching { f.readLines() }.getOrNull() ?: return
        for (line in read) {
            when {
                line.startsWith("+") && line.length > 1 -> ids.add(line.substring(1))
                line.startsWith("-") && line.length > 1 -> ids.remove(line.substring(1))
            }
        }
        lines = read.size
        if (lines > COMPACT_AT && lines > ids.size * 2) compact()
    }

    private fun append(line: String) {
        val f = file ?: return
        runCatching {
            f.parentFile?.mkdirs()
            f.appendText(line + "\n")
            lines++
        }
    }

    private fun compact() {
        val f = file ?: return
        runCatching {
            val fresh = File(f.path + ".new")
            fresh.writeText(ids.joinToString("") { "+$it\n" })
            if (fresh.renameTo(f)) lines = ids.size else fresh.delete()
        }
    }

    private companion object {
        /** Below this many lines the record is never rewritten. */
        const val COMPACT_AT = 64
    }
}
