/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.playback.downloadManager

import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Which files in a download folder InterTune may ever delete (#348, 3 Dec 2026: "The app deleted the entire contents of my
 * music folder on my SD card"). The app takes many files for a song's download that it never wrote: an id in the name,
 * as yt-dlp names its files ("Title [id].mp3"), the link yt-dlp keeps in the tags, a recorded path, a file found under
 * the download's name. Remove download used to delete whatever it took. Now a file goes only when the app can prove it
 * wrote it, and that it is still what it wrote:
 * - recorded as it was written ([WrittenFiles]) with its size and the time it was last written, both still the same
 *   ([stillAsWritten]). A file put in its place since, under the same name (a rip, a spotDL file), is someone else's and
 *   stays: the record used to trust the path alone (the 0.13.5 scan, 7 Dec 2026, item 2).
 * - or, for a file the record has no size and time of (written before the record kept them, or with the app's data
 *   cleared since), the proof its writer left in the file itself: the old downloads' own name, "Title [id].mka", numbered
 *   by the folder either way ([isOwnDownloadName]), or InterTune's mark in an .opus or a .flac, the comments' vendor
 *   [VENDOR] with this very song's link ([verdict]). 0.13 and 0.13.1 kept no record, and 0.13.5 refused every song file
 *   they had saved, saying InterTune had not saved it (the same scan, item 1).
 * Anything else stays, whatever is asked. No Android in here, so it is tested on the JVM.
 */
object DownloadOwnership {
    /**
     * The vendor InterTune's writers put in an .opus's and a .flac's comments since song files began (SongFiles,
     * FlacFileEncoder, 0.13): no other program writes it. Never changed, or the files written before would no longer be known.
     */
    const val VENDOR = "InterTune"

    /** The song files that can carry InterTune's mark ([VENDOR]): only the Ogg Opus and the FLAC writers put a vendor. */
    private val MARKED_EXTENSIONS = setOf("opus", "flac")

    /**
     * Whether [name] is the app's own download name for [mediaId]: "<title> [<id>].mka", or a copy of it the folder
     * numbered, "<title> [<id>] (n).mka" (a rename, 0.13 on) or "<title> [<id>].mka (n)" (0.12.11 made its files with a type
     * Android does not know, and the phone's storage numbers such a name after its end: DownloadCopies).
     */
    fun isOwnDownloadName(name: String, mediaId: String): Boolean {
        val id = Regex.escape(mediaId)
        return Regex("""\[$id]( \(\d+\))?\.mka$|\[$id]\.mka \(\d+\)$""", RegexOption.IGNORE_CASE).containsMatchIn(name)
    }

    /** Whether a file called [name] can carry InterTune's mark: an .opus or a .flac. */
    fun canBeMarked(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in MARKED_EXTENSIONS

    /** Whether a file is still the one the record kept as [written]: the same size to the byte, and the same time ([sameTime]). */
    fun stillAsWritten(written: FileStamp, now: FileStamp): Boolean = written.size == now.size && sameTime(written.modified, now.modified)

    /** A FAT card keeps a file's time to two seconds: what the phone gave on writing it can come back up to that far off. */
    private const val ROUNDING_MS = 2_000L

    /**
     * A FAT card's times all move by the change of time zone offset, whole quarter hours, once it is mounted again: the
     * phone reads them with the offset of the day it mounts the card (vold's time_offset), so summer time moves them by an hour.
     */
    private const val QUARTER_HOUR_MS = 15 * 60 * 1000L

    /** The widest move that can be, from UTC-12 to UTC+14. */
    private const val MOST_MOVE_MS = 26 * 60 * 60 * 1000L

    /**
     * Whether [now], a file's time as the folder gives it, is the [written] one it was given when the app wrote it: the
     * same, up to FAT's two seconds, or moved by a whole number of quarter hours as a FAT card moves it. A file written or
     * changed since lands there only by chance, a few seconds in each quarter hour, and must still have kept its size.
     */
    fun sameTime(written: Long, now: Long): Boolean {
        val gap = abs(now - written)
        if (gap <= ROUNDING_MS) return true
        if (gap > MOST_MOVE_MS + ROUNDING_MS) return false
        val rest = gap % QUARTER_HOUR_MS
        return rest <= ROUNDING_MS || QUARTER_HOUR_MS - rest <= ROUNDING_MS
    }

    /** Whose a file in the download folder is, and whether it may go ([mayDelete]). */
    enum class Verdict(val mayDelete: Boolean) {
        /** Recorded as the app wrote it, and still that file. */
        AS_WRITTEN(true),

        /** The old downloads' own name ([isOwnDownloadName]). */
        OWN_NAME(true),

        /** InterTune's mark, with this song's link ([VENDOR]). */
        MARKED(true),

        /** Recorded as the app wrote it, and not that file any more: replaced, or changed, since. It stays. */
        CHANGED(false),

        /** Nothing proves the app wrote it. It stays. */
        NOT_PROVEN(false),
    }

    /**
     * Whether the file called [name] may be deleted as [mediaId]'s download. [written]: its size and time as the record
     * kept them when the app wrote it, or null when the record has none (never recorded, or recorded before it kept them).
     * [now]: its size and time as the folder gives them now. [markedFor]: the song InterTune's mark in the file names, read
     * from the file (SongFileIds.madeFor); asked only for an .opus or a .flac the record has no size and time of, since it
     * opens the file.
     *
     * A file the record has a size and time of goes only while it is still that file, whatever its name or its tags say: a
     * file put in its place is never taken for it, even one InterTune wrote somewhere else.
     */
    fun verdict(name: String?, mediaId: String, written: FileStamp?, now: FileStamp?, markedFor: () -> String?): Verdict = when {
        written != null -> if (now != null && stillAsWritten(written, now)) Verdict.AS_WRITTEN else Verdict.CHANGED
        name == null -> Verdict.NOT_PROVEN
        isOwnDownloadName(name, mediaId) -> Verdict.OWN_NAME
        canBeMarked(name) && markedFor() == mediaId -> Verdict.MARKED
        else -> Verdict.NOT_PROVEN
    }
}

/** A file's [size] in bytes and the time it was last written ([modified], in milliseconds), as its folder gives them. */
data class FileStamp(val size: Long, val modified: Long)

/**
 * The files the app wrote into a download folder, by document id, each with its size and time as they were once written
 * ([FileStamp]), kept in [file] across the app's runs and read back in order:
 * - "=<size> <modified> <id>" when a file is written: the id last, so it may hold spaces;
 * - "+<id>" for one written without them: 0.13.5's lines, which kept no size or time, or a folder that gave none;
 * - "-<id>" when it is deleted, or found gone.
 * 0.13.5 reads only "+" and "-" lines, and passes over the "=" ones: a file it cannot tell was written by the app stays,
 * the safe way to be wrong. Rewritten short once removals fill it. With no [file] (a test with nothing behind it) it keeps
 * them in memory only. Kept in the app's no-backup folder, since document ids belong to this phone's folders. Lost (the
 * app's data cleared), the app deletes only the files whose own name or mark says they are its own.
 */
class WrittenFiles(private val file: File?) {
    /** What is known of one file: [stamp], or null for one recorded without its size and time. */
    private data class Entry(val stamp: FileStamp?)

    private val entries = ConcurrentHashMap<String, Entry>()
    private var lines = 0

    init {
        load()
    }

    /**
     * Whether the app wrote the file [id], as far as the record says: with its size and time or without. containsKey: on a
     * ConcurrentHashMap, "in" is its old contains(), which looks at the values.
     */
    operator fun contains(id: String): Boolean = entries.containsKey(id)

    /** The size and time the file [id] had once the app wrote it, or null: not recorded, or recorded without them. */
    fun stampOf(id: String): FileStamp? = entries[id]?.stamp

    /** The file [id] is written, [stamp] its size and time as the folder gave them then (null when it gave none). */
    @Synchronized
    fun add(id: String, stamp: FileStamp? = null) {
        val entry = Entry(stamp)
        if (entries.put(id, entry) != entry) {
            append(line(id, entry))
            compactIfDue()
        }
    }

    @Synchronized
    fun remove(id: String) {
        if (entries.remove(id) != null) {
            append("-$id")
            compactIfDue()
        }
    }

    private fun load() {
        val f = file ?: return
        val read = runCatching { f.readLines() }.getOrNull() ?: return
        for (line in read) {
            when {
                line.startsWith("+") && line.length > 1 -> entries[line.substring(1)] = Entry(null)
                line.startsWith("=") -> stamped(line)?.let { (id, stamp) -> entries[id] = Entry(stamp) }
                line.startsWith("-") && line.length > 1 -> entries.remove(line.substring(1))
            }
        }
        lines = read.size
        compactIfDue()
    }

    /** "=<size> <modified> <id>" read back, or null for a line cut short or garbled: that file then counts as not written. */
    private fun stamped(line: String): Pair<String, FileStamp>? {
        val parts = line.substring(1).split(' ', limit = 3)
        if (parts.size < 3 || parts[2].isEmpty()) return null
        val size = parts[0].toLongOrNull()?.takeIf { it >= 0 } ?: return null
        val modified = parts[1].toLongOrNull() ?: return null
        return parts[2] to FileStamp(size, modified)
    }

    private fun line(id: String, entry: Entry): String = entry.stamp?.let { "=${it.size} ${it.modified} $id" } ?: "+$id"

    private fun append(line: String) {
        val f = file ?: return
        runCatching {
            f.parentFile?.mkdirs()
            f.appendText(line + "\n")
            lines++
        }
    }

    /** Mostly removals and older lines by now: written again with what is left. */
    private fun compactIfDue() {
        if (lines <= COMPACT_AT || lines <= entries.size * 2) return
        val f = file ?: return
        runCatching {
            val fresh = File(f.path + ".new")
            fresh.writeText(entries.entries.joinToString("") { (id, entry) -> line(id, entry) + "\n" })
            if (fresh.renameTo(f)) lines = entries.size else fresh.delete()
        }
    }

    private companion object {
        /** Below this many lines the record is never rewritten. */
        const val COMPACT_AT = 64
    }
}
